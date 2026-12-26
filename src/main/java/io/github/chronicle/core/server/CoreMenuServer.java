package io.github.chronicle.core.server;

import com.mojang.brigadier.arguments.StringArgumentType;
import io.github.chronicle.core.ChronicleCore;
import io.github.chronicle.core.authoring.*;
import io.github.chronicle.core.campaign.Actor;
import io.github.chronicle.core.campaign.CampaignEvent;
import io.github.chronicle.core.content.ChestBinding;
import io.github.chronicle.core.loot.*;
import io.github.chronicle.core.books.*;
import io.github.chronicle.core.menu.CoreMenuModel.*;
import io.github.chronicle.core.menu.EventEditorForm;
import io.github.chronicle.core.menu.EncounterEditorForm;
import io.github.chronicle.core.menu.DeathEditorForm;
import io.github.chronicle.core.menu.CoreMenuFilters;
import io.github.chronicle.core.managed.*;
import io.github.chronicle.core.network.CoreMenuPayloads.*;
import io.github.chronicle.core.play.*;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.registry.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.command.CommandOutput;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.sound.SoundCategory;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.world.RaycastContext;

import java.io.IOException;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Supplier;

/** Finite private menu actions, live authority checks and immutable, revision-pinned views. */
public final class CoreMenuServer {
    private static final Map<MinecraftServer,Map<UUID,Context>> WORLDS=new IdentityHashMap<>();
    private CoreMenuServer() { }

    public static void register() {
        ServerPlayNetworking.registerGlobalReceiver(Request.ID,(request,context)->handle(context.player(),request));
        io.github.chronicle.core.server.ServerDisconnects.register((handler,server)->{var map=WORLDS.get(server);if(map!=null)map.remove(handler.player.getUuid());});
        ServerLifecycleEvents.SERVER_STOPPED.register(WORLDS::remove);
        ServerTickEvents.END_SERVER_TICK.register(server->{
            // Relevant server changes are pushed; the elapsed clock is deliberately outside Frame.
            if(server.getTicks()%5!=0)return;
            var contexts=WORLDS.get(server);if(contexts==null)return;
            for(var entry:List.copyOf(contexts.entrySet())) {
                var player=server.getPlayerManager().getPlayer(entry.getKey());var context=entry.getValue();
                if(player==null||!context.visible)continue;
                try {if(!Objects.equals(context.frame,frame(player))){invalidate(context);send(player,context,"Server state updated.",true,false,false);}}
                catch(RuntimeException exception){ChronicleCore.LOGGER.debug("Menu update unavailable",exception);}
            }
        });
    }

    public static int open(ServerCommandSource source){
        var player=source.getPlayer();if(player==null){source.sendError(Text.literal("The menu requires a player."));return 0;}
        if(!ServerPlayNetworking.canSend(player,Response.ID)){source.sendError(Text.literal("Install the matching Chronicle client pack."));return 0;}
        handle(player,new Request(Action.REOPEN,Page.SESSION,"","",0,0,"",""));return 1;
    }
    public static int open(ServerCommandSource source,Page page) {
        var player=source.getPlayer();
        if(player==null){source.sendError(Text.literal("The menu requires a player. Explicit Chronicle commands remain available."));return 0;}
        if(!ServerPlayNetworking.canSend(player,Response.ID)){source.sendError(Text.literal("Install the matching Chronicle client pack for the redesigned menu."));return 0;}
        handle(player,new Request(Action.OPEN,page,"","",0,0,"",""));return 1;
    }

    /** Explicit command facade uses the same typed actions and live services as the screen. */
    public static int executeCommand(ServerCommandSource source,Action action,Page page,String id,String argument) {
        var player=source.getPlayer();if(player==null){source.sendError(Text.literal("This action requires a player; use the explicit /chronicle command families instead."));return 0;}
        if(!source.hasPermissionLevel(2)&&!publicAction(action)){source.sendError(Text.literal("Operator permission level 2 is required."));return 0;}
        var c=WORLDS.computeIfAbsent(source.getServer(),s->new HashMap<>()).computeIfAbsent(player.getUuid(),u->new Context());
        c.page=page;c.selected=id;c.filter=CoreMenuFilters.normalize(page,id.startsWith("world:")?CoreMenuFilters.REGION_CHANGES:"");
        if(!source.hasPermissionLevel(2))c.selected=player.getUuidAsString();
        try{if(action==Action.AREA_CAPTURE){var area=selectedArea(source.getServer(),c);requireReview(player,c,"capture:"+area.id()+":"+argument);}
            String result=page==Page.SETUP&&(action==Action.SETUP_ASSIGN||action==Action.SETUP_CLEAR||action==Action.SHOW)
                    ?legacySetupCommand(source,action,id,argument)
                    :act(player,new Request(action,page,c.selected,argument,Math.max(0,c.token),0,c.filter,""),c);
            c.token=0;send(player,c,result,true,false,false);source.sendFeedback(()->Text.literal(result),false);return 1;}
        catch(Exception e){source.sendError(Text.literal(Objects.requireNonNullElse(e.getMessage(),"Action failed; inspect the server log.")));return 0;}
    }

    /** Compatibility for explicit setup commands only; network requests use their geometry page. */
    private static String legacySetupCommand(ServerCommandSource source,Action action,String requirement,String site)throws Exception {
        if(ChronicleCore.authoring().get(requirement).isEmpty())throw new IllegalArgumentException("Choose a registered game requirement.");
        if(action==Action.SETUP_ASSIGN){MapSiteAssignments.assign(source,requirement,site);return "Requirement assigned to the existing saved site. No coordinates copied, growth enabled or player moved.";}
        if(action==Action.SETUP_CLEAR){MapSiteAssignments.clear(source,requirement);return "Assignment cleared; the saved site itself is retained.";}
        var saved=MapSiteAssignments.resolve(source.getServer(),requirement).orElseThrow(()->new IllegalStateException("Choose a saved site first."));
        AuthoringRuntime.get(source.getServer()).preview(source.getPlayerOrThrow(),saved);return "Private assigned-site outline shown.";
    }

    private static void handle(ServerPlayerEntity player,Request request) {
        var server=player.getEntityWorld().getServer();
        var context=WORLDS.computeIfAbsent(server,s->new HashMap<>()).computeIfAbsent(player.getUuid(),id->new Context());
        if(request.action()==Action.CLOSE){ManagedBlockSetup.discard(player.getCommandSource());context.visible=false;invalidate(context);return;}
        if(request.action()==Action.REOPEN){
            var nav=context.navigation;String selection=nav.selected();
            try{
                boolean draft=nav.page()==Page.REGIONS&&AuthoringRuntime.isAuthor(player)&&AuthoringRuntime.get(server).regionDraft(player.getUuid()).map(d->d.id().equals(nav.selected())).orElse(false);
                boolean alias=nav.page()==Page.LOCATIONS&&nav.selected().startsWith("manual:")&&sites(server).get(nav.selected().substring(7)) instanceof AuthoringSite.Anchor;
                boolean limit=nav.page()==Page.SETUP&&nav.selected().startsWith("limit:")&&ManagedBlocks.snapshot(server).types().stream().anyMatch(t->nav.selected().equals("limit:"+t.typeId()));
                if(!draft&&!alias&&!limit&&entries(player,nav.page(),nav.filter()).stream().noneMatch(e->e.id().equals(nav.selected())))selection="";
            }catch(RuntimeException unavailable){selection="";}
            request=new Request(Action.OPEN,nav.page(),selection,"",0,nav.index(),nav.filter(),"");
        }
        long now=System.nanoTime();if(now-context.window>1_000_000_000L){context.window=now;context.requests=0;}
        if(++context.requests>20)return;
        boolean gm=player.getCommandSource().hasPermissionLevel(2);
        boolean eventRead=request.action()==Action.EVENT_DRAFT_PREVIEW||request.action()==Action.EVENT_SHOW_BOUNDS;
        boolean deathRead=request.action()==Action.OPTIONS&&request.argument().startsWith("DEATH_");
        boolean read=switch(request.action()){case OPEN,REFRESH,OPTIONS,EVENT_PREVIEW,EVENT_AUDIO,EVENT_CHECK,EVENT_DRAFT_PREVIEW,EVENT_SHOW_BOUNDS->true;default->false;};
        try {
            if(!gm&&!publicAction(request.action()))throw new IllegalStateException("Operator permission level 2 is required for management.");
            Frame current=frame(player);
            if(deathRead&&(request.token()!=context.token||!Objects.equals(current,context.frame)||!context.visible
                    ||context.deathEditor==null||request.page()!=Page.DEATH||context.page!=Page.DEATH
                    ||!context.selected.equals(request.id())||!CoreMenuFilters.DEATH_RULES.equals(context.filter))){
                invalidate(context);send(player,context,"Death rule editor changed. Reopen it before choosing conditions.",false,false,false);return;
            }
            if(eventRead&&(request.token()!=context.token||!Objects.equals(current,context.frame))){invalidate(context);send(player,context,"Server state changed. Reopen the Event editor before previewing.",false,false,false);return;}
            if(!read&&(request.token()!=context.token||!Objects.equals(current,context.frame))){invalidate(context);send(player,context,"Server state changed. Review the refreshed selection before retrying.",false,false,false);return;}
            if(request.action()==Action.PLAYER_EXTENSION && (!context.visible || context.page!=Page.PLAYERS || request.page()!=Page.PLAYERS || !context.selected.equals(request.id())))throw new IllegalStateException("Select the player again before opening this extension.");
            if(!Objects.equals(current,context.frame))invalidate(context);
            if(request.action()==Action.OPEN){ManagedBlockSetup.discard(player.getCommandSource());invalidate(context);context.roleReview=null;context.roleReviewAt=0;context.roleTarget="";context.token=0;context.visible=true;context.keepBook="";context.keepTable="";clearGive(context);}
            String priorSelection=context.selected;
            context.page=gm?request.page():Page.PLAYERS;
            context.filter=CoreMenuFilters.normalize(context.page,gm?request.filter():"");
            if(context.page!=Page.DEATH||!CoreMenuFilters.DEATH_RULES.equals(context.filter))context.deathEditor=null;
            context.index=request.index();
            context.selected=gm?request.id():player.getUuidAsString();
            if(request.action()==Action.SCENARIO_CONTENT_OPEN||request.action()==Action.SCENARIO_CONTENT_EXPORT||request.action()==Action.SCENARIO_CONTENT_CREATE){context.selected=priorSelection;context.scenarioResult=null;}
            if(gm&&request.action()==Action.OPEN&&context.page==Page.AREA_CHANGES){var legacy=AreaChanges.catalog(server).areas().get(context.selected);context.page=Page.REGIONS;context.selected=legacy==null?"":legacy.bounds().regionId();}
            if(gm&&request.action()==Action.OPEN&&context.page==Page.DEPARTURES){var legacy=Departures.state(server).definitions().get(context.selected);context.page=Page.LOCATIONS;context.filter="BLOCK";context.selected=legacy==null?"":legacy.exactBlockAnchor().filter(r->sites(server).get(r.id()) instanceof AuthoringSite.Anchor).map(io.github.chronicle.core.departures.SiteRef::id).orElse(CoreDepartureMenu.pendingKey(legacy.id()));}

            if(request.action()==Action.OPEN&&context.page==Page.LOOT_TABLES)context.expectedLoot=null;
            if(request.action()==Action.OPEN&&context.page==Page.BOOKS_LORE)context.expectedBook=null;
            if(request.action()==Action.OPEN){context.departureDraft=null;context.departureCreating=false;context.roleDraft=null;context.roleCreating=false;context.pendingRole="";context.eventEditor=null;context.encounterEditor=null;context.expectedEvent=null;context.eventSelection="";context.eventReview=null;}
            context.picker=null;
            String message="";boolean close=false;
            if(request.action()==Action.OPTIONS){
                if(!gm)throw new IllegalStateException("Management selectors require operator permission.");
                if(request.argument().equals("BLOCK_LIMIT_TYPE")&&context.page!=Page.SETUP)throw new IllegalArgumentException("Block limits are under Game setup.");
                if(deathRead){editor(player);if(context.deathEditor==null||!CoreMenuFilters.DEATH_RULES.equals(context.filter))throw new IllegalStateException("Open a death rule to choose conditions.");}
                context.picker=picker(player,request.argument(),request.query(),request.index());
                context.index=0;
            } else if(!read || eventRead || request.action()==Action.EVENT_PREVIEW || request.action()==Action.EVENT_AUDIO || request.action()==Action.EVENT_CHECK) {
                message=act(player,request,context);
                close=request.action()==Action.REGION_CONTINUE||request.action()==Action.AREA_BEGIN||request.action()==Action.REGION_BEGIN;
                if(close)context.visible=false;
                if(!read)context.token=0;
            }
            // Only a fresh root invocation may instantiate a screen. A late in-menu navigation
            // response must not reopen a menu closed while that navigation was pending.
            send(player,context,message,true,request.action()==Action.OPEN&&request.token()==0,close);
        } catch(Exception exception) {
            if(exception instanceof IOException)ChronicleCore.LOGGER.error("Menu save failed; do not retry uncertain operations blindly",exception);
            send(player,context,shortText(exception.getMessage()==null?"Action failed; inspect the server log.":exception.getMessage(),2048),false,false,false);
        }
    }

    private static io.github.chronicle.core.areas.AreaChange selectedArea(MinecraftServer server,Context c){if(c.page==Page.REGIONS)return AreaChanges.forRegion(server,c.selected).orElseThrow(()->new IllegalStateException("This Region has no Saved states subtype."));if(c.page==Page.AREA_CHANGES)return area(server,c.selected);throw new IllegalArgumentException("Choose a Region with Saved states.");}
    private static List<Entry> regionEntries(MinecraftServer server){List<Entry> entries=new ArrayList<>();Set<String> live=new HashSet<>();for(var site:sites(server).values())if(site instanceof AuthoringSite.Region r){live.add(r.id());var states=AreaChanges.forRegion(server,r.id());entries.add(new Entry(r.id(),states.map(io.github.chronicle.core.areas.AreaChange::name).orElse(r.id()),"A bounded Region with independent optional subtypes.","REGION",r.id(),r.revision()));}for(var states:AreaChanges.catalog(server).areas().values())if(!live.contains(states.bounds().regionId()))entries.add(new Entry(states.bounds().regionId(),shortText(states.name(),138)+" (Region missing)","Saved states whose Core Region is missing. Remove the state capability without changing terrain, or repair its geometry explicitly.","MISSING_REGION",states.id(),states.revision()));return List.copyOf(entries);}
    private static List<Entry> locationBlockEntries(MinecraftServer server){var entries=new ArrayList<Entry>(blockEntries(server));entries.addAll(CoreDepartureMenu.pendingEntries(server));return List.copyOf(entries);}
    private static io.github.chronicle.core.departures.DepartureDefinition locationDeparture(MinecraftServer server,String selection){if(selection.startsWith("managed:")&&manualAliases(server,managedInstance(server,selection)).size()!=1)return null;return CoreDepartureMenu.selected(server,manualSiteId(server,selection));}
    private static DepartureForm locationDepartureForm(MinecraftServer server,String selection,DepartureForm form){if(form==null)return null;List<Entry> anchors=List.of();var selected=sites(server).get(manualSiteId(server,selection));if(selected instanceof AuthoringSite.Anchor a)anchors=List.of(siteEntry(a));return new DepartureForm(form.id(),form.name(),form.revision(),form.anchorId(),form.anchorRevision(),form.regionId(),form.regionRevision(),form.areaId(),form.areaState(),form.firstText(),form.finalText(),form.creating(),form.used(),anchors,form.regions(),form.areas());}
    private static io.github.chronicle.core.areas.AreaState areaState(String value){return switch(value.toLowerCase(Locale.ROOT)){case "start"->io.github.chronicle.core.areas.AreaState.START;case "end"->io.github.chronicle.core.areas.AreaState.END;default->throw new IllegalArgumentException("Choose Start or End.");};}
    private static io.github.chronicle.core.areas.AreaChange area(MinecraftServer server,String id){return Optional.ofNullable(AreaChanges.catalog(server).areas().get(id)).orElseThrow(()->new IllegalStateException("Choose an existing Area change."));}
    private static void requireAreaOperator(ServerPlayerEntity player){if(!player.getCommandSource().hasPermissionLevel(2)||(!ChronicleRuntime.service(player.getEntityWorld().getServer()).state().phase().name().equals("ACTIVE")&&!AuthoringRuntime.isAuthor(player)))throw new IllegalStateException("Enable Editing, or apply during active play.");}
    private static boolean publicAction(Action action){return switch(action){case OPEN,REOPEN,REFRESH,CARD_OPEN,PARTICIPANT_ADD,PARTICIPANT_REMOVE,LEAVE,ROLE_CHOICE_OPEN,ROLE_CHOOSE->true;default->false;};}
    private static void invalidate(Context c){c.accessPoints=Map.of();c.accessRegion="";c.token=0;c.observation=null;c.eventReview=null;c.reviewId="";c.reviewFrame=null;c.reviewTime=0;c.sourceReview=null;c.sourceReviewEvent="";c.encounterReview=null;c.encounterReviewEvent="";c.encounterReviewAt=0;c.scenarioPinned=null;clearGive(c);c.pendingRole="";c.roleReview=null;c.deathEditor=null;}

    static void replayChanged(MinecraftServer server) {
        var sessions = WORLDS.get(server);
        if (sessions == null) return;
        for (Context context : sessions.values()) {
            invalidate(context);
            context.roleDraft = null;
            context.departureDraft = null;
            context.eventEditor = null;
            context.encounterEditor = null;
            context.expectedEvent = null;
            context.eventSelection = "";
            if (context.page == Page.SESSION && context.selected.equals("replay")) context.selected = "play";
        }
    }
    private static void clearGive(Context c){c.giveBook="";c.giveTarget="";c.giveDefinition=null;c.giveAt=0;}

