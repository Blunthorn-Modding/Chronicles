package io.github.chronicle.core.client;

import io.github.chronicle.core.death.DeathPolicy;
import io.github.chronicle.core.menu.CoreMenuModel;
import io.github.chronicle.core.menu.DeathEditorForm;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Local rule draft, with the searchable condition selector in the same popup. */
public final class DeathRuleEditorScreen extends Screen {
    private static final Identifier POPUP = Identifier.ofVanilla("popup/background");
    private static final List<String> CAUSE_GROUPS = List.of("", "Combat", "Projectiles", "Explosions", "Fire & heat",
            "Falling & impacts", "Environment", "Magic", "Other", "Mod damage");

    public interface Transport {
        void catalog(DeathRuleEditorScreen source, DeathPolicy.Kind kind, String query, int page);
        void save(DeathRuleEditorScreen source, DeathPolicy.Rule rule);
        void cancel(DeathRuleEditorScreen source);
    }

    private final CoreMenuScreen parent;
    private final Transport transport;
    private final long openingToken;
    private final boolean creating;
    private final UUID id;
    private String name, problem = "";
    private DeathPolicy.Outcome outcome;
    private DeathPolicy.Match match;
    private final List<DeathPolicy.Condition> conditions = new ArrayList<>();
    private final Map<String, String> labels = new HashMap<>();
    private boolean stale, waiting, choosing, lastPageFromEnd;
    private int conditionOffset, optionOffset, visibleOptions, editingCondition = -1;
    private DeathPolicy.Kind pickerKind;
    private CoreMenuModel.Picker picker;
    private String search = "", group = "", seconds = "5";
    private final LinkedHashSet<String> chosen = new LinkedHashSet<>();
    private ButtonWidget save;
    private int panelX, panelY, panelWidth, panelHeight;

    public DeathRuleEditorScreen(CoreMenuScreen parent, DeathEditorForm initial, Transport transport) {
        super(Text.literal(initial.creating() ? "Create death rule" : "Edit death rule"));
        this.parent = parent;
        this.transport = transport;
        openingToken = parent.state().token();
        id = initial.id(); creating = initial.creating(); name = initial.name(); outcome = initial.outcome(); match = initial.match();
        conditions.addAll(initial.conditions()); labels.putAll(initial.labels());
    }

    public CoreMenuScreen parentMenu() { return parent; }
    public long openingToken() { return openingToken; }

    public void serverUpdated(CoreMenuModel.View view) {
        waiting = false;
        stale |= view.token() != openingToken || !view.operator() || !view.editing() || !view.editable() || !view.hold().isBlank();
        if (!view.success()) problem = view.message();
        if (choosing && view.picker() != null && view.picker().kind().equals("DEATH_" + pickerKind.name())) {
            picker = view.picker();
            for (var entry : picker.entries()) labels.put(key(pickerKind, entry.id()), entry.label());
            optionOffset = lastPageFromEnd ? Math.max(0, picker.entries().size() - visibleOptions) : 0;
            lastPageFromEnd = false;
        }
        if (client.currentScreen == this) clearAndInit();
    }

    public void rejected(String message, boolean changed) {
        waiting = false; stale |= changed;
        problem = message == null || message.isBlank() ? "The server rejected this rule." : message;
        if (client.currentScreen == this) clearAndInit();
    }

    @Override protected void init() {
        clearChildren();
        panelWidth = Math.min(360, width - 18);
        int preferredHeight = choosing ? 290 : 180 + Math.max(2, Math.min(5, conditions.size())) * 20;
        panelHeight = Math.min(preferredHeight, height - 12);
        panelX = (width - panelWidth) / 2; panelY = (height - panelHeight) / 2;
        int x = panelX + 8, y = panelY, w = panelWidth - 16;
        if (choosing) buildPicker(x, y, w); else buildRule(x, y, w);
        int footer = y + panelHeight - 25;
        button(choosing ? "Back" : "Cancel", x, footer, 88, this::close, "Return without saving", !waiting);
        save = button(choosing ? editingCondition < 0 ? "Add condition" : "Save condition" : "Save rule",
                x + 92, footer, w - 92, choosing ? this::saveCondition : this::saveRule, "Save the current draft", false);
        updateSave();
    }

