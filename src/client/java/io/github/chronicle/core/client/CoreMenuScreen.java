package io.github.chronicle.core.client;

import com.google.gson.Gson;
import io.github.chronicle.core.books.BookChance;
import io.github.chronicle.core.books.BookDefinition;
import io.github.chronicle.core.loot.LootEntry;
import io.github.chronicle.core.loot.LootTableDraftJson;
import io.github.chronicle.core.loot.LootType;
import io.github.chronicle.core.menu.CoreMenuLayout;
import io.github.chronicle.core.menu.CoreMenuFilters;
import io.github.chronicle.core.menu.CoreMenuPresentation;
import io.github.chronicle.core.menu.CoreMenuModel.Action;
import io.github.chronicle.core.menu.CoreMenuModel.BlockLimitType;
import io.github.chronicle.core.menu.CoreMenuModel.BlockLimitsForm;
import io.github.chronicle.core.menu.CoreMenuModel.Control;
import io.github.chronicle.core.menu.CoreMenuModel.Detail;
import io.github.chronicle.core.menu.CoreMenuModel.Entry;
import io.github.chronicle.core.menu.CoreMenuModel.EventForm;
import io.github.chronicle.core.menu.EventEditorForm;
import io.github.chronicle.core.menu.EncounterEditorForm;
import io.github.chronicle.core.menu.DeathEditorForm;
import io.github.chronicle.core.menu.CoreMenuModel.Page;
import io.github.chronicle.core.menu.CoreMenuModel.Picker;
import io.github.chronicle.core.menu.CoreMenuModel.RegionForm;
import io.github.chronicle.core.menu.CoreMenuModel.RoleAssignmentForm;
import io.github.chronicle.core.menu.CoreMenuModel.RoleForm;
import io.github.chronicle.core.menu.CoreMenuModel.AreaForm;
import io.github.chronicle.core.menu.CoreMenuModel.DepartureForm;
import io.github.chronicle.core.menu.CoreMenuModel.View;
import io.github.chronicle.core.network.CoreMenuPayloads;
import io.github.chronicle.core.play.ObservationConfiguration;
import io.github.chronicle.core.play.PlayState;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.input.KeyInput;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Native presentation for the bounded Core menu protocol. It stores only unfinished form drafts;
 * selection, permissions and all mutations remain server-authoritative.
 */
public final class CoreMenuScreen extends Screen {
    private static final Identifier POPUP = Identifier.ofVanilla("popup/background");
    private static final int RESPONSE_TIMEOUT = 20 * 10;
    private static final int REFRESH_TICKS = 20 * 2;
    private static final int MAIN_NAVIGATION_COUNT = 4;
    private static final Page[] NAVIGATION = {Page.SESSION, Page.PLAYERS, Page.DEATH, Page.EVENTS, Page.CHESTS,
            Page.LOOT_TABLES, Page.BOOKS_LORE, Page.REGIONS, Page.LOCATIONS, Page.PLAYER_ROLES,
            Page.ENCOUNTER_GROUPS,Page.FLAGS, Page.SETUP};
    private static final String[] NAVIGATION_LABELS = {"Session", "Players", "Death", "Events", "Chests",
            "Loot Tables", "Books & Lore", "Regions", "Locations", "Player Roles", "Encounter groups", "Flags", "Game setup"};

    private View state;
    private boolean pending;
    private boolean refreshPending;
    private Action requestedAction;
    private int pendingTicks;
    private int idleTicks;
    private int listOffset;
    /** Scrolls only the Advanced tab group so Session/Players/Events never disappear. */
    private int advancedNavOffset;
    private Page advancedNavPage;
    private int actionOffset;
    private int factOffset;
    private boolean detailOnCompact;
    private boolean debug;
    private String selected = "";
    private String locationFilter = "";
    private String eventFilter = CoreMenuFilters.GAME_EVENTS;
    private record EventNavigation(String selected, int index) { }
    private final Map<String, EventNavigation> eventSelections = new java.util.HashMap<>();
    private final Map<Page, String> pageSelections = new java.util.EnumMap<>(Page.class);
    private final Map<String, String> locationSelections = new java.util.HashMap<>();
    private String notice = "";
    private String eventPreview = "";
    private Confirmation confirmation;
    private PendingPicker pickerAction;
    private CatalogSession catalogSession;
    private String pickerSearch = "";
    private String promptDraft = "";
    private TextFieldWidget textInput;
    private TextFieldWidget pickerSearchInput;
    private int detailScroll, detailContentHeight, detailX, detailY, detailWidth, detailHeight;
    private boolean layingOutDetail;
    private int clipTop, clipBottom;
    private TextFieldWidget eventSeconds, lootRefill;
    private TextFieldWidget lootChance, lootMin, lootMax;
    private String eventMode = "MANUAL", eventRegion = "", eventFlag = "", eventSecondsDraft = "0";
    private String regionFirst = "", regionSecond = "";
    private LootType lootDraft, lootBase;
    private boolean lootDraftStale;
    private final Map<String,LootHandoff> lootHandoffs = new java.util.HashMap<>();
    private record LootHandoff(LootType draft,LootType base,int entry,int book,int entryOffset,int bookOffset,
                               boolean booksTab,String refill,String validation,Map<Integer,String[]> items,Map<Integer,String> books) { }

    private int lootEntry = -1;
    private int lootEntryOffset;
    private int lootBook = -1;
    private int lootBookOffset;
    private boolean lootBooksTab;
    private String refillMinutesDraft = "0", lootValidation = "";
    private final Map<Integer, String[]> lootInputDrafts = new java.util.HashMap<>();
    private final Map<Integer, String> loreChanceDrafts = new java.util.HashMap<>();
    private final Map<String, io.github.chronicle.core.menu.CoreMenuModel.BookSummary> bookSummaries = new java.util.HashMap<>();
    private final Map<String, ButtonWidget> buttons = new LinkedHashMap<>();
    private final List<RenderLine> renderLines = new ArrayList<>();
    private CoreMenuLayout.Layout layout;
    private LimitDialogStage limitDialogStage = LimitDialogStage.NONE;
    private String limitDraft = "";
    private long limitPolicyRevision = -1;
    private int limitChooserOffset;
    private BoundsProbe limitDialogBounds;
    private TextFieldWidget limitValueInput;
    private ButtonWidget limitSaveButton;
    private View limitBackdrop;
    private boolean limitCloseRequested;
    private String limitServerProblem = "";
    private LootTableCreateScreen failedLootCreator;
    private FlagCreateScreen failedFlagCreator;
    private BookEditorScreen failedBookEditor;
    private long failedBookToken;
    private PlayerRoleEditorScreen failedRoleEditor;
    private long failedRoleToken;
    private DepartureEditorScreen failedDepartureEditor;
    /** Kept only while this exact child has an in-flight editor request. */
    private EventEditorScreen pendingEventEditor;
    private EncounterEditorScreen pendingEncounterEditor;
    private DeathRuleEditorScreen pendingDeathRuleEditor;
    private ScenarioContentScreen pendingScenarioScreen;
    private String areaReviewState = "";
    /** A companion can close while its launch acknowledgement is still in flight. */
    private boolean returnFromCompanionPending;
    private String companionRegionPending = "";

    public CoreMenuScreen(View initial) {
        super(Text.literal("Chronicle"));
        state = initial;
        selected = initial.selected();
        notice = initial.message();
        debug = EditorMenuPreferences.debug();
        loadForms(initial.detail());
        rememberEventNavigation();
        CoreMenuClient.restore(this);
    }

    record NavigationSnapshot(Page page,String selected,String filter,int index,int listOffset,int detailScroll,
                              int advancedOffset,boolean detailPane,String eventFilter,Map<String,EventNavigation> events) { }
    NavigationSnapshot navigationSnapshot(){rememberEventNavigation();return new NavigationSnapshot(state.page(),state.selected(),state.filter(),state.index(),listOffset,detailScroll,advancedNavOffset,detailOnCompact,eventFilter,Map.copyOf(eventSelections));}
    void restoreNavigation(NavigationSnapshot saved){
        pageSelections.put(state.page(),state.selected());if(state.page()==Page.LOCATIONS){locationFilter=state.filter();locationSelections.put(state.filter(),state.selected());}
        eventSelections.putAll(saved.events());eventFilter=saved.eventFilter();
        rememberEventNavigation();
        if(state.page()==saved.page()&&state.selected().equals(saved.selected())&&state.filter().equals(saved.filter())&&state.index()==saved.index()){
            listOffset=saved.listOffset();detailScroll=saved.detailScroll();advancedNavOffset=saved.advancedOffset();advancedNavPage=state.page();detailOnCompact=saved.detailPane();
        }
    }

    public View state() { return state; }
    public boolean pending() { return pending; }

    /**
     * Restores this menu after a companion-owned Game setup child closes.
     * This deliberately does not call {@link #close()}, so it cannot send a
     * CLOSE action and cause a later authoritative response to reopen a menu
     * the operator has already dismissed.
     */
    public void returnFromCompanion() {
        client.setScreen(this);
        if (pending) { returnFromCompanionPending = true; return; }
        refreshGameSetupAfterCompanion();
    }