    private static String sourceRecoveryDescription(MinecraftServer server,io.github.chronicle.core.progression.SourceLedger.Receipt receipt)throws IOException {
        String actor=receipt.actor()==null?"Unknown actor":server.getApiServices().nameToIdCache().getByUuid(receipt.actor()).map(profile->profile.name()).orElse(receipt.actor().toString());
        String evidence=receipt.type()+" at "+receipt.target()+" by "+actor;
        if(receipt.authority().startsWith("forge:")){
            var saved=EventSources.forgeEvidence(server,receipt);
            var stacks=ChestAuthoring.decode(server,new io.github.chronicle.core.content.InventorySnapshot(3,List.of(saved.first(),saved.second(),saved.result())));
            evidence="Forge by "+actor+": "+sourceStackSummary(stacks.get(0))+" + "+sourceStackSummary(stacks.get(1))+" -> expected "+sourceStackSummary(stacks.get(2));
        }
        if(receipt.authority().startsWith("book:")){
            var book=BookRuntime.books(server).get(receipt.target());
            evidence="Book "+(book==null?receipt.target():book.title())+" by "+actor+". Recording discovery requires the original player online with that authentic book in their inventory, or its exact saved discovery record. Cancellation leaves inventory unchanged";
        }
        return shortText("Review source "+receipt.id()+". "+evidence+". The server cannot prove completion. Compare this evidence with the player/world, then record happened or not happened. No gameplay or item grant is replayed.",2048);
    }
    private static String sourceStackSummary(net.minecraft.item.ItemStack stack){
        if(stack.isEmpty())return "empty";
        var enchantments=stack.getEnchantments();var names=new ArrayList<String>();
        for(var entry:enchantments.getEnchantments())names.add(entry.getKey().map(key->key.getValue().toString()).orElse("enchantment")+" "+enchantments.getLevel(entry));
        return shortText(stack.getName().getString()+" x"+stack.getCount()+(names.isEmpty()?"":" ["+String.join(", ",names)+"]"),512);
    }
    private static String act(ServerPlayerEntity player,Request request,Context c) throws Exception {
        var source=player.getCommandSource();var server=source.getServer();String id=c.selected,arg=request.argument();
        switch(request.action()) {
            case DEATH_POLICY_SET -> {
                deathRuleEditor(player,c);
                if(!id.equals("default"))throw new IllegalArgumentException("Choose the default death outcome.");
                CoreDeathMenu.setDefault(player,arg);return "Default death outcome saved.";
            }
            case DEATH_RULE_NEW,DEATH_RULE_EDIT -> {
                deathRuleEditor(player,c);
                c.deathEditor=request.action()==Action.DEATH_RULE_NEW?CoreDeathMenu.create(server):CoreDeathMenu.edit(server,id);
                return "";
            }
            case DEATH_RULE_SAVE -> {
                deathRuleEditor(player,c);
                var rule=io.github.chronicle.core.death.DeathStore.decodeRule(arg);
                CoreDeathMenu.save(player,c.deathEditor,rule);
                c.deathEditor=null;c.selected=CoreDeathMenu.key(rule.id());c.index=(CoreDeathMenu.index(DeathRuntime.policy(server),c.selected)+1)/12;
                return "Death rule saved.";
            }
            case DEATH_RULE_MOVE -> {
                deathRuleEditor(player,c);CoreDeathMenu.move(player,id,arg);c.deathEditor=null;
                c.index=(CoreDeathMenu.index(DeathRuntime.policy(server),id)+1)/12;return "Rule priority updated.";
            }
            case DEATH_RULE_DELETE -> {
                deathRuleEditor(player,c);CoreDeathMenu.delete(player,id);c.deathEditor=null;c.selected="default";c.index=0;
                return "Death rule deleted.";
            }
            case DEATH_RESTORE -> {
                if(c.page!=Page.DEATH||!CoreMenuFilters.DEATH_PLAYERS.equals(c.filter)||!id.startsWith("death:"))throw new IllegalArgumentException("Choose a recorded spectator.");
                DeathRuntime.restore(player,UUID.fromString(id.substring(6)));
                c.selected="";c.index=0;
                return "Participation restored.";
            }
            case SCENARIO_CONTENT_OPEN -> {
                c.scenarioPinned=ScenarioContentRuntime.open(server,request.id());
                c.scenarioResult=new ScenarioResult("PREVIEW","",request.id(),request.token());
                return "";
            }
            case SCENARIO_CONTENT_CREATE -> {
                editor(player);var path=ScenarioContentRuntime.create(server,request.id(),arg);c.scenarioPinned=null;
                c.scenarioResult=new ScenarioResult("KIT",path.toString(),request.id(),request.token());
                player.sendMessage(Text.literal("Empty scenario authoring setup: "+path),false);
                return "Authoring setup created. Start a separate server with it; the current world and content were not changed.";
            }
            case SCENARIO_CONTENT_EXPORT -> {
                editor(player);
                String exported=ScenarioContentRuntime.export(server,c.scenarioPinned);
                c.scenarioResult=new ScenarioResult(ScenarioAuthoringProfiles.active().isPresent()?"PROFILE":"CONTENT",exported,c.scenarioPinned.content().scenarioId(),request.token());
                player.sendMessage(Text.literal("Scenario content export: "+exported),false);
                return "Exported. The full server path is in your chat.";
            }
            case REGION_ACCESS_POINT_OPEN -> {
                if(c.page!=Page.REGIONS||!(sites(server).get(id) instanceof AuthoringSite.Region)||RegionAccess.binding(server,id).isEmpty())throw new IllegalStateException("Choose a Region with Region access.");
                var points=sites(server).values().stream().filter(AuthoringSite.Location.class::isInstance).filter(point->point.id().toLowerCase(Locale.ROOT).contains(request.query().toLowerCase(Locale.ROOT))).sorted(java.util.Comparator.comparing(AuthoringSite::id)).toList();int pages=Math.max(1,(points.size()+11)/12),page=Math.min(request.index(),pages-1);var choices=points.subList(page*12,Math.min(points.size(),page*12+12));c.accessRegion=id;c.accessPoints=choices.stream().collect(java.util.stream.Collectors.toMap(AuthoringSite::id,AuthoringSite::revision));c.picker=new Picker("REGION_ACCESS_POINT",request.query(),page,pages,choices.stream().map(point->new Entry(point.id(),point.id(),"Outside Point","POINT",point.id(),point.revision())).toList());c.index=0;return "";
            }
            case REGION_ACCESS_POINT_SET -> {
                editor(player);if(c.page!=Page.REGIONS||!id.equals(c.accessRegion)||!c.accessPoints.containsKey(arg))throw new IllegalStateException("Choose an outside Point first.");
                var expected=c.accessPoints.get(arg);var point=sites(server).get(arg);
                if(!(point instanceof AuthoringSite.Location)||point.revision()!=expected)throw new IllegalStateException("The Point changed. Reopen the picker.");RegionAccess.setOutsidePoint(source,id,arg);c.accessPoints=Map.of();c.accessRegion="";c.picker=null;return "Outside Point saved.";
            }
            case SITE_SUBTYPES_OPEN -> {
                if(c.page!=Page.REGIONS&&c.page!=Page.LOCATIONS)throw new IllegalArgumentException("Choose a Region or Location first.");
                var site=sites(server).get(manualSiteId(server,id));if(site==null)throw new IllegalStateException("Choose an existing geometry item first.");
                c.picker=new Picker("SITE_SUBTYPES","",0,1,SiteSubtypes.choices(server,site,AuthoringRuntime.isAuthor(player)&&AuthoringRuntime.editable(server)&&!held(server)));return "";
            }
            case SITE_SUBTYPE_SET -> {
                editor(player);if(c.page!=Page.REGIONS&&c.page!=Page.LOCATIONS)throw new IllegalArgumentException("Choose a Region or Location first.");
                var site=sites(server).get(manualSiteId(server,id));if(site==null)throw new IllegalStateException("The selected geometry item is missing.");
                var json=BookConfig.strictObject(arg);if(!json.keySet().equals(Set.of("selected"))||!json.get("selected").isJsonArray()||json.getAsJsonArray("selected").size()>12)throw new IllegalArgumentException("Invalid subtype selection.");
                Set<String> selected=new LinkedHashSet<>();for(var value:json.getAsJsonArray("selected")){if(!value.isJsonPrimitive()||!value.getAsJsonPrimitive().isString()||!selected.add(value.getAsString()))throw new IllegalArgumentException("Invalid duplicate subtype selection.");}
                var results=SiteSubtypes.set(source,site,selected);if(results.contains(SiteSubtypes.Change.CONFIGURE_DEPARTURE)){if(!(site instanceof AuthoringSite.Anchor anchor))throw new IllegalStateException("Departure requires a bound Block site.");c.departureDraft=CoreDepartureMenu.bindSite(CoreDepartureMenu.fresh(),anchor);c.departureCreating=true;return "Configure this departure before saving its subtype.";}
                c.departureDraft=null;return "Subtypes updated.";
            }
            case SITE_SUBTYPE_UPDATE -> {
                editor(player);if(c.page!=Page.REGIONS)throw new IllegalArgumentException("Configure Region subtypes under Regions.");
                var site=sites(server).get(manualSiteId(server,id));if(!(site instanceof AuthoringSite.Region))throw new IllegalStateException("Choose an existing Region first.");
                return SiteSubtypes.update(source,site,arg);
            }
            case REGION_BEGIN -> {
                editor(player);if(c.page!=Page.REGIONS||held(server))throw new IllegalStateException("Finish pending operations first.");var json=BookConfig.strictObject(arg);if(!json.keySet().equals(Set.of("name","savedStates","state"))||!json.get("name").isJsonPrimitive()||!json.getAsJsonPrimitive("name").isString()||!json.get("savedStates").isJsonPrimitive()||!json.getAsJsonPrimitive("savedStates").isBoolean()||!json.get("state").isJsonPrimitive()||!json.getAsJsonPrimitive("state").isString())throw new IllegalArgumentException("Invalid Region creation draft.");
                String state=json.get("state").getAsString();boolean saved=json.get("savedStates").getAsBoolean();if(!saved&&!state.isBlank())throw new IllegalArgumentException("Ordinary Regions have no initial saved state.");c.selected=RegionAuthoringWorkflow.begin(source,json.get("name").getAsString(),saved?areaState(state):null);return "Select both corners with the Debug shovel, then /chronicle regions save.";
            }
            case DEPARTURE_NEW,DEPARTURE_EDIT -> {
                editor(player);if(c.page!=Page.DEPARTURES&&c.page!=Page.LOCATIONS||held(server))throw new IllegalStateException("Manage departures under Locations after finishing pending operations.");c.departureCreating=request.action()==Action.DEPARTURE_NEW;
                c.departureDraft=c.departureCreating?CoreDepartureMenu.fresh():c.page==Page.DEPARTURES?Departures.state(server).definitions().get(id):locationDeparture(server,id);if(c.departureDraft==null)throw new IllegalStateException("Choose an existing departure.");if(c.page==Page.DEPARTURES)c.selected=c.departureDraft.id();return "";
            }
            case DEPARTURE_CREATE,DEPARTURE_SAVE,DEPARTURE_BIND_LOOK -> {
                editor(player);if(c.page!=Page.DEPARTURES&&c.page!=Page.LOCATIONS||held(server)||c.departureDraft==null)throw new IllegalStateException("Open the Departure editor first.");
                var draft=CoreDepartureMenu.decodeAction(arg,c.departureDraft.revision(),request.action());if(!draft.id().equals(c.departureDraft.id()))throw new IllegalStateException("Departure draft identity changed.");
                if(request.action()==Action.DEPARTURE_BIND_LOOK){c.departureDraft=CoreDepartureMenu.bindLook(source,draft);if(c.page==Page.LOCATIONS){c.selected=c.departureDraft.exactBlockAnchor().orElseThrow().id();c.filter="BLOCK";}return "Block site selected. Your other draft settings are retained.";}
                if(c.departureCreating!=(request.action()==Action.DEPARTURE_CREATE))throw new IllegalStateException("Departure editor changed; reopen it.");
                if(c.page==Page.LOCATIONS){var selectedSite=sites(server).get(manualSiteId(server,id));if(!(selectedSite instanceof AuthoringSite.Anchor a)||draft.exactBlockAnchor().filter(r->r.id().equals(a.id())&&r.revision()==a.revision()).isEmpty())throw new IllegalStateException("Explicitly choose the current selected Block site before saving.");}
                if(c.departureCreating)Departures.create(source,draft,Departures.state(server).revision());else Departures.save(source,draft,c.departureDraft.revision(),Departures.state(server).revision());c.departureDraft=null;c.departureCreating=false;return "Departure saved.";
            }
            case DEPARTURE_DELETE -> {
                editor(player);var def=c.page==Page.LOCATIONS?locationDeparture(server,id):Departures.state(server).definitions().get(id);if(def==null)throw new IllegalStateException("Departure missing.");Departures.delete(source,def.id(),def.revision(),Departures.state(server).revision());c.departureDraft=null;return "Unused departure deleted. History retained.";
            }
            case AREA_NEW,AREA_CAPTURE_OPEN -> {editor(player);if(c.page!=Page.AREA_CHANGES&&c.page!=Page.REGIONS)throw new IllegalArgumentException("Use Regions.");return "";}
            case AREA_BEGIN -> {
                editor(player);if(c.page!=Page.AREA_CHANGES&&c.page!=Page.REGIONS||held(server)||WorldAreaOperations.busy(server))throw new IllegalStateException("Finish the current operation before creating an Area.");
                var json=BookConfig.strictObject(arg);if(!json.keySet().equals(Set.of("name","state")))throw new IllegalArgumentException("Invalid Area draft.");
                var draft=AreaChanges.begin(source,json.get("name").getAsString(),areaState(json.get("state").getAsString()));c.selected=draft.id();return "Select both corners, then use /chronicle regions save.";
            }
            case AREA_CAPTURE_REVIEW -> {
                editor(player);if(held(server))throw new IllegalStateException("Finish pending operations first.");var area=selectedArea(server,c);areaState(arg);c.reviewId="capture:"+area.id()+":"+arg;c.reviewFrame=frame(player);c.reviewTime=System.nanoTime();return (AreaChanges.invalidatesOtherState(server,area,areaState(arg))?"The Region changed. Capturing "+arg+" will adopt its current bounds and invalidate the other saved state, which must be recaptured.":"Capture the current Region as "+arg+". Any existing state in that slot will be replaced.")+" No blocks change. Linked uses: "+String.join(", ",CoreAreaMenu.consumers(server,area.id()));
            }
            case AREA_CAPTURE -> {
                editor(player);if(c.page!=Page.AREA_CHANGES&&c.page!=Page.REGIONS||held(server)||WorldAreaOperations.busy(server))throw new IllegalStateException("Finish the current operation first.");
                var area=selectedArea(server,c);boolean invalidating=AreaChanges.invalidatesOtherState(server,area,areaState(arg));if(invalidating)requireReview(player,c,"capture:"+area.id()+":"+arg);AreaChanges.captureCurrent(source,area.id(),areaState(arg),area.revision(),invalidating);c.reviewId="";return "Saving the current Region as "+arg+". You will receive a message when verification finishes.";
            }
            case AREA_PREVIEW -> {
                var area=selectedArea(server,c);var site=sites(server).get(area.bounds().regionId());if(!(site instanceof AuthoringSite.Region region))throw new IllegalStateException("The Core Region is missing.");AuthoringRuntime.get(server).preview(player,region);return "Private bounding box shown. No blocks changed.";
            }
            case AREA_APPLY_REVIEW,AREA_DELETE_REVIEW -> {
                if(c.page!=Page.AREA_CHANGES&&c.page!=Page.REGIONS||held(server)||WorldAreaOperations.busy(server))throw new IllegalStateException("Finish the current operation first.");
                boolean deleting=request.action()==Action.AREA_DELETE_REVIEW;if(deleting)editor(player);else requireAreaOperator(player);
                var area=selectedArea(server,c);if(!deleting||!arg.equals("unchanged")){AreaChanges.currentRegion(server,area);area.requireSnapshot(areaState(arg));}
                c.reviewId="area:"+area.id()+":"+arg+":"+deleting;c.reviewFrame=frame(player);c.reviewTime=System.nanoTime();
                String uses=String.join(", ",CoreAreaMenu.consumers(server,area.id()));return (deleting?"Remove these saved states after ":"Apply ")+arg+" for '"+area.name()+"'. "+(arg.equals("unchanged")?"Terrain stays unchanged.":"This replaces every block and container content inside the Region; replaced contents are discarded. Move non-spectator players clear first.")+(uses.isBlank()?"":" Linked uses will become unavailable: "+uses);
            }
            case AREA_APPLY,AREA_DELETE -> {
                var area=selectedArea(server,c);boolean deleting=request.action()==Action.AREA_DELETE;requireReview(player,c,"area:"+area.id()+":"+arg+":"+deleting);if(deleting)editor(player);else requireAreaOperator(player);
                c.reviewId="";if(deleting&&arg.equals("unchanged")){WorldAreaOperations.deleteUnchanged(source,area.id(),area.revision());if(c.page==Page.AREA_CHANGES)c.selected="";return "Area definition deleted. Terrain and the Core Region were retained.";}
                UUID operation=WorldAreaOperations.apply(source,area.id(),areaState(arg),area.revision(),deleting);return "Area operation "+operation+" is preparing. The world stays held until its saved result verifies.";
            }
            case AREA_RECOVER -> {
                if(c.page!=Page.AREA_CHANGES&&c.page!=Page.REGIONS)throw new IllegalArgumentException("Use Regions.");var area=selectedArea(server,c);var op=AreaChanges.operations(server).state().operations().values().stream().filter(o->o.areaId().equals(area.id())&&(o.unresolved()||o.deletionObligation())).reduce((a,b)->b).orElseGet(()->WorldAreaOperations.pendingPrepared(server,area.id()).orElseThrow(()->new IllegalStateException("No pending Area operation.")));WorldAreaOperations.recover(source,op.operationId());return "Rechecking original before/after evidence. Conflicting cells will remain held.";
            }
            case ROLE_NEW,ROLE_EDIT -> {
                editor(player);if(c.page!=Page.PLAYER_ROLES)throw new IllegalArgumentException("Manage definitions under Player Roles.");
                c.roleCreating=request.action()==Action.ROLE_NEW;
                c.roleDraft=c.roleCreating?new io.github.chronicle.core.roles.PlayerRole(io.github.chronicle.core.roles.PlayerRole.generatedId(UUID.randomUUID()),"New role","",true,1,null,null,List.of(),List.of()):PlayerRoles.definitions(server).get(id);
                if(c.roleDraft==null)throw new IllegalArgumentException("Choose an existing role.");c.expectedRole=c.roleCreating?null:c.roleDraft;c.selected=c.roleDraft.id();return "";
            }
            case ROLE_CREATE,ROLE_SAVE -> {
                editor(player);if(c.page!=Page.PLAYER_ROLES||c.roleDraft==null)throw new IllegalStateException("Open the role editor first.");
                var role=PlayerRoles.decode(arg);
                if(!role.id().equals(c.roleDraft.id())||c.roleCreating!=(request.action()==Action.ROLE_CREATE))throw new IllegalStateException("Role editor identity changed; reopen it.");
                if(c.roleCreating)PlayerRoles.create(source,role);else PlayerRoles.save(source,role,c.expectedRole);
                c.roleDraft=null;c.roleCreating=false;c.expectedRole=role;c.selected=role.id();return "Role saved. Existing players were not moved or resupplied.";
            }
            case ROLE_DELETE -> {
                editor(player);if(c.page!=Page.PLAYER_ROLES)throw new IllegalStateException("Delete definitions under Player Roles.");
                PlayerRoles.delete(source,id,c.expectedRole);c.selected="";c.roleDraft=null;c.expectedRole=null;return "Unassigned role removed. Starting history is retained.";
            }
            case ROLE_RELOAD -> {PlayerRoles.reload(source);c.roleDraft=null;c.expectedRole=null;return "Player-role YAML reloaded. No player was moved or resupplied.";}
            case ROLE_CHOICE_OPEN -> {
                if(c.page!=Page.PLAYERS)throw new IllegalArgumentException("Choose roles under Players.");
                var target=UUID.fromString(id);if(!source.hasPermissionLevel(2)&&!target.equals(player.getUuid()))throw new IllegalStateException("Role choice is private.");
                c.pendingRole="";return "";
            }
            case ROLE_CHOOSE -> {
                if(c.page!=Page.PLAYERS||!id.equals(player.getUuidAsString()))throw new IllegalStateException("Choose your own role under Players.");
                PlayerRoles.choose(player,arg);c.pendingRole="";return "Role selected. Your first entry will use its starting policy once.";
            }
            case ROLE_ASSIGN_REVIEW -> {
                if(!source.hasPermissionLevel(2)||c.page!=Page.PLAYERS||held(server))throw new IllegalStateException("Operator role assignment requires Players and no operation hold.");
                var target=UUID.fromString(id);var selected=PlayerRoles.definitions(server).get(arg);
                if(selected==null&&!arg.equals("-"))throw new IllegalArgumentException("Choose an existing role or clear the assignment.");
                var form=PlayerRoles.form(player,target,arg);if(form.choices().stream().noneMatch(r->r.id().equals(arg)&&r.available()))throw new IllegalStateException("Role capacity is full.");
                c.pendingRole=arg;c.roleReview=frame(player);c.roleReviewAt=System.nanoTime();c.roleTarget=id;return "";
            }
            case ROLE_ASSIGN -> {
                if(c.page!=Page.PLAYERS||!id.equals(c.roleTarget)||!arg.equals(c.pendingRole)||!Objects.equals(c.roleReview,frame(player))||System.nanoTime()-c.roleReviewAt>30_000_000_000L)throw new IllegalStateException("Review this role and player again; the confirmation changed or expired.");
                PlayerRoles.assign(source,UUID.fromString(id),arg);c.pendingRole="";c.roleReview=null;return "Role assigned; no teleport or starting-kit replay.";
            }
            case EDIT_ON -> {return command(source,"chronicle editing on");}
            case EDIT_OFF -> {return command(source,"chronicle editing off");}
            case SESSION_BUILD_ON,SESSION_BUILD_OFF -> {
                if(c.page!=Page.SESSION||!id.equals("play"))throw new IllegalArgumentException("Building Mode is under Session > Play controls.");
                return SessionBuilding.set(source,request.action()==Action.SESSION_BUILD_ON);
            }
            case SESSION_START,SESSION_PAUSE,SESSION_RESUME,SESSION_END -> {
                String verb=switch(request.action()){case SESSION_START->"start";case SESSION_PAUSE->"pause";case SESSION_RESUME->"resume";default->"end";};
                return command(source,"chronicle session "+verb)+" Continuing world, game conditions and completion history are retained.";
            }
            case SESSION_PREPARE_REPLAY -> {
                if (c.page != Page.SESSION || !id.equals("replay")) throw new IllegalArgumentException("Open Session > Prepare replay.");
                return CampaignReplays.prepare(source);
            }
            case PARTICIPANT_ADD,PARTICIPANT_REMOVE -> {
                UUID target=UUID.fromString(id);boolean add=request.action()==Action.PARTICIPANT_ADD;
                if(source.hasPermissionLevel(2))PlayRuntime.setParticipant(source,target,add);else {if(!target.equals(player.getUuid()))throw new IllegalArgumentException("Only your own participation may be changed.");PlayRuntime.setSelfParticipant(player,add);}
                return add?"Participation enabled. Spectating and editing do not count as active play.":"Participation removed; character card and automatic destinations are unchanged.";
            }
            case LEAVE -> {return command(source,"chronicle players leave");}
            case CARD_OPEN -> {
                UUID owner=UUID.fromString(id);if(!source.hasPermissionLevel(2)&&!owner.equals(player.getUuid()))throw new IllegalArgumentException("Choose your own card.");
                var target=server.getPlayerManager().getPlayer(owner);if(target==null)throw new IllegalStateException("This account is offline; its saved public card remains available through the profile service.");
                return command(source,"chronicle players card "+target.getName().getString());
            }
            case PLAYER_EXTENSION -> {
                if(c.page!=Page.PLAYERS)throw new IllegalArgumentException("Choose a player first.");
                PlayerMenuExtensions.open(player,UUID.fromString(c.selected),arg);return "";
            }
            case STARTING_SET,RESPAWN_SET -> {MenuPlayerDestinations.set(source,UUID.fromString(id),arg,request.action()==Action.STARTING_SET);return "Destination saved for this player. No player moved now; existing claim history is retained.";}
            case STARTING_OFF,RESPAWN_OFF -> {AutomaticPlayerSpawns.disable(source,UUID.fromString(id),request.action()==Action.STARTING_OFF);return "Automatic destination disabled. Existing placement history and vanilla respawn are retained.";}
            case STARTING_DEFAULT,RESPAWN_DEFAULT -> {AutomaticPlayerSpawns.useRoleDefault(source,UUID.fromString(id),request.action()==Action.STARTING_DEFAULT);return "Role destination policy selected. No player moved and no supplies repeated.";}
            case STARTING_RESET -> {AutomaticPlayerSpawns.reset(source,UUID.fromString(id));return "Starting-position claim reset deliberately; the next eligible entry into play may place this player again.";}
            case PLAYER_MOVE_REVIEW -> {String result=MenuPlayerDestinations.review(source,UUID.fromString(id),arg);c.reviewId=id;c.reviewFrame=frame(player);c.reviewTime=System.nanoTime();return result;}
            case PLAYER_MOVE -> {requireReview(player,c,id);c.reviewId="";return MenuPlayerDestinations.move(source,UUID.fromString(id));}
            case EVENT_PREVIEW -> {
                if(id.startsWith("world:"))return AreaWorldEvents.preview(player,id);
                if(id.startsWith("cue:")){EventRuntime.previewMedia(player,raw(id));return "Message and sound previewed only to you. No Event completion, trigger or Region changed.";}
                var event=gameEvent(id);return event.description()+"\nState action only. Required conditions: "+event.requiredFlags()+". This preview does not invoke its handler.";
            }
            case EVENT_AUDIO -> {
                EventRuntime.previewMedia(player,raw(id));return "Message and sound previewed only to you. No Event completion, timer or world state changed.";
            }
            case EVENT_CHECK,EVENT_REVIEW -> {
                if(id.startsWith("world:")){requireAreaOperator(player);String result=AreaWorldEvents.review(player,id);if(request.action()==Action.EVENT_REVIEW){c.reviewId=id;c.reviewFrame=frame(player);c.reviewTime=System.nanoTime();}return result;}
                if(id.startsWith("cue:")&&ScenarioDefaultEvents.draft(server,raw(id))){String reason="Needs setup: "+ScenarioDefaultEvents.issue(server,raw(id)).orElse("Review the map bindings.");if(request.action()==Action.EVENT_REVIEW)throw new IllegalStateException(reason);return reason;}
                String result;
                if(id.startsWith("cue:")){var review=EventRuntime.review(server,raw(id));result=review.description();if(request.action()==Action.EVENT_REVIEW)c.eventReview=review;}
                else {result=ChronicleRuntime.service(server).preview(raw(id));if(!result.equals("Ready."))throw new IllegalStateException(result);if(RuntimeHolds.reason(server)!=null)throw new IllegalStateException("Resolve the active operation hold first.");}
                if(request.action()==Action.EVENT_REVIEW){c.reviewId=id;c.reviewFrame=frame(player);c.reviewTime=System.nanoTime();}return result;
            }
            case EVENT_RUN -> {
                requireReview(player,c,id);c.reviewId="";
                if(id.startsWith("world:"))return AreaWorldEvents.run(source,id);
                if(id.startsWith("cue:")){var review=c.eventReview;c.eventReview=null;EventRuntime.run(player,raw(id),review);return review.configuration().formatVersion()>1&&review.configuration().delayTicks()>0?"Event countdown armed. Required flags must remain On for the full active-play delay.":"Event execution started. Region changes and flag outcomes complete before player media.";}
                return command(source,"chronicle debug events trigger "+Identifier.of(raw(id)).toString());
            }
            case EVENT_NEW -> {editor(player);if(c.page!=Page.EVENTS)throw new IllegalArgumentException("Create Events under Events.");c.eventSelection=id;c.expectedEvent=null;c.eventEditor=CoreEventMenu.emptyForm();return "";}
            case EVENT_TEMPLATE_NEW -> {editor(player);if(c.page!=Page.EVENTS)throw new IllegalArgumentException("Create scenario Events under Events.");c.eventSelection="cue:"+arg;c.expectedEvent=null;c.eventEditor=CoreEventMenu.templateForm(server,arg);return "";}
            case EVENT_EDIT -> {editor(player);if(!id.startsWith("cue:"))throw new IllegalArgumentException("Choose an Event to edit.");String eventId=raw(id);c.eventSelection=id;c.expectedEvent=EventRuntime.stored(server,eventId);c.eventEditor=CoreEventMenu.form(server,eventId);return "";}
            case EVENT_CREATE,EVENT_DEFINITION_SAVE -> {
                var form=EventEditorJson.decode(arg);boolean creating=request.action()==Action.EVENT_CREATE;
                if(form.creating()!=creating||!form.id().equals(id))throw new IllegalArgumentException("The Event editor identity changed; reopen it.");
                c.selected=c.eventSelection;
                String persistedId=EventRuntime.save(player,form,c.expectedEvent,creating);c.selected="cue:"+persistedId;c.eventSelection=c.selected;c.expectedEvent=EventRuntime.stored(server,persistedId);c.eventEditor=null;
                return creating?"Event created. Nothing ran; review it before live use.":"Event saved. Nothing ran; existing completion history remains.";
            }
            case EVENT_DRAFT_PREVIEW -> {var form=EventEditorJson.decode(arg);try{EventRuntime.previewMedia(player,form);return "Draft message and sound previewed only to you. Nothing was saved or completed.";}finally{c.selected=c.eventSelection;}}
            case EVENT_SHOW_BOUNDS -> {try{EventRuntime.showBounds(player,id,arg);return "Private saved-state bounds shown. No Region state was applied.";}finally{c.selected=c.eventSelection;}}
            case EVENT_DELETE -> {String eventId=raw(id);if(ScenarioDefaultEvents.draft(server,eventId))EventRuntime.discardDraft(player,eventId);else{var expected=EventRuntime.stored(server,eventId);if(expected==null)throw new IllegalStateException("Only a custom Event can be deleted.");EventRuntime.delete(player,eventId,expected);}c.selected="";c.eventEditor=null;c.expectedEvent=null;return "Event deleted. Saved progress and immutable execution history are retained.";}
            case EVENT_SAVE -> {throw new IllegalStateException("Open Edit event to change this Event's complete definition and trigger.");}
            case EVENT_DISABLE_AUTO -> {EventRuntime.disableAutomatic(player,raw(id));return "Automatic triggering disabled. Manual review remains available.";}
            case EVENT_REMOVE -> {EventRuntime.removeConfiguration(player,raw(id));return "Event configuration removed. Its definition and completion history remain.";}
            case EVENT_RESET -> {
                String eventId=raw(id);var play=PlayRuntime.service(server).state();var config=EventRuntime.configuration(server,eventId);
                if(play.executions().containsKey(eventId)||play.deliveries().containsKey(eventId))PlayRuntime.reset(source,eventId);else {editor(player);EventProgressRuntime.arm(server,config);}
                return "Another run is now permitted. Its next eligible trigger starts a fresh countdown; no Event ran now.";
            }
            case EVENT_RECOVER -> {EventRuntime.recover(player,raw(id));return "Exact Event recovery requested. No new operation was created.";}
            case EVENT_ACK_MEDIA -> {EventRuntime.acknowledge(player,raw(id));return "Uncertain media acknowledged without replay. Terrain and outcome were not repeated.";}
            case EVENT_SOURCE_REVIEW -> {
                if(!id.startsWith("cue:")||ChronicleRuntime.service(server).state().phase()==io.github.chronicle.core.campaign.SessionPhase.ACTIVE)throw new IllegalStateException("Choose an Event and pause play before source recovery.");
                var config=EventRuntime.configuration(server,raw(id));
                c.sourceReview=EventSources.pending(server).stream().filter(EventSources::recoverable).filter(receipt->receipt.type().equals(config.source().type())
                        &&(config.source().target().equals("*")||config.source().target().equals(receipt.target()))
                        &&(config.source().activity().isEmpty()||config.source().activity().equals(receipt.activity()))).findFirst().orElseThrow(()->new IllegalStateException("No unresolved source matches this Event."));
                c.sourceReviewEvent=id;c.sourceReviewAt=System.nanoTime();
                return sourceRecoveryDescription(server,c.sourceReview);
            }
            case EVENT_SOURCE_COMPLETE,EVENT_SOURCE_CANCEL -> {
                if(c.sourceReview==null||!id.equals(c.sourceReviewEvent)||System.nanoTime()-c.sourceReviewAt>30_000_000_000L)throw new IllegalStateException("Review the exact source again before confirming recovery.");
                EventSources.recover(source,c.sourceReview,request.action()==Action.EVENT_SOURCE_COMPLETE);c.sourceReview=null;c.sourceReviewEvent="";
                return "Source decision saved. The original gameplay operation was not replayed. Configured Events will respect their prerequisites and active-play rules.";
            }
            case EVENT_SOURCE_RELOAD -> {EventSources.reload(source);return "Source evidence reloaded. Any remaining uncertain activity still requires explicit review; gameplay was not replayed.";}
            case EVENT_ENCOUNTER_REVIEW -> {
                if(!id.startsWith("cue:"))throw new IllegalArgumentException("Choose the Event with retained encounter evidence.");
                String eventId=raw(id);c.encounterReview=Encounters.review(server,eventId).orElseThrow(()->new IllegalStateException("This Event has no retained encounter child to review."));c.encounterReviewEvent=id;c.encounterReviewAt=System.nanoTime();
                return "Pinned encounter "+c.encounterReview.child().operationId()+" with plan "+c.encounterReview.child().planHash()+". Inspect its retained positions, entity UUIDs and stages. Confirming keeps the current result and skips all remaining spawns. It never removes, refunds or replans entities.";
            }
            case EVENT_ENCOUNTER_ACCEPT -> {
                if(c.encounterReview==null||!id.equals(c.encounterReviewEvent)||System.nanoTime()-c.encounterReviewAt>30_000_000_000L)throw new IllegalStateException("Review the exact retained encounter result again before confirming.");
                Encounters.Review current=Encounters.review(server,raw(id)).orElseThrow(()->new IllegalStateException("The retained encounter result changed; review it again."));if(!current.equals(c.encounterReview))throw new IllegalStateException("The retained encounter identity or stages changed; review it again.");
                Encounters.acceptReview(player,current);c.encounterReview=null;c.encounterReviewEvent="";return "Encounter result retained and remaining spawns skipped. Nothing was spawned or removed. The parent Event continues only when normal play and its prerequisites are valid.";
            }
            case ENCOUNTER_NEW,ENCOUNTER_EDIT -> {
                editor(player);if(c.page!=Page.ENCOUNTER_GROUPS)throw new IllegalArgumentException("Manage encounter groups under Advanced → Encounter groups.");boolean creating=request.action()==Action.ENCOUNTER_NEW;c.encounterEditor=CoreEncounterMenu.form(server,id,creating);return "";
            }
            case ENCOUNTER_CREATE,ENCOUNTER_SAVE -> {
                editor(player);if(c.page!=Page.ENCOUNTER_GROUPS||c.encounterEditor==null)throw new IllegalStateException("Open the encounter editor first.");var form=EncounterEditorJson.decode(arg);boolean creating=request.action()==Action.ENCOUNTER_CREATE;if(form.creating()!=creating||!creating&&!form.id().equals(c.selected))throw new IllegalStateException("Encounter editor identity changed; reopen it.");var saved=CoreEncounterMenu.save(player,form);c.selected=saved.id();c.encounterEditor=null;return creating?"Encounter group created and bound. No entity was spawned.":"Encounter group and map binding saved. No entity was spawned.";
            }
            case ENCOUNTER_DELETE -> {
                editor(player);if(c.page!=Page.ENCOUNTER_GROUPS)throw new IllegalArgumentException("Delete encounter groups under Advanced → Encounter groups.");var snapshot=Encounters.snapshot(server);CoreEncounterMenu.delete(player,id,snapshot.groupRevision(),snapshot.bindingRevision());c.selected="";c.encounterEditor=null;return "Unused encounter group deleted. Spawn operation history is retained.";
            }
            case FLAG_CREATE -> {
                if(c.page!=Page.FLAGS)throw new IllegalArgumentException("Create flags under Advanced → Flags.");
                if(id.length()>128||!Identifier.of(id).toString().equals(id))throw new IllegalArgumentException("Enter a namespaced flag ID, for example chronicle_core:my_flag.");
                String result=command(source,"chronicle flags create "+Identifier.of(id));
                c.selected="flag:"+id;c.index=new ArrayList<>(new TreeSet<>(ChronicleRuntime.service(server).state().flags().keySet())).indexOf(id)/12;
                return result;
            }
            case CONDITION_SET -> {
                if(c.page!=Page.FLAGS||!id.startsWith("flag:")||!ChronicleRuntime.service(server).state().flags().containsKey(raw(id)))throw new IllegalArgumentException("Choose an existing flag under Advanced → Flags.");
                return command(source,"chronicle flags set "+Identifier.of(raw(id))+" "+parseBoolean(arg));
            }
            case CHEST_BIND -> {return command(source,"chronicle chests bind "+quote(arg));}
            case TABLE_OPEN -> {c.page=Page.LOOT_TABLES;c.selected=chest(server,id).lootType();c.expectedLoot=null;return "Opened the chest's assigned loot table.";}
            case CHEST_RETYPE,CHEST_UNBIND -> {
                editor(player);var binding=chest(server,id);
                if(request.action()==Action.CHEST_UNBIND){ChestAuthoring.service(server).removeTypedBinding(id);return "Chest unbound. Contents and fill history are unchanged.";}
                if(!TypedChestLoot.types(server).containsKey(arg))throw new IllegalArgumentException("Unknown loot table.");
                ChestAuthoring.resolve(server,binding.directTarget());ChestAuthoring.service(server).putTypedBinding(arg,binding.directTarget(),true);return "Chest table changed. Existing contents and fill history are unchanged.";
            }
            case LOOT_NEW -> {
                if(c.page!=Page.LOOT_TABLES)throw new IllegalArgumentException("Create loot tables under Loot Tables.");
                var type=LootTableDraftJson.decode(arg);
                if(!type.id().equals(id))throw new IllegalArgumentException("Loot table ID does not match its definition.");
                TypedChestLoot.createType(source,type);c.selected=type.id();c.expectedLoot=type;
                var ids=new ArrayList<>(TypedChestLoot.types(server).keySet());c.index=ids.indexOf(type.id())/12;
                return "Loot table created. Add items or lore books, then Save loot table to keep those changes. No chest filled now.";
            }
            case LOOT_SAVE -> {var type=LootTableDraftJson.decode(arg);if(!type.id().equals(id)||c.expectedLoot==null||!id.equals(c.expectedLoot.id()))throw new IllegalArgumentException("Review this loot table before saving.");TypedChestLoot.saveType(source,type,c.expectedLoot);c.expectedLoot=type;return "Loot table saved. Future fills use these independent entries; no chest filled now.";}
            case BOOK_OPEN -> {if(!BookRuntime.books(server).containsKey(arg))throw new IllegalArgumentException("Choose a registered book.");c.page=Page.BOOKS_LORE;c.selected=arg;c.expectedBook=null;return "";}
            case CHEST_BOOK_SET -> {
                if(c.page!=Page.CHESTS)throw new IllegalArgumentException("Choose a bound chest.");
                BookChance direct=null;if(!arg.equals("clear")){var json=BookConfig.strictObject(arg);if(!json.keySet().equals(Set.of("bookId","chancePercent"))||!json.get("bookId").isJsonPrimitive()||!json.get("bookId").getAsJsonPrimitive().isString()||!json.get("chancePercent").isJsonPrimitive()||!json.get("chancePercent").getAsJsonPrimitive().isNumber())throw new IllegalArgumentException("Choose one book and a finite chance.");direct=new BookChance(json.get("bookId").getAsString(),json.get("chancePercent").getAsDouble());}
                BookDeliveryRuntime.setDirect(source,id,chest(server,id).revision(),direct);return "Direct book setting saved. No chest filled and no history reset.";
            }
            case BOOK_KEEP -> {
                if(!source.hasPermissionLevel(2)||ChronicleRuntime.service(server).state().phase()!=io.github.chronicle.core.campaign.SessionPhase.ACTIVE)throw new IllegalStateException("Keep placed until found requires active play and an operator.");
                if(c.page==Page.BOOKS_LORE){c.keepBook=id;c.keepTable=arg;}
                else if(c.page==Page.LOOT_TABLES){c.keepBook=arg;c.keepTable=id;}
                else if(c.page==Page.CHESTS){c.keepBook=arg;c.keepTable=chest(server,id).lootType();}
                else throw new IllegalArgumentException("Choose a book, loot table or bound chest.");
                if(!BookRuntime.books(server).containsKey(c.keepBook))throw new IllegalArgumentException("Choose a registered book.");
                var existingKeep=ChestAuthoring.service(server).state().bookDelivery().keepRequests().get(c.keepBook);
                if(!TypedChestLoot.types(server).containsKey(c.keepTable)&&(existingKeep==null||existingKeep.status()==BookKeepRequest.Status.CANCELLED))throw new IllegalArgumentException("Choose a registered loot table.");
                var keep=BookDeliveryRuntime.keepForm(server,c.keepBook,c.keepTable);c.keepTable=keep.tableId();return "Review keeping this book available across the selected table's chests.";
            }
            case BOOK_KEEP_START,BOOK_KEEP_STOP,BOOK_KEEP_REVIEW -> {
                var json=BookConfig.strictObject(arg);if(!json.keySet().equals(Set.of("bookId","tableId","override"))||!json.get("bookId").isJsonPrimitive()||!json.get("bookId").getAsJsonPrimitive().isString()||!json.get("tableId").isJsonPrimitive()||!json.get("tableId").getAsJsonPrimitive().isString()||!json.get("override").isJsonPrimitive()||!json.get("override").getAsJsonPrimitive().isBoolean())throw new IllegalArgumentException("Review the selected keep request.");
                if(!json.get("bookId").getAsString().equals(c.keepBook)||!json.get("tableId").getAsString().equals(c.keepTable))throw new IllegalStateException("Keep request selection changed; review it again.");
                return BookDeliveryRuntime.keep(source,c.keepBook,c.keepTable,json.get("override").getAsBoolean(),request.action()==Action.BOOK_KEEP_STOP?"stop":request.action()==Action.BOOK_KEEP_REVIEW?"review":"start");
            }
            case BOOK_GIVE_OPEN -> {
                if(c.page!=Page.BOOKS_LORE)throw new IllegalStateException("Give books under Books & Lore.");
                BookGifts.requireActive(source);var definition=BookRuntime.books(server).get(id);if(definition==null)throw new IllegalArgumentException("Choose a registered book.");
                c.giveBook=id;c.giveTarget="";c.giveDefinition=definition;c.giveAt=0;return "Choose an active participant; no copy has been given.";
            }
            case BOOK_GIVE_REVIEW -> {
                if(c.page!=Page.BOOKS_LORE||!id.equals(c.giveBook)||c.giveDefinition==null||!c.giveDefinition.equals(BookRuntime.books(server).get(id)))throw new IllegalStateException("Reopen Give book to player for the selected book.");
                BookGifts.requireActive(source);var target=BookGifts.recipient(server,arg);
                c.giveTarget=target.getUuidAsString();c.giveAt=System.nanoTime();return "Confirm the book and selected player. No copy has been given.";
            }
            case BOOK_GIVE -> {
                if(c.page!=Page.BOOKS_LORE||!id.equals(c.giveBook)||!arg.equals(c.giveTarget)||c.giveDefinition==null||c.giveAt==0||System.nanoTime()-c.giveAt>30_000_000_000L)throw new IllegalStateException("Review the selected player again; confirmation expires after 30 seconds.");
                var expected=c.giveDefinition;var target=c.giveTarget;clearGive(c); // Consume review even on failure; no packet replay.
                return BookGifts.give(source,expected,target);
            }
            case BOOK_CREATE -> {
                if(c.page!=Page.BOOKS_LORE)throw new IllegalArgumentException("Books are managed under Books & Lore.");
                var created=BookRuntime.create(source,BookDraftJson.decode(arg));c.selected=created.id();c.expectedBook=created;
                return "Book created with distribution off. Edit its pages and rule when ready.";
            }
            case BOOK_SAVE -> {
                if(c.page!=Page.BOOKS_LORE)throw new IllegalArgumentException("Books are managed under Books & Lore.");
                var replacement=BookDraftJson.decode(arg);
                if(!replacement.id().equals(id)||c.expectedBook==null)throw new IllegalArgumentException("Review this book before saving.");
                BookRuntime.save(source,replacement,c.expectedBook);c.expectedBook=replacement;
                return "Book saved. Existing physical books and discovery history are unchanged.";
            }
            case BOOK_RELOAD -> {BookRuntime.reload(source);c.expectedBook=null;return "Book configuration reloaded. Existing books and discovery history retained.";}
            case LOOT_RELOAD -> {String result=command(source,"chronicle loot-tables reload");c.expectedLoot=null;return result;}
            case REGION_NEW -> {AuthoringRuntime.get(server).beginRegionDraft(player,arg);c.selected=arg;return "Region selection is active. Use the Debug shovel or pos1 and pos2, then /chronicle regions save.";}
            case REGION_EDIT -> {AuthoringRuntime.get(server).resumeRegionDraft(player,id);return "Both saved bounds loaded. Change either position independently; the region ID stays the same.";}
            case REGION_POSITION -> {
                editor(player);requireSelectedDraft(player,id);int colon=arg.indexOf(':');if(colon!=1)throw new IllegalArgumentException("Choose position 1 or 2 and three integer coordinates.");
                AuthoringRuntime.get(server).setRegionDraftCorner(player,Integer.parseInt(arg.substring(0,1)),position(arg.substring(2)));return "Draft position updated; the other position is retained. Save to apply the bounds.";
            }
            case REGION_CONTINUE -> {requireSelectedDraft(player,id);AuthoringRuntime.get(server).resumeRegionDraft(player);RegionAuthoringWorkflow.instructions(player);return "Region selection is active. Select corners, then /chronicle regions save.";}
            case REGION_SAVE_REVIEW -> {editor(player);requireSelectedDraft(player,id);return AuthoringRuntime.get(server).reviewRegionDraft(player);}
            case REGION_CREATE,REGION_SAVE -> {requireSelectedDraft(player,id);var saved=AuthoringRuntime.get(server).saveRegionDraft(player);c.selected=saved.id();return "Region saved under the same ID. Existing revision-pinned consumers must be deliberately revalidated after bounds changes.";}
            case REGION_ASSIGN -> {String purpose=regionPurpose(c,arg);requireSelectedRegion(server,id);MapSiteAssignments.assign(source,purpose,id);return "Region use saved at its current revision. Its bounds were not copied or changed.";}
            case REGION_UNASSIGN -> {String purpose=regionPurpose(c,arg);requireSelectedRegion(server,id);var binding=MapSiteAssignments.bindings(server).get(purpose);if(binding==null||!binding.siteId().equals(id))throw new IllegalStateException("This purpose is not assigned to the selected region.");MapSiteAssignments.clear(source,purpose);return "Region use cleared; the saved region is retained.";}
            case POINT_ASSIGN -> {String purpose=pointPurpose(c,arg);requireSelectedPoint(server,id);MapSiteAssignments.assign(source,purpose,id);return "Point use saved at its current revision. Its position was not copied or changed.";}
            case POINT_UNASSIGN -> {String purpose=pointPurpose(c,arg);requireSelectedPoint(server,id);var binding=MapSiteAssignments.bindings(server).get(purpose);if(binding==null||!binding.siteId().equals(id))throw new IllegalStateException("This purpose is not assigned to the selected point.");MapSiteAssignments.clear(source,purpose);return "Point use cleared; the saved point is retained.";}
            case POINT_CREATE,POINT_UPDATE,BLOCK_CREATE,BLOCK_UPDATE -> {
                boolean point=request.action()==Action.POINT_CREATE||request.action()==Action.POINT_UPDATE;
                boolean update=request.action()==Action.POINT_UPDATE||request.action()==Action.BLOCK_UPDATE;
                String siteId=manualSiteId(server,update?id:arg);
                if(!point&&lookedAtManagedBlock(player))throw new IllegalStateException("Supplied managed blocks register automatically and cannot be bound as manual block sites.");
                String result=command(source,"chronicle locations "+(point?"points ":"blocks ")+(update?"replace ":point?"save ":"bind ")+quote(siteId)+(point?" here":" target"));c.selected=siteId;return result;
            }
            case BLOCK_LIMITS -> {if(c.page!=Page.SETUP)throw new IllegalArgumentException("Block limits are under Game setup.");if(ManagedBlocks.snapshot(server).types().stream().noneMatch(type->type.typeId().equals(arg)))throw new IllegalArgumentException("Choose a registered managed block type.");c.selected="limit:"+arg;return "Opened managed block limit.";}
            case BLOCK_LIMIT_SET -> {editor(player);if(c.page!=Page.SETUP)throw new IllegalArgumentException("Block limits are under Game setup.");if(!id.startsWith("limit:"))throw new IllegalArgumentException("Choose a managed block type.");int value=Integer.parseInt(arg);ManagedBlocks.setLimit(source,id.substring("limit:".length()),value,c.managedPolicyRevision);return "Managed block limit saved. Existing blocks remain in place.";}
            case MANAGED_SETUP_REVIEW -> {
                editor(player);if(c.page!=Page.LOCATIONS||!"BLOCK".equals(c.filter)||!id.startsWith("managed:"))throw new IllegalArgumentException("Choose a managed Block site.");
                return ManagedBlockSetup.review(source,UUID.fromString(id.substring(8)),arg);
            }
            case MANAGED_SETUP_CONFIRM -> {
                editor(player);if(c.page!=Page.LOCATIONS||!"BLOCK".equals(c.filter)||!id.startsWith("managed:"))throw new IllegalArgumentException("Choose a managed Block site.");
                return ManagedBlockSetup.confirm(source,UUID.fromString(id.substring(8)));
            }
            case MANAGED_SETUP_CANCEL -> {ManagedBlockSetup.discard(source);return "Block setup review cancelled; no setup changed.";}
            case MANAGED_SHOW -> {if(!id.startsWith("managed:"))throw new IllegalArgumentException("Choose a managed block site.");ManagedBlocks.preview(player,UUID.fromString(id.substring("managed:".length())));return "Private managed block-site outline shown without loading chunks.";}
            case MANUAL_REFERENCES -> {if(!id.startsWith("managed:")||!arg.startsWith("manual:"))throw new IllegalArgumentException("Choose a manual reference from this managed block site.");var instance=managedInstance(server,id);String alias=arg.substring("manual:".length());if(manualAliases(server,instance).stream().noneMatch(anchor->anchor.id().equals(alias)))throw new IllegalArgumentException("That manual reference is no longer at this managed block site.");c.selected=arg;return "Opened manual reference.";}
            case SITE_DELETE -> {var key=manualSiteId(server,id);if(sites(server).get(key) instanceof AuthoringSite.Region&&AreaChanges.forRegion(server,key).isPresent())throw new IllegalStateException("Remove Saved states before deleting this Region.");return command(source,"chronicle "+(sites(server).get(key) instanceof AuthoringSite.Region?"regions":"locations")+" remove "+quote(key));}
            case SETUP_ASSIGN,SETUP_CLEAR -> throw new IllegalStateException("Geometry uses are managed under Regions or Locations.");
            case TOOL_ACTION -> {return GameSetupTools.execute(source, toolId(id), arg);}
            case SHOW -> {
                if(c.page==Page.CHESTS){var t=chest(server,id).directTarget();AuthoringRuntime.get(server).preview(player,new AuthoringSite.Anchor("preview",t.dimension(),1,new BlockPosition(t.x(),t.y(),t.z()),t.expectedBlock()));return "Private chest outline shown.";}
                if(c.page==Page.SETUP)throw new IllegalStateException("Game setup contains global tools only.");
                var key=manualSiteId(server,id);return command(source,"chronicle "+(sites(server).get(key) instanceof AuthoringSite.Region?"regions":"locations")+" preview "+quote(key));
            }
            default -> throw new IllegalArgumentException("Unsupported menu action.");
        }
    }