    private void buildRule(int x, int y, int w) {
        field(x, y + 18, w, "Rule name", name, DeathPolicy.MAX_NAME_LENGTH, value -> { name = value; updateSave(); });
        hint("Outcome", x, y + 49, w);
        int third = (w - 4) / 3;
        var outcomes = DeathPolicy.Outcome.values();
        for (int i = 0; i < outcomes.length; i++) {
            var value = outcomes[i];
            choice(value.label(), outcome == value, x + i * (third + 2), y + 60, i == 2 ? w - 2 * (third + 2) : third,
                    () -> { outcome = value; clearAndInit(); }, "Death outcome");
        }
        hint("Match", x, y + 80, w);
        int half = (w - 4) / 2;
        choice("All conditions", match == DeathPolicy.Match.ALL, x, y + 91, half,
                () -> { match = DeathPolicy.Match.ALL; clearAndInit(); }, "Every condition must match");
        choice("Any condition", match == DeathPolicy.Match.ANY, x + half + 4, y + 91, w - half - 4,
                () -> { match = DeathPolicy.Match.ANY; clearAndInit(); }, "At least one condition must match");

        int rows = Math.max(1, (panelHeight - 180) / 20);
        conditionOffset = Math.clamp(conditionOffset, 0, Math.max(0, conditions.size() - rows));
        button("+ Add condition", x, y + 113, w - 44, () -> openCondition(-1), "Choose a condition and its values",
                usable() && conditions.size() < DeathPolicy.MAX_CONDITIONS_PER_RULE && totalValues(-1) < DeathPolicy.MAX_VALUES_PER_RULE);
        button("↑", x + w - 40, y + 113, 18, () -> { conditionOffset--; clearAndInit(); }, "Earlier conditions", conditionOffset > 0);
        button("↓", x + w - 20, y + 113, 20, () -> { conditionOffset++; clearAndInit(); }, "More conditions", conditionOffset + rows < conditions.size());
        for (int row = 0; row < rows && conditionOffset + row < conditions.size(); row++) {
            int index = conditionOffset + row;
            var condition = conditions.get(index); int rowY = y + 135 + row * 20;
            String description = condition.kind().label() + " · " + summary(condition);
            button(description, x, rowY, w - 92, () -> openCondition(index), description, usable());
            button("Edit", x + w - 88, rowY, 42, () -> openCondition(index), "Edit values", usable());
            button("Remove", x + w - 44, rowY, 44, () -> { conditions.remove(index); clearAndInit(); }, "Remove this condition", usable());
        }
        if (conditions.isEmpty()) hint("Add at least one condition.", x, y + 140, w);
    }

    private void buildPicker(int x, int y, int w) {
        int third = (w - 4) / 3;
        var kinds = DeathPolicy.Kind.values();
        for (int i = 0; i < kinds.length; i++) {
            var kind = kinds[i]; int col = i % 3;
            choice(kind.label(), pickerKind == kind, x + col * (third + 2), y + 18 + (i / 3) * 19,
                    col == 2 ? w - 2 * (third + 2) : third, () -> changeKind(kind), kind.label());
        }
        int searchY = y + 76;
        field(x, searchY, w - 104, "Search " + pickerKind.label().toLowerCase(java.util.Locale.ROOT), search, 200, value -> search = value);
        button("Find", x + w - 100, searchY + 11, 34, () -> requestPage(0, false), "Search this category", usable());
        button(group.isBlank() ? "All groups" : group, x + w - 64, searchY + 11, 64, this::cycleGroup, "Choose group (click to cycle): " + (group.isBlank() ? "All groups" : group), usable() && groups().size() > 1);
        int header = y + 108;
        if (pickerKind == DeathPolicy.Kind.RECENT_ATTACKER) {
            var duration = addDrawableChild(new TextFieldWidget(textRenderer, x, header, 46, 18, Text.literal("Seconds")));
            duration.setMaxLength(2); duration.setText(seconds); duration.setChangedListener(value -> { seconds = value; updateSave(); }); duration.active = usable();
            hint("Within the last 1–60 active seconds", x + 52, header + 5, w - 52);
            header += 22;
        }
        int toolY = y + panelHeight - 63;
        visibleOptions = Math.max(1, (toolY - header - 13) / 19);
        List<CoreMenuModel.Entry> entries = picker == null ? List.of() : picker.entries();
        optionOffset = Math.clamp(optionOffset, 0, Math.max(0, entries.size() - visibleOptions));
        String selection = chosen.size() + " selected" + (picker == null ? "" : " · Page " + (picker.page() + 1) + "/" + picker.pages());
        hint(selection, x, header, w - 44);
        boolean previous = picker != null && (optionOffset > 0 || picker.page() > 0);
        boolean next = picker != null && (optionOffset + visibleOptions < entries.size() || picker.page() + 1 < picker.pages());
        button("↑", x + w - 40, header - 3, 18, () -> scrollOptions(-1), "Earlier choices", usable() && previous);
        button("↓", x + w - 20, header - 3, 20, () -> scrollOptions(1), "More choices", usable() && next);
        for (int row = 0; row < visibleOptions && optionOffset + row < entries.size(); row++) {
            var entry = entries.get(optionOffset + row);
            choice(entry.label(), chosen.contains(entry.id()), x, header + 14 + row * 19, w,
                    () -> toggle(entry), entry.kind() + " · " + entry.id());
        }
        if (entries.isEmpty()) hint(waiting ? "Loading choices…" : "No matching choices.", x, header + 16, w);
        int half = (w - 4) / 2;
        button("Select visible", x, toolY, half, this::selectVisible, "Select the choices currently shown", usable() && !entries.isEmpty() && chosen.size() < valueLimit());
        button("Clear", x + half + 4, toolY, w - half - 4, () -> { chosen.clear(); clearAndInit(); }, "Clear selected values", usable() && !chosen.isEmpty());
    }