    /** Opens the selected Core Region detail from a companion setup screen. */
    public void openRegion(String regionId) {
        if (regionId == null || regionId.isBlank()) {
            notice = "Choose an existing Region first.";
            return;
        }
        client.setScreen(this);
        detailOnCompact = true;
        selected = regionId;
        pageSelections.put(Page.REGIONS, regionId);
        listOffset = detailScroll = 0;
        if (pending) { companionRegionPending = regionId; return; }
        request(Action.OPEN, Page.REGIONS, regionId, "", 0, "", "", false);
    }
    /** Native-smoke hook for presentation-only fact visibility. */
    public List<String> debugVisibleFactLabelsForTest() {
        if (state.detail() == null) return List.of();
        return state.detail().facts().stream().filter(fact -> CoreMenuPresentation.showFact(fact, debug))
                .map(fact -> fact.label()).toList();
    }
    /** Native-smoke hook for the shared framed popup content bounds. */
    public BoundsProbe contentBoundsForTest() {
        CoreMenuLayout.Bounds content = activeLayout().content();
        return new BoundsProbe(content.x(), content.y(), content.width(), content.height());
    }
    /** Native-smoke hook for every visible native child, including text fields. */
    public List<WidgetBounds> visibleWidgetBoundsForTest() {
        return children().stream()
                .filter(child -> child instanceof net.minecraft.client.gui.widget.ClickableWidget widget && widget.visible)
                .map(child -> (net.minecraft.client.gui.widget.ClickableWidget) child)
                .map(widget -> new WidgetBounds(widget.getMessage().getString(), widget.getX(), widget.getY(), widget.getWidth(), widget.getHeight()))
                .toList();
    }
    /** Native-smoke hook for the stable header controls. */
    public HeaderBoundsForTest headerBoundsForTest() {
        return new HeaderBoundsForTest(boundsFor("Refresh"), boundsFor(debugLabel()),
                state.operator() ? boundsFor(state.editing() ? "Stop editing" : "Enable editing") : null);
    }
    public boolean limitDialogOpenForTest() { return limitDialogStage != LimitDialogStage.NONE; }
    public String limitDialogStageForTest() { return limitDialogStage.name().toLowerCase(Locale.ROOT); }
    public String limitValueForTest() { return limitDraft; }
    public void setLimitValueForTest(String value) { if (limitValueInput == null) throw new IllegalStateException("Block-limit value is not editable."); limitValueInput.setText(value); }
    public boolean limitFieldEnabledForTest() { return limitValueInput != null && limitValueInput.active; }
    public Page limitBackgroundPageForTest() { return limitBackdrop == null ? state.page() : limitBackdrop.page(); }
    public String limitBackgroundSelectedForTest() { return limitBackdrop == null ? state.selected() : limitBackdrop.selected(); }
    public boolean debugForTest() { return debug; }
    public void toggleDebugForTest() { setDebug(!debug); }
    public boolean triggerForTest(String label) {
        ButtonWidget button = buttons.get(label);
        if (button == null || !button.active || !button.visible) return false;
        button.onPress(new net.minecraft.client.input.MouseInput(0, 0));
        return true;
    }
    public void selectForTest(String id) {
        if (limitDialogStage == LimitDialogStage.CHOOSE) {
            BlockLimitType type = limitForm().types().stream().filter(row -> row.typeId().equals(id)).findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("Block-limit type is unavailable: " + id));
            selectLimitType(type);
            return;
        }
        var entries = state.picker() == null ? state.entries() : state.picker().entries();
        Entry entry = entries.stream().filter(e -> e.id().equals(id)).findFirst().orElseThrow(() -> new IllegalArgumentException("Entry is not on this page: " + id));
        chooseEntry(entry);
    }
    public void searchForTest(String value) { if (pickerSearchInput == null) throw new IllegalStateException("Open a picker first."); pickerSearchInput.setText(value); }
    public void scrollDetailForTest(int direction) { mouseScrolled(detailX + detailWidth / 2.0, detailY + detailHeight / 2.0, 0, direction < 0 ? -1 : 1); }
    public boolean hasTextPromptForTest() { return textInput != null; }
    public String textForTest() { if (textInput == null) throw new IllegalStateException("No text prompt is open."); return textInput.getText(); }
    public void textForTest(String value) { if (textInput == null) throw new IllegalStateException("No text prompt is open."); textInput.setText(value); }
    public void setEventSecondsForTest(String value) { if (eventSeconds == null) throw new IllegalStateException("Open an event form first."); eventSeconds.setText(value); }
    public void selectLootEntryForTest(int index) { if (lootDraft == null || index < 0 || index >= lootDraft.entries().size()) throw new IllegalArgumentException("Loot entry is unavailable: " + index); lootEntry = index; lootEntryOffset = Math.max(0, index - 2); clearAndInit(); }
    public void setLootChanceForTest(String value) { if (lootChance == null) throw new IllegalStateException("Select a loot entry first."); lootChance.setText(value); }
    public void setLootMinForTest(String value) { if (lootMin == null) throw new IllegalStateException("Select a loot entry first."); lootMin.setText(value); }
    public void setLootMaxForTest(String value) { if (lootMax == null) throw new IllegalStateException("Select a loot entry first."); lootMax.setText(value); }
    public void setLootRefillForTest(String value) { if (lootRefill == null) throw new IllegalStateException("Open a loot table first."); lootRefill.setText(value); }
    public ButtonProbe probeButtonForTest(String label) {
        ButtonWidget button = buttons.get(label);
        if (button == null) throw new IllegalArgumentException("Button not present: " + label);
        return new ButtonProbe(System.identityHashCode(button), button.active, button.isHovered(), button.isFocused());
    }

    void accept(View updated) {
        if(acceptDismissedCatalog(updated))return;
        String priorDetail = detailId();
        long priorToken = state.token();
        Action receivedFor = requestedAction;
        long priorLimitRevision = state.blockLimits() == null ? -1 : state.blockLimits().policyRevision();
        boolean retainPrompt = textInput != null && pickerAction != null && state.picker() == null
                && updated.picker() == null && (receivedFor == null || receivedFor == Action.REFRESH)
                && state.page() == updated.page() && state.filter().equals(updated.filter())
                && updated.detail() != null && updated.detail().equals(state.detail())
                && state.phase().equals(updated.phase()) && state.session() == updated.session()
                && state.hold().equals(updated.hold())
                && updated.operator() && updated.editing() && updated.editable();
        boolean stableRefresh = refreshPending && updated.sameControls(state);
        boolean preserveDrafts = requestedAction == Action.OPTIONS || (requestedAction == Action.LOOT_SAVE && !updated.success());
        if (updated.detail() != null && updated.detail().id().equals(priorDetail)
                && (updated.detail().loot() != null || updated.detail().event() != null)
                && requestedAction != Action.OPEN && requestedAction != Action.LOOT_RELOAD
                && !(updated.success() && (requestedAction == Action.LOOT_SAVE || requestedAction == Action.EVENT_SAVE))) preserveDrafts = true;
        boolean close = updated.close();
        if (requestedAction == Action.EVENT_PREVIEW && updated.success()) eventPreview = updated.message();
        boolean retainReview = (requestedAction == Action.EVENT_REVIEW || requestedAction == Action.EVENT_SOURCE_REVIEW || requestedAction == Action.PLAYER_MOVE_REVIEW) && updated.success();
        if (retainReview) eventPreview = updated.message();
        if (requestedAction == Action.EVENT_RUN || requestedAction == Action.EVENT_SOURCE_COMPLETE || requestedAction == Action.EVENT_SOURCE_CANCEL || requestedAction == Action.PLAYER_MOVE || !updated.success()) eventPreview = "";
        state = updated;
        rememberEventNavigation();
        pending = false; refreshPending = false; pendingTicks = idleTicks = 0; requestedAction = null;
        if (!updated.selected().isBlank()) selected = updated.selected();
        if (!updated.message().isBlank()) notice = updated.message();
        if (receivedFor == Action.LOOT_SAVE && !updated.success()) notice = notice + " Draft retained; reload before choosing to replace it.";
        if (receivedFor == Action.SCENARIO_CONTENT_OPEN && pendingScenarioScreen != null && updated.success() && updated.scenarioPreview() != null) {
            client.setScreen(new ScenarioContentScreen(this, updated.token(), updated.scenarioProviders(), updated.scenarioPreview(), updated.message()));
            return;
        }
        if (updated.detail() != null && updated.detail().region() != null && updated.page() == Page.REGIONS) detailOnCompact = true;
        if (updated.success() && (receivedFor == Action.POINT_CREATE || receivedFor == Action.BLOCK_CREATE || receivedFor == Action.BLOCK_LIMITS || receivedFor == Action.MANUAL_REFERENCES)) detailOnCompact = true;
        if (receivedFor == Action.FLAG_CREATE) {
            if (!updated.success() && failedFlagCreator != null) {
                var retry = failedFlagCreator; failedFlagCreator = null;
                retry.rejected(blank(updated.message(), "The server rejected this flag."), retry.openingToken() != updated.token());
                client.setScreen(retry);
                return;
            }
            failedFlagCreator = null;
            if (updated.success()) detailOnCompact = true;
        }
        if (receivedFor == Action.LOOT_NEW) {
            if (!updated.success() && failedLootCreator != null) {
                var retry = failedLootCreator; failedLootCreator = null;
                retry.rejected(blank(updated.message(), "The server rejected this loot table."), retry.openingToken() != updated.token());
                client.setScreen(retry);
                return;
            }
            failedLootCreator = null;
            if (updated.success()) detailOnCompact = true;
        }
        if ((receivedFor == Action.EVENT_NEW || receivedFor == Action.EVENT_EDIT || receivedFor == Action.EVENT_TEMPLATE_NEW) && updated.success() && updated.eventEditor() != null) {
            openEventEditor(updated.eventEditor());
            return;
        }
        if((receivedFor==Action.ENCOUNTER_NEW||receivedFor==Action.ENCOUNTER_EDIT)&&updated.success()&&updated.encounterEditor()!=null){openEncounterEditor(updated.encounterEditor());return;}
        if ((receivedFor == Action.DEATH_RULE_NEW || receivedFor == Action.DEATH_RULE_EDIT) && updated.success() && updated.deathEditor() != null) {
            openDeathRuleEditor(updated.deathEditor());
            return;
        }
        if (receivedFor == Action.BOOK_CREATE && updated.success() && updated.detail() != null && updated.detail().book() != null) {
            failedBookEditor = null;
            openBookEditor(updated.detail().book(), BookEditorScreen.Mode.PAGES, false);
            return;
        }
        if (receivedFor == Action.BOOK_KEEP && updated.success() && updated.detail() != null && updated.detail().lore() != null && updated.detail().lore().keep() != null) {
            client.setScreen(new BookKeepScreen(this, updated.detail().lore().keep(), this::sendKeep));
            return;
        }
        if ((receivedFor == Action.BOOK_GIVE_OPEN || receivedFor == Action.BOOK_GIVE_REVIEW) && updated.success()
                && updated.detail() != null && updated.detail().lore() != null && updated.detail().lore().give() != null) {
            client.setScreen(new BookGiveScreen(this, updated.detail().lore().give(), updated.token(), this::sendBookGive));
            return;
        }
        if ((receivedFor == Action.ROLE_NEW || receivedFor == Action.ROLE_EDIT) && updated.success()
                && updated.detail() != null && updated.detail().role() != null) {
            openRoleEditor(updated.detail().role());
            return;
        }
        if ((receivedFor == Action.DEPARTURE_NEW || receivedFor == Action.DEPARTURE_EDIT || receivedFor == Action.DEPARTURE_BIND_LOOK || receivedFor == Action.SITE_SUBTYPE_SET && updated.detail() != null && updated.detail().departure() != null && updated.detail().departure().creating())
                && updated.success() && updated.detail() != null && updated.detail().departure() != null) {
            openDepartureEditor(updated.detail().departure());
            return;
        }
        if ((receivedFor == Action.DEPARTURE_CREATE || receivedFor == Action.DEPARTURE_SAVE) && !updated.success() && failedDepartureEditor != null) {
            DepartureEditorScreen retry = failedDepartureEditor; failedDepartureEditor = null;
            retry.serverRejected(blank(updated.message(), "The server rejected this departure. Correct it and save again."));
            client.setScreen(retry); return;
        }
        if(receivedFor==Action.REGION_ACCESS_POINT_OPEN&&updated.success()&&updated.picker()!=null){
            client.setScreen(new CatalogAddPopup(this,Text.literal("Choose outside Point"),false,new CatalogAddPopup.Owner(){
                boolean first=true;
                public void requestPage(CatalogAddPopup popup,String query,int page){if(first&&query.isBlank()&&page==0){first=false;popup.replacePage(updated.picker());return;}first=false;request(Action.REGION_ACCESS_POINT_OPEN,state.page(),detailId(),"",page,state.filter(),query,false);}
                public String validate(Entry entry,String quantity){return "";}
                public void add(Entry entry,String quantity){client.setScreen(CoreMenuScreen.this);request(Action.REGION_ACCESS_POINT_SET,state.page(),detailId(),entry.id(),state.index(),state.filter(),"",false);}
                public void cancel(){client.setScreen(CoreMenuScreen.this);}
                public void serverUpdated(CatalogAddPopup popup,View value){acceptWhileEditorOpen(value);if(!value.success()){popup.markStale();return;}if(value.picker()!=null&&value.picker().kind().equals("REGION_ACCESS_POINT"))popup.replacePage(value.picker());}
                public void tick(CatalogAddPopup popup){if(pending&&++pendingTicks>=RESPONSE_TIMEOUT){pending=false;requestedAction=null;notice="The server did not respond. Reopen this picker.";popup.markStale();}}
            }));return;
        }
        if (receivedFor == Action.SITE_SUBTYPES_OPEN && updated.success() && updated.picker() != null && updated.picker().kind().equals("SITE_SUBTYPES")) {
            client.setScreen(new SiteSubtypeScreen(this, updated.picker().entries(), selectedTypes -> {
                client.setScreen(this);
                var original = updated.picker().entries().stream().filter(e -> e.kind().startsWith("ASSIGNED")).map(Entry::id).collect(java.util.stream.Collectors.toSet());
                if (updated.detail() != null && updated.detail().area() != null && original.contains("chronicle_core:saved_states") && !selectedTypes.contains("chronicle_core:saved_states")) {
                    var otherOriginal = new java.util.HashSet<>(original); otherOriginal.remove("chronicle_core:saved_states");
                    if (!otherOriginal.equals(selectedTypes)) { notice = "Remove Saved states separately from other subtype changes."; request(Action.REFRESH, state.page(), detailId(), "", state.index(), state.filter(), "", false); return; }
                    AreaForm area = updated.detail().area(); var disabled = new java.util.HashSet<String>();
                    if (!area.startSaved() || area.stale()) disabled.add("start"); if (!area.endSaved() || area.stale()) disabled.add("end");
                    client.setScreen(new AreaStateScreen(this, "Remove Saved states", "Choose whether removal restores Start, End, or leaves the world unchanged.", List.of("start", "end", "unchanged"), choice -> {
                        areaReviewState = choice; request(Action.AREA_DELETE_REVIEW, state.page(), detailId(), choice, state.index(), state.filter(), "", false);
                    }, disabled, () -> request(Action.REFRESH, state.page(), detailId(), "", state.index(), state.filter(), "", false)));
                    return;
                }
                var json = new com.google.gson.JsonObject(); var values = new com.google.gson.JsonArray(); selectedTypes.forEach(values::add); json.add("selected", values);
                request(Action.SITE_SUBTYPE_SET, state.page(), detailId(), json.toString(), state.index(), state.filter(), "", false);
            }, () -> { client.setScreen(this); request(Action.REFRESH, state.page(), detailId(), "", state.index(), state.filter(), "", false); }));
            return;
        }
        if(receivedFor==Action.MANAGED_SETUP_REVIEW&&updated.success()){
            confirmation=new Confirmation("Block setup",updated.message(),updated.token(),
                    ()->request(Action.MANAGED_SETUP_CONFIRM,state.page(),detailId(),"",state.index(),state.filter(),"",false),
                    ()->request(Action.MANAGED_SETUP_CANCEL,state.page(),detailId(),"",state.index(),state.filter(),"",false));
            clearAndInit();return;
        }
        if(receivedFor==Action.REGION_SAVE_REVIEW&&updated.success()){
            confirmation=new Confirmation("Save changed Region bounds",updated.message(),updated.token(),
                    ()->request(Action.REGION_SAVE,state.page(),detailId(),"",state.index(),state.filter(),"",false));
            clearAndInit();return;
        }
        if ((receivedFor == Action.AREA_APPLY_REVIEW || receivedFor == Action.AREA_DELETE_REVIEW || receivedFor == Action.AREA_CAPTURE_REVIEW) && updated.success()) {
            Action finalAction = receivedFor == Action.AREA_CAPTURE_REVIEW ? Action.AREA_CAPTURE : receivedFor == Action.AREA_APPLY_REVIEW ? Action.AREA_APPLY : Action.AREA_DELETE;
            String stateChoice = areaReviewState;
            confirmation = new Confirmation(receivedFor == Action.AREA_CAPTURE_REVIEW ? "Recapture changed Region" : receivedFor == Action.AREA_APPLY_REVIEW ? "Apply reviewed state" : "Remove Saved states",
                    blank(updated.message(), "Review this destructive area operation before confirming."), updated.token(),
                    () -> request(finalAction, state.page(), detailId(), stateChoice, state.index(), state.filter(), "", false));
            clearAndInit(); return;
        }
        if ((receivedFor == Action.ROLE_CHOICE_OPEN || receivedFor == Action.ROLE_ASSIGN_REVIEW) && updated.success()
                && updated.detail() != null && updated.detail().roleAssignment() != null) {
            RoleAssignmentForm form = updated.detail().roleAssignment();
            client.setScreen(new PlayerRoleChoiceScreen(this, form, updated.token(), this::sendRoleChoice));
            return;
        }
        if ((receivedFor == Action.ROLE_CREATE || receivedFor == Action.ROLE_SAVE) && !updated.success() && failedRoleEditor != null) {
            PlayerRoleEditorScreen retry = failedRoleEditor;
            failedRoleEditor = null;
            retry.serverRejected(blank(updated.message(), "The server rejected this player role. Correct it and save again."), failedRoleToken != updated.token());
            client.setScreen(retry);
            return;
        }
        if (receivedFor == Action.ROLE_CREATE || receivedFor == Action.ROLE_SAVE) { failedRoleEditor = null; failedRoleToken = 0; }
        if ((receivedFor == Action.BOOK_CREATE || receivedFor == Action.BOOK_SAVE) && !updated.success() && failedBookEditor != null) {
            BookEditorScreen retry = failedBookEditor;
            failedBookEditor = null;
            retry.serverRejected(blank(updated.message(), "The server rejected this book definition. Correct it and save again."), failedBookToken != updated.token());
            client.setScreen(retry);
            return;
        }
        if (receivedFor == Action.BOOK_CREATE || receivedFor == Action.BOOK_SAVE) { failedBookEditor = null; failedBookToken = 0; }
        boolean changedAuthority = priorToken != updated.token();
        if (changedAuthority) {
            confirmation = null;
            if (!retainReview) eventPreview = "";
        }
        if (limitDialogStage == LimitDialogStage.NONE && receivedFor == Action.REFRESH) limitBackdrop = null;
        if (limitCloseRequested) {
            limitCloseRequested = false;
            pickerAction = null;
            request(Action.REFRESH, Page.SETUP, "limits", "", 0, "", "", false);
            return;
        }
        if(receivedFor==Action.LOOT_RELOAD&&updated.success()&&updated.detail()!=null)lootHandoffs.remove(updated.detail().id());
        if(receivedFor==Action.LOOT_SAVE&&updated.success()&&updated.detail()!=null)lootHandoffs.remove(updated.detail().id());
        updateLimitDialogAfterResponse(receivedFor, priorLimitRevision);
        if (!stableRefresh) {
            if (updated.picker() == null && !retainPrompt) { pickerAction = null; promptDraft = ""; }
            if (updated.detail() != null && !preserveDrafts && (changedAuthority || !updated.detail().id().equals(priorDetail))) loadForms(updated.detail());
            if(updated.detail()!=null&&updated.detail().loot()!=null)restoreLootHandoff(updated.detail().loot());
            clearAndInit();
        }
        continueCompanionNavigation();
        if (close) client.setScreen(null);
    }

    /** Applies an unsolicited refresh while a child editor is visible without rebuilding or closing that child. */
    void acceptWhileEditorOpen(View updated) {
        state = updated;
        rememberEventNavigation();
        pending = false; refreshPending = false; pendingTicks = idleTicks = 0; requestedAction = null;
        if (!updated.selected().isBlank()) selected = updated.selected();
        if (!updated.message().isBlank()) notice = updated.message();
        continueCompanionNavigation();
    }

    private void refreshGameSetupAfterCompanion() {
        detailOnCompact = false;
        request(Action.OPEN, Page.SETUP, state.selected(), "", 0, state.filter(), "", false);
    }

    /** Runs one deferred return/navigation only after the in-flight response refreshed authority. */
    private void continueCompanionNavigation() {
        if (pending) return;
        if (!companionRegionPending.isBlank()) {
            String regionId = companionRegionPending;
            companionRegionPending = "";
            detailOnCompact = true;
            request(Action.OPEN, Page.REGIONS, regionId, "", 0, "", "", false);
            return;
        }
        if (returnFromCompanionPending) {
            returnFromCompanionPending = false;
            refreshGameSetupAfterCompanion();
        }
    }

    void acceptWhileScenarioOpen(ScenarioContentScreen popup, View updated) {
        long priorToken=state.token();
        acceptWhileEditorOpen(updated);
        popup.serverUpdated(updated,priorToken!=updated.token());
    }

    void openScenarioContent(String providerId, ScenarioContentScreen popup) {
        if(pending){popup.rejected("Waiting for the previous server request. Try again shortly.");return;}
        if(providerId==null||providerId.isBlank()||popup.openingToken()!=state.token()){popup.markStale("The menu changed. Close and reopen Scenario content.");return;}
        pendingScenarioScreen=popup;
        request(Action.SCENARIO_CONTENT_OPEN,state.page(),providerId,"",state.index(),state.filter(),"",false);
    }
    void exportScenarioContent(ScenarioContentScreen popup) {
        if(pending){popup.rejected("Waiting for the previous server request. Try again shortly.");return;}
        if(popup.openingToken()!=state.token()){popup.markStale("The menu changed. Review Scenario content again.");return;}
        pendingScenarioScreen=popup;
        request(Action.SCENARIO_CONTENT_EXPORT,state.page(),"","",state.index(),state.filter(),"",false);
    }
    void createScenarioContent(ScenarioContentScreen popup,String id,String title){
        if(pending){popup.rejected("Waiting for the previous server request. Try again shortly.");return;}
        if(popup.openingToken()!=state.token()){popup.markStale("The menu changed. Close and reopen Scenario content.");return;}
        pendingScenarioScreen=popup;request(Action.SCENARIO_CONTENT_CREATE,state.page(),id,title,state.index(),state.filter(),"",false);
    }
    void dismissScenario(ScenarioContentScreen popup) { if(pendingScenarioScreen==popup){pendingScenarioScreen=null;pending=false;requestedAction=null;} }

    /**
     * Receives a reply for the dedicated event editor without treating a successful save as a
     * stale child merely because its authoritative save advanced the menu token.
     */
    void acceptWhileEventEditorOpen(EventEditorScreen editor, View updated) {
        Action receivedFor = requestedAction;
        long priorToken = state.token();
        boolean owned = pendingEventEditor == editor;
        acceptWhileEditorOpen(updated);
        if (!owned) { editor.serverUpdated(updated); return; }
        if (receivedFor == Action.EVENT_CREATE || receivedFor == Action.EVENT_DEFINITION_SAVE) {
            pendingEventEditor = null;
            if (updated.success()) {
                detailOnCompact = true;
                client.setScreen(this);
                clearAndInit();
            } else {
                editor.rejected(blank(updated.message(), "The server rejected this event draft."), priorToken != updated.token());
            }
            return;
        }
        if (receivedFor == Action.EVENT_DRAFT_PREVIEW && !updated.success()) {
            pendingEventEditor = null;
            editor.rejected(blank(updated.message(), "The server could not preview this event."), priorToken != updated.token());
            return;
        }
        if (receivedFor == Action.EVENT_DRAFT_PREVIEW || receivedFor == Action.EVENT_SHOW_BOUNDS) pendingEventEditor = null;
        editor.serverUpdated(updated);
    }

    void acceptWhileEncounterEditorOpen(EncounterEditorScreen editor,View updated){Action received=requestedAction;long prior=state.token();boolean owned=pendingEncounterEditor==editor;acceptWhileEditorOpen(updated);if(!owned){editor.serverUpdated(updated);return;}if(received==Action.ENCOUNTER_CREATE||received==Action.ENCOUNTER_SAVE){pendingEncounterEditor=null;if(updated.success()){detailOnCompact=true;client.setScreen(this);clearAndInit();}else editor.rejected(blank(updated.message(),"The server rejected this encounter draft."),prior!=updated.token());return;}editor.serverUpdated(updated);}

    /** Keeps a death-rule draft open across catalogue replies and server-side validation failures. */
    void acceptWhileDeathRuleEditorOpen(DeathRuleEditorScreen editor, View updated) {
        Action received = requestedAction;
        long prior = state.token();
        boolean owned = pendingDeathRuleEditor == editor;
        acceptWhileEditorOpen(updated);
        if (!owned) { editor.serverUpdated(updated); return; }
        if (received == Action.DEATH_RULE_SAVE) {
            pendingDeathRuleEditor = null;
            if (updated.success()) { detailOnCompact = true; client.setScreen(this); clearAndInit(); }
            else editor.rejected(blank(updated.message(), "The server rejected this death rule draft."), prior != updated.token());
            return;
        }
        editor.serverUpdated(updated);
    }

    /** Used by child popups to keep their parent current while a background refresh arrives. */
    long token() { return state.token(); }

    @Override protected void init() {
        buttons.clear(); renderLines.clear(); textInput = pickerSearchInput = limitValueInput = null; eventSeconds = lootChance = lootMin = lootMax = lootRefill = null;
        limitSaveButton = null;
        View liveState = state;
        boolean showLimitBackdrop = limitBackdrop != null;
        if (showLimitBackdrop) state = limitBackdrop;
        layout = CoreMenuLayout.forViewport(width, height);
        int top = layout.bodyTop();
        int navWidth = layout.navWidth();
        boolean compact = layout.compact();
        int mainLeft = layout.mainLeft();
        int mainWidth = layout.mainWidth();
        if (confirmation != null && !showLimitBackdrop) {
            drawLine(confirmation.title(), layout.content().x(), top, layout.content().width(), 0xFFFFFFFF);
            wrapped(confirmation.body(), layout.content().x(), top + 21, layout.content().width(), 0xFFCCCCCC,
                    Math.max(2, (layout.bodyBottom() - top - 47) / 10));
            int confirmationY = Math.max(top + 42, layout.bodyBottom() - 18);
            button("Cancel", layout.content().x(), confirmationY, 80, () -> { Confirmation cancelled=confirmation; confirmation = null; cancelled.cancel().run(); if (state.picker() != null) request(Action.REFRESH, state.page(), detailId(), "", state.index(), state.filter(), "", false); else clearAndInit(); }, "Return without applying this change", true);
            button("Confirm: " + confirmation.title(), layout.content().x() + 86, confirmationY, Math.max(1, layout.content().width() - 86), () -> {
                Confirmation staged = confirmation; confirmation = null;
                if (staged.token() != state.token()) { notice = "The server state changed. Review the action again."; clearAndInit(); return; }
                staged.execute().run();
            }, "Apply the reviewed action", true);
            button("Close", layout.content().right() - 54, layout.footerY(), 54, 18, this::close, "Close this menu", true, true);
            return;
        }
        if (!state.operator()) {
            button("Players", layout.content().x(), top, navWidth, 18, () -> open(Page.PLAYERS),
                    state.page() == Page.PLAYERS ? "Current page" : "", true);
        } else {
            for (int index = 0; index < MAIN_NAVIGATION_COUNT; index++) {
                Page page = NAVIGATION[index];
                button(navigationLabel(page), layout.content().x(), top + index * 19, navWidth, 18, () -> open(page),
                        page == state.page() ? "Current page" : "", true);
            }
            int advancedY = top + MAIN_NAVIGATION_COUNT * 19 + 10;
            drawLine("Advanced", layout.content().x(), top + MAIN_NAVIGATION_COUNT * 19, navWidth, 0xFFA0A0A0);
            int advancedTotal = NAVIGATION.length - MAIN_NAVIGATION_COUNT;
            int advancedRows = Math.max(1, Math.min(advancedTotal, (layout.bodyBottom() - advancedY - 20) / 19));
            advancedNavOffset = Math.clamp(advancedNavOffset, 0, Math.max(0, advancedTotal - advancedRows));
            if (advancedNavPage != state.page()) {
                for (int index = 0; index < advancedTotal; index++) if (NAVIGATION[index + MAIN_NAVIGATION_COUNT] == state.page()
                        && (index < advancedNavOffset || index >= advancedNavOffset + advancedRows)) {
                    advancedNavOffset = Math.clamp(index, 0, Math.max(0, advancedTotal - advancedRows));
                }
                advancedNavPage = state.page();
            }
            for (int row = 0; row < advancedRows; row++) {
                Page page = NAVIGATION[MAIN_NAVIGATION_COUNT + advancedNavOffset + row];
                button(navigationLabel(page), layout.content().x(), advancedY + row * 19, navWidth, 18, () -> open(page),
                        page == state.page() ? "Current page" : "", true);
            }
            if (advancedTotal > advancedRows) {
                int controlsY = advancedY + advancedRows * 19;
                button("^", layout.content().x(), controlsY, navWidth / 2 - 2, 18,
                        () -> { advancedNavOffset--; clearAndInit(); }, "Earlier advanced tabs", advancedNavOffset > 0);
                button("v", layout.content().x() + navWidth / 2 + 2, controlsY, navWidth / 2 - 2, 18,
                        () -> { advancedNavOffset++; clearAndInit(); }, "More advanced tabs", advancedNavOffset + advancedRows < advancedTotal);
            }
        }
        int refreshX = layout.content().right() - 54;
        button("Refresh", refreshX, layout.headerY(), 54, 18, () -> request(Action.REFRESH, state.page(), detailId(), "", state.index(), state.filter(), "", false), "Request current data", true);
        if (state.operator()) {
            int debugX = refreshX - 2 - 60;
            button(debugLabel(), debugX, layout.headerY(), 60, 18, () -> setDebug(!debug), "Show or hide editor details on this client", true);
            int editingX=debugX-2-87;
            {
                int scenarioWidth=compact?18:112;
                int scenarioX=editingX-2-scenarioWidth;
                if(scenarioX>=layout.content().x()+54) button(compact?"...":"Scenario content...",scenarioX,layout.headerY(),scenarioWidth,18,
                        () -> { var popup=new ScenarioContentScreen(this,state.token(),state.scenarioProviders(),null,""); client.setScreen(popup); },
                        "Scenario content",true);
            }
            button(state.editing() ? "Stop editing" : "Enable editing", editingX, layout.headerY(), 87, 18,
                () -> request(state.editing() ? Action.EDIT_OFF : Action.EDIT_ON, state.page(), detailId(), "", state.index(), state.filter(), "", false),
                state.editing() ? "Leave authoring edit mode" : "Ask the server to enable authoring edit mode", state.editable() || state.editing());
        }
        if (compact && detailOnCompact && state.picker() == null) {
            button("Back to list", mainLeft, top, Math.min(92, mainWidth), 18, () -> { detailOnCompact = false; clearAndInit(); }, "Show selectable items", true);
            detail(mainLeft, top + 23, mainWidth, layout.bodyBottom() - (top + 23));
        } else {
            int listWidth = compact ? mainWidth : Math.max(100, mainWidth * 38 / 100);
            list(mainLeft, top, listWidth, layout.bodyBottom() - top);
            if (!compact) detail(mainLeft + listWidth + 5, top, mainWidth - listWidth - 5, layout.bodyBottom() - top);
        }
        if (!showLimitBackdrop && pickerAction != null && state.picker() == null) promptWidgets(mainLeft, Math.max(top, layout.bodyBottom() - 18), mainWidth);
        button("Close", layout.content().right() - 54, layout.footerY(), 54, 18, this::close, "Close this menu", true, true);
        if (showLimitBackdrop) state = liveState;
        if (limitDialogStage != LimitDialogStage.NONE) {
            disableUnderlyingWidgets();
            addDrawable((context, mouseX, mouseY, delta) -> context.fill(layout.content().x(), layout.content().y(), layout.content().right(), layout.content().bottom(), 0x99000000));
            limitDialog();
        }
    }

    private void list(int x, int y, int w, int h) {
        if (state.page() == Page.EVENTS && state.picker() == null) {
            button("Game Events", x, y, w / 3 - 2, () -> events(CoreMenuFilters.GAME_EVENTS), "Messages, sounds, game actions and composed Region changes", true);
            button("Region Changes", x + w / 3, y, w / 3 - 2, () -> events(CoreMenuFilters.REGION_CHANGES), "Direct saved Start and End state actions", true);
            button("Event pools", x + 2 * w / 3, y, w - 2 * w / 3, () -> EventPoolEditorClient.open(this), "Reusable weighted Event pools", true);
            y += 20; h -= 20;
        }
        if (state.page() == Page.LOCATIONS && state.picker() == null) {
            button("Points", x, y, w / 2 - 2, () -> locations("POINT"), "Named positions used by systems and starting positions", true);
            button("Block sites", x + w / 2, y, w / 2 - 2, () -> locations("BLOCK"), "Named blocks, including optional vanilla references", true);
            y += 20; h -= 20;
        }
        if (state.page() == Page.DEATH && state.picker() == null) {
            int ruleWidth = w / 3;
            button("Rules", x, y, ruleWidth - 2, () -> death("RULES"), "Ordered rules; the first matching rule decides the outcome", true);
            button("Affected players", x + ruleWidth, y, w - ruleWidth, () -> death("PLAYERS"), "Recorded death outcomes and temporary spectator restores", true);
            y += 20; h -= 20;
        }
        if (state.picker() == null && state.detail() != null) {
            for (Control creator : state.detail().controls()) {
                if (creator.action() == Action.ENCOUNTER_NEW || creator.action() == Action.EVENT_TEMPLATE_NEW || creator.action() == Action.FLAG_CREATE || creator.action() == Action.LOOT_NEW || creator.action() == Action.EVENT_NEW || creator.action() == Action.REGION_NEW || creator.action() == Action.CHEST_BIND || creator.action() == Action.POINT_CREATE || creator.action() == Action.BLOCK_CREATE || creator.action() == Action.BOOK_NEW || creator.action() == Action.ROLE_NEW || creator.action() == Action.AREA_NEW || creator.action() == Action.DEPARTURE_NEW || creator.action() == Action.DEATH_RULE_NEW) {
                    control(creator, x, y, w); y += 21; h -= 21;
                }
            }
        }
        int rows = Math.max(1, Math.min(12, (h - (state.picker() == null ? 40 : 60)) / 20));
        List<Entry> entries = state.picker() == null ? state.entries() : state.picker().entries();
        int maxOffset = Math.max(0, entries.size() - rows);
        listOffset = Math.clamp(listOffset, 0, maxOffset);
        drawListHeader("Select an item", x, y, maxOffset > 0 ? w - 42 : w);
        if(maxOffset>0){
            button("↑",x+w-39,y,18,14,()->{listOffset--;clearAndInit();},"Earlier items in this page",listOffset>0);
            button("↓",x+w-19,y,18,14,()->{listOffset++;clearAndInit();},"More items in this page",listOffset<maxOffset);
        }
        for (int row = 0; row < rows && row + listOffset < entries.size(); row++) {
            Entry entry = entries.get(row + listOffset);
            String label = entry.label().isBlank() ? entry.id() : entry.label();
            button(label, x, y + 18 + row * 20, w, 18, () -> chooseEntry(entry), entry.description(), true);
        }
        if (entries.isEmpty()) drawLine(state.page() == Page.LOCATIONS && "BLOCK".equals(state.filter()) ? "No managed blocks or manual block sites." : "Nothing is available here yet.", x, y + 22, w, 0xFFA0A0A0);
        if (state.picker() != null) pickerControls(x, y + 18 + rows * 20, w);
        else if (state.page() != Page.DEATH || state.pages() > 1) pageControls(x, y + 18 + rows * 20, w);
    }

    private void pickerControls(int x, int y, int w) {
        button("<", x, y, 18, 18, () -> pickerPage(-1), "Previous picker page", state.picker().page() > 0);
        button(">", x + 20, y, 18, 18, () -> pickerPage(1), "Next picker page", state.picker().page() + 1 < state.picker().pages());
        TextFieldWidget field = addDrawableChild(new TextFieldWidget(textRenderer, x + 42, y, Math.max(55, w - 42), 18, Text.literal("Search")));
        pickerSearchInput = field;
        field.setMaxLength(80); field.setText(pickerSearch);
        field.setChangedListener(value -> pickerSearch = value);
        button("Find", x, y + 20, w, 18, () -> request(Action.OPTIONS, state.page(), detailId(), state.picker().kind(), 0,
                state.filter(), pickerSearch, false), "Search this picker", true);
        button("Cancel selection", x, y + 40, w, 18, this::cancelPicker, "Return without changing this selection", true);
    }

    private void cancelPicker() {
        pickerAction=null;pickerSearch="";
        request(Action.REFRESH,state.page(),detailId(),"",state.index(),state.filter(),"",false);
    }

    private void pageControls(int x, int y, int w) {
        button("<", x, y, 18, 18, () -> page(-1), "Previous page", state.index() > 0);
        button(">", x + 20, y, 18, 18, () -> page(1), "Next page", state.index() + 1 < state.pages());
        drawLine("Page " + (state.index() + 1) + " / " + state.pages(), x + 42, y + 5, w - 42, 0xFFA0A0A0);
    }

    private void detail(int x, int y, int w, int h) {
        Detail detail = state.detail();
        if (detail == null) { drawLine("Choose an item to see its details and actions.", x, y, w, 0xFFA0A0A0); return; }
        detailX = x; detailY = y; detailWidth = w; detailHeight = h;
        drawListHeader(detail.title(), x, y, w);
        int firstWidget = children().size();
        layingOutDetail = true; clipTop = y + 17; clipBottom = y + h - 11;
        int cursor = y + 19 - detailScroll;
        if (detail.region() != null) {
            Control handoff = detail.controls().stream().filter(c -> c.action() == Action.REGION_CONTINUE).findFirst().orElse(null);
            if (handoff != null) { control(handoff, x, cursor, w); cursor += 21; }
        }
        if (detail.area() != null) cursor = areaDetails(detail.area(), detail.controls(), x, cursor, w);
        if ((state.page() == Page.EVENTS || state.page() == Page.PLAYERS) && !eventPreview.isBlank()) {
            drawLine(state.page() == Page.EVENTS ? eventPreview.startsWith("Review source ")?"Source recovery review":"Event preview" : "Movement review", x, cursor, w, 0xFF77CCFF);
            cursor = wrapped(eventPreview, x, cursor + 10, w, 0xFFCCCCCC, eventPreview.startsWith("Review source ")?6:3);
        }
        cursor = wrapped(detail.description(), x, cursor, w, 0xFFFFFFFF, 3);
        if (detail.book() != null) {
            drawLine("Author: " + blank(detail.book().author(), "none"), x, cursor, w, 0xFFCCCCCC); cursor += 10;
            drawLine("Pages: " + detail.book().pages().size(), x, cursor, w, 0xFFCCCCCC); cursor += 10;
            if (detail.lore() != null && detail.lore().status() != null) {
                var status = detail.lore().status();
                String discovery = status.found()
                        ? "Discovery: Found by " + (status.finderName().isBlank() ? "an offline participant" : status.finderName()
                        + (status.finderOnline() ? " (online)" : " (offline)"))
                        : "Discovery: Not found";
                drawLine(discovery, x, cursor, w, 0xFFCCCCCC); cursor += 10;
                if (debug && status.found()) {
                    drawLine("First receipt: " + status.foundAt(), x, cursor, w, 0xFFA0A0A0); cursor += 10;
                    drawLine("First finder UUID: " + status.finderUuid(), x, cursor, w, 0xFFA0A0A0); cursor += 10;
                }
            }
            drawLine("Rule: " + bookRuleLabel(detail.book().rule()), x, cursor, w, 0xFFCCCCCC); cursor += 10;
        }
        if (detail.lore() != null && detail.lore().keep() != null) {
            var keep = detail.lore().keep();
            drawLine("Keeping: " + keep.status() + " · " + keep.tableLabel(), x, cursor, w, 0xFFCCCCCC); cursor += 10;
            if (debug && !keep.location().isBlank()) { drawLine("Kept copy: " + keep.location(), x, cursor, w, 0xFFA0A0A0); cursor += 10; }
        }
        for (var fact : detail.facts()) if (CoreMenuPresentation.showFact(fact, debug) || state.page() == Page.DEATH
                && (List.of("Outcome", "Match", "Rule", "Cause").contains(fact.label()) || fact.label().startsWith("Condition "))) {
            cursor = wrapped(fact.label() + ": " + fact.value(), x, cursor, w, 0xFFCCCCCC, 8);
        }
        if (state.page() == Page.EVENTS && detail.event() != null) cursor = eventForm(detail.event(), x, cursor, w);
        if (state.page() == Page.REGIONS && detail.region() != null) cursor = regionForm(detail.region(), x, cursor, w);
        if (state.page() == Page.LOOT_TABLES && detail.loot() != null) cursor = lootForm(x, cursor, w, Math.max(45, h - (cursor - y) - 50));
        if (detail.book() != null) {
            button("Preview", x, cursor, w, () -> client.setScreen(new BookPreviewScreen(this, detail.book())),
                    "Read this definition locally without saving, issuing, or mutating inventory", true);
            cursor += 20;
        }
        if (detail.lore() != null && state.page() == Page.BOOKS_LORE) {
            for (Entry use : detail.lore().tableUses()) {
                button("Open table: " + use.label(), x, cursor, w, () -> request(Action.OPEN, Page.LOOT_TABLES, use.id(), "", 0, "", "", false), "Open this read-only usage", true); cursor += 20;
            }
            for (Entry use : detail.lore().chestUses()) {
                button("Open chest: " + use.label(), x, cursor, w, () -> request(Action.OPEN, Page.CHESTS, use.id(), "", 0, "", "", false), "Open this read-only usage", true); cursor += 20;
            }
        }
        if (detail.lore() != null && state.page() == Page.CHESTS && detail.lore().direct() != null) {
            drawLine("Specific lore book: " + bookLabel(detail.lore().direct().bookId()) + " · " + detail.lore().direct().chancePercent() + "%", x, cursor, w, 0xFFCCCCCC); cursor += 12;
        }
        for (Control unavailable : detail.controls()) if (!unavailable.enabled() && !unavailable.reason().isBlank()) {
            cursor = wrapped("Unavailable: " + unavailable.reason(), x, cursor, w, 0xFFFFCC66, 2); break;
        }
        for (Control control : detail.controls()) {
            if (control.action()==Action.ENCOUNTER_NEW || control.action()==Action.EVENT_TEMPLATE_NEW || control.action()==Action.FLAG_CREATE || control.action()==Action.LOOT_NEW || control.action()==Action.EVENT_NEW || control.action()==Action.REGION_NEW || control.action()==Action.POINT_CREATE || control.action()==Action.BLOCK_CREATE || control.action()==Action.BOOK_NEW || control.action() == Action.ROLE_NEW || control.action() == Action.AREA_NEW || control.action() == Action.DEPARTURE_NEW || control.action() == Action.DEATH_RULE_NEW || detail.region() != null && control.action() == Action.REGION_CONTINUE) continue;
            control(control, x, cursor, w); cursor += 20;
        }
        detailContentHeight = cursor + detailScroll - y;
        for (int i = firstWidget; i < children().size(); i++) {
            if (children().get(i) instanceof net.minecraft.client.gui.widget.ClickableWidget widget
                    && (widget.getY() < clipTop || widget.getY() + widget.getHeight() > clipBottom)) {
                widget.visible = false; widget.active = false;
            }
        }
        layingOutDetail = false;
        if (detailContentHeight > h) drawLine("Scroll details " + (detailScroll > 0 ? "↑ " : "") + (detailScroll + h < detailContentHeight ? "↓" : ""), x, y + h - 8, w, 0xFFA0A0A0);
    }

    private int eventForm(EventForm form, int x, int y, int w) {
        button("Mode: " + pretty(eventMode), x, y, w / 3 - 2, () -> { eventMode = next(eventMode, "MANUAL", "ENTRY", "TIMER", "CONDITION"); clearAndInit(); }, "Choose event trigger", state.editing() && state.editable());
        button("Region", x + w / 3, y, w / 3 - 2, () -> beginPicker(new PendingPicker(Action.EVENT_SAVE, detailId(), "REGION")), "Choose the event region", true);
        button("Flag", x + 2 * w / 3, y, w / 3 - 2, () -> beginPicker(new PendingPicker(Action.EVENT_SAVE, detailId(), "FLAG")), "Choose an optional flag", true);
        if (eventMode.equals("TIMER")) {
        drawLine("Delay in active seconds", x, y + 22, w, 0xFFA0A0A0);
        eventSeconds = addDrawableChild(new TextFieldWidget(textRenderer, x, y + 33, w, 18, Text.literal("Active seconds")));
        eventSeconds.setMaxLength(6); eventSeconds.setText(eventSecondsDraft);
        eventSeconds.setTextPredicate(value -> value.matches("[0-9]{0,6}")); eventSeconds.setChangedListener(value -> eventSecondsDraft = value);
        y += 33;
        }
        drawLine("Region: " + blank(eventRegion, "none") + " | Flag: " + blank(eventFlag, "none"), x, y + 23, w, 0xFFA0A0A0);
        return y + 37;
    }

    private int regionForm(RegionForm form, int x, int y, int w) {
        drawLine("Corner 1: " + blank(regionFirst, "use pos1 in world"), x, y, w, 0xFFA0A0A0);
        drawLine("Corner 2: " + blank(regionSecond, "use pos2 in world"), x, y + 10, w, 0xFFA0A0A0);
        button("Set corner 1", x, y + 22, w / 2 - 2, () -> prompt(Action.REGION_POSITION, detailId(), "1:"), "Enter x y z for the first corner", state.editing() && state.editable());
        button("Set corner 2", x + w / 2, y + 22, w / 2 - 2, () -> prompt(Action.REGION_POSITION, detailId(), "2:"), "Enter x y z for the second corner", state.editing() && state.editable());
        return y + 43;
    }

    private int lootForm(int x, int y, int w, int available) {
        if (lootDraft == null) return y;
        boolean editing = canEditLoot();
        drawLine("Entries " + (lootDraft.entries().size()+lootDraft.books().size()) + " / " + LootType.MAX_ENTRIES, x,y,w,0xFFA0A0A0);y+=12;
        drawLine("Refill minutes (0 = off)",x,y,w,0xFFA0A0A0);y+=11;
        lootRefill=numberField(x,y,Math.max(55,w/2-2),"Refill min",refillMinutesDraft,this::setRefillMinutes);lootRefill.active=editing;
        drawLine("0 disables timed refill",x+w/2,y+5,w/2,0xFFA0A0A0);y+=21;
        button(lootBooksTab?"Items":"> Items",x,y,w/2-2,()->{lootBooksTab=false;clearAndInit();},"Ordinary item rolls",true);
        button(lootBooksTab?"> Lore books":"Lore books",x+w/2,y,w/2-2,()->{lootBooksTab=true;clearAndInit();},"Named book references",true);y+=21;
        if(lootBooksTab)return loreBooksForm(x,y,w);
        int rows = Math.min(3, Math.max(1, lootDraft.entries().size()));
        lootEntryOffset = Math.max(0, Math.min(lootEntryOffset, Math.max(0, lootDraft.entries().size() - rows)));
        for (int i = 0; i < rows && i + lootEntryOffset < lootDraft.entries().size(); i++) {
            int index = i + lootEntryOffset;
            LootEntry entry = lootDraft.entries().get(index);
            button((index == lootEntry ? "> " : "") + io.github.chronicle.core.loot.LootEntryLabel.of(entry) + " " + entry.chancePercent() + "% x" + entry.minCount() + "-" + entry.maxCount(),
                    x, y + i * 20, w, () -> { lootEntry = index; clearAndInit(); }, "Select this independent loot roll", true);
        }
        y += rows * 20;
        if (lootDraft.entries().size() > rows) {
            button("< entries", x, y, w / 2 - 2, () -> { lootEntryOffset = Math.max(0, lootEntryOffset - rows); clearAndInit(); }, "Earlier loot entries", lootEntryOffset > 0);
            button("> entries", x + w / 2, y, w / 2 - 2, () -> { lootEntryOffset = Math.min(Math.max(0, lootDraft.entries().size() - rows), lootEntryOffset + rows); clearAndInit(); }, "Later loot entries", lootEntryOffset + rows < lootDraft.entries().size());
            y += 20;
        }
        button("Add item", x, y, w / 2 - 2, () -> beginPicker(new PendingPicker(Action.LOOT_SAVE, detailId(), "ITEMS")), "Add an item from the registry", editing && lootDraft.entries().size() + lootDraft.books().size() < LootType.MAX_ENTRIES);
        button("Remove item", x + w / 2, y, w / 2 - 2, this::removeLoot, "Remove selected loot entry", editing && lootEntry >= 0 && lootEntry < lootDraft.entries().size());
        y += 20;
        if (lootEntry >= 0 && lootEntry < lootDraft.entries().size()) {
            LootEntry entry = lootDraft.entries().get(lootEntry);
            String[] raw = lootInputDrafts.getOrDefault(lootEntry, new String[] {Double.toString(entry.chancePercent()), Integer.toString(entry.minCount()), Integer.toString(entry.maxCount())});
            int chanceWidth = Math.max(45, w / 2 - 2);
            drawLine("Chance %", x, y, chanceWidth, 0xFFA0A0A0);
            drawLine("Min / Max", x + chanceWidth + 4, y, w - chanceWidth - 4, 0xFFA0A0A0); y += 11;
            lootChance = numberField(x, y, chanceWidth, "Chance %", raw[0], value -> setLootField(0, value));
            lootMin = numberField(x + chanceWidth + 4, y, Math.max(28, (w - chanceWidth - 4) / 2 - 2), "Min", raw[1], value -> setLootField(1, value));
            lootMax = numberField(x + chanceWidth + 4 + Math.max(28, (w - chanceWidth - 4) / 2), y, Math.max(28, (w - chanceWidth - 4) / 2 - 2), "Max", raw[2], value -> setLootField(2, value));
            lootChance.active = lootMin.active = lootMax.active = editing;
            y += 20;
        }
        return y;
    }

    private int loreBooksForm(int x, int y, int w) {
        boolean editing = state.editing() && state.editable();
        boolean canKeep = state.phase().equals("ACTIVE") && state.hold().isBlank();
        int rows = Math.min(3, Math.max(1, lootDraft.books().size()));
        lootBookOffset = Math.max(0, Math.min(lootBookOffset, Math.max(0, lootDraft.books().size() - rows)));
        for (int i = 0; i < rows && i + lootBookOffset < lootDraft.books().size(); i++) {
            int index = i + lootBookOffset; BookChance value = lootDraft.books().get(index);
            button((index == lootBook ? "> " : "") + bookLabel(value.bookId()) + " " + value.chancePercent() + "%", x, y + i * 20, w,
                    () -> { lootBook = index; clearAndInit(); }, "Named lore-book roll", true);
        }
        y += rows * 20;
        if(lootDraft.books().size()>rows){
            button("< books",x,y,w/2-2,()->{lootBookOffset=Math.max(0,lootBookOffset-rows);clearAndInit();},"Earlier books",lootBookOffset>0);
            button("> books",x+w/2,y,w/2-2,()->{lootBookOffset=Math.min(lootDraft.books().size()-rows,lootBookOffset+rows);clearAndInit();},"Later books",lootBookOffset+rows<lootDraft.books().size());y+=20;
        }
        button("Add book…", x, y, w / 3 - 2, () -> beginPicker(new PendingPicker(Action.BOOK_REF_ADD, detailId(), "BOOKS")), "Add at the default 4% chance", lootDraft.entries().size() + lootDraft.books().size() < LootType.MAX_ENTRIES);
        for (ButtonWidget button : buttons.values()) if (button.getMessage().getString().startsWith("Add book")) button.active &= editing;
        button("Remove book", x + w / 3, y, w / 3 - 2, this::removeBookRef, "Remove this local table reference", editing && lootBook >= 0 && lootBook < lootDraft.books().size());
        button("Open book", x + 2 * w / 3, y, w / 3 - 2, this::openSelectedBook, "Open this definition read-only", lootBook >= 0 && lootBook < lootDraft.books().size());
        y += 20;
        if (lootBook >= 0 && lootBook < lootDraft.books().size()) {
            BookChance value = lootDraft.books().get(lootBook); String raw = loreChanceDrafts.getOrDefault(lootBook, Double.toString(value.chancePercent()));
            drawLine("Chance %", x, y, w / 2 - 2, 0xFFA0A0A0);
            lootChance = numberField(x, y + 11, Math.max(55, w / 2 - 2), "Chance %", raw, this::setBookChance);
            lootChance.active = editing;
            button("Keep placed…", x + w / 2 + 2, y + 11, w / 2 - 2, () -> request(Action.BOOK_KEEP, Page.LOOT_TABLES, detailId(), value.bookId(), state.index(), state.filter(), "", false), "Keep a copy available across this table's bound chests", true);
            for (ButtonWidget button : buttons.values()) if (button.getMessage().getString().startsWith("Keep placed")) button.active &= canKeep;
            y += 31;
        }
        return y;
    }

    private void control(Control control, int x, int y, int w) {
        String label = control.label();
        boolean enabled = control.enabled();
        button(label, x, y, w, () -> activate(control), control.reason(), enabled);
    }

    private void promptWidgets(int x, int y, int width) {
        String hint = pickerAction.kind().startsWith("1:") || pickerAction.kind().startsWith("2:")
                ? "x y z" : "Text";
        int fieldWidth=Math.max(80,width-106);
        textInput = addDrawableChild(new TextFieldWidget(textRenderer, x, y, fieldWidth, 18, Text.literal(hint)));
        textInput.setMaxLength(160); textInput.setText(promptDraft); textInput.setChangedListener(value -> promptDraft = value);
        button("Cancel",x+fieldWidth+4,y,48,18,this::cancelPrompt,"Close this text entry without applying it",true);
        button("Send",x+fieldWidth+54,y,48,18,this::submitPrompt,"Submit this value",true);
    }

    private void cancelPrompt() {
        pickerAction=null; promptDraft="";
        clearAndInit();
    }

    private void submitPrompt() {
        if (pickerAction == null || textInput == null) return;
        String prefix = pickerAction.kind();
        String argument = (prefix.equals("1:") || prefix.equals("2:")) ? prefix + textInput.getText() : textInput.getText();
        Action action = pickerAction.action(); String id = pickerAction.id(); pickerAction = null; promptDraft="";
        Control source = state.detail().controls().stream().filter(c -> c.action() == action).findFirst().orElse(null);
        if (source != null) applyControl(source, id, argument); else request(action, state.page(), id, argument, state.index(), state.filter(), "", false);
    }

    private void activate(Control control) {
        if (!control.enabled()) return;
        if (control.action() == Action.FLAG_CREATE) {
            FlagCreateScreen[] popup = new FlagCreateScreen[1];
            popup[0] = new FlagCreateScreen(this, id -> {
                failedFlagCreator = popup[0]; client.setScreen(this);
                request(Action.FLAG_CREATE, Page.FLAGS, id, "", popup[0].openingToken(), state.index(), state.filter(), "", false);
            });
            client.setScreen(popup[0]); return;
        }
        if (control.action() == Action.CONDITION_SET) {
            applyControl(control, detailId(), "FLAG_ON".equals(control.input()) ? "true" : "false");
            return;
        }
        if (control.action() == Action.LOOT_NEW) {
            LootTableCreateScreen[] popup = new LootTableCreateScreen[1];
            popup[0] = new LootTableCreateScreen(this, value -> {
                failedLootCreator = popup[0];
                client.setScreen(this);
                request(Action.LOOT_NEW, Page.LOOT_TABLES, value.id(), LootTableDraftJson.encode(value), popup[0].openingToken(), state.index(), state.filter(), "", false);
            });
            client.setScreen(popup[0]);
            return;
        }
        if (control.action() == Action.EVENT_NEW || control.action() == Action.EVENT_EDIT) {
            request(control.action(), Page.EVENTS, detailId(), "", state.index(), state.filter(), "", false);
            return;
        }
        if (control.action() == Action.DEATH_RULE_NEW || control.action() == Action.DEATH_RULE_EDIT) {
            request(control.action(), Page.DEATH, detailId(), "", state.index(), state.filter(), "", false);
            return;
        }
        if(control.action()==Action.ENCOUNTER_NEW||control.action()==Action.ENCOUNTER_EDIT){request(control.action(),Page.ENCOUNTER_GROUPS,detailId(),"",state.index(),state.filter(),"",false);return;}
        if (control.action() == Action.REGION_NEW) {
            long editorToken = state.token(); int index = state.index(); String filter = state.filter();
            client.setScreen(new RegionCreateScreen(this, draft -> {
                client.setScreen(this);
                request(Action.REGION_BEGIN, Page.REGIONS, "", draft, editorToken, index, filter, "", false);
            }));
            return;
        }
        if (control.action() == Action.BOOK_NEW) {
            openBookEditor(new BookDefinition("chronicle_core:draft", "Untitled book", "", "Draft lore book", List.of(""), BookDefinition.Rule.OFF), BookEditorScreen.Mode.DETAILS, true);
            return;
        }
        if (control.action() == Action.ROLE_NEW || control.action() == Action.ROLE_EDIT) {
            request(control.action(), Page.PLAYER_ROLES, detailId(), "", state.index(), state.filter(), "", false);
            return;
        }
        if (control.action() == Action.AREA_NEW) {
            client.setScreen(new AreaCreateScreen(this, draft -> {
                client.setScreen(this);
                request(Action.AREA_BEGIN, Page.AREA_CHANGES, detailId(), draft, state.index(), state.filter(), "", false);
            }));
            return;
        }
        if(control.action()==Action.REGION_SAVE&&state.detail()!=null&&state.detail().area()!=null){
            request(Action.REGION_SAVE_REVIEW,state.page(),detailId(),"",state.index(),state.filter(),"",false);return;
        }
        if (control.action() == Action.SITE_SUBTYPES_OPEN) {
            request(control.action(), state.page(), detailId(), "", state.index(), state.filter(), "", false); return;
        }
        if (control.action() == Action.SITE_SUBTYPE_UPDATE || control.action() == Action.MANAGED_SETUP_REVIEW) {
            request(control.action(), state.page(), detailId(), control.input(), state.index(), state.filter(), "", false); return;
        }
        if (control.action() == Action.DEPARTURE_NEW || control.action() == Action.DEPARTURE_EDIT) {
            request(control.action(), state.page(), detailId(), "", state.index(), state.filter(), "", false); return;
        }
        if (control.action() == Action.AREA_CAPTURE_OPEN) {
            openAreaChoice("Capture Region state", "Choose the state to capture. Replacing a saved state needs a second confirmation.",
                    List.of("start", "end"), choice -> {
                        AreaForm area = state.detail() == null ? null : state.detail().area();
                        if(area!=null&&area.stale()&&(choice.equals("start")?area.endSaved():area.startSaved())){areaReviewState=choice;request(Action.AREA_CAPTURE_REVIEW,state.page(),detailId(),choice,state.index(),state.filter(),"",false);return;}
                        boolean replacing = area != null && (choice.equals("start") ? area.startSaved() : area.endSaved());
                        Runnable send = () -> request(Action.AREA_CAPTURE, state.page(), detailId(), choice, state.index(), state.filter(), "", false);
                        if (replacing) { confirmation = new Confirmation("Replace saved " + choice + " state", "The prior captured state will be overwritten. This does not change the world.", state.token(), send); clearAndInit(); }
                        else send.run();
                    }); return;
        }
        if (control.action() == Action.AREA_PREVIEW) {
            request(Action.AREA_PREVIEW, state.page(), detailId(), "", state.index(), state.filter(), "", false); return;
        }
        if (control.action() == Action.AREA_APPLY_REVIEW || control.action() == Action.AREA_DELETE_REVIEW) {
            List<String> choices = control.action() == Action.AREA_DELETE_REVIEW ? List.of("start", "end", "unchanged") : List.of("start", "end");
            openAreaChoice(control.action() == Action.AREA_DELETE_REVIEW ? "Remove Saved states" : "Apply saved Region state",
                    control.action() == Action.AREA_DELETE_REVIEW ? "Choose whether deletion restores Start, End, or leaves the world unchanged." : "This replaces blocks and container contents. Review before the final confirmation.",
                    choices, choice -> { areaReviewState = choice; request(control.action(), state.page(), detailId(), choice, state.index(), state.filter(), "", false); },true); return;
        }
        if (state.detail() != null && state.detail().book() != null) {
            if (control.action() == Action.BOOK_EDIT_DETAILS) { openBookEditor(state.detail().book(), BookEditorScreen.Mode.DETAILS, false); return; }
            if (control.action() == Action.BOOK_EDIT_PAGES) { openBookEditor(state.detail().book(), BookEditorScreen.Mode.PAGES, false); return; }
            if (control.action() == Action.BOOK_RULE) { openBookEditor(state.detail().book(), BookEditorScreen.Mode.RULE, false); return; }
        }
        if (control.action() == Action.BOOK_KEEP) {
            if (state.page() == Page.BOOKS_LORE && state.detail() != null && state.detail().lore() != null
                    && state.detail().lore().keep() != null && state.detail().lore().keep().active()) {
                request(Action.BOOK_KEEP, Page.BOOKS_LORE, detailId(), state.detail().lore().keep().tableId(), state.index(), state.filter(), "", false);
                return;
            }
            String kind = state.page() == Page.BOOKS_LORE ? "LOOT_TYPE" : "BOOKS";
            beginPicker(new PendingPicker(Action.BOOK_KEEP, detailId(), kind)); return;
        }
        if (control.action() == Action.BOOK_GIVE_OPEN) {
            request(Action.BOOK_GIVE_OPEN, Page.BOOKS_LORE, detailId(), "", state.index(), state.filter(), "", false);
            return;
        }
        if (control.input().equals("ROLE_CHOICE")) {
            request(control.action(), Page.PLAYERS, detailId(), "", state.index(), state.filter(), "", false);
            return;
        }
        if (control.action() == Action.CHEST_BOOK_SET) { beginPicker(new PendingPicker(Action.CHEST_BOOK_SET, detailId(), "BOOKS")); return; }
        String input = control.input();
        if (control.action() == Action.DEATH_POLICY_SET || control.action() == Action.DEATH_RULE_MOVE) { applyControl(control, detailId(), input); return; }
        if (control.action() == Action.PLAYER_EXTENSION && input.startsWith("PLAYER_EXTENSION:")) {
            request(control.action(), Page.PLAYERS, detailId(), input.substring("PLAYER_EXTENSION:".length()), state.index(), state.filter(), "", false);
            return;
        }
        if (input.isBlank()) { applyControl(control, detailId(), ""); return; }
        if (input.startsWith("TOOL:")) { applyControl(control, detailId(), ""); return; }
        if (input.equals("LOOT_DRAFT")) { saveLoot(); return; }
        if (input.equals("EVENT_DRAFT")) { saveEvent(); return; }
        if (input.equals("POSITION1")) { prompt(control.action(), detailId(), "1:"); return; }
        if (input.equals("POSITION2")) { prompt(control.action(), detailId(), "2:"); return; }
        if (input.equals("GAME_SETUP")) { selected="limits";pageSelections.put(Page.SETUP,"limits");open(Page.SETUP); return; }
        if (input.equals("BLOCK_LIMIT_TYPE") && control.action() == Action.BLOCK_LIMITS) {
            openLimitChooser(); return;
        }
        if (input.equals("LOOT_TYPE") || input.equals("DESTINATION") || input.equals("REGION") || input.equals("POINT") || input.equals("BLOCK") || input.equals("FLAG") || input.equals("ITEMS") || input.equals("REGION_PURPOSE") || input.equals("REGION_BOUND") || input.equals("POINT_PURPOSE") || input.equals("POINT_BOUND") || input.equals("BLOCK_LIMIT_TYPE") || input.equals("MANUAL_REFERENCE") || input.equals("EVENT_TEMPLATE")) {
            beginPicker(new PendingPicker(control.action(), detailId(), input)); return;
        }
        prompt(control.action(), detailId(), "");
    }

    private void saveEvent() {
        long seconds = 0;
        try { if (eventMode.equals("TIMER")) seconds = Long.parseLong(eventSeconds == null ? "0" : eventSeconds.getText()); }
        catch (NumberFormatException exception) { notice = "Timer must be a whole number of seconds."; return; }
        try {
            ObservationConfiguration draft = new ObservationConfiguration(PlayState.Mode.valueOf(eventMode), eventRegion, eventFlag,
                    eventMode.equals("TIMER") ? seconds : 0);
            request(Action.EVENT_SAVE, Page.EVENTS, detailId(), draft.encode(), state.index(), state.filter(), "", false);
        } catch (IllegalArgumentException exception) {
            notice = exception.getMessage(); clearAndInit();
        }
    }

    private void saveLoot() {
        if (!canEditLoot()) return;
        if(lootDraftStale){notice="Table changed while viewing the book. Local draft retained; reload loot configuration to discard it before editing current data.";clearAndInit();return;}
        try {
            List<LootEntry> entries = new ArrayList<>(lootDraft.entries());
            for (var edited : lootInputDrafts.entrySet()) {
                LootEntry old = entries.get(edited.getKey()); String[] raw = edited.getValue();
                entries.set(edited.getKey(), new LootEntry(old.item(), Double.parseDouble(raw[0]), Integer.parseInt(raw[1]), Integer.parseInt(raw[2]), old.componentsJson()));
            }
            List<BookChance> books=new ArrayList<>(lootDraft.books());
            for(var raw:loreChanceDrafts.entrySet()){var old=books.get(raw.getKey());books.set(raw.getKey(),new BookChance(old.bookId(),Double.parseDouble(raw.getValue())));}
            lootDraft = new LootType(lootDraft.id(), lootDraft.label(), lootDraft.description(), lootDraft.recommendedChests(), Double.parseDouble(refillMinutesDraft), entries, books);
            lootValidation = "";
        } catch (IllegalArgumentException exception) { lootValidation = "Check chance (0–100), counts (min ≤ max) and refill minutes."; }
        if (!lootValidation.isBlank()) { notice = lootValidation; clearAndInit(); return; }
        try { Control save = state.detail().controls().stream().filter(c -> c.action() == Action.LOOT_SAVE).findFirst().orElseThrow(); applyControl(save, detailId(), LootTableDraftJson.encode(lootDraft)); }
        catch (IllegalArgumentException exception) { notice = exception.getMessage(); clearAndInit(); }
    }

    private void removeLoot() {
        if (!canEditLoot()) return;
        if (lootDraft == null || lootEntry < 0 || lootEntry >= lootDraft.entries().size()) return;
        int removed = lootEntry;
        List<LootEntry> entries = new ArrayList<>(lootDraft.entries()); entries.remove(removed); lootEntry = -1;
        Map<Integer, String[]> retained = new java.util.HashMap<>();
        lootInputDrafts.forEach((index, raw) -> { if (index != removed) retained.put(index > removed ? index - 1 : index, raw); });
        lootInputDrafts.clear(); lootInputDrafts.putAll(retained);
        lootDraft = new LootType(lootDraft.id(), lootDraft.label(), lootDraft.description(), lootDraft.recommendedChests(), lootDraft.refillMinutes(), entries, lootDraft.books()); clearAndInit();
    }

    private TextFieldWidget numberField(int x, int y, int width, String hint, String value, java.util.function.Consumer<String> changed) {
        TextFieldWidget field = addDrawableChild(new TextFieldWidget(textRenderer, x, y, width, 18, Text.literal(hint)));
        field.setMaxLength(8); field.setText(value); field.setChangedListener(changed); field.setTooltip(Tooltip.of(Text.literal(hint)));
        return field;
    }
    private void setLootField(int field, String value) {
        if (!canEditLoot()) return;
        LootEntry old = lootDraft.entries().get(lootEntry);
        String[] raw = lootInputDrafts.computeIfAbsent(lootEntry, ignored -> new String[] {Double.toString(old.chancePercent()), Integer.toString(old.minCount()), Integer.toString(old.maxCount())});
        raw[field] = value;
        try { replaceLoot(Double.parseDouble(raw[0]), Integer.parseInt(raw[1]), Integer.parseInt(raw[2])); }
        catch (NumberFormatException exception) { lootValidation = "Enter a valid chance, minimum and maximum count."; }
    }
    private void setRefillMinutes(String value) {
        if (!canEditLoot()) return;
        refillMinutesDraft = value;
        try {
            double refill = Double.parseDouble(value);
            lootDraft = new LootType(lootDraft.id(), lootDraft.label(), lootDraft.description(), lootDraft.recommendedChests(), refill, lootDraft.entries(), lootDraft.books());
            lootValidation = "";
        } catch (IllegalArgumentException exception) { lootValidation = "Refill minutes must be between 0 and 10080."; }
    }
    private void replaceLoot(Double chance, Integer min, Integer max) {
        if (!canEditLoot()) return;
        if (lootDraft == null || lootEntry < 0 || lootEntry >= lootDraft.entries().size()) return;
        LootEntry old = lootDraft.entries().get(lootEntry);
        double updatedChance = chance == null ? old.chancePercent() : chance;
        int updatedMin = min == null ? old.minCount() : min;
        int updatedMax = max == null ? old.maxCount() : max;
        try {
            List<LootEntry> entries = new ArrayList<>(lootDraft.entries());
            entries.set(lootEntry, new LootEntry(old.item(), updatedChance, updatedMin, updatedMax, old.componentsJson()));
            lootDraft = new LootType(lootDraft.id(), lootDraft.label(), lootDraft.description(), lootDraft.recommendedChests(), lootDraft.refillMinutes(), entries, lootDraft.books());
            lootValidation = "";
        } catch (IllegalArgumentException exception) { lootValidation = exception.getMessage(); }
    }

    private void addBookRef(String id, String title, String author) {
        if (!canEditLoot()) return;
        if (lootDraft == null || lootDraft.entries().size() + lootDraft.books().size() >= LootType.MAX_ENTRIES
                || lootDraft.books().stream().anyMatch(book -> book.bookId().equals(id))) return;
        bookSummaries.put(id, new io.github.chronicle.core.menu.CoreMenuModel.BookSummary(id, title, author, "", false, false));
        List<BookChance> books = new ArrayList<>(lootDraft.books()); books.add(new BookChance(id, 4));
        lootDraft = new LootType(lootDraft.id(), lootDraft.label(), lootDraft.description(), lootDraft.recommendedChests(), lootDraft.refillMinutes(), lootDraft.entries(), books);
        lootBook = books.size() - 1; lootBookOffset = Math.max(0, lootBook - 2); lootValidation = "";
    }
    private void removeBookRef() {
        if (!canEditLoot()) return;
        if (lootDraft == null || lootBook < 0 || lootBook >= lootDraft.books().size()) return;
        int removed=lootBook;List<BookChance> books=new ArrayList<>(lootDraft.books());books.remove(removed);lootBook=-1;
        Map<Integer,String> retained=new java.util.HashMap<>();loreChanceDrafts.forEach((index,value)->{if(index!=removed)retained.put(index>removed?index-1:index,value);});loreChanceDrafts.clear();loreChanceDrafts.putAll(retained);
        lootDraft = new LootType(lootDraft.id(), lootDraft.label(), lootDraft.description(), lootDraft.recommendedChests(), lootDraft.refillMinutes(), lootDraft.entries(), books); clearAndInit();
    }
    private void setBookChance(String value) {
        if (!canEditLoot()) return;
        if (lootBook < 0 || lootBook >= lootDraft.books().size()) return;
        loreChanceDrafts.put(lootBook, value);
        try {
            List<BookChance> books = new ArrayList<>(lootDraft.books()); BookChance old = books.get(lootBook);
            books.set(lootBook, new BookChance(old.bookId(), Double.parseDouble(value)));
            lootDraft = new LootType(lootDraft.id(), lootDraft.label(), lootDraft.description(), lootDraft.recommendedChests(), lootDraft.refillMinutes(), lootDraft.entries(), books);
            lootValidation = "";
        } catch (IllegalArgumentException exception) { lootValidation = "Enter a lore-book chance from 0 to 100."; }
    }
    private void openSelectedBook() {
        if (lootBook < 0 || lootBook >= lootDraft.books().size()) return;
        var items=new java.util.HashMap<Integer,String[]>();lootInputDrafts.forEach((key,value)->items.put(key,value.clone()));
        lootHandoffs.put(lootDraft.id(),new LootHandoff(lootDraft,lootBase,lootEntry,lootBook,lootEntryOffset,lootBookOffset,lootBooksTab,refillMinutesDraft,lootValidation,items,Map.copyOf(loreChanceDrafts)));
        request(Action.BOOK_OPEN, Page.LOOT_TABLES, detailId(), lootDraft.books().get(lootBook).bookId(), state.index(), state.filter(), "", false);
    }
    private String bookLabel(String id) {
        var summary = bookSummaries.get(id);
        return summary == null ? id : summary.title() + (summary.author().isBlank() ? "" : " — " + summary.author());
    }

    private void beginPicker(PendingPicker action) {
        boolean addItem=action.action()==Action.LOOT_SAVE&&action.kind().equals("ITEMS");
        boolean addBook=action.kind().equals("BOOKS")&&(action.action()==Action.BOOK_REF_ADD||action.action()==Action.CHEST_BOOK_SET);
        if(addItem||addBook){openCatalog(action);return;}
        pickerAction = action; pickerSearch = "";
        request(Action.OPTIONS, state.page(), detailId(), action.kind(), 0, state.filter(), "", false);
    }

    /** Reuses the same Add popup as role supplies; the owner retains its own draft/save boundary. */
    private void openCatalog(PendingPicker action){
        if(pending)return;
        CatalogSession session=new CatalogSession(action);catalogSession=session;
        client.setScreen(new CatalogAddPopup(this,Text.literal(action.kind().equals("ITEMS")?"Available items":"Available lore books"),false,session));
    }
    private final class CatalogSession implements CatalogAddPopup.Owner {
        final PendingPicker action;final Page page;final String id,filter;final int listPage;final long openingToken;
        String query="";boolean ended;int waitingTicks;
        CatalogSession(PendingPicker action){this.action=action;page=state.page();id=detailId();filter=state.filter();listPage=state.index();openingToken=state.token();}
        public void requestPage(CatalogAddPopup popup,String query,int page){
            if(ended)return;if(!ClientPlayNetworking.canSend(CoreMenuPayloads.Request.ID)){popup.markStale();return;}this.query=query;waitingTicks=0;
            request(Action.OPTIONS,this.page,id,action.kind(),page,filter,query,false);
        }
        public String validate(Entry entry,String quantity){
            if(ended||state.token()!=openingToken)return "Chronicle changed. Close and reopen this picker.";
            if(!state.editing()||!state.editable()||!state.hold().isBlank())return "Enable Editing and finish pending operations first.";
            if(page==Page.LOOT_TABLES){
                if(lootDraftStale)return "This table changed. Reopen its current definition.";
                if(lootDraft==null||lootDraft.entries().size()+lootDraft.books().size()>=LootType.MAX_ENTRIES)return "This table has reached its entry limit.";
                if(action.kind().equals("BOOKS")&&lootDraft.books().stream().anyMatch(book->book.bookId().equals(entry.id())))return "This lore book is already assigned.";
            }
            return "";
        }
        public void add(Entry entry,String quantity){
            if(!validate(entry,quantity).isBlank())return;
            ended=true;catalogSession=null;
            if(action.kind().equals("ITEMS")){addLoot(entry.id());refreshCatalogOwner(this);}
            else if(action.action()==Action.BOOK_REF_ADD){addBookRef(entry.id(),entry.label(),entry.description());refreshCatalogOwner(this);}
            else if(action.action()==Action.CHEST_BOOK_SET){
                state=withoutPicker(state,listPage);
                String name=entry.label()+(entry.description().isBlank()?"":" - "+entry.description());
                client.setScreen(new BookChanceScreen(CoreMenuScreen.this,new BookChance(entry.id(),4),name,debug,CoreMenuScreen.this::saveDirectBook,CoreMenuScreen.this::clearDirectBook,CoreMenuScreen.this::cancelDirectBookPicker));
            }
        }
        public void cancel(){ended=true;if(!pending){catalogSession=null;refreshCatalogOwner(this);}}
        public void serverUpdated(CatalogAddPopup popup,View updated){
            boolean same=updated.token()==openingToken&&updated.page()==page&&updated.selected().equals(id)&&updated.filter().equals(filter);
            acceptWhileEditorOpen(updated);
            if(lootBase!=null&&updated.detail()!=null&&updated.detail().loot()!=null&&!lootBase.equals(updated.detail().loot()))lootDraftStale=true;
            if(ended){catalogSession=null;refreshCatalogOwner(this);return;}
            if(!same||!updated.success()){popup.markStale();return;}
            if(updated.picker()!=null&&updated.picker().kind().equals(action.kind())&&updated.picker().query().equals(query))popup.replacePage(updated.picker());
        }
        public void tick(CatalogAddPopup popup){if(pending&&++waitingTicks>=RESPONSE_TIMEOUT){pending=false;requestedAction=null;notice="The server did not respond. Close and reopen this picker.";popup.markStale();}}
        public void drawIcon(DrawContext context,Entry entry,int x,int y){
            if(action.kind().equals("ITEMS")){var item=net.minecraft.registry.Registries.ITEM.getOptionalValue(Identifier.of(entry.id()));item.ifPresent(value->context.drawItem(new net.minecraft.item.ItemStack(value),x,y));}
            else context.drawItem(new net.minecraft.item.ItemStack(net.minecraft.item.Items.WRITTEN_BOOK),x,y);
        }
    }
    private static View withoutPicker(View value,int page){return new View(value.token(),value.page(),Math.min(page,value.pages()-1),value.pages(),value.filter(),value.selected(),value.phase(),value.session(),value.editing(),value.editable(),value.operator(),value.hold(),value.clock(),value.message(),value.success(),value.entries(),value.detail(),null,value.close(),value.blockLimits(),value.eventEditor(),value.scenarioProviders(),value.scenarioPreview(),value.encounterEditor());}
    private void refreshCatalogOwner(CatalogSession session){
        state=withoutPicker(state,session.listPage);pickerAction=null;
        request(Action.REFRESH,session.page,session.id,"",session.listPage,session.filter,"",false);
    }
    /** Handles a cancelled in-flight OPTIONS response without showing the old inline catalog. */
    private boolean acceptDismissedCatalog(View updated){
        if(catalogSession==null||!catalogSession.ended)return false;
        CatalogSession old=catalogSession;catalogSession=null;acceptWhileEditorOpen(updated);refreshCatalogOwner(old);return true;
    }

    private void openLimitChooser() {
        limitBackdrop = state;
        limitDialogStage = LimitDialogStage.LOADING;
        limitDraft = "";
        limitServerProblem = "";
        limitPolicyRevision = -1;
        limitChooserOffset = 0;
        pickerAction = new PendingPicker(Action.BLOCK_LIMITS, detailId(), "BLOCK_LIMIT_TYPE");
        request(Action.OPTIONS, Page.SETUP, detailId(), "BLOCK_LIMIT_TYPE", 0, state.filter(), "", false);
    }

    private void selectLimitType(BlockLimitType type) {
        if (limitDialogStage != LimitDialogStage.CHOOSE) return;
        limitDialogStage = LimitDialogStage.LOADING;
        request(Action.BLOCK_LIMITS, Page.SETUP, "limits", type.typeId(), state.index(), state.filter(), "", false);
    }

    private void limitPickerPage(int delta) {
        if (state.picker() == null) return;
        int page = Math.max(0, Math.min(state.picker().pages() - 1, state.picker().page() + delta));
        if (page == state.picker().page()) return;
        limitDialogStage = LimitDialogStage.LOADING;
        request(Action.OPTIONS, Page.SETUP, "limits", "BLOCK_LIMIT_TYPE", page, state.filter(), "", false);
    }

    private void updateLimitDialogAfterResponse(Action receivedFor, long priorRevision) {
        if (limitDialogStage == LimitDialogStage.NONE) return;
        BlockLimitsForm form = state.blockLimits();
        if (form == null) {
            limitDialogStage = LimitDialogStage.ERROR;
            limitServerProblem = blank(state.message(), "Block-limit data is unavailable.");
            return;
        }
        if (!state.success()) {
            limitServerProblem = blank(state.message(), "The server rejected this block-limit request.");
            if (receivedFor == Action.OPTIONS || receivedFor == Action.BLOCK_LIMITS) { limitDialogStage = LimitDialogStage.ERROR; return; }
        } else {
            limitServerProblem = "";
        }
        if (receivedFor == Action.OPTIONS) {
            limitDialogStage = LimitDialogStage.CHOOSE;
            limitPolicyRevision = form.policyRevision();
            limitChooserOffset = Math.clamp(limitChooserOffset, 0, Math.max(0, form.types().size() - 7));
            return;
        }
        BlockLimitType selectedType = form.selected();
        if (receivedFor == Action.BLOCK_LIMITS && selectedType != null) {
            limitDialogStage = LimitDialogStage.EDIT;
            limitPolicyRevision = form.policyRevision();
            limitDraft = Integer.toString(selectedType.limit());
            pickerAction = null;
            return;
        }
        if (receivedFor == Action.BLOCK_LIMIT_SET && selectedType != null && state.success()) {
            limitDialogStage = LimitDialogStage.EDIT;
            limitPolicyRevision = form.policyRevision();
            limitDraft = Integer.toString(selectedType.limit());
            return;
        }
        if (limitDialogStage == LimitDialogStage.EDIT && priorRevision >= 0 && form.policyRevision() != limitPolicyRevision) {
            limitDialogStage = LimitDialogStage.STALE;
        }
    }

    private BlockLimitsForm limitForm() {
        if (state.blockLimits() == null) throw new IllegalStateException("Block-limit dialog data is unavailable.");
        return state.blockLimits();
    }

    private void closeLimitDialog() {
        limitDialogStage = LimitDialogStage.NONE;
        limitDraft = "";
        limitPolicyRevision = -1;
        limitChooserOffset = 0;
        pickerAction = null;
        pickerSearch = "";
        limitServerProblem = "";
        if (pending) {
            limitCloseRequested = true;
            clearAndInit();
            return;
        }
        request(Action.REFRESH, Page.SETUP, "limits", "", state.index(), state.filter(), "", false);
    }

    private boolean limitCanSave(BlockLimitsForm form, BlockLimitType type) {
        if (limitDialogStage != LimitDialogStage.EDIT || !form.ready() || !form.editable() || type.fixed()) return false;
        try {
            int value = Integer.parseInt(limitDraft);
            return value >= type.count() && value <= 1024;
        } catch (NumberFormatException ignored) {
            return false;
        }
    }

    private String limitProblem(BlockLimitsForm form, BlockLimitType type) {
        if (!limitServerProblem.isBlank()) return limitServerProblem;
        if (limitDialogStage == LimitDialogStage.STALE) return "This block-limit policy changed. Close and reopen it.";
        if (!form.ready()) return blank(form.problem(), "Block limits are unavailable.");
        if (!form.editable()) return blank(form.editReason(), "Editing is unavailable.");
        if (!type.fixed()) {
            try {
                int value = Integer.parseInt(limitDraft);
                if (value < type.count()) return "Limit cannot be below " + type.count() + " placed block" + (type.count() == 1 ? "." : "s.");
                if (value > 1024) return "Limit cannot exceed 1024.";
            } catch (NumberFormatException ignored) {
                return "Enter a whole-number limit.";
            }
        }
        return "";
    }

    private void saveLimit(BlockLimitsForm form, BlockLimitType type) {
        if (!limitCanSave(form, type)) return;
        request(Action.BLOCK_LIMIT_SET, Page.SETUP, "limit:" + type.typeId(), limitDraft, state.index(), state.filter(), "", false);
    }

    private void disableUnderlyingWidgets() {
        for (var child : children()) if (child instanceof net.minecraft.client.gui.widget.ClickableWidget widget) {
            widget.active = false;
            widget.setFocused(false);
        }
    }

    private void limitDialog() {
        if (limitDialogStage == LimitDialogStage.LOADING) {
            limitDialogPanel("Block limits", 224, 96);
            modalText("Loading block types...", limitDialogBounds.x() + 8, limitDialogBounds.y() + 26, limitDialogBounds.width() - 16, 0xFFFFFFFF);
            button("Close", limitDialogBounds.x() + limitDialogBounds.width() - 62, limitDialogBounds.y() + limitDialogBounds.height() - 26, 54, 18, this::closeLimitDialog, "Return to Game setup without changing limits", true, true);
            return;
        }
        if (limitDialogStage == LimitDialogStage.ERROR || state.blockLimits() == null) {
            limitDialogPanel("Block limits", 224, 96);
            modalWrappedText(blank(limitServerProblem, "Block-limit data is unavailable."), limitDialogBounds.x() + 8,
                    limitDialogBounds.y() + 26, limitDialogBounds.width() - 16, 0xFFFFCC66, 3);
            button("Close", limitDialogBounds.x() + limitDialogBounds.width() - 62, limitDialogBounds.y() + limitDialogBounds.height() - 26, 54, 18, this::closeLimitDialog, "Return to Game setup", true, true);
            return;
        }
        BlockLimitsForm form = limitForm();
        if (limitDialogStage == LimitDialogStage.CHOOSE) {
            limitDialogPanel("Choose block type", 248, 206);
            int rowY = limitDialogBounds.y() + 25;
            List<BlockLimitType> types = form.types();
            for (int row = 0; row < 7 && row + limitChooserOffset < types.size(); row++) {
                BlockLimitType type = types.get(row + limitChooserOffset);
                button(type.label() + "  " + type.count() + " / " + type.limit(), limitDialogBounds.x() + 8, rowY + row * 18,
                        limitDialogBounds.width() - 16, 16, () -> selectLimitType(type), type.description(), true);
            }
            if (types.size() > 7) modalText("Scroll for more types", limitDialogBounds.x() + 8, rowY + 129, limitDialogBounds.width() - 16, 0xFFA0A0A0);
            if (types.isEmpty()) modalText(blank(form.problem(), "No registered block types are available."), limitDialogBounds.x() + 8, rowY, limitDialogBounds.width() - 16, 0xFFFFCC66);
            if (state.picker() != null && state.picker().pages() > 1) {
                int pageY = limitDialogBounds.y() + 156;
                button("<", limitDialogBounds.x() + 8, pageY, 18, 16, () -> limitPickerPage(-1), "Previous block-type page", state.picker().page() > 0);
                button(">", limitDialogBounds.x() + 30, pageY, 18, 16, () -> limitPickerPage(1), "Next block-type page", state.picker().page() + 1 < state.picker().pages());
                modalText("Page " + (state.picker().page() + 1) + " / " + state.picker().pages(), limitDialogBounds.x() + 52, pageY + 4, 82, 0xFFA0A0A0);
            }
            button("Close", limitDialogBounds.x() + limitDialogBounds.width() - 62, limitDialogBounds.y() + limitDialogBounds.height() - 26, 54, 18, this::closeLimitDialog, "Return to Game setup without changing limits", true, true);
            return;
        }
        BlockLimitType type = form.selected();
        if (type == null) {
            limitDialogPanel("Block limits", 224, 96);
            modalText(blank(form.problem(), "The selected block type is unavailable."), limitDialogBounds.x() + 8, limitDialogBounds.y() + 26, limitDialogBounds.width() - 16, 0xFFFFCC66);
            button("Close", limitDialogBounds.x() + limitDialogBounds.width() - 62, limitDialogBounds.y() + limitDialogBounds.height() - 26, 54, 18, this::closeLimitDialog, "Return to Game setup", true, true);
            return;
        }
        limitDialogPanel(type.label(), 224, 158);
        int x = limitDialogBounds.x() + 8;
        int y = limitDialogBounds.y() + 29;
        modalText(Integer.toString(type.count()) + " /", x, y + 5, 34, 0xFFFFFFFF);
        if (type.fixed()) {
            modalText(Integer.toString(type.limit()) + "  Fixed", x + 38, y + 5, limitDialogBounds.width() - 46, 0xFFA0A0A0);
        } else {
            limitValueInput = addDrawableChild(new TextFieldWidget(textRenderer, x + 38, y, limitDialogBounds.width() - 54, 18, Text.literal("Maximum")));
            limitValueInput.setMaxLength(4);
            limitValueInput.setTextPredicate(value -> value.matches("[0-9]{0,4}"));
            limitValueInput.setText(limitDraft);
            limitValueInput.setChangedListener(value -> {
                limitDraft = value;
                if (limitSaveButton != null) limitSaveButton.active = limitCanSave(form, type) && !pending;
            });
            limitValueInput.active = form.ready() && form.editable() && limitDialogStage == LimitDialogStage.EDIT;
        }
        if (!type.fixed()) {
            dynamicModalWrappedText(() -> limitProblem(form, type), x, y + 25, limitDialogBounds.width() - 16, 0xFFFFCC66, 3);
            button("Save", x, limitDialogBounds.y() + limitDialogBounds.height() - 26, 54, 18,
                    () -> saveLimit(form, type), "Save this maximum limit", limitCanSave(form, type));
            limitSaveButton = buttons.get("Save");
        }
        button("Close", limitDialogBounds.x() + limitDialogBounds.width() - 62, limitDialogBounds.y() + limitDialogBounds.height() - 26, 54, 18,
                this::closeLimitDialog, "Return to Game setup without changing limits", true, true);
    }

    private void limitDialogPanel(String title, int requestedWidth, int requestedHeight) {
        int dialogWidth = Math.min(requestedWidth, Math.max(1, width - 32));
        int dialogHeight = Math.min(requestedHeight, Math.max(1, height - 32));
        int x = layout.frame().x() + (layout.frame().width() - dialogWidth) / 2;
        int y = layout.frame().y() + (layout.frame().height() - dialogHeight) / 2;
        limitDialogBounds = new BoundsProbe(x, y, dialogWidth, dialogHeight);
        addDrawable((context, mouseX, mouseY, delta) -> {
            context.drawGuiTexture(RenderPipelines.GUI_TEXTURED, POPUP, x, y, dialogWidth, dialogHeight);
            draw(context, title, x + 8, y + 8, dialogWidth - 16, 0xFFFFFFFF);
        });
    }

    private void modalText(String value, int x, int y, int available, int color) {
        addDrawable((context, mouseX, mouseY, delta) -> draw(context, value, x, y, available, color));
    }

    private void modalWrappedText(String value, int x, int y, int available, int color, int maxLines) {
        addDrawable((context, mouseX, mouseY, delta) -> drawModalWrapped(context, value, x, y, available, color, maxLines));
    }

    private void dynamicModalWrappedText(java.util.function.Supplier<String> value, int x, int y, int available, int color, int maxLines) {
        addDrawable((context, mouseX, mouseY, delta) -> drawModalWrapped(context, value.get(), x, y, available, color, maxLines));
    }

    private void drawModalWrapped(DrawContext context, String value, int x, int y, int available, int color, int maxLines) {
        int line = 0;
        for (var ordered : textRenderer.wrapLines(Text.literal(value), Math.max(1, available))) {
            if (line >= maxLines) break;
            StringBuilder plain = new StringBuilder();
            ordered.accept((index, style, codePoint) -> { plain.appendCodePoint(codePoint); return true; });
            draw(context, plain.toString(), x, y + line * 10, available, color);
            line++;
        }
    }

    private void chooseEntry(Entry entry) {
        if (state.picker() != null && pickerAction != null) {
            if (pickerAction.kind().equals("ITEMS")) addLoot(entry.id());
            else if (pickerAction.action() == Action.BOOK_REF_ADD && pickerAction.kind().equals("BOOKS")) addBookRef(entry.id(), entry.label(), entry.description());
            else if (pickerAction.action() == Action.CHEST_BOOK_SET && pickerAction.kind().equals("BOOKS")) {
                pickerAction = null;
                String name = entry.label().isBlank() ? bookLabel(entry.id()) : entry.label() + (entry.description().isBlank() ? "" : " — " + entry.description());
                client.setScreen(new BookChanceScreen(this, new BookChance(entry.id(), 4), name, debug, this::saveDirectBook, this::clearDirectBook, this::cancelDirectBookPicker));
                return;
            }
            else if (pickerAction.action() == Action.EVENT_SAVE && pickerAction.kind().equals("REGION")) eventRegion = entry.id();
            else if (pickerAction.action() == Action.EVENT_SAVE && pickerAction.kind().equals("FLAG")) eventFlag = entry.id().equals("none") ? "" : entry.id();
            else {
                Action action = pickerAction.action(); String id = pickerAction.id(); pickerAction = null;
                Control source = state.detail().controls().stream().filter(c -> c.action() == action).findFirst().orElseThrow();
                applyControl(source, id, entry.id());
                return;
            }
            pickerAction = null;
            request(Action.REFRESH, state.page(), detailId(), "", state.index(), state.filter(), "", false);
            return;
        }
        select(entry.id());
    }

    private void addLoot(String item) {
        if (!canEditLoot()) return;
        if (lootDraft == null || lootDraft.entries().size() + lootDraft.books().size() >= LootType.MAX_ENTRIES) return;
        List<LootEntry> entries = new ArrayList<>(lootDraft.entries()); entries.add(new LootEntry(item, 100, 1, 1, "{}"));
        lootDraft = new LootType(lootDraft.id(), lootDraft.label(), lootDraft.description(), lootDraft.recommendedChests(), lootDraft.refillMinutes(), entries, lootDraft.books());
        lootEntry = entries.size() - 1; lootEntryOffset = Math.max(0, lootEntry - 2); lootValidation = "";
    }

    private void select(String id) {
        selected = id; detailOnCompact = true; actionOffset = factOffset = detailScroll = 0;
        pageSelections.put(state.page(), id);
        if (state.page() == Page.LOCATIONS) locationSelections.put(state.filter(), id);
        if (state.page() == Page.EVENTS) eventSelections.put(state.filter(), new EventNavigation(id, state.index()));
        request(Action.OPEN, state.page(), id, "", state.index(), state.filter(), "", false);
    }
    private void open(Page page) { if (page == Page.LOCATIONS) { locations(locationFilter.isBlank() ? "POINT" : locationFilter); return; } if(page==Page.EVENTS){events(eventFilter);return;} if(page==Page.DEATH){death("RULES");return;} detailOnCompact = false; selected = pageSelections.getOrDefault(page, ""); listOffset = detailScroll = 0; request(Action.OPEN, page, selected, "", 0, "", "", false); }
    private void rememberEventNavigation() { if(state.page()==Page.EVENTS){eventFilter=CoreMenuFilters.normalize(Page.EVENTS,state.filter());eventSelections.put(eventFilter,new EventNavigation(state.selected(),state.index()));} }
    private void events(String filter) { rememberEventNavigation(); eventFilter=CoreMenuFilters.normalize(Page.EVENTS,filter);var saved=eventSelections.getOrDefault(eventFilter,new EventNavigation("",0));selected=saved.selected();detailOnCompact=false;listOffset=detailScroll=0;request(Action.OPEN,Page.EVENTS,selected,"",saved.index(),eventFilter,"",false); }
    private void death(String filter) { selected = pageSelections.getOrDefault(Page.DEATH, ""); detailOnCompact = false; listOffset = detailScroll = 0; request(Action.OPEN, Page.DEATH, selected, "", 0, filter, "", false); }
    private void locations(String filter) { locationFilter = filter; selected = locationSelections.getOrDefault(filter, ""); detailOnCompact = false; listOffset = detailScroll = 0; request(Action.OPEN, Page.LOCATIONS, selected, "", 0, filter, "", false); }
    private void page(int delta) { listOffset=0;request(Action.OPEN, state.page(), selected, "", Math.max(0, Math.min(state.pages() - 1, state.index() + delta)), state.filter(), "", false); }
    private void pickerPage(int delta) { if (state.picker() != null) {listOffset=0;request(Action.OPTIONS, state.page(), detailId(), state.picker().kind(), Math.max(0, Math.min(state.picker().pages() - 1, state.picker().page() + delta)), state.filter(), pickerSearch, false);} }
    private void prompt(Action action, String id, String prefix) {
        promptDraft = ""; pickerAction = new PendingPicker(action, id, prefix); clearAndInit();
    }

    private void applyControl(Control control, String id, String argument) {
        if (control.input().startsWith("TOOL:")) {
            String verb = control.input().substring("TOOL:".length());
            if (verb.isBlank()) { notice = "Game setup tool action is unavailable."; return; }
            Page page = state.page(); int index = state.index(); String filter = state.filter();
            Runnable send = () -> { if (!GameSetupClientActions.open(this, id, verb)) request(Action.TOOL_ACTION, page, id, verb, index, filter, "", false); };
            if (!control.confirm()) { send.run(); return; }
            confirmation = new Confirmation(control.label(), "Target: " + blank(state.detail().title(), id) + "\nApply this game setup tool action." + (control.reason().isBlank()?"":"\n"+control.reason()), state.token(), send);
            clearAndInit();
            return;
        }
        Page page = state.page(); int index = state.index(); String filter = state.filter();
        Runnable send = () -> request(control.action(), page, id, argument, index, filter, "", false);
        if (!control.confirm() && !(control.action() == Action.REGION_SAVE && state.detail().area() != null)) { send.run(); return; }
        String effect = switch (control.action()) {
            case LOOT_SAVE -> "Save this entire loot table. Bound chests use it at their next configured fill; no chest is filled now.";
            case LOOT_RELOAD -> "Replace the loaded loot definitions with the server JSON configuration. Unsaved table edits will be discarded.";
            case CHEST_BIND, CHEST_RETYPE -> "Bind the targeted chest to loot table " + argument + ". Future session/timed fills replace all its contents.";
            case CHEST_UNBIND -> "Remove this chest binding. Its current contents stay in the chest.";
            case SETUP_ASSIGN -> "Assign existing site " + argument + " to this requirement. This references its saved revision; geometry is not copied.";
            case SETUP_CLEAR -> "Clear this requirement's assignment. The saved site stays available.";
            case REGION_ASSIGN -> "Use this saved region for " + argument + ". This pins its current revision; bounds are not copied.";
            case REGION_UNASSIGN -> "Clear this use from the selected saved region. The region stays available.";
            case POINT_ASSIGN -> "Use this saved point for " + argument + ". This pins its current revision; position and facing are not copied.";
            case POINT_UNASSIGN -> "Clear this use from the selected saved point. The point stays available.";
            case BLOCK_LIMIT_SET -> "Set this managed block limit to " + argument + ". Existing blocks stay in place; a lower limit can make future placement unavailable.";
            case EVENT_RUN -> "Run this event for the reviewed audience. Listed Region states replace blocks and containers before media.\n" + eventPreview;
            case EVENT_RESET -> "Allow this event to run again. Its configured timer delay starts again; nothing is delivered now.";
            case STARTING_RESET -> "Permit another automatic starting-position attempt for this player. This may move them on the next eligible join.";
            case STARTING_OFF -> "Disable this player's automatic starting position. Their previous placement history is retained.";
            case RESPAWN_OFF -> "Disable this player's custom after-death destination and use their normal Minecraft respawn rules.";
            case PLAYER_MOVE -> "Move this exact player to the reviewed safe destination now.\n" + eventPreview;
            case LEAVE -> "Remove your participation and automatic destinations. Your character card and previous placement history are retained.";
            case PARTICIPANT_REMOVE -> "Stop counting this player as an active participant. Their card and destination settings stay saved.";
            case EVENT_DISABLE_AUTO -> "Disable automatic triggering while preserving manual control, audience and completion history.";
            case EVENT_REMOVE -> "Discard this registered event's customized message, sound, trigger and Region changes, restoring campaign defaults. Completion history remains; nothing runs now.";
            case EVENT_DELETE -> "Delete this custom event definition and its setup. Completed execution history remains; no blocks change and no media plays.";
            case EVENT_RECOVER -> "Recheck the original world evidence and continue this exact operation. Foreign cells remain preserved; no new operation is started.";
            case EVENT_ACK_MEDIA -> "Acknowledge uncertain delivery without claiming it was received. No media or Region changes are replayed. You may deliberately allow another run afterward.";
            case EVENT_SOURCE_COMPLETE -> "Record the reviewed activity as having happened. Its original flag snapshot is retained; configured Events may become eligible. No block, trade, prayer or item operation is replayed.";
            case EVENT_SOURCE_CANCEL -> "Record the reviewed activity as not having happened. It will not trigger an Event. No original gameplay operation is replayed.";
            case EVENT_SOURCE_RELOAD -> "Reload the server's repaired source journal. This does not confirm uncertain activities or replay gameplay; unresolved evidence still requires review.";
            case CONDITION_SET -> "Turn this flag " + ("true".equals(argument)?"On":"Off") + ". Turning it On can trigger Events that require it.";
            case SESSION_START -> "Start a play window and unfreeze world simulation. Bound loot chests receive their configured session fill, replacing contents.";
            case SESSION_END -> "Finish the current play window and freeze world simulation. Campaign progress remains saved.";
            case SESSION_PREPARE_REPLAY -> "Chronicle will archive this run and clear its assignments and progress now. The current terrain, chests, authored setup and character cards carry forward. Players can stay connected while you prepare the next cast.";
            case SITE_DELETE -> "Delete this saved site. Systems pinned to it will require a new assignment.";
            case REGION_SAVE -> "Replace the bounds of this region under the same ID. References to its previous revision must be reviewed." + (state.detail().area() == null ? "" : " Saved states become unavailable and must be recaptured." + (state.detail().area().consumers().isEmpty() ? "" : " Consumers: " + String.join(", ", state.detail().area().consumers())));
            case REGION_NEW -> "Start a new draft named " + argument + ", replacing your current draft. Save any bounds you want to keep before continuing.";
            case REGION_EDIT -> "Load this region's saved bounds into your current draft. Unsaved positions in the previous draft will be discarded.";
            default -> "Apply this change to the selected target.";
        };
        String target = state.detail().title();
        if (control.action() == Action.CHEST_BIND) target = state.detail().facts().stream().filter(f -> f.label().equals("Looked-at container")).map(f -> f.value()).findFirst().orElse("No supported container in reach");
        confirmation = control.action() == Action.SESSION_PREPARE_REPLAY
                ? new Confirmation("Prepare replay", effect, state.token(), send)
                : new Confirmation(control.label(), "Target: " + blank(target, id) + "\n" + effect, state.token(), send);
        clearAndInit();
    }

    private void request(Action action, Page page, String id, String argument, int index, String filter, String query, boolean background) {
        request(action, page, id, argument, state.token(), index, filter, query, background);
    }
    private void request(Action action, Page page, String id, String argument, long token, int index, String filter, String query, boolean background) {
        if (pending) return;
        if (!background) { EventPoolEditorClient.cancel(this); GameSetupClientActions.cancel(this); }
        if (!ClientPlayNetworking.canSend(CoreMenuPayloads.Request.ID)) { notice = "Chronicle menu is unavailable; reopen it with the matching client pack."; return; }
        ClientPlayNetworking.send(new CoreMenuPayloads.Request(action, page, id, argument, token, index, filter, query));
        pending = true; refreshPending = background; requestedAction = action; pendingTicks = idleTicks = 0;
        // Keep the current widgets, focus and hover state until authoritative data arrives.
        // Button callbacks reject duplicates; pending transport is not a disabled visual state.
    }

    /** Opens a local book form; only its explicit save callback crosses the menu protocol. */
    private void openBookEditor(BookDefinition book, BookEditorScreen.Mode mode, boolean creating) {
        long editorToken = state.token();
        BookEditorScreen[] editor = new BookEditorScreen[1];
        editor[0] = new BookEditorScreen(this, book, mode, creating, value -> {
            failedBookEditor = editor[0];
            failedBookToken = editorToken;
            client.setScreen(this);
            request(creating ? Action.BOOK_CREATE : Action.BOOK_SAVE, Page.BOOKS_LORE, value.id(), new Gson().toJson(value), editorToken,
                    state.index(), state.filter(), "", false);
        });
        client.setScreen(editor[0]);
    }

    /** Opens the local draft editor after the server has pinned the available points and books. */
    private void openRoleEditor(RoleForm form) {
        long editorToken = state.token();
        PlayerRoleEditorScreen[] editor = new PlayerRoleEditorScreen[1];
        editor[0] = new PlayerRoleEditorScreen(this, form.definition(), form.points(), form.books(), editorToken, form.creating(), value -> {
            failedRoleEditor = editor[0];
            failedRoleToken = editorToken;
            client.setScreen(this);
            request(form.creating() ? Action.ROLE_CREATE : Action.ROLE_SAVE, Page.PLAYER_ROLES, value.id(), new Gson().toJson(value), editorToken,
                    state.index(), state.filter(), "", false);
        });
        client.setScreen(editor[0]);
    }

    /** Opens a complete local event draft after the server has pinned it. */
    private void openEventEditor(EventEditorForm form) {
        EventEditorScreen[] editor = new EventEditorScreen[1];
        editor[0] = new EventEditorScreen(this, form, new EventEditorScreen.Transport() {
            @Override public void requestCatalog(CatalogAddPopup popup, String kind, String query, int page) {
                requestEventCatalog(editor[0], popup, kind, query, page);
            }
            @Override public void save(EventEditorForm value) { sendEventEditor(editor[0], value, false); }
            @Override public void preview(EventEditorForm value) { sendEventEditor(editor[0], value, true); }
            @Override public void showBounds(EventEditorForm.Change change) { showEventBounds(editor[0], change); }
        });
        client.setScreen(editor[0]);
    }

    private void openEncounterEditor(EncounterEditorForm form){EncounterEditorScreen[] editor=new EncounterEditorScreen[1];editor[0]=new EncounterEditorScreen(this,form,new EncounterEditorScreen.Transport(){@Override public void catalog(CatalogAddPopup popup,String kind,String query,int page){if(editor[0].openingToken()!=state.token()){popup.markStale();return;}if(pending)return;pendingEncounterEditor=editor[0];request(Action.OPTIONS,Page.ENCOUNTER_GROUPS,state.selected(),kind,editor[0].openingToken(),page,state.filter(),query,false);}@Override public void save(EncounterEditorForm value){if(editor[0].openingToken()!=state.token()){editor[0].rejected("Chronicle changed. Reopen the encounter group before saving.",true);return;}if(pending)return;pendingEncounterEditor=editor[0];request(value.creating()?Action.ENCOUNTER_CREATE:Action.ENCOUNTER_SAVE,Page.ENCOUNTER_GROUPS,value.id(),new Gson().toJson(value),editor[0].openingToken(),state.index(),state.filter(),"",false);}});client.setScreen(editor[0]);}

    private void openDeathRuleEditor(DeathEditorForm form) {
        DeathRuleEditorScreen[] editor = new DeathRuleEditorScreen[1];
        editor[0] = new DeathRuleEditorScreen(this, form, new DeathRuleEditorScreen.Transport() {
            @Override public void catalog(DeathRuleEditorScreen source, io.github.chronicle.core.death.DeathPolicy.Kind kind, String query, int page) {
                if (source.openingToken() != state.token()) { source.rejected("Chronicle changed. Reopen the death rule before searching.", true); return; }
                if (pending) { source.rejected("Wait for the current Chronicle request.", false); return; }
                pendingDeathRuleEditor = source;
                request(Action.OPTIONS, Page.DEATH, state.selected(), "DEATH_" + kind.name(), source.openingToken(), page, state.filter(), query, false);
            }
            @Override public void save(DeathRuleEditorScreen source, io.github.chronicle.core.death.DeathPolicy.Rule value) {
                if (source.openingToken() != state.token()) { source.rejected("Chronicle changed. Reopen the death rule before saving.", true); return; }
                if (pending) { source.rejected("Wait for the current Chronicle request.", false); return; }
                pendingDeathRuleEditor = source;
                request(Action.DEATH_RULE_SAVE, Page.DEATH, state.selected(), new Gson().toJson(value), source.openingToken(), state.index(), "RULES", "", false);
            }
            @Override public void cancel(DeathRuleEditorScreen source) {
                pendingDeathRuleEditor = null;
                client.setScreen(CoreMenuScreen.this);
                request(Action.OPEN, Page.DEATH, state.selected(), "", state.index(), "RULES", "", false);
            }
        });
        client.setScreen(editor[0]);
    }

    private void requestEventCatalog(EventEditorScreen editor, CatalogAddPopup popup, String kind, String query, int page) {
        if (editor.openingToken() != state.token()) { popup.markStale(); return; }
        if (pending) return;
        pendingEventEditor = editor;
        request(Action.OPTIONS, Page.EVENTS, state.selected(), kind, editor.openingToken(), page, state.filter(), query, false);
    }

    private void sendEventEditor(EventEditorScreen editor, EventEditorForm form, boolean preview) {
        if (editor.openingToken() != state.token()) { editor.rejected("Chronicle changed. Reopen the event before saving.", true); return; }
        if (pending) return;
        pendingEventEditor = editor;
        request(preview ? Action.EVENT_DRAFT_PREVIEW : (form.creating() ? Action.EVENT_CREATE : Action.EVENT_DEFINITION_SAVE),
                Page.EVENTS, form.id(), new Gson().toJson(form), editor.openingToken(), state.index(), state.filter(), "", false);
    }

    private void showEventBounds(EventEditorScreen editor, EventEditorForm.Change change) {
        if (editor.openingToken() != state.token()) { editor.rejected("Chronicle changed. Reopen the event before showing bounds.", true); return; }
        if (pending) return;
        pendingEventEditor = editor;
        request(Action.EVENT_SHOW_BOUNDS, Page.EVENTS, change.regionId(), change.state(), editor.openingToken(), state.index(), state.filter(), "", false);
    }

    private void openDepartureEditor(DepartureForm form) {
        DepartureEditorScreen[] editor = new DepartureEditorScreen[1];
        editor[0] = new DepartureEditorScreen(this, form, state.token(), draft -> {
            failedDepartureEditor = editor[0];
            client.setScreen(this);
            request(form.creating() ? Action.DEPARTURE_CREATE : Action.DEPARTURE_SAVE, state.page(), state.page() == Page.LOCATIONS ? detailId() : draft.id(), draft.json(), state.index(), state.filter(), "", false);
        }, draft -> {
            failedDepartureEditor = editor[0];
            client.setScreen(this);
            request(Action.DEPARTURE_BIND_LOOK, state.page(), state.page() == Page.LOCATIONS ? detailId() : draft.id(), draft.json(), state.index(), state.filter(), "", false);
        });
        client.setScreen(editor[0]);
    }
    private void openAreaChoice(String title, String message, List<String> choices, java.util.function.Consumer<String> selected) {
        openAreaChoice(title,message,choices,selected,false);
    }
    private void openAreaChoice(String title,String message,List<String> choices,java.util.function.Consumer<String> selected,boolean savedOnly){
        java.util.Set<String> disabled=new java.util.HashSet<>();
        AreaForm form=state.detail()==null?null:state.detail().area();
        if(savedOnly&&form!=null){if(!form.startSaved()||form.stale())disabled.add("start");if(!form.endSaved()||form.stale())disabled.add("end");}
        client.setScreen(new AreaStateScreen(this,title,message,choices,selected,disabled));
    }
    private int areaDetails(AreaForm form, List<Control> controls, int x, int cursor, int width) {
        if(!debug)return cursor;
        drawLine("Start: " + (form.startSaved() ? "saved" : "missing") + " · End: " + (form.endSaved() ? "saved" : "missing"), x, cursor, width, 0xFFCCCCCC); cursor += 12;
        if (form.stale()) { drawLine("Region changed: recapture saved states before using them.", x, cursor, width, 0xFFFFCC66); cursor += 12; }
        if (form.busy()) { drawLine("Area operation in progress: " + form.operationStage(), x, cursor, width, 0xFFFFCC66); cursor += 12; }
        if (!form.problem().isBlank()) { cursor = wrapped(form.problem(), x, cursor, width, 0xFFFF9966, 2); }
        if (debug && !form.consumers().isEmpty()) { cursor = wrapped("Consumers: " + String.join(", ", form.consumers()), x, cursor, width, 0xFFA0A0A0, 3); }
        return cursor;
    }

    private void sendKeep(BookKeepScreen.Request keep) {
        com.google.gson.JsonObject value = new com.google.gson.JsonObject();
        value.addProperty("bookId", keep.bookId()); value.addProperty("tableId", keep.tableId()); value.addProperty("override", keep.override());
        client.setScreen(this);
        request(keep.action(), state.page(), detailId(), value.toString(), state.index(), state.filter(), "", false);
    }

    private void sendBookGive(BookGiveScreen.Request give) {
        if (give.openingToken() != state.token()) {
            notice = "The Chronicle state changed. Review the book again.";
            clearAndInit();
            return;
        }
        request(give.action(), Page.BOOKS_LORE, give.bookId(), give.targetId(), give.openingToken(),
                state.index(), state.filter(), "", false);
    }

    private void sendRoleChoice(PlayerRoleChoiceScreen.Request choice) {
        if (choice.token() != state.token()) {
            notice = "The Chronicle state changed. Review the player role again.";
            clearAndInit();
            return;
        }
        request(choice.action(), Page.PLAYERS, choice.playerId(), choice.roleId(), choice.token(),
                state.index(), state.filter(), "", false);
    }

    private void saveDirectBook(BookChance direct) {
        client.setScreen(this);
        request(Action.CHEST_BOOK_SET, Page.CHESTS, detailId(), new Gson().toJson(direct), state.index(), state.filter(), "", false);
    }
    private void clearDirectBook() {
        client.setScreen(this);
        request(Action.CHEST_BOOK_SET, Page.CHESTS, detailId(), "clear", state.index(), state.filter(), "", false);
    }
    private void cancelDirectBookPicker() {
        client.setScreen(this);
        cancelPicker();
    }

    @Override public void tick() {
        if (pending) { if (++pendingTicks >= RESPONSE_TIMEOUT) { pending = false; refreshPending = false; notice = "No server response after 10 seconds. Try Refresh."; if (limitDialogStage != LimitDialogStage.NONE) { limitDialogStage = LimitDialogStage.ERROR; limitServerProblem = "No server response. Close and reopen Block limits."; } clearAndInit(); } return; }
        if (confirmation != null || pickerAction != null || limitDialogStage == LimitDialogStage.LOADING || limitDialogStage == LimitDialogStage.CHOOSE) return;
        if (++idleTicks >= REFRESH_TICKS) request(Action.REFRESH, state.page(), detailId(), "", state.index(), state.filter(), "", true);
    }
    @Override public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        if (limitDialogStage != LimitDialogStage.NONE) {
            if (limitDialogStage == LimitDialogStage.CHOOSE && limitDialogBounds != null
                    && mouseX >= limitDialogBounds.x() && mouseX < limitDialogBounds.x() + limitDialogBounds.width()
                    && mouseY >= limitDialogBounds.y() && mouseY < limitDialogBounds.y() + limitDialogBounds.height()) {
                int entries = limitForm().types().size();
                limitChooserOffset = Math.clamp(limitChooserOffset + (verticalAmount < 0 ? 1 : -1), 0, Math.max(0, entries - 7));
                clearAndInit();
            }
            return true;
        }
        if (mouseX >= detailX && mouseX < detailX + detailWidth && mouseY >= detailY && mouseY < detailY + detailHeight && state.detail() != null && state.picker() == null) {
            detailScroll = Math.max(0, Math.min(Math.max(0, detailContentHeight - detailHeight + 12), detailScroll + (verticalAmount < 0 ? 20 : -20)));
            clearAndInit();
            return true;
        }
        CoreMenuLayout.Layout current = activeLayout();
        if (mouseY >= current.bodyTop() && mouseY < current.bodyBottom()) { listOffset = Math.max(0, listOffset + (verticalAmount < 0 ? 1 : -1)); clearAndInit(); return true; }
        return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }
    @Override public boolean keyPressed(KeyInput input) {
        if (limitDialogStage != LimitDialogStage.NONE && input.key() == 256) {
            closeLimitDialog();
            return true;
        }
        return super.keyPressed(input);
    }
    @Override public void render(DrawContext context, int mouseX, int mouseY, float deltaTicks) {
        CoreMenuLayout.Layout current = activeLayout();
        context.drawGuiTexture(RenderPipelines.GUI_TEXTURED, POPUP, current.frame().x(), current.frame().y(), current.frame().width(), current.frame().height());
        context.drawTextWithShadow(textRenderer, Text.literal("Chronicle"), current.content().x(), current.headerY() + 5, 0xFFFFFFFF);
        boolean showWait = CoreMenuPresentation.showPendingWait(pending, pendingTicks, debug);
        String message = notice.isBlank() ? (showWait ? "Waiting for server..." : "Choose an item, then use the actions on the right.") : notice;
        if (CoreMenuPresentation.showFooterMessage(notice, showWait, debug))
            draw(context, message, current.mainLeft(), current.feedbackY(), Math.max(1, current.content().right() - 60 - current.mainLeft()), state.success() ? 0xFF77FF77 : 0xFFFFCC66);
        if (debug && !state.clock().isBlank())
            draw(context, state.clock(), current.mainLeft(), current.footerY() + 5,
                    Math.max(1, current.content().right() - 60 - current.mainLeft()), 0xFFA0A0A0);
        for (RenderLine line : renderLines) if (line.top() == 0 || (line.y() >= line.top() && line.y() + 9 <= line.bottom()))
            draw(context, line.value(), line.x(), line.y(), line.width(), line.color());
        super.render(context, mouseX, mouseY, deltaTicks);
    }
    @Override public boolean shouldPause() { return false; }
    @Override public void removed() { EventPoolEditorClient.cancel(this); GameSetupClientActions.cancel(this); super.removed(); }
    @Override public void close() { CoreMenuClient.remember(this); CoreMenuClient.closed(state.token()); super.close(); }

    private void setDebug(boolean value) {
        if (debug == value) return;
        debug = value;
        EditorMenuPreferences.setDebug(value);
        clearAndInit();
    }

    private void loadForms(Detail detail) {
        if (detail == null) return;
        if (detail.event() != null) { eventMode = detail.event().mode(); eventRegion = detail.event().region(); eventFlag = detail.event().flag(); eventSecondsDraft = Long.toString(detail.event().seconds()); }
        if (detail.region() != null) { regionFirst = detail.region().first(); regionSecond = detail.region().second(); }
        if (detail.lore() != null) for (var book : detail.lore().refs()) bookSummaries.put(book.id(), book);
        if (detail.loot() != null) { lootBase = lootDraft = detail.loot(); lootDraftStale=false; lootEntry = lootBook = -1; lootEntryOffset = lootBookOffset = 0; refillMinutesDraft = Double.toString(detail.loot().refillMinutes()); lootValidation = ""; lootInputDrafts.clear(); loreChanceDrafts.clear(); }
    }
    private void restoreLootHandoff(LootType current) {
        var saved=lootHandoffs.remove(current.id());if(saved==null)return;
        lootDraft=saved.draft();lootBase=saved.base();lootDraftStale=!current.equals(saved.base());
        lootEntry=saved.entry();lootBook=saved.book();lootEntryOffset=saved.entryOffset();lootBookOffset=saved.bookOffset();lootBooksTab=saved.booksTab();
        refillMinutesDraft=saved.refill();lootValidation=saved.validation();lootInputDrafts.clear();saved.items().forEach((key,value)->lootInputDrafts.put(key,value.clone()));
        loreChanceDrafts.clear();loreChanceDrafts.putAll(saved.books());
        notice=lootDraftStale?"Table changed while viewing the book. Local draft retained; reload loot configuration to discard it.":"Unsaved loot-table draft restored.";
    }
    private CoreMenuLayout.Layout activeLayout() {
        return layout == null ? CoreMenuLayout.forViewport(width, height) : layout;
    }
    private BoundsProbe boundsFor(String label) {
        ButtonWidget button = buttons.get(label);
        return button == null ? null : new BoundsProbe(button.getX(), button.getY(), button.getWidth(), button.getHeight());
    }
    private String detailId() { return state.detail() == null ? selected : state.detail().id(); }
    private boolean canEditLoot() { return state.editing() && state.editable() && state.hold().isBlank() && !lootDraftStale; }
    private void button(String label, int x, int y, int w, int h, Runnable action, String hint, boolean enabled) {
        button(label, x, y, w, h, action, hint, enabled, false);
    }
    private void button(String label, int x, int y, int w, int h, Runnable action, String hint, boolean enabled, boolean allowWhilePending) {
        ButtonWidget button = addDrawableChild(ButtonWidget.builder(Text.literal(textRenderer.trimToWidth(label, Math.max(1, w - 8))), ignored -> {
            // Preserve normal rendering during transport without allowing another action to race it.
            if (!pending || allowWhilePending) action.run();
        }).dimensions(x, y, Math.max(1, w), h).build());
        button.active = enabled; button.setTooltip(Tooltip.of(Text.literal(hint == null ? "" : hint))); buttons.put(label, button);
    }
    private void button(String label, int x, int y, int w, Runnable action, String hint, boolean enabled) { button(label, x, y, w, 18, action, hint, enabled); }
    private void drawListHeader(String value, int x, int y, int width) { drawLine(value, x, y + 4, width, 0xFFFFFFFF); }
    private void drawLine(String value, int x, int y, int available, int color) { renderLines.add(new RenderLine(value, x, y, available, color, layingOutDetail ? clipTop : 0, layingOutDetail ? clipBottom : 0)); }
    private void draw(DrawContext context, String value, int x, int y, int available, int color) { if (context != null) context.drawTextWithShadow(textRenderer, Text.literal(textRenderer.trimToWidth(value, Math.max(1, available))), x, y, color); }
    private int wrapped(String value, int x, int y, int width, int color, int maxLines) {
        int line = 0;
        for (var ordered : textRenderer.wrapLines(Text.literal(value), Math.max(1, width))) {
            if (line >= maxLines) break;
            StringBuilder plain = new StringBuilder();
            ordered.accept((index, style, codePoint) -> { plain.appendCodePoint(codePoint); return true; });
            drawLine(plain.toString(), x, y + line * 10, width, color);
            line++;
        }
        return y + Math.max(1, line) * 10;
    }
    private static String pretty(String value) { return value.isBlank() ? "none" : value.substring(0, 1) + value.substring(1).toLowerCase(Locale.ROOT); }
    private static String bookRuleLabel(BookDefinition.Rule rule) { return switch (rule) { case OFF -> "Distribution off"; case ONCE -> "Spawn once"; case UNTIL_FOUND -> "Until found"; case REPEAT -> "Repeat"; }; }
    private static String navigationLabel(Page page) {
        for (int index = 0; index < NAVIGATION.length; index++) if (NAVIGATION[index] == page) return NAVIGATION_LABELS[index];
        return page.name();
    }
    private static String next(String value, String... values) { for (int i = 0; i < values.length; i++) if (values[i].equals(value)) return values[(i + 1) % values.length]; return values[0]; }
    private static String blank(String value, String fallback) { return value == null || value.isBlank() ? fallback : value; }
    private record Confirmation(String title, String body, long token, Runnable execute, Runnable cancel) {
        Confirmation(String title,String body,long token,Runnable execute){this(title,body,token,execute,()->{});}
    }
    private record PendingPicker(Action action, String id, String kind) { }
    private enum LimitDialogStage { NONE, LOADING, CHOOSE, EDIT, STALE, ERROR }
    private String debugLabel() { return "Debug: " + (debug ? "on" : "off"); }
    private record RenderLine(String value, int x, int y, int width, int color, int top, int bottom) { }
    public record ButtonProbe(int identity, boolean active, boolean hovered, boolean focused) { }
    /** Rectangle reported by the native smoke harness in logical GUI coordinates. */
    public record BoundsProbe(int x, int y, int width, int height) { }
    /** A visible button or text field reported by the native smoke harness. */
    public record WidgetBounds(String label, int x, int y, int width, int height) { }
    /** Header control positions reported by the native smoke harness. */
    public record HeaderBoundsForTest(BoundsProbe refresh, BoundsProbe debug, BoundsProbe editing) { }
}