    /** Samples the registered media directly to the caller, without entering live delivery/claims. */
    private static void previewCue(ServerPlayerEntity player,ObservationCatalog.Definition definition) {
        var sound=definition.sound().isBlank()?null:Registries.SOUND_EVENT.getOptionalValue(Identifier.of(definition.sound())).orElseThrow(()->new IllegalStateException("Sound is unavailable: "+definition.sound()));
        player.sendMessage(Text.literal(definition.text()),false);
        if(sound!=null)player.playSoundToPlayer(sound,SoundCategory.AMBIENT,1F,1F);
    }

    private static void requireReview(ServerPlayerEntity player,Context c,String id){if(!c.reviewId.equals(id)||!Objects.equals(c.reviewFrame,frame(player))||System.nanoTime()-c.reviewTime>30_000_000_000L)throw new IllegalStateException("Review this exact action and its current targets first; reviews expire after 30 seconds.");}
    private static void requireSelectedDraft(ServerPlayerEntity player,String id){var draft=AuthoringRuntime.get(player.getEntityWorld().getServer()).regionDraft(player.getUuid()).orElseThrow(()->new IllegalStateException("Open a region draft first."));if(!draft.id().equals(id))throw new IllegalStateException("Select the current region draft before changing or saving it.");}
    private static String eventLabel(String id) {
        String path=id.substring(id.indexOf(':')+1).replace('_',' ').replace('.',' ').replace('/',' ').toLowerCase(Locale.ROOT);
        return path.isBlank()?id:Character.toUpperCase(path.charAt(0))+path.substring(1);
    }
    private static String parseBoolean(String value){if(!value.equals("true")&&!value.equals("false"))throw new IllegalArgumentException("Choose true or false.");return value;}
    private static BlockPosition position(String value){var parts=value.trim().split("\\s+");if(parts.length!=3)throw new IllegalArgumentException("Enter X Y Z as three integer coordinates.");return new BlockPosition(Integer.parseInt(parts[0]),Integer.parseInt(parts[1]),Integer.parseInt(parts[2]));}