    private void openCondition(int index) {
        editingCondition = index; chosen.clear(); search = group = ""; problem = "";
        if (index < 0) { pickerKind = DeathPolicy.Kind.CAUSE; seconds = "5"; }
        else {
            var condition = conditions.get(index); pickerKind = condition.kind(); chosen.addAll(condition.values());
            seconds = Integer.toString(condition.recentSeconds() == 0 ? 5 : condition.recentSeconds());
        }
        choosing = true; picker = null; optionOffset = 0; requestPage(0, false);
    }

    private void changeKind(DeathPolicy.Kind value) {
        if (!usable() || value == pickerKind) return;
        pickerKind = value; chosen.clear(); search = group = ""; seconds = "5"; picker = null; requestPage(0, false);
    }

    private List<String> groups() {
        return switch (pickerKind) {
            case CAUSE -> CAUSE_GROUPS;
            case ATTACKER, RECENT_ATTACKER -> List.of("", "General", "Entity type");
            case SURFACE -> List.of("", "Block", "Block tag");
            default -> List.of("");
        };
    }

    private void cycleGroup() {
        var options = groups(); group = options.get((options.indexOf(group) + 1) % options.size()); requestPage(0, false);
    }

    private void requestPage(int page, boolean fromEnd) {
        if (!usable()) return;
        waiting = true; lastPageFromEnd = fromEnd; problem = ""; clearAndInit();
        transport.catalog(this, pickerKind, group.isBlank() ? search.trim() : group + "\n" + search.trim(), page);
    }

    private void scrollOptions(int direction) {
        if (picker == null || !usable()) return;
        int max = Math.max(0, picker.entries().size() - visibleOptions);
        if (direction < 0 && optionOffset == 0 && picker.page() > 0) requestPage(picker.page() - 1, true);
        else if (direction > 0 && optionOffset == max && picker.page() + 1 < picker.pages()) requestPage(picker.page() + 1, false);
        else { optionOffset = Math.clamp(optionOffset + direction, 0, max); clearAndInit(); }
    }

    private void toggle(CoreMenuModel.Entry entry) {
        if (!usable()) return;
        if (!chosen.remove(entry.id())) {
            if (chosen.size() >= valueLimit()) { problem = "Selection limit reached."; clearAndInit(); return; }
            chosen.add(entry.id());
        }
        labels.put(key(pickerKind, entry.id()), entry.label()); problem = ""; clearAndInit();
    }

    private void selectVisible() {
        if (picker == null || !usable()) return;
        for (int i = optionOffset; i < Math.min(picker.entries().size(), optionOffset + visibleOptions); i++) {
            var entry = picker.entries().get(i);
            if (chosen.size() >= valueLimit()) break;
            chosen.add(entry.id()); labels.put(key(pickerKind, entry.id()), entry.label());
        }
        clearAndInit();
    }

    private int totalValues(int exclude) {
        int total = 0;
        for (int i = 0; i < conditions.size(); i++) if (i != exclude) total += conditions.get(i).values().size();
        return total;
    }

