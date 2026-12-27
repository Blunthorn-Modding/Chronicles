package io.github.chronicle.core.server;

import io.github.chronicle.core.managed.*;
import net.minecraft.registry.Registries;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import java.util.*;

/** Optional companion setup actions on physical managed sites. No implicit placement or discovery mutations. */
public final class ManagedBlockSetup {
    /** Authority is an immutable companion value compared again immediately before execution. */
    public record Assessment(Object authority, String description, String refusal) {
        public Assessment {
            Objects.requireNonNull(authority);
            if(description==null||description.length()>2048||refusal==null||refusal.length()>512)throw new IllegalArgumentException("Invalid block setup assessment");
        }
    }
    public interface Handler {
        Assessment inspect(ServerCommandSource source, ManagedBlockInstanceView site);
        String execute(ServerCommandSource source, ManagedBlockInstanceView site) throws Exception;
    }
    public record Definition(String typeId,String id,String label,Handler handler) {
        public Definition {
            if(typeId==null||!typeId.matches("[a-z0-9_.-]+:[a-z0-9_./-]+")||id==null||id.length()>32||!id.matches("[a-z0-9_.-]+:[a-z0-9_./-]+")||label==null||label.isBlank()||label.length()>96)
                throw new IllegalArgumentException("Invalid managed setup action");
            Objects.requireNonNull(handler);
        }
    }
    public record Choice(String id,String label,String description,String refusal) { }
    private record Evidence(ManagedBlockInstanceView site,long ledger,long policy,Object authority) { }
    private static final Map<String,Definition> ACTIONS=new LinkedHashMap<>();
    private static final Map<MinecraftServer,ManagedSetupReviews<Evidence>> REVIEWS=new IdentityHashMap<>();
    private static boolean frozen;
    private ManagedBlockSetup() { }
    public static void register(Definition definition) {
        if(frozen)throw new IllegalStateException("Managed setup registration is frozen");
        if(ACTIONS.size()>=16)throw new IllegalStateException("At most sixteen managed setup actions are supported");
        if(ACTIONS.putIfAbsent(definition.id(),definition)!=null)throw new IllegalArgumentException("Duplicate managed setup action: "+definition.id());
    }
    public static void freeze(){frozen=true;}
    public static void stop(MinecraftServer server){REVIEWS.remove(server);}
    public static void discard(ServerCommandSource source){if(source.getPlayer()!=null){var reviews=REVIEWS.get(source.getServer());if(reviews!=null)reviews.discard(source.getPlayer().getUuid());}}
    public static List<Choice> choices(ServerCommandSource source,UUID target) {
        requireOperator(source);
        var snapshot=ManagedBlocks.snapshot(source.getServer());
        var site=site(snapshot,target);var choices=new ArrayList<Choice>();
        for(var action:ACTIONS.values())if(action.typeId().equals(site.typeId())) {
            try {
                validatePhysical(source,snapshot,site);
                var assessment=action.handler().inspect(source,site);
                choices.add(new Choice(action.id(),action.label(),assessment.description(),assessment.refusal()));
            } catch(RuntimeException error) { choices.add(new Choice(action.id(),action.label(),"",message(error))); }
        }
        return List.copyOf(choices);
    }
    public static String review(ServerCommandSource source,UUID target,String actionId) {
        discard(source);requireEditor(source);
        var action=action(actionId);var evidence=evidence(source,target,action);
        var assessment=action.handler().inspect(source,evidence.site());
        if(!assessment.refusal().isBlank())throw new IllegalStateException(assessment.refusal());
        reviews(source.getServer()).put(source.getPlayer().getUuid(),target,actionId,evidence);
        return action.label()+" at "+evidence.site().dimension()+" "+evidence.site().position()+". "+assessment.description()+" Confirm within 30 seconds; no setup changed yet.";
    }
    public static String confirm(ServerCommandSource source,UUID expectedTarget)throws Exception {
        requireOperator(source);
        if(source.getPlayer()==null)throw new IllegalStateException("Block setup requires a player.");
        var review=reviews(source.getServer()).take(source.getPlayer().getUuid());
        requireEditor(source);
        if(expectedTarget!=null&&!expectedTarget.equals(review.target()))throw new IllegalStateException("Select and review this exact block again.");
        var action=action(review.action());var current=evidence(source,review.target(),action);
        if(!review.evidence().equals(current))throw new IllegalStateException("The block or its setup authority changed; review it again.");
        return Objects.requireNonNullElse(action.handler().execute(source,current.site()),"Block setup saved.");
    }
    public static UUID lookedAt(ServerCommandSource source) {
        requireOperator(source);
        var pos=AuthoringCommands.target(source);var dimension=source.getWorld().getRegistryKey().getValue().toString();
        return ManagedBlocks.snapshot(source.getServer()).instances().stream().filter(site->site.dimension().equals(dimension)
                &&site.position().x()==pos.getX()&&site.position().y()==pos.getY()&&site.position().z()==pos.getZ())
                .map(ManagedBlockInstanceView::id).findFirst().orElseThrow(()->new IllegalStateException("Look at a registered managed block; wait for its loaded discovery scan if it was just created."));
    }
    private static Evidence evidence(ServerCommandSource source,UUID target,Definition action) {
        var snapshot=ManagedBlocks.snapshot(source.getServer());var site=site(snapshot,target);
        validatePhysical(source,snapshot,site);
        if(!site.typeId().equals(action.typeId()))throw new IllegalArgumentException("This action belongs to a different block type.");
        var assessment=action.handler().inspect(source,site);
        if(!assessment.refusal().isBlank())throw new IllegalStateException(assessment.refusal());
        return new Evidence(site,snapshot.instanceRevision(),snapshot.policyRevision(),assessment.authority());
    }
    private static void validatePhysical(ServerCommandSource source,ManagedBlockSnapshot snapshot,ManagedBlockInstanceView site) {
        if(!snapshot.ready())throw new IllegalStateException(snapshot.problem().isBlank()?"Wait for managed block verification to finish.":snapshot.problem());
        if(source.getPlayer()==null||!source.getWorld().getRegistryKey().equals(source.getPlayer().getCommandSource().getWorld().getRegistryKey()))throw new IllegalStateException("Use your actual dimension for block setup.");
        if(!site.dimension().equals(source.getWorld().getRegistryKey().getValue().toString()))throw new IllegalStateException("Visit this block's dimension before reviewing setup.");
        var world=source.getServer().getWorld(RegistryKey.of(RegistryKeys.WORLD,Identifier.of(site.dimension())));
        var pos=new BlockPos(site.position().x(),site.position().y(),site.position().z());
        var chunk=world==null?null:world.getChunkManager().getWorldChunk(pos.getX()>>4,pos.getZ()>>4);
        if(chunk==null||site.status()!=ManagedBlockStatus.PRESENT)throw new IllegalStateException("Visit this block and wait for loaded verification; it is missing, changed or unloaded.");
        if(!Registries.BLOCK.getId(chunk.getBlockState(pos).getBlock()).toString().equals(site.expectedBlock()))throw new IllegalStateException("The physical block changed; review its current site again.");
    }
    private static ManagedBlockInstanceView site(ManagedBlockSnapshot snapshot,UUID id){return snapshot.instances().stream().filter(site->site.id().equals(id)).findFirst().orElseThrow(()->new IllegalStateException("The managed block site is missing."));}
    private static Definition action(String id){var action=ACTIONS.get(id);if(action==null)throw new IllegalArgumentException("Choose a registered block setup action.");return action;}
    private static ManagedSetupReviews<Evidence> reviews(MinecraftServer server){return REVIEWS.computeIfAbsent(server,s->new ManagedSetupReviews<>(System::nanoTime));}
    private static void requireOperator(ServerCommandSource source){if(!source.getServer().isOnThread()||!source.hasPermissionLevel(2))throw new IllegalStateException("Block setup requires server-thread operator permission level 2.");}
    private static void requireEditor(ServerCommandSource source){requireOperator(source);if(source.getPlayer()==null||!AuthoringRuntime.isAuthor(source.getPlayer())||!AuthoringRuntime.editable(source.getServer()))throw new IllegalStateException("Enable non-active operator Editing before changing block setup.");if(RuntimeHolds.reason(source.getServer())!=null)throw new IllegalStateException("Finish pending operations before changing block setup.");}
    private static String message(Exception error){String value=Objects.requireNonNullElse(error.getMessage(),"Block setup is unavailable.");return value.substring(0,Math.min(value.length(),512));}
}