    private static void send(ServerPlayerEntity player,Context c,String message,boolean success,boolean open,boolean close) {
        if(!ServerPlayNetworking.canSend(player,Response.ID))return;
        var server=player.getEntityWorld().getServer();boolean gm=player.getCommandSource().hasPermissionLevel(2);
        if(!gm){c.page=Page.PLAYERS;c.selected=player.getUuidAsString();c.picker=null;}
        Frame frame=frame(player);if(c.token==0||!Objects.equals(frame,c.frame))c.token=ThreadLocalRandom.current().nextLong(1,Long.MAX_VALUE);c.frame=frame;
        List<Entry> all;
        try {all=entries(player,c.page,c.filter);}catch(RuntimeException exception){all=List.of();message="Service unavailable: "+exception.getMessage();success=false;}
        int pages=Math.max(1,(all.size()+11)/12);c.index=Math.min(c.index,pages-1);
        if(c.page==Page.REGIONS&&c.selected.isBlank()&&gm&&AuthoringRuntime.isAuthor(player))AuthoringRuntime.get(server).regionDraft(player.getUuid()).ifPresent(d->c.selected=d.id());
        boolean selectedManualAlias=c.page==Page.LOCATIONS&&"BLOCK".equals(c.filter)&&c.selected.startsWith("manual:")&&sites(server).get(c.selected.substring("manual:".length())) instanceof AuthoringSite.Anchor;

        if((c.page==Page.LOCATIONS||c.page==Page.EVENTS||c.page==Page.FLAGS||c.page==Page.ENCOUNTER_GROUPS||c.page==Page.DEATH)&&!c.selected.isBlank()&&!selectedManualAlias&&all.stream().noneMatch(e->e.id().equals(c.selected)))c.selected="";
        if(c.selected.isBlank()&&!all.isEmpty())c.selected=all.get(c.index*12).id();
        Detail detail;
        try{detail=detail(player,c);if(gm&&c.page==Page.EVENTS&&CoreMenuFilters.GAME_EVENTS.equals(c.filter))detail=CoreEventMenu.withCreator(player,detail);}catch(RuntimeException exception){ChronicleCore.LOGGER.warn("Chronicle menu detail unavailable for page {} selection {}",c.page,c.selected,exception);detail=new Detail(c.selected,"Service unavailable",shortText(Objects.requireNonNullElse(exception.getMessage(),"The selected editor is unavailable. Inspect the server log."),2048),List.of(),List.of(),null,null,null);}
        var campaign=ChronicleRuntime.service(server).state();
        String clock=gm?"Active play: "+PlayRuntime.elapsedTicks(server)/20+"s":"";
        var view=new View(c.token,c.page,c.index,pages,c.filter,c.selected,campaign.phase().name(),campaign.sessionNumber(),gm&&AuthoringRuntime.isAuthor(player),gm&&AuthoringRuntime.editable(server),gm,gm?Objects.requireNonNullElse(RuntimeHolds.reason(server),""):"",clock,shortText(message,4096),success,all.subList(c.index*12,Math.min((c.index+1)*12,all.size())),detail,c.picker,close,blockLimitsForm(player,c),gm?c.eventEditor:null,gm?ScenarioContentRuntime.previews(server):List.of(),gm&&c.scenarioPinned!=null?c.scenarioPinned.preview():null,gm?c.encounterEditor:null,gm?c.scenarioResult:null,gm&&c.page==Page.DEATH?c.deathEditor:null);
        if(c.picker==null&&(c.visible||close))c.navigation=new Navigation(c.page,c.selected,c.index,c.filter);
        ServerPlayNetworking.send(player,new Response(view,open));
    }