    private int valueLimit() { return Math.min(DeathPolicy.MAX_VALUES_PER_CONDITION, DeathPolicy.MAX_VALUES_PER_RULE - totalValues(editingCondition)); }
    private int recentSeconds() {
        if (pickerKind != DeathPolicy.Kind.RECENT_ATTACKER) return 0;
        try { return Integer.parseInt(seconds); } catch (NumberFormatException ignored) { return -1; }
    }
    private boolean validCondition() { return !chosen.isEmpty() && chosen.size() <= valueLimit() && (pickerKind != DeathPolicy.Kind.RECENT_ATTACKER || recentSeconds() >= 1 && recentSeconds() <= 60); }
    private boolean validRule() { return !name.trim().isBlank() && !conditions.isEmpty() && totalValues(-1) <= DeathPolicy.MAX_VALUES_PER_RULE; }
    private boolean usable() { return !stale && !waiting; }
    private void updateSave() { if (save != null) save.active = usable() && (choosing ? validCondition() : validRule()); }

    private void saveCondition() {
        if (!usable() || !validCondition()) return;
        var condition = new DeathPolicy.Condition(pickerKind, List.copyOf(chosen), recentSeconds());
        if (editingCondition < 0) conditions.add(condition); else conditions.set(editingCondition, condition);
        backToRule();
    }

    private void backToRule() { choosing = false; editingCondition = -1; picker = null; problem = ""; clearAndInit(); }

    private void saveRule() {
        if (!usable() || !validRule()) return;
        try {
            var rule = new DeathPolicy.Rule(id, name.trim(), outcome, match, List.copyOf(conditions));
            waiting = true; problem = ""; clearAndInit(); transport.save(this, rule);
        } catch (IllegalArgumentException error) { rejected(error.getMessage(), false); }
    }

    private String summary(DeathPolicy.Condition condition) {
        var selected = condition.values().stream().map(value -> labels.getOrDefault(key(condition.kind(), value), value)).limit(4).toList();
        return String.join(" or ", selected) + (condition.values().size() > 4 ? " +" + (condition.values().size() - 4) : "")
                + (condition.kind() == DeathPolicy.Kind.RECENT_ATTACKER ? " · " + condition.recentSeconds() + "s" : "");
    }

    private static String key(DeathPolicy.Kind kind, String value) { return kind.name() + ":" + value; }

    private void field(int x, int y, int w, String label, String value, int maxLength, java.util.function.Consumer<String> change) {
        hint(label, x, y, w);
        var field = addDrawableChild(new TextFieldWidget(textRenderer, x, y + 11, w, 18, Text.literal(label)));
        field.setMaxLength(maxLength); field.setText(value); field.setChangedListener(change); field.active = usable();
    }

    private void hint(String value, int x, int y, int w) {
        addDrawable((context, mouseX, mouseY, delta) -> context.drawTextWithShadow(textRenderer, Text.literal(textRenderer.trimToWidth(value, w)), x, y, 0xFFCCCCCC));
    }

    private ButtonWidget button(String label, int x, int y, int w, Runnable action, String tooltip, boolean active) {
        var button = addDrawableChild(ButtonWidget.builder(Text.literal(textRenderer.trimToWidth(label, Math.max(1, w - 8))), ignored -> action.run()).dimensions(x, y, w, 18).build());
        button.active = active; if (!tooltip.isBlank()) button.setTooltip(Tooltip.of(Text.literal(tooltip))); return button;
    }

    private void choice(String label, boolean selected, int x, int y, int w, Runnable action, String tooltip) {
        button((selected ? "✓ " : "") + label, x, y, w, action, tooltip, usable());
    }

    @Override public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        context.drawGuiTexture(RenderPipelines.GUI_TEXTURED, POPUP, panelX, panelY, panelWidth, panelHeight);
        context.drawCenteredTextWithShadow(textRenderer, choosing ? Text.literal("Choose condition") : getTitle(), width / 2, panelY + 5, 0xFFFFFFFF);
        String status = stale ? "Server state changed. Reopen this rule." : problem;
        if (!status.isBlank()) context.drawTextWithShadow(textRenderer, Text.literal(textRenderer.trimToWidth(status, panelWidth - 16)), panelX + 8, panelY + panelHeight - 37, 0xFFFF9999);
        super.render(context, mouseX, mouseY, delta);
    }

    @Override public void close() {
        if (waiting) return;
        if (choosing) backToRule(); else transport.cancel(this);
    }
}