    private static BlockLimitsForm blockLimitsForm(ServerPlayerEntity player,Context c) {
        if(!player.getCommandSource().hasPermissionLevel(2)||c.page!=Page.SETUP
                ||!(c.selected.equals("limits")||c.selected.startsWith("limit:")
                ||c.picker!=null&&c.picker.kind().equals("BLOCK_LIMIT_TYPE")))return null;
        var server=player.getEntityWorld().getServer();var snapshot=ManagedBlocks.snapshot(server);
        String selected=c.selected.startsWith("limit:")?c.selected.substring(6):"";
        var rows=new ArrayList<BlockLimitType>();
        if(c.picker!=null&&c.picker.kind().equals("BLOCK_LIMIT_TYPE")) {
            for(var entry:c.picker.entries())snapshot.types().stream().filter(type->type.typeId().equals(entry.id())).findFirst()
                    .ifPresent(type->rows.add(new BlockLimitType(type.typeId(),type.blockId(),type.label(),type.description(),type.count(),type.limit(),type.fixed())));
            selected="";
        } else if(!selected.isBlank()) {
            String wanted=selected;
            snapshot.types().stream().filter(type->type.typeId().equals(wanted)).findFirst()
                    .ifPresent(type->rows.add(new BlockLimitType(type.typeId(),type.blockId(),type.label(),type.description(),type.count(),type.limit(),type.fixed())));
            if(rows.isEmpty())selected="";
        }
        boolean editable=snapshot.ready()&&AuthoringRuntime.isAuthor(player)&&AuthoringRuntime.editable(server);
        String reason=!snapshot.ready()?snapshot.problem():!AuthoringRuntime.editable(server)?"Pause play and resolve any operation hold to edit limits.":"Enable editing to change this limit.";
        return new BlockLimitsForm(snapshot.policyRevision(),snapshot.ready(),shortText(snapshot.problem(),512),editable,
                editable?"":shortText(reason,512),selected,rows);
    }

    private static List<Entry> entries(ServerPlayerEntity player,Page page,String filter) {
        var server=player.getEntityWorld().getServer();
        if(!player.getCommandSource().hasPermissionLevel(2))return List.of(entry(player.getUuidAsString(),player.getName().getString(),"Your participation and public character card","PLAYER","",0));
        return switch(page) {
            case SESSION -> {
                var session = new ArrayList<>(List.of(entry("play","Play controls","Run or freeze the continuing world","SESSION","",0),
                        entry("activity","Activity","Recent Chronicle activity","HISTORY","",0)));
                if (CampaignReplays.available()) session.add(entry("replay","Prepare replay","Begin a new run on this map","SESSION","",0));
                yield List.copyOf(session);
            }
            case PLAYERS -> {
                var players=new TreeMap<String,String>();var play=PlayRuntime.available(server);if(play!=null)play.participants().forEach(id->players.put(id.toString(),id.toString()));
                var automatic=AutomaticPlayerSpawns.available(server);if(automatic!=null){automatic.policies().keySet().forEach(id->players.put(id.toString(),id.toString()));automatic.arrivals().keySet().forEach(id->players.put(id.toString(),id.toString()));}
                if(PlayerRoles.ready(server))PlayerRoles.assignments(server).assigned().keySet().forEach(id->players.put(id.toString(),server.getApiServices().nameToIdCache().getByUuid(id).map(p->p.name()).orElse(id.toString())));
                server.getPlayerManager().getPlayerList().forEach(p->players.put(p.getUuidAsString(),p.getName().getString()));
                yield players.entrySet().stream().map(e->entry(e.getKey(),e.getValue(),server.getPlayerManager().getPlayer(UUID.fromString(e.getKey()))==null?"Offline saved participant":"Online","PLAYER","",0)).toList();
            }
            case EVENTS -> {
                var result=new ArrayList<Entry>();result.addAll(AreaWorldEvents.entries(server));result.addAll(CoreEventMenu.entries(server));
                ChronicleCore.events().events().forEach(e->result.add(entry("action:"+e.id(),eventLabel(e.id()),e.description(),"ACTION",e.id(),0)));
                yield result.stream().filter(entry->CoreMenuFilters.acceptsEvent(filter,entry)).toList();
            }
            case FLAGS -> CoreFlagMenu.entries(server);
            case DEATH -> CoreDeathMenu.entries(server,filter);
            case ENCOUNTER_GROUPS -> CoreEncounterMenu.entries(server);
            case CHESTS -> ChestAuthoring.service(server).state().bindings().values().stream().filter(ChestBinding::typed).map(b->{var t=b.directTarget();var table=TypedChestLoot.types(server).get(b.lootType());return entry(b.id(),(table==null?b.lootType():table.label())+" @ "+t.x()+" "+t.y()+" "+t.z(),"Bound container · "+t.dimension(),"CHEST",b.lootType(),b.revision());}).toList();
            case PLAYER_ROLES -> !PlayerRoles.ready(server)?List.of():PlayerRoles.definitions(server).values().stream().map(r->entry(r.id(),r.name(),r.description(),"PLAYER_ROLE",r.id(),0)).toList();
            case AREA_CHANGES -> CoreAreaMenu.entries(server);
            case DEPARTURES -> CoreDepartureMenu.entries(server);
            case BOOKS_LORE -> BookRuntime.books(server).values().stream().map(b->entry(b.id(),b.title(),b.description(),"BOOK",b.id(),0)).toList();
            case LOOT_TABLES -> TypedChestLoot.types(server).values().stream().map(t->entry(t.id(),t.label(),t.description(),"LOOT",t.id(),0)).toList();
            case REGIONS -> regionEntries(server);
            case LOCATIONS -> "BLOCK".equals(filter)?locationBlockEntries(server):sites(server).values().stream().filter(AuthoringSite.Location.class::isInstance).map(CoreMenuServer::siteEntry).toList();
            case SETUP -> {
                var tools=new ArrayList<Entry>();
                tools.add(entry("limits","Block limits","Set how many supplied blocks may be placed.","LIMITS","",0));
                GameSetupTools.menuTools().forEach(tool->tools.add(entry("tool:"+tool.id(),tool.label(),tool.description(),"TOOL",tool.id(),0)));
                yield tools;
            }
        };
    }

    private static Detail detail(ServerPlayerEntity player,Context c) {
        var server=player.getEntityWorld().getServer();var source=player.getCommandSource();String id=c.selected;
        boolean gm=source.hasPermissionLevel(2),editing=gm&&AuthoringRuntime.isAuthor(player),active=ChronicleRuntime.service(server).state().phase().name().equals("ACTIVE");
        boolean canEdit=editing&&AuthoringRuntime.editable(server);String editReason=active?"Pause play to edit these settings.":"Enable editing to change these settings.";
        var facts=new ArrayList<Fact>();var controls=new ArrayList<Control>();String title="Choose an item",description="Select an item in the middle to inspect its details.";
        LootType loot=null;EventForm event=null;RegionForm region=null;BookDefinition book=null;LoreForm lore=null;RoleForm roleForm=null;RoleAssignmentForm roleAssignment=null;AreaForm areaForm=null;DepartureForm departureForm=null;
        switch(c.page) {
            case PLAYER_ROLES -> {
                title="Player Roles";description="Define characters or shared backgrounds, their starting supplies and their destinations.";
                controls.add(control(Action.ROLE_RELOAD,"Reload role YAML",canEdit&&!RuntimeHolds.heldByOther(server,"chronicle_core:player_roles"),editReason,true,""));
                if(!PlayerRoles.ready(server)){description="Role configuration is unavailable. Correct player-roles.yaml or restore the role ledger, then reload.";break;}
                controls.add(control(Action.ROLE_NEW,"Create new role",canEdit&&!held(server),editReason,false,""));
                var r=c.roleDraft!=null&&c.roleDraft.id().equals(id)?c.roleDraft:PlayerRoles.definitions(server).get(id);
                if(r!=null){
                    title=r.name();description=r.description();roleForm=PlayerRoles.editorForm(server,r,c.roleCreating);
                    if(c.roleDraft==null)c.expectedRole=r;
                    facts.add(new Fact("Role ID",r.id()));facts.add(new Fact("Assigned accounts",PlayerRoles.assigned(server,r.id())+" / "+r.capacity()));
                    facts.add(new Fact("Selection",r.selectable()?"Players may choose this role before first entry":"GM assignment only"));
                    controls.add(control(Action.ROLE_EDIT,"Edit role",canEdit,editReason,false,""));
                    controls.add(control(Action.ROLE_DELETE,"Delete role",canEdit&&PlayerRoles.assigned(server,r.id())==0,canEdit?"Reassign its accounts before deleting this role.":editReason,true,""));
                }
            }
            case AREA_CHANGES -> {return CoreAreaMenu.detail(player,id);}
            case DEPARTURES -> {return CoreDepartureMenu.detail(player,id,c.departureDraft,c.departureCreating);}
            case SESSION -> {
                title=id.equals("activity")?"Activity":"Play controls";
                description="Start, pause or finish a play window. The world and story carry on between meetings.";
                var campaign=ChronicleRuntime.service(server).state();
                if (id.equals("replay") && CampaignReplays.available()) {
                    title = "Prepare replay";
                    String reason = CampaignReplays.problem(server);
                    description = CampaignReplays.needsRecovery(server) ? reason
                            : "Carry forward terrain, builds, chests, map bindings, scenario content and character cards. Archive sessions, flags, Event outcomes, assignments, papers and political records.";
                    controls.add(control(Action.SESSION_PREPARE_REPLAY, "Review reset", reason.isEmpty(), reason, true, ""));
                    break;
                }
                if(id.equals("activity")) {
                    campaign.history().stream().skip(Math.max(0,campaign.history().size()-12)).forEach(a->{
                        facts.add(new Fact("Recent activity",a.timestamp()+" - "+a.actor().name()+": "+eventLabel(a.action())));
                        facts.add(new Fact("Audit detail",shortText(a.target()+" - "+a.parameters(),4096)));
                    });
                    var play=PlayRuntime.available(server);if(play!=null)play.deliveries().values().stream().limit(8).forEach(d->facts.add(new Fact("Event receipt",eventLabel(d.id())+" - "+d.status()+" - original audience: "+d.recipients().size())));
                    var autos=AutomaticPlayerSpawns.available(server);if(autos!=null)autos.arrivals().entrySet().stream().limit(8).forEach(a->facts.add(new Fact("Starting-position history",a.getKey()+" - "+a.getValue().status()+" - "+a.getValue().detail())));
                    facts.add(new Fact("Loot","Scheduled fills and interrupted-operation evidence remain in the chest journal. Inspection never refills a chest."));
                } else {
                    boolean building=SessionBuilding.enabled(server);
                    description=RuntimeHolds.reason(server)!=null
                            ?"Play is held for a Chronicle operation. World and map interactions are frozen; players stay mobile."
                            :building?"The world runs for map work. Health, hunger, and Chronicle progression stay paused."
                            :active?"Play is active. Pause or finish for now without resetting the world or story."
                            :"Play is paused. The world, chests and map interactions are frozen; players remain mobile and may edit their cards.";
                    facts.add(new Fact("World",SessionGameplay.simulationFrozen(server)?"Frozen; players stay mobile and may edit their cards":"Simulation running"));
                    facts.add(new Fact("Active play","Debug view shows the play clock. Paused, empty and held time does not count."));
                    facts.add(new Fact("Session boundaries","Discoveries and game progress are kept. Configured session-start loot refills run when a new play window starts."));
                    switch(campaign.phase()) {
                        case INACTIVE,ENDED -> {
                            boolean scheduled = CampaignReplays.needsRecovery(server);
                            controls.add(control(Action.SESSION_START,"Start play",!scheduled,
                                    scheduled ? "Restart the world to recover the campaign." : "",true,""));
                        }
                        case PAUSED -> controls.add(control(Action.SESSION_RESUME,"Resume play",true,"",false,""));
                        case ACTIVE -> controls.add(control(Action.SESSION_PAUSE,"Pause play",true,"",false,""));
                    }
                    if(active||campaign.phase().name().equals("PAUSED"))controls.add(control(Action.SESSION_END,"Finish for now",true,"",true,""));
                    facts.add(new Fact("Building Mode",building?"On - everyone may build; world running, player health/hunger held.":"Off - map interactions are frozen while play is paused or stopped."));
                    String buildReason=RuntimeHolds.reason(server)!=null?"Resolve the active Chronicle operation hold first.":active?"Building Mode requires a non-active Chronicle play state.":"";
                    controls.add(control(building?Action.SESSION_BUILD_OFF:Action.SESSION_BUILD_ON,
                            building?"Disable Building Mode":"Enable Building Mode",buildReason.isBlank(),buildReason,!building,""));
                }
            }
            case PLAYERS -> {
                if(id.isBlank())break;UUID uuid=UUID.fromString(id);var target=server.getPlayerManager().getPlayer(uuid);
                title=target==null?id:target.getName().getString();description="Manage participation, character cards and travel. A starting position is used once on first eligible entry.";
                var play=PlayRuntime.available(server);boolean member=play!=null&&play.participants().contains(uuid);
                facts.add(new Fact("Connection",target==null?"Offline":"Online"));facts.add(new Fact("Participation",member?"Participating":"Not participating"));
                facts.add(new Fact("Eligible now",PlayRuntime.eligibleIds(server).contains(uuid)?"Yes":"No: must be participating, online, alive, not spectating or editing"));
                boolean deathExcluded=DeathRuntime.excluded(server,uuid);
                if(deathExcluded)description="This character is spectating after death. The game master can review the outcome under Death.";
                controls.add(control(member?Action.PARTICIPANT_REMOVE:Action.PARTICIPANT_ADD,member?"Remove participation":"Add participation",(!gm||canEdit)&&(member||!deathExcluded),deathExcluded?"Participation is blocked by the recorded death outcome.":editReason,member,""));
                controls.add(control(Action.CARD_OPEN,uuid.equals(player.getUuid())?"Edit my character card":"Read character card",target!=null,"Select an online account for the card screen.",false,""));
                if(uuid.equals(player.getUuid()))controls.add(control(Action.LEAVE,"Leave Chronicle",true,"",true,""));
                if(PlayerRoles.ready(server)){
                    roleAssignment=PlayerRoles.form(player,uuid,c.pendingRole);
                    facts.add(new Fact("Player role",roleAssignment.roleName()));
                    controls.add(control(Action.ROLE_CHOICE_OPEN,gm?"Assign player role…":"Choose my role…",gm?roleAssignment.canAssign():roleAssignment.canChoose(),"Role selection is available before first entry; GM reassignment requires no operation hold.",false,"ROLE_CHOICE"));
                }
                if(gm) {
                    for(var extension:PlayerMenuExtensions.visibleEntries(player,uuid))controls.add(control(Action.PLAYER_EXTENSION,extension.label(),true,"",false,"PLAYER_EXTENSION:"+extension.id()));
                    var state=AutomaticPlayerSpawns.available(server);var policy=state==null?null:state.policies().get(uuid);var attempt=state==null?null:state.arrivals().get(uuid);
                    var assignedRole=PlayerRoles.roleFor(server,uuid);boolean startOff=PlayerRoles.ready(server)&&PlayerRoles.assignments(server).startingDisabled().contains(uuid),respawnOff=PlayerRoles.ready(server)&&PlayerRoles.assignments(server).respawnDisabled().contains(uuid);
                    facts.add(new Fact("Starting position",policy!=null&&policy.arrival()!=null?"Manual: "+destination(server,policy.arrival().purpose()):!startOff&&assignedRole!=null&&assignedRole.starting()!=null?"Role default: "+assignedRole.starting().locationId():"Off / vanilla starting position"));
                    facts.add(new Fact("After death",policy!=null&&policy.respawn()!=null?"Manual: "+destination(server,policy.respawn().purpose()):!respawnOff&&assignedRole!=null&&assignedRole.respawn()!=null?"Role default: "+assignedRole.respawn().locationId():"Vanilla bed / anchor / world spawn"));
                    facts.add(new Fact("Starting-position history",attempt==null?"Never attempted":attempt.status()+" · "+attempt.detail()));
                    facts.add(new Fact("Saving settings","Saving does not move this player. Without an after-death destination, vanilla respawn still applies."));
                    controls.add(control(Action.PLAYER_MOVE_REVIEW,"Move player…",active&&target!=null&&!held(server),"Requires active play, online target and no unresolved operation.",false,"DESTINATION"));
                    if(c.reviewId.equals(id))controls.add(control(Action.PLAYER_MOVE,"Confirm player move",active&&target!=null&&!held(server),"Review a current safe destination first.",true,""));
                    controls.add(control(Action.STARTING_SET,"Set starting position…",canEdit&&state!=null,editReason,false,"DESTINATION"));
                    controls.add(control(Action.RESPAWN_SET,"Set after-death destination…",canEdit&&state!=null,editReason,false,"DESTINATION"));
                    if(policy!=null&&policy.arrival()!=null||assignedRole!=null&&assignedRole.starting()!=null&&!startOff)controls.add(control(Action.STARTING_OFF,"Disable starting position",canEdit,editReason,true,""));
                    if(policy!=null&&policy.respawn()!=null||assignedRole!=null&&assignedRole.respawn()!=null&&!respawnOff)controls.add(control(Action.RESPAWN_OFF,"Use vanilla respawn",canEdit,editReason,true,""));
                    if(assignedRole!=null&&(startOff||policy!=null&&policy.arrival()!=null))controls.add(control(Action.STARTING_DEFAULT,"Use role starting position",canEdit,editReason,true,""));
                    if(assignedRole!=null&&(respawnOff||policy!=null&&policy.respawn()!=null))controls.add(control(Action.RESPAWN_DEFAULT,"Use role after-death destination",canEdit,editReason,true,""));
                    if(attempt!=null&&policy!=null&&policy.arrival()!=null)controls.add(control(Action.STARTING_RESET,"Allow another placement attempt",canEdit,editReason,true,""));
                }
            }
            case FLAGS -> {return CoreFlagMenu.detail(player,id);}
            case DEATH -> {return CoreDeathMenu.detail(player,id,c.filter);}
            case ENCOUNTER_GROUPS -> {return CoreEncounterMenu.detail(player,id);}
            case EVENTS -> {
                if(id.isBlank())return CoreMenuFilters.REGION_CHANGES.equals(c.filter)?new Detail("","Region Changes","Apply saved Start or End states. Create Regions and capture their states under Regions.",List.of(),List.of(),null,null,null):CoreEventMenu.detail(player,"",false);
                if(id.startsWith("world:"))return AreaWorldEvents.detail(player,id,c.reviewId.equals(id));
                if(id.startsWith("cue:")) {
                    return CoreEventMenu.detail(player,id,c.reviewId.equals(id)&&c.eventReview!=null,c.sourceReview!=null&&id.equals(c.sourceReviewEvent),c.encounterReview!=null&&id.equals(c.encounterReviewEvent));
                } else {
                    var d=gameEvent(id);title=eventLabel(d.id());description="Game action. "+d.description();
                    facts.add(new Fact("Required conditions",d.requiredFlags().toString()));facts.add(new Fact("Completion",ChronicleRuntime.service(server).state().completedEvents().contains(raw(id))?"Completed":"Not completed"));
                    facts.add(new Fact("Readiness",ChronicleRuntime.service(server).preview(raw(id))));
                    controls.add(control(Action.EVENT_PREVIEW,"Preview action",true,"",false,""));controls.add(control(Action.EVENT_CHECK,"Check readiness",true,"",false,""));
                    controls.add(control(Action.EVENT_REVIEW,"Review run",active&&!held(server)&&ChronicleRuntime.service(server).preview(raw(id)).equals("Ready."),"Requires active play and satisfied conditions.",false,""));
                    if(c.reviewId.equals(id))controls.add(control(Action.EVENT_RUN,"Run now",true,"",true,""));
                }
            }
            case CHESTS -> {
                title="Bound chests";description="Choose a loot table for a physical chest. Edit possible items and refill settings in Loot Tables.";
                boolean supported=false;
                try{var target=ChestAuthoring.target(source);ChestAuthoring.supported(source.getWorld(),target);supported=true;facts.add(new Fact("Looked-at container",source.getWorld().getRegistryKey().getValue()+" · "+target.toShortString()+" · "+Registries.BLOCK.getId(source.getWorld().getBlockState(target).getBlock())));}
                catch(IllegalArgumentException|IllegalStateException exception){facts.add(new Fact("Looked-at container","No supported container in reach"));}
                controls.add(control(Action.CHEST_BIND,"Bind looked-at chest…",canEdit&&supported,canEdit?"Look at a supported chest, barrel or shulker box within reach.":editReason,true,"LOOT_TYPE"));
                if(!id.isBlank()) {
                    var b=chest(server,id);var t=b.directTarget();title="Chest at "+t.x()+" "+t.y()+" "+t.z();
                    facts.add(new Fact("Loot table",b.lootType()));facts.add(new Fact("Container",t.dimension()+" · "+t.expectedBlock()));facts.add(new Fact("Fill behavior","Session-start and timed refills replace all contents. Binding or viewing this chest does not fill it."));
                    controls.add(control(Action.SHOW,"Show chest",true,"",false,""));controls.add(control(Action.TABLE_OPEN,"Open loot table",true,"",false,""));controls.add(control(Action.CHEST_RETYPE,"Change loot table…",canEdit,editReason,true,"LOOT_TYPE"));controls.add(control(Action.CHEST_UNBIND,"Unbind chest",canEdit,editReason,true,""));
                }
            }
            case BOOKS_LORE -> {
                title="Books & Lore";description="Create named books, edit their pages and choose how they appear in the world.";
                controls.add(control(Action.BOOK_NEW,"New book...",canEdit,editReason,false,""));
                if(!id.isBlank()){
                    book=BookRuntime.books(server).get(id);
                    if(book!=null){
                        title=book.title();description=book.description();
                        facts.add(new Fact("Book ID",book.id()));facts.add(new Fact("Author",book.author()));facts.add(new Fact("Pages",Integer.toString(book.pages().size())));facts.add(new Fact("Distribution",book.rule().name()));
                        c.expectedBook=book;
                        controls.add(control(Action.BOOK_EDIT_DETAILS,"Edit details",canEdit,editReason,false,""));
                        controls.add(control(Action.BOOK_EDIT_PAGES,"Edit pages",canEdit,editReason,false,""));
                        controls.add(control(Action.BOOK_RULE,"Distribution...",canEdit,editReason,false,""));
                    }
                }
                controls.add(control(Action.BOOK_RELOAD,"Reload book configuration",canEdit,editReason,true,""));
            }
            case LOOT_TABLES -> {
                title="Loot Tables";description="Reusable independent item rolls. Scheduled fills replace all managed chest contents; changes do not fill immediately.";
                boolean room=TypedChestLoot.types(server).size()<LootCatalog.MAX_TYPES;
                controls.add(control(Action.LOOT_NEW,"Create new loot table",canEdit&&!held(server)&&room,!room?"The loot table limit has been reached.":held(server)?"Finish pending operations first.":editReason,false,""));
                if(!id.isBlank()) {
                    var t=TypedChestLoot.types(server).get(id);if(t==null)break;title=t.label();
                    facts.add(new Fact("Description",t.description()));facts.add(new Fact("Entries",t.entries().size()+" / "+LootType.MAX_ENTRIES));
                    facts.add(new Fact("Recommended chests",Integer.toString(t.recommendedChests())));facts.add(new Fact("Bound chests",Long.toString(ChestAuthoring.service(server).state().bindings().values().stream().filter(b->t.id().equals(b.lootType())).count())));
                    if(LootTableDraftJson.encode(t).length()<=48000){loot=t;if(c.expectedLoot==null||!c.expectedLoot.id().equals(id))c.expectedLoot=t;controls.add(control(Action.LOOT_SAVE,"Save loot table",canEdit,editReason,true,"LOOT_DRAFT"));}
                    else facts.add(new Fact("Advanced components","This existing table exceeds the native editor payload budget. Its JSON remains supported and unchanged."));
                }
                controls.add(control(Action.LOOT_RELOAD,"Reload loot configuration",canEdit,editReason,true,""));
            }
            case REGIONS -> {
                title="Regions";description="Create a Region, select its two corners with the Debug shovel, then /chronicle regions save.";
                var draft=canEdit?AuthoringRuntime.get(server).regionDraft(player.getUuid()).orElse(null):null;
                controls.add(control(Action.REGION_NEW,"Create region…",canEdit,editReason,draft!=null,"ID"));
                var unassigned=ChronicleCore.authoring().roles().stream().filter(role->role.kind()==AuthoringCatalog.Kind.REGION).filter(role->!MapSiteAssignments.bindings(server).containsKey(role.id())).map(AuthoringCatalog.Role::label).toList();
                if(!id.isBlank()&&sites(server).get(id) instanceof AuthoringSite.Region saved) {
                    title=saved.id();description="A named part of the world. Edit its bounds with the Debug shovel; optional subtypes add behavior.";facts.add(new Fact("Saved bounds",saved.min()+" to "+saved.max()));facts.add(regionUsage(server,id));facts.add(new Fact("Other references",nonRegionReferences(server,id)));
                    controls.add(control(Action.SHOW,"Preview bounding box",true,"",false,""));controls.add(control(Action.SITE_SUBTYPES_OPEN,"Choose subtypes",true,"",false,""));String geometryProblem=ManagedBlocks.authoringProblem(server,id);if(geometryProblem!=null)facts.add(new Fact("Geometry protection",geometryProblem));controls.add(control(Action.REGION_EDIT,"Edit region",canEdit&&geometryProblem==null,geometryProblem==null?editReason:geometryProblem,draft!=null&&!draft.id().equals(id),""));controls.add(control(Action.SITE_DELETE,"Delete region",canEdit&&geometryProblem==null,geometryProblem==null?editReason:geometryProblem,true,""));
                    for(var update:SiteSubtypes.updateChoices(server,saved)){String problem=SiteSubtypes.updateProblem(server,saved,update.id());controls.add(control(Action.SITE_SUBTYPE_UPDATE,update.label(),canEdit&&problem.isBlank(),problem.isBlank()?editReason:problem,false,update.id()));}
                }
                var access=id.isBlank()?java.util.Optional.<io.github.chronicle.core.access.RegionAccessStore.Binding>empty():RegionAccess.binding(server,id);
                if(access.isPresent()){var binding=access.get();controls.add(control(Action.REGION_ACCESS_POINT_OPEN,binding.outsidePointId().isBlank()?"Choose outside Point":shortText("Outside Point: "+binding.outsidePointId(),96),canEdit,editReason,false,""));}
                var linked=id.isBlank()?java.util.Optional.<io.github.chronicle.core.areas.AreaChange>empty():AreaChanges.forRegion(server,id);if(linked.isPresent()){var capability=CoreAreaMenu.detail(player,linked.orElseThrow().id());areaForm=capability.area();controls.addAll(capability.controls().stream().filter(control->control.action()!=Action.AREA_PREVIEW).toList());facts.addAll(capability.facts());description="This Region can capture and apply saved Start and End states, including container contents.";}
                if(VoiceRooms.assigned(server,id)) {
                    description="People inside share a private voice room. Entering joins automatically; leaving returns to proximity voice.";
                    String voiceStatus=VoiceRooms.status(server,id);
                    facts.add(new Fact("Voice room",shortText(voiceStatus,1024)));
                    if(voiceStatus.startsWith("Unavailable:")||voiceStatus.startsWith("Waiting"))description="Voice room unavailable. Check Simple Voice Chat and the server's room setup before relying on privacy.";
                }
                if(draft!=null&&draft.id().equals(id)) {
                    title="Region draft · "+draft.id();region=new RegionForm(draft.id(),draft.dimension(),draft.baseRevision(),coordinates(draft.first()),coordinates(draft.second()));
                    facts.add(new Fact("Step 1","Continue in world; stand at a corner and run /chronicle regions pos1 or pos2. Each changes only its own position."));
                    facts.add(new Fact("Position 1",coordinates(draft.first())));facts.add(new Fact("Position 2",coordinates(draft.second())));facts.add(new Fact("Step 2","Return here to save. If a game uses the old bounds, review that use again after saving."));
                    controls.add(control(Action.REGION_CONTINUE,"Continue in world",canEdit,editReason,false,""));
                    controls.add(control(Action.REGION_POSITION,"Change position 1…",canEdit,editReason,false,"POSITION1"));controls.add(control(Action.REGION_POSITION,"Change position 2…",canEdit,editReason,false,"POSITION2"));
                    controls.add(control(draft.existing()?Action.REGION_SAVE:Action.REGION_CREATE,draft.existing()?"Save region changes":"Create selected region",canEdit&&draft.complete(),"Select both positions in the same dimension first.",draft.existing(),""));
                }
            }
            case LOCATIONS -> {
                boolean block="BLOCK".equals(c.filter);title=block?"Block sites":"Points";description=block?"Placed game blocks register themselves. You can also save a reference to a vanilla or other block.":"A saved position and facing for game systems. No block is required.";
                if(block){
                    facts.add(new Fact("Looked-at block",player.getEntityWorld().getRegistryKey().getValue()+" / "+targetKey(player)));
                    var snapshot=ManagedBlocks.snapshot(server);
                    if(!snapshot.ready())facts.add(new Fact("Managed blocks",snapshot.problem().isBlank()?"Unavailable":snapshot.problem()));
                    controls.add(control(Action.BLOCK_CREATE,"Bind looked-at block…",canEdit&&!lookedAtManagedBlock(player),!canEdit?editReason:"Supplied managed blocks register automatically.",false,"ID"));
                }
                else controls.add(control(Action.POINT_CREATE,"Save my position…",canEdit,editReason,false,"ID"));
                var selectedDeparture=locationDeparture(server,id);
                if(selectedDeparture!=null||c.departureDraft!=null){var def=c.departureDraft!=null?c.departureDraft:selectedDeparture;var departure=CoreDepartureMenu.detail(player,def.id(),c.departureDraft,c.departureCreating);departureForm=locationDepartureForm(server,id,departure.departure());facts.addAll(departure.facts());controls.add(control(Action.DEPARTURE_EDIT,"Configure departure",canEdit&&!Departures.state(server).usedByDefinition().containsKey(def.id()),editReason,false,""));if(id.startsWith("unbound:")){title=def.name();description="Departure settings waiting for a physical control block. Configure and bind the control to finish this Location.";break;}}
                if(block&&id.startsWith("managed:")){title=managedInstance(server,id).label();managedDetail(source,server,c,id,facts,controls,canEdit,editReason);break;}
                var site=sites(server).get(manualSiteId(server,id));if(site!=null){title=site.id();controls.add(control(Action.SITE_SUBTYPES_OPEN,"Choose subtypes",true,"",false,""));facts.add(new Fact("Location",describe(site)));facts.add(new Fact("Used by",references(server,site.id())));controls.add(control(Action.SHOW,block?"Show block site":"Show point",true,"",false,""));controls.add(control(block?Action.BLOCK_UPDATE:Action.POINT_UPDATE,block?"Replace block site":"Update to my position",canEdit,editReason,true,""));controls.add(control(Action.SITE_DELETE,"Delete location",canEdit,editReason,true,""));if(!block&&!pointRoles().isEmpty()){controls.add(control(Action.POINT_ASSIGN,"Use for…",canEdit,editReason,true,"POINT_PURPOSE"));if(pointPurposeCount(server,site.id())>0)controls.add(control(Action.POINT_UNASSIGN,"Clear use…",canEdit,editReason,true,"POINT_BOUND"));}}
                facts.add(new Fact("Behavior",block?"Game blocks register when placed. A manual reference only marks a location.":"Saving a point moves nobody. Choose player travel destinations under Players."));
            }
            case SETUP -> {
                title="Game setup";description="Global game settings. Configure regions under Regions, and saved points or blocks under Locations.";
                if(id.equals("limits")) {
                    title="Block limits";description="Choose how many supplied blocks may be placed. Existing blocks stay in the world.";
                    var snapshot=ManagedBlocks.snapshot(server);
                    if(!snapshot.ready())facts.add(new Fact("Block policy",snapshot.problem().isBlank()?"Unavailable":snapshot.problem()));
                    facts.add(new Fact("Registered block types",Integer.toString(snapshot.types().size())));
                    controls.add(control(Action.BLOCK_LIMITS,"Choose block type…",!snapshot.types().isEmpty(),"No supplied block types are registered.",false,"BLOCK_LIMIT_TYPE"));
                } else if(id.startsWith("limit:")) {
                    title=managedTypeLabel(server,id);description="Existing blocks stay in place. The limit controls new placements.";
                    managedLimitDetail(server,c,id,facts,controls,canEdit,editReason);
                } else if(id.startsWith("tool:")) {
                    var tool=GameSetupTools.get(toolId(id)).orElse(null);
                    if(tool!=null) {
                        title=tool.label();description=tool.description();
                        try {
                            var status=GameSetupTools.status(source,tool.id());facts.addAll(status.facts());
                            for(var verb:tool.verbs()) {
                                String denied=GameSetupTools.guardReason(source,verb.guard());
                                String unavailable=status.disabledReasons().get(verb.id());
                                String reason=denied!=null?denied:unavailable;
                                boolean enabled=reason==null||reason.isBlank();String explanation=enabled&&verb.confirm()?GameSetupTools.confirmation(source,tool.id(),verb.id()):reason==null?"":reason;controls.add(new Control(Action.TOOL_ACTION,verb.label(),enabled,explanation,verb.confirm(),"TOOL:"+verb.id()));
                            }
                        } catch(RuntimeException exception) {
                            facts.add(new Fact("Service","Unavailable: "+shortText(exception.getMessage(),512)));
                        }
                    }
                } else {facts.add(new Fact("Scope","Only installed global tools appear here. Hidden-faction voting, Journey chapters and future campaign tools are not required here."));facts.addAll(SetupChecks.check(server).facts());}
            }
        }
        if(SessionBuilding.enabled(server)&&facts.stream().noneMatch(f->f.label().equals("Building Mode")))
            facts.add(new Fact("Building Mode","On - everyone may build; world running, player health/hunger held."));
        if(gm&&(c.page==Page.BOOKS_LORE||c.page==Page.LOOT_TABLES||c.page==Page.CHESTS)){
            var refs=new ArrayList<BookSummary>();var tableUses=new ArrayList<Entry>();var chestUses=new ArrayList<Entry>();BookChance direct=null;
            if(c.page==Page.LOOT_TABLES&&loot!=null)for(var ref:loot.books()){var b=BookRuntime.books(server).get(ref.bookId());if(b!=null)refs.add(BookDeliveryRuntime.summary(server,b));}
            if(c.page==Page.CHESTS&&!id.isBlank()){
                direct=chest(server,id).directBook();if(direct!=null){var b=BookRuntime.books(server).get(direct.bookId());if(b!=null)refs.add(BookDeliveryRuntime.summary(server,b));}
                controls.add(control(Action.CHEST_BOOK_SET,"Specific lore book...",canEdit,editReason,false,"BOOKS"));
                controls.add(control(Action.BOOK_KEEP,"Keep book placed until found...",active&&!held(server),"Requires active play without a hold.",false,"BOOKS"));
            }
            if(c.page==Page.BOOKS_LORE&&book!=null){
                String bookId=book.id();TypedChestLoot.types(server).values().stream().filter(t->t.books().stream().anyMatch(r->r.bookId().equals(bookId))).limit(12).forEach(t->tableUses.add(entry(t.id(),t.label(),t.description(),"LOOT",t.id(),0)));
                ChestAuthoring.service(server).state().bindings().values().stream().filter(b->b.typed()&&b.directBook()!=null&&b.directBook().bookId().equals(bookId)).limit(12).forEach(b->chestUses.add(entry(b.id(),"Chest at "+b.directTarget().x()+" "+b.directTarget().y()+" "+b.directTarget().z(),b.directTarget().dimension(),"CHEST",b.id(),b.revision())));
                controls.add(control(Action.BOOK_KEEP,"Keep placed until found...",active&&!held(server),"Requires active play without a hold.",false,"LOOT_TYPE"));
                controls.add(control(Action.BOOK_GIVE_OPEN,"Give book to player...",active&&!held(server),"Requires active play without a hold.",false,""));
            }
            KeepForm keep=null;if(!c.keepBook.isBlank())keep=BookDeliveryRuntime.keepForm(server,c.keepBook,c.keepTable);
            else if(book!=null){var existing=ChestAuthoring.service(server).state().bookDelivery().keepRequests().get(book.id());if(existing!=null)keep=BookDeliveryRuntime.keepForm(server,book.id(),existing.lootTableId());}
            var status=book==null?null:BookGifts.status(server,book.id());
            BookGiveForm give=null;
            if(book!=null&&c.giveBook.equals(book.id()))give=BookGifts.form(player.getCommandSource(),book,c.giveTarget);
            lore=new LoreForm(refs,tableUses,chestUses,direct,keep,status,give);
        }
        return new Detail(id,shortText(title,160),shortText(description,4096),facts,controls,loot,event,region,book,lore,roleForm,roleAssignment,areaForm,departureForm);
    }

    private static Picker picker(ServerPlayerEntity player,String kind,String query,int index) {
        if(kind.startsWith("DEATH_"))return DeathRuleCatalog.picker(player.getEntityWorld().getServer(),kind,query,index);
        var server=player.getEntityWorld().getServer();String search=(kind.equals("EVENT_TARGET")||kind.equals("EVENT_ACTIVITY"))&&query.contains("|")?query.substring(query.indexOf('|')+1):query;String needle=search.toLowerCase(Locale.ROOT);var choices=new ArrayList<Entry>();
        switch(kind) {
            case "EVENT_SOUND","EVENT_REGION","EVENT_FLAG","EVENT_STATE","EVENT_ENCOUNTER_GROUP","EVENT_POINT","EVENT_TEMPLATE" -> choices.addAll(CoreEventMenu.catalog(server,kind));
            case "ENCOUNTER_ENTITY","ENCOUNTER_POINT","ENCOUNTER_REGION" -> choices.addAll(CoreEncounterMenu.catalog(server,kind));
            case "EVENT_TRIGGER","EVENT_TARGET","EVENT_ACTIVITY" -> choices.addAll(EventSources.catalog(server,kind,query));
            case "BOOKS" -> BookRuntime.books(server).values().forEach(b->choices.add(entry(b.id(),b.title(),b.author(),"BOOK",b.id(),0)));
            case "ITEMS" -> Registries.ITEM.getIds().stream().sorted().forEach(id->{var item=Registries.ITEM.get(id);String label=item.getName().getString();if((id+" "+label).toLowerCase(Locale.ROOT).contains(needle))choices.add(entry(id.toString(),shortText(label,160),id.toString(),"ITEM",Integer.toString(item.getMaxCount()),0));});
            case "LOOT_TYPE" -> TypedChestLoot.types(server).values().forEach(t->choices.add(entry(t.id(),t.label(),t.description(),"LOOT",t.id(),0)));
            case "DESTINATION","POINT","BLOCK","REGION" -> sites(server).values().stream().filter(site->switch(kind){case "DESTINATION","POINT"->site instanceof AuthoringSite.Location;case "BLOCK"->site instanceof AuthoringSite.Anchor;default->site instanceof AuthoringSite.Region;}).forEach(s->choices.add(siteEntry(s)));
            case "REGION_PURPOSE" -> ChronicleCore.authoring().roles().stream().filter(role->role.kind()==AuthoringCatalog.Kind.REGION).forEach(role->{var binding=MapSiteAssignments.bindings(server).get(role.id());String status=binding==null?"Unassigned":binding.siteId().equals(playerContextSelection(player))?bindingState(server,role.id())+" here":bindingState(server,role.id())+" elsewhere: "+binding.siteId();choices.add(entry(role.id(),role.label(),role.description()+" · "+status,"PURPOSE",role.id(),0));});
            case "REGION_BOUND" -> ChronicleCore.authoring().roles().stream().filter(role->role.kind()==AuthoringCatalog.Kind.REGION).filter(role->{var binding=MapSiteAssignments.bindings(server).get(role.id());return binding!=null&&binding.siteId().equals(playerContextSelection(player));}).forEach(role->choices.add(entry(role.id(),role.label(),role.description()+" · "+bindingState(server,role.id()),"PURPOSE",role.id(),0)));
            case "BLOCK_LIMIT_TYPE" -> ManagedBlocks.snapshot(server).types().forEach(type->choices.add(entry(type.typeId(),type.label(),type.description()+" · "+type.count()+" / "+type.limit(),"MANAGED_TYPE",type.blockId(),0)));
            case "MANUAL_REFERENCE" -> {
                var instance=managedInstance(server,playerContextSelection(player));
                manualAliases(server,instance).forEach(anchor->choices.add(entry("manual:"+anchor.id(),anchor.id(),describe(anchor),"MANUAL",anchor.id(),anchor.revision())));
            }
            case "POINT_PURPOSE" -> pointRoles().forEach(role->{var binding=MapSiteAssignments.bindings(server).get(role.id());String status=binding==null?"Unassigned":binding.siteId().equals(playerContextSelection(player))?bindingState(server,role.id())+" here":bindingState(server,role.id())+" elsewhere: "+binding.siteId();choices.add(entry(role.id(),role.label(),role.description()+" · "+status,"PURPOSE",role.id(),0));});
            case "POINT_BOUND" -> pointRoles().stream().filter(role->{var binding=MapSiteAssignments.bindings(server).get(role.id());return binding!=null&&binding.siteId().equals(playerContextSelection(player));}).forEach(role->choices.add(entry(role.id(),role.label(),role.description()+" · "+bindingState(server,role.id()),"PURPOSE",role.id(),0)));
            case "FLAG" -> {choices.add(entry("none","No prerequisite","No required game condition","FLAG","",0));ChronicleRuntime.service(server).state().flags().forEach((id,value)->choices.add(entry(id,id,"Current value: "+value,"FLAG","",0)));}
            default -> throw new IllegalArgumentException("Unsupported selector: "+kind);
        }
        if(!kind.equals("ITEMS"))choices.removeIf(e->!(e.id()+" "+e.label()+" "+e.description()).toLowerCase(Locale.ROOT).contains(needle));
        int pages=Math.max(1,(choices.size()+11)/12),page=Math.min(index,pages-1);return new Picker(kind,query,page,pages,choices.subList(page*12,Math.min((page+1)*12,choices.size())));
    }

    private static Frame frame(ServerPlayerEntity player) {
        var server=player.getEntityWorld().getServer();var campaign=ChronicleRuntime.service(server).state();
        boolean gm=player.getCommandSource().hasPermissionLevel(2);boolean author=gm&&AuthoringRuntime.isAuthor(player);
        var play=PlayRuntime.available(server);Object controls=play==null?null:new PlayControls(play.participants(),play.bindings(),play.deliveries(),play.events(),play.executions(),EventProgressRuntime.revision(server));
        return new Frame(gm,campaign,optional(()->AuthoringRuntime.get(server).service().state()),optional(()->Encounters.snapshot(server)),optional(()->ChestAuthoring.service(server).state().bindings()),optional(()->SpawnAuthoring.service(server).state()),optional(()->TypedChestLoot.types(server)),optional(()->BookRuntime.books(server)),optional(()->ChestAuthoring.service(server).state().bookDelivery()),AutomaticPlayerSpawns.available(server),PlayerRoles.revision(server),optional(()->WorldAreaOperations.revision(server)),optional(()->Departures.state(server)),controls,optional(()->MapSiteAssignments.revision(server)),optional(()->ManagedBlocks.revision(server)),toolRevisions(player),player.getEntityWorld().getRegistryKey().getValue().toString(),author,SessionBuilding.enabled(server),Objects.requireNonNullElse(RuntimeHolds.reason(server),""),server.getPlayerManager().getPlayerList().stream().map(ServerPlayerEntity::getUuid).toList(),PlayRuntime.eligibleIds(server),author?AuthoringRuntime.get(server).selection(player.getUuid()):null,author?AuthoringRuntime.get(server).regionDraft(player.getUuid()).orElse(null):null,targetKey(player));
    }
    private static Object optional(Supplier<?> operation){try{return operation.get();}catch(IllegalArgumentException|IllegalStateException e){return "unavailable:"+e.getMessage();}}
    private static Map<String,Object> toolRevisions(ServerPlayerEntity player) {
        var revisions=new TreeMap<String,Object>();var source=player.getCommandSource();
        revisions.put("chronicle_core:death_policy",List.of(DeathRuntime.ready(source.getServer()),DeathRuntime.policy(source.getServer()),DeathRuntime.records(source.getServer())));
        for(var tool:GameSetupTools.menuTools()) {
            try {revisions.put(tool.id(),GameSetupTools.status(source,tool.id()).controlRevision());}
            catch(RuntimeException exception) {revisions.put(tool.id(),"unavailable:"+shortText(exception.getMessage(),512));}
        }
        return revisions;
    }
    private static String toolId(String selected) {
        if(!selected.startsWith("tool:")) throw new IllegalArgumentException("Choose a registered game setup tool.");
        return selected.substring("tool:".length());
    }
    private static String requirementId(Context context,String selected) {
        if(context.page==Page.SETUP) {
            if(selected.startsWith("binding:")||ChronicleCore.authoring().get(selected).filter(role->role.kind()==AuthoringCatalog.Kind.LOCATION).isEmpty())throw new IllegalArgumentException("Choose a registered point requirement. Region uses are managed under Regions.");
            return selected;
        }
        throw new IllegalArgumentException("Explicit legacy setup commands remain available; geometry uses are managed under Regions or Locations.");
    }
    private static String regionPurpose(Context context,String selected){
        if(context.page!=Page.REGIONS)throw new IllegalArgumentException("Region uses are managed under Regions.");
        if(selected==null||!AuthoringSite.ID.matcher(selected).matches())throw new IllegalArgumentException("Choose a registered region purpose.");
        return ChronicleCore.authoring().get(selected).filter(role->role.kind()==AuthoringCatalog.Kind.REGION).map(AuthoringCatalog.Role::id).orElseThrow(()->new IllegalArgumentException("Choose a registered region purpose."));
    }
    private static String pointPurpose(Context context,String selected){if(context.page!=Page.LOCATIONS||!"POINT".equals(context.filter))throw new IllegalArgumentException("Point uses are managed under Locations → Points.");if(selected==null||!AuthoringSite.ID.matcher(selected).matches()||pointRoles().stream().noneMatch(role->role.id().equals(selected)))throw new IllegalArgumentException("Choose a registered point purpose.");return selected;}
    private static void requireSelectedPoint(MinecraftServer server,String id){if(!(sites(server).get(id) instanceof AuthoringSite.Location))throw new IllegalArgumentException("Choose a saved point.");}
    private static void requireSelectedRegion(MinecraftServer server,String id){if(!(sites(server).get(id) instanceof AuthoringSite.Region))throw new IllegalArgumentException("Choose a saved region.");}
    private static Fact regionUsage(MinecraftServer server,String id){var usage=ChronicleCore.authoring().roles().stream().filter(role->role.kind()==AuthoringCatalog.Kind.REGION).filter(role->{var binding=MapSiteAssignments.bindings(server).get(role.id());return binding!=null&&binding.siteId().equals(id);}).map(role->role.label()+" · "+bindingState(server,role.id())).toList();return new Fact("Used by",usage.isEmpty()?"None":summary(usage,4096));}
    private static long regionUsageCount(MinecraftServer server,String id){return ChronicleCore.authoring().roles().stream().filter(role->role.kind()==AuthoringCatalog.Kind.REGION).filter(role->{var binding=MapSiteAssignments.bindings(server).get(role.id());return binding!=null&&binding.siteId().equals(id);}).count();}
    private static String bindingState(MinecraftServer server,String requirement){try{MapSiteAssignments.resolve(server,requirement);return "Current";}catch(RuntimeException error){return "Stale";}}
    private static String playerContextSelection(ServerPlayerEntity player){var context=WORLDS.getOrDefault(player.getEntityWorld().getServer(),Map.of()).get(player.getUuid());return context==null?"":context.selected;}
    private static List<AuthoringCatalog.Role> pointRoles(){return ChronicleCore.authoring().roles().stream().filter(role->role.kind()==AuthoringCatalog.Kind.LOCATION&&!role.id().equals("chronicle_core:arrival")&&!role.id().equals("chronicle_core:respawn")).toList();}
    private static long pointPurposeCount(MinecraftServer server,String id){return pointRoles().stream().filter(role->{var binding=MapSiteAssignments.bindings(server).get(role.id());return binding!=null&&binding.siteId().equals(id);}).count();}
    private static List<Entry> blockEntries(MinecraftServer server) {
        var snapshot=ManagedBlocks.snapshot(server);
        var anchors=sites(server).values().stream().filter(AuthoringSite.Anchor.class::isInstance).map(AuthoringSite.Anchor.class::cast).toList();
        var managedPositions=new HashSet<String>();var result=new ArrayList<Entry>();
        for(var instance:snapshot.instances()) {
            String position=sitePosition(instance.dimension(),instance.position());managedPositions.add(position);
            var aliases=manualAliases(anchors,instance);String alias=aliases.size()==1?aliases.getFirst().id():"";
            String description=instance.dimension()+" · "+coordinates(instance.position())+" · "+instance.status()+" · "+instance.actualBlock()+(aliases.isEmpty()?"":aliases.size()==1?" · Manual reference: "+alias:" · Manual references: "+aliases.size());
            result.add(entry("managed:"+instance.id(),instance.label(),description,"MANAGED",alias,instance.revision()));
        }
        for(var anchor:anchors)if(!managedPositions.contains(sitePosition(anchor.dimension(),anchor.position())))result.add(entry("manual:"+anchor.id(),anchor.id(),describe(anchor)+" · Manual reference","MANUAL",anchor.id(),anchor.revision()));
        result.sort(Comparator.comparing(Entry::label).thenComparing(Entry::id));return result;
    }
    private static String sitePosition(String dimension,BlockPosition position){return dimension+":"+position.x()+":"+position.y()+":"+position.z();}
    private static ManagedBlockInstanceView managedInstance(MinecraftServer server,String id) {
        if(!id.startsWith("managed:"))throw new IllegalArgumentException("Choose a managed block site.");
        UUID uuid;try{uuid=UUID.fromString(id.substring("managed:".length()));}catch(IllegalArgumentException e){throw new IllegalArgumentException("Choose a managed block site.");}
        return ManagedBlocks.snapshot(server).instances().stream().filter(instance->instance.id().equals(uuid)).findFirst().orElseThrow(()->new IllegalArgumentException("That managed block site is no longer available."));
    }
    private static String managedTypeLabel(MinecraftServer server,String id) {
        if(!id.startsWith("limit:"))throw new IllegalArgumentException("Choose a managed block type.");
        String typeId=id.substring("limit:".length());
        return ManagedBlocks.snapshot(server).types().stream().filter(type->type.typeId().equals(typeId)).map(ManagedBlockTypeView::label).findFirst().orElseThrow(()->new IllegalArgumentException("That managed block type is no longer available."));
    }
    private static List<AuthoringSite.Anchor> manualAliases(MinecraftServer server,ManagedBlockInstanceView instance){return manualAliases(sites(server).values().stream().filter(AuthoringSite.Anchor.class::isInstance).map(AuthoringSite.Anchor.class::cast).toList(),instance);}
    private static List<AuthoringSite.Anchor> manualAliases(List<AuthoringSite.Anchor> anchors,ManagedBlockInstanceView instance){String position=sitePosition(instance.dimension(),instance.position());return anchors.stream().filter(anchor->sitePosition(anchor.dimension(),anchor.position()).equals(position)).sorted(Comparator.comparing(AuthoringSite.Anchor::id)).toList();}
    private static String manualSiteId(MinecraftServer server,String id) {
        if(id.startsWith("manual:"))return id.substring("manual:".length());
        if(!id.startsWith("managed:"))return id;
        var aliases=manualAliases(server,managedInstance(server,id));
        if(aliases.isEmpty())return id;
        if(aliases.size()>1)throw new IllegalStateException("Choose a specific manual reference first.");
        return aliases.getFirst().id();
    }
    private static void managedDetail(ServerCommandSource source,MinecraftServer server,Context context,String id,List<Fact> facts,List<Control> controls,boolean canEdit,String editReason) {
        var instance=managedInstance(server,id);var type=ManagedBlocks.snapshot(server).types().stream().filter(candidate->candidate.typeId().equals(instance.typeId())).findFirst().orElse(null);
        facts.add(new Fact("Status",instance.status().name()));facts.add(new Fact("Block",instance.actualBlock()));facts.add(new Fact("Location",instance.dimension()+" · "+coordinates(instance.position())));
        if(type!=null)facts.add(new Fact("Capacity",type.count()+" / "+type.limit()+" - "+limitStatus(type)));
        for(var action:ManagedBlockSetup.choices(source,instance.id())) {
            facts.add(new Fact(action.label(),action.refusal().isBlank()?action.description():action.refusal()));
            controls.add(control(Action.MANAGED_SETUP_REVIEW,action.label(),canEdit&&action.refusal().isBlank(),action.refusal().isBlank()?editReason:action.refusal(),false,action.id()));
        }
        var aliases=manualAliases(server,instance);
        controls.add(control(Action.MANAGED_SHOW,"Show block site",true,"",false,""));
        if(aliases.size()==1) {
            facts.add(new Fact("Manual reference",aliases.getFirst().id()));
            controls.add(control(Action.BLOCK_UPDATE,"Replace manual reference",canEdit,editReason,true,""));
            controls.add(control(Action.SITE_DELETE,"Delete manual reference",canEdit,editReason,true,""));
        } else if(aliases.size()>1) {
            facts.add(new Fact("Manual references",Integer.toString(aliases.size())));
            controls.add(control(Action.MANUAL_REFERENCES,"Manual references…",true,"",false,"MANUAL_REFERENCE"));
        }
    }
    private static void managedLimitDetail(MinecraftServer server,Context context,String id,List<Fact> facts,List<Control> controls,boolean canEdit,String editReason) {
        String typeId=id.substring("limit:".length());var snapshot=ManagedBlocks.snapshot(server);var type=snapshot.types().stream().filter(candidate->candidate.typeId().equals(typeId)).findFirst().orElseThrow(()->new IllegalArgumentException("That managed block type is no longer available."));
        context.managedPolicyRevision=snapshot.policyRevision();
        facts.add(new Fact("Registered block",type.blockId()));facts.add(new Fact("Current blocks",Integer.toString(type.count())));facts.add(new Fact("Limit",type.fixed()?"Fixed at "+type.limit():Integer.toString(type.limit())));facts.add(new Fact("Capacity",limitStatus(type)));
        if(!type.fixed())controls.add(control(Action.BLOCK_LIMIT_SET,"Set limit…",canEdit&&snapshot.ready(),snapshot.ready()?editReason:shortText(snapshot.problem(),512),true,"INTEGER"));
        controls.add(control(Action.BLOCK_LIMITS,"Choose block type…",true,"",false,"BLOCK_LIMIT_TYPE"));
        controls.add(control(Action.REFRESH,"Back to game setup",true,"",false,"GAME_SETUP"));
    }
    private static String limitStatus(ManagedBlockTypeView type) { return type.overLimit()?"Over limit":type.count()>=type.limit()?"Limit reached":"Available"; }
    private static boolean lookedAtManagedBlock(ServerPlayerEntity player) {
        var world=player.getEntityWorld();var start=player.getEyePos();var end=start.add(player.getRotationVec(1).multiply(6));
        for(int sample=0;sample<=24;sample++){BlockPos position=BlockPos.ofFloored(start.lerp(end,sample/24.0));if(!world.getChunkManager().isChunkLoaded(position.getX()>>4,position.getZ()>>4))return false;}
        HitResult hit=world.raycast(new RaycastContext(start,end,RaycastContext.ShapeType.OUTLINE,RaycastContext.FluidHandling.NONE,player));
        if(!(hit instanceof BlockHitResult block)||hit.getType()!=HitResult.Type.BLOCK)return false;
        return ManagedBlocks.isManagedBlock(Registries.BLOCK.getId(world.getBlockState(block.getBlockPos()).getBlock()).toString());
    }
    private static String nonRegionReferences(MinecraftServer server,String id){var refs=new ArrayList<String>();refs.addAll(newReferences(server,id));SpawnAuthoring.service(server).state().bindings().values().stream().filter(binding->binding.locationId().equals(id)).forEach(binding->refs.add("Player destination: "+binding.purpose()));var play=PlayRuntime.available(server);if(play!=null)play.bindings().values().stream().filter(binding->binding.regionId().equals(id)).forEach(binding->refs.add("Event: "+binding.id()));return refs.isEmpty()?"None":summary(refs,4096);}
    private static String summary(List<String> values,int max){StringBuilder result=new StringBuilder();for(int index=0;index<values.size();index++){String next=result.isEmpty()?values.get(index):"; "+values.get(index);if(result.length()+next.length()>max){String suffix="; and "+(values.size()-index)+" more";return shortText(result.toString(),Math.max(0,max-suffix.length()))+suffix;}result.append(next);}return result.toString();}
    private static String targetKey(ServerPlayerEntity player) {
        try{var pos=ChestAuthoring.target(player.getCommandSource());return pos.toShortString()+":"+player.getEntityWorld().getBlockState(pos);}
        catch(IllegalArgumentException|IllegalStateException exception){return "";}
    }
    private static Map<String,AuthoringSite> sites(MinecraftServer server){return AuthoringRuntime.get(server).service().state().sites();}
    private static List<String> newReferences(MinecraftServer server,String id){List<String> refs=new ArrayList<>();AreaChanges.catalog(server).areas().values().stream().filter(a->a.bounds().regionId().equals(id)).forEach(a->refs.add("Area change: "+a.name()+(AreaChanges.stale(server,a)?" (stale)":"")));Departures.state(server).definitions().values().stream().filter(d->d.boardingRegion().filter(r->r.id().equals(id)).isPresent()||d.exactBlockAnchor().filter(r->r.id().equals(id)).isPresent()).forEach(d->refs.add("Departure: "+d.name()));PlayerRoles.definitions(server).values().stream().filter(r->r.starting()!=null&&r.starting().locationId().equals(id)||r.respawn()!=null&&r.respawn().locationId().equals(id)).forEach(r->refs.add("Player role: "+r.name()));return refs;}
    private static String references(MinecraftServer server,String id) {
        var refs=new ArrayList<String>();refs.addAll(newReferences(server,id));MapSiteAssignments.bindings(server).values().stream().filter(b->b.siteId().equals(id)).forEach(b->refs.add("Setup: "+b.requirementId()));
        SpawnAuthoring.service(server).state().bindings().values().stream().filter(b->b.locationId().equals(id)).forEach(b->refs.add("Player destination: "+b.purpose()));
        var play=PlayRuntime.available(server);if(play!=null)play.bindings().values().stream().filter(b->b.regionId().equals(id)).forEach(b->refs.add("Event: "+b.id()));
        return shortText(refs.isEmpty()?"No current references":String.join("; ",refs),2048);
    }
    private static String destination(MinecraftServer server,String purpose){var binding=SpawnAuthoring.service(server).state().bindings().get(purpose);return binding==null?"Unavailable destination (configure again)":binding.locationId()+" · saved revision "+binding.locationRevision();}
    private static ChestBinding chest(MinecraftServer server,String id){var b=ChestAuthoring.service(server).state().bindings().get(id);if(b==null||!b.typed())throw new IllegalArgumentException("Choose a saved managed chest.");return b;}
    private static ObservationCatalog.Definition cue(String id){if(!id.startsWith("cue:"))throw new IllegalArgumentException("Choose a message/sound event.");return ChronicleCore.observations().get(raw(id)).orElseThrow(()->new IllegalArgumentException("The event definition is unavailable."));}
    private static CampaignEvent gameEvent(String id){if(!id.startsWith("action:"))throw new IllegalArgumentException("Choose a game-state action.");return ChronicleCore.events().get(raw(id)).orElseThrow(()->new IllegalArgumentException("The game action is unavailable."));}
    private static String raw(String id){int colon=id.indexOf(':');if(colon<0)throw new IllegalArgumentException("Choose a registered event or condition.");return id.substring(colon+1);}
    private static Entry siteEntry(AuthoringSite s){String kind=s instanceof AuthoringSite.Region?"REGION":s instanceof AuthoringSite.Location?"POINT":"BLOCK";return entry(s.id(),s.id(),describe(s),kind,s.id(),s.revision());}
    private static String describe(AuthoringSite site) {
        if(site instanceof AuthoringSite.Region r)return r.dimension()+" · "+coordinates(r.min())+" to "+coordinates(r.max());
        if(site instanceof AuthoringSite.Location p)return String.format(Locale.ROOT,"%s · %.2f %.2f %.2f · facing %.1f / %.1f",p.dimension(),p.x(),p.y(),p.z(),p.yaw(),p.pitch());
        var b=(AuthoringSite.Anchor)site;return b.dimension()+" · "+coordinates(b.position())+" · "+b.expectedBlock();
    }
    private static String coordinates(BlockPosition p){return p==null?"Not selected":p.x()+" "+p.y()+" "+p.z();}
    private static Entry entry(String id,String label,String description,String kind,String reference,long revision){return new Entry(id,shortText(label,160),shortText(description,2048),kind,reference,revision);}
    private static Control control(Action action,String label,boolean enabled,String reason,boolean confirm,String input){return new Control(action,label,enabled,enabled?"":reason,confirm,input);}
    private static void editor(ServerPlayerEntity player){if(RuntimeHolds.reason(player.getEntityWorld().getServer())!=null)throw new IllegalStateException("Finish pending operations first.");if(!player.getCommandSource().hasPermissionLevel(2)||!AuthoringRuntime.isAuthor(player)||!AuthoringRuntime.editable(player.getEntityWorld().getServer()))throw new IllegalStateException("Pause or stop play, then enable Editing. Operator permission is required.");}
    private static void deathRuleEditor(ServerPlayerEntity player,Context c){editor(player);if(c.page!=Page.DEATH||!CoreMenuFilters.DEATH_RULES.equals(c.filter)||!DeathRuntime.ready(player.getEntityWorld().getServer()))throw new IllegalStateException("Choose Death → Rules.");}
    private static boolean held(MinecraftServer server){return RuntimeHolds.reason(server)!=null;}
    private static String quote(String value){return StringArgumentType.escapeIfRequired(value);}
    private static String shortText(String value,int max){return value==null?"":value.substring(0,Math.min(value.length(),max));}
    private static String command(ServerCommandSource source,String command) throws Exception {
        var feedback=new ArrayList<String>();
        var output=new CommandOutput(){@Override public void sendMessage(Text text){if(feedback.size()<8)feedback.add(shortText(text.getString(),512));}@Override public boolean shouldReceiveFeedback(){return true;}@Override public boolean shouldTrackOutput(){return true;}@Override public boolean shouldBroadcastConsoleToOps(){return false;}};
        int result=source.getServer().getCommandManager().getDispatcher().execute(command,source.withOutput(output));String message=String.join("\n",feedback);if(result<=0)throw new IllegalStateException(message.isBlank()?"The action was refused; check its requirements.":message);return message.isBlank()?"Action completed.":message;
    }
    private record PlayControls(Set<UUID> participants,Map<String,PlayState.Binding> bindings,Map<String,PlayState.Delivery> deliveries,Map<String,EventConfiguration> events,Map<String,EventExecution> executions,long progressionRevision) { }
    private record Frame(boolean gm,Object campaign,Object sites,Object encounters,Object chests,Object spawns,Object loot,Object books,Object bookDelivery,Object automatic,Object roles,Object areas,Object departures,Object play,Object assignmentRevision,Object managedRevision,Object toolRevisions,String dimension,boolean editing,boolean building,String hold,List<UUID> online,List<UUID> eligible,Object selection,Object draft,String target) { }
    private record Navigation(Page page,String selected,int index,String filter) { }
    private static final class Context {
        String accessRegion="";Map<String,Long> accessPoints=Map.of();
        Navigation navigation=new Navigation(Page.SESSION,"",0,"POINT");
        long token,window,reviewTime,managedPolicyRevision;int requests,index;Page page=Page.SESSION;String filter="POINT",selected="",reviewId="",keepBook="",keepTable="";Frame frame,reviewFrame;
        PlayRuntime.Preview observation;EventRuntime.Review eventReview;EventConfiguration expectedEvent;EventEditorForm eventEditor;EncounterEditorForm encounterEditor;DeathEditorForm deathEditor;String eventSelection="";LootType expectedLoot;BookDefinition expectedBook,giveDefinition;Picker picker;ScenarioContentRuntime.Pinned scenarioPinned;ScenarioResult scenarioResult;
        String giveBook="",giveTarget="";long giveAt;
        io.github.chronicle.core.progression.SourceLedger.Receipt sourceReview;String sourceReviewEvent="";long sourceReviewAt;
        Encounters.Review encounterReview;String encounterReviewEvent="";long encounterReviewAt;
        boolean visible,roleCreating,departureCreating;io.github.chronicle.core.departures.DepartureDefinition departureDraft;io.github.chronicle.core.roles.PlayerRole roleDraft,expectedRole;String pendingRole="",roleTarget="";Frame roleReview;long roleReviewAt;
    }
}
