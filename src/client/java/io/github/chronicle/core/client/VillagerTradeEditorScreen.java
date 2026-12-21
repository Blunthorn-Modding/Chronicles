package io.github.chronicle.core.client;

import com.google.gson.Gson;
import io.github.chronicle.core.menu.CoreMenuModel.Entry;
import io.github.chronicle.core.menu.CoreMenuModel.Picker;
import io.github.chronicle.core.network.VillagerTradeEditorPayloads.Action;
import io.github.chronicle.core.network.VillagerTradeEditorPayloads.NativeOffer;
import io.github.chronicle.core.network.VillagerTradeEditorPayloads.Request;
import io.github.chronicle.core.network.VillagerTradeEditorPayloads.Response;
import io.github.chronicle.core.network.VillagerTradeEditorPayloads.Sample;
import io.github.chronicle.core.network.VillagerTradeEditorPayloads.View;
import io.github.chronicle.core.trade.VillagerTradePolicy;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;

/** Profession sidebar, per-level trade catalogue and editable offer details. */
final class VillagerTradeEditorScreen extends Screen implements CompanionSetupScreen {
    private static final Gson JSON = new Gson();
    private static final String[] LEVELS = {"Novice", "Apprentice", "Journeyman", "Expert", "Master"};
    private final CoreMenuScreen parent;
    private final UUID token;
    private View view;
    private long revision;
    private boolean editable, dirty, confirmRebuild, showDetails, showSettings;
    private Action pending;
    private int pendingTicks;
    private String notice = "", draws;
    private final List<TradeDraft> trades = new ArrayList<>();
    private final List<Label> labels = new ArrayList<>();
    private final List<ItemIcon> itemIcons = new ArrayList<>();
    private int selected, professionOffset, tradeOffset;
    private ButtonWidget saveButton, discardButton, rebuildButton, selectedTradeButton;

    VillagerTradeEditorScreen(CoreMenuScreen parent, Response response) {
        super(Text.literal("Villager trades"));
        this.parent = parent;
        token = response.token();
        load(response);
    }

    private void load(Response response) {
        view = JSON.fromJson(response.data(), View.class);
        revision = response.revision(); editable = response.editable(); notice = response.notice();
        discard();
    }

    void accept(Response response) {
        if (!token.equals(response.token())) return;
        Action action = pending;
        pending = null; pendingTicks = 0;
        if (action == Action.SAVE && revision == response.revision() && !response.notice().startsWith("Trade pool saved")) {
            editable = response.editable(); notice = response.notice();
        } else load(response);
        clearAndInit();
    }

    private void discard() {
        trades.clear(); view.pool().rules().forEach(rule -> trades.add(new TradeDraft(rule)));
        draws = Integer.toString(view.pool().draws());
        selected = clamp(selected, trades.size());
        dirty = false; confirmRebuild = false;
    }

    @Override protected void init() {
        labels.clear();
        itemIcons.clear();
        selectedTradeButton = null;
        int left = left(), top = top(), panel = panelWidth(), footer = height - 27;
        int professions = professionWidth(), catalogue = tradeWidth();
        int tradeX = left + professions + 6, detailX = tradeX + catalogue + 6, detail = left + panel - detailX;
        boolean narrow = panel < 445;
        if (narrow) {
            catalogue = panel - professions - 6;
            detailX = tradeX;
            detail = catalogue;
        }
        int tabs = panel - professions - 6, tabWidth = (tabs - 8) / LEVELS.length;
        for (int i = 0; i < LEVELS.length; i++) {
            int level = i + 1, x = tradeX + i * (tabWidth + 2);
            var button = button(LEVELS[i], x, top + 23, i == 4 ? left + panel - x : tabWidth,
                    () -> selectPool(view.pool().profession(), level), pending == null);
            if (level == view.pool().level()) selected(button);
        }
        int y = top + 45;
        label("Professions", left, top + 28, professions);
        list(left, y, professions, footer - y - 4, view.professions().stream().map(VillagerTradeEditorScreen::professionName).toList(),
                professionOffset, view.professions().indexOf(view.pool().profession()), index -> selectPool(view.professions().get(index), view.pool().level()),
                value -> professionOffset = value);
        if (!narrow || !showDetails) {
            button("Add trade", tradeX, y, catalogue, () -> { trades.add(TradeDraft.custom()); selected = trades.size() - 1; tradeOffset = selected; showDetails = true; changed(); clearAndInit(); }, canEdit() && trades.size() < VillagerTradePolicy.MAX_ENTRIES);
            button("Restore deleted trade", tradeX, y + 22, catalogue, this::restoreNative, canEdit() && !removedTrades().isEmpty() && trades.size() < VillagerTradePolicy.MAX_ENTRIES);
            tradeList(tradeX, y + 44, catalogue, footer - y - 48);
        }
        if (narrow && showDetails) {
            button("Back to trades", detailX, y, detail, () -> { showDetails = false; clearAndInit(); }, true);
            form(detailX, y + 20, detail);
        } else if (!narrow) form(detailX, y, detail);
        int buttonWidth = (panel - 8) / 5;
        saveButton = button("Save level", left, footer, buttonWidth, this::save, canEdit() && dirty);
        discardButton = button("Discard changes", left + buttonWidth + 2, footer, buttonWidth, () -> { discard(); notice = "Changes discarded."; clearAndInit(); }, dirty && pending == null);
        button("Reset level", left + (buttonWidth + 2) * 2, footer, buttonWidth, this::resetLevel, canEdit());
        rebuildButton = button(confirmRebuild ? "Confirm rebuild" : "Rebuild villagers", left + (buttonWidth + 2) * 3, footer, buttonWidth, this::rebuild, canEdit() && !dirty);
        int closeX = left + (buttonWidth + 2) * 4;
        button("Close", closeX, footer, left + panel - closeX, this::close, true);
    }

    private void form(int x, int y, int width) {
        boolean compact = height - 27 - y < 235;
        if (compact) {
            int half = (width - 4) / 2;
            var items = button("Items", x, y, half, () -> { showSettings = false; clearAndInit(); }, true);
            var settings = button("Settings", x + half + 4, y, width - half - 4, () -> { showSettings = true; clearAndInit(); }, true);
            selected(showSettings ? settings : items);
            y += 20;
        }
        if (compact && !showSettings && !trades.isEmpty()) {
            var trade = trades.get(clamp(selected, trades.size()));
            Sample sample = sample(trade);
            offerRow(x, y, width, "First cost", trade, 0, sample == null ? null : sample.buy(), sample == null ? 0 : sample.buyCount());
            offerRow(x, y + 37, width, "Second cost", trade, 1, sample == null ? null : sample.second(), sample == null ? 0 : sample.secondCount());
            offerRow(x, y + 74, width, "Result", trade, 2, sample == null ? null : sample.sell(), sample == null ? 0 : sample.sellCount());
            return;
        }
        field(x, y, Math.min(115, width), "Offers per level", draws, "2", 3, value -> draws = value);
        label("Selected randomly from this pool.", x + Math.min(119, width), y + 13, Math.max(1, width - 119));
        if (trades.isEmpty()) { label("No trades at this level. Use Add trade or restore a vanilla trade.", x, y + 34, width, true); return; }
        var trade = trades.get(clamp(selected, trades.size()));
        Sample sample = sample(trade);
        label(trade.nativeIndex == null ? "Custom trade" : "Native example (blank fields retain vanilla)", x, y + 29, width);
        if (!compact) {
            offerRow(x, y + 44, width, "First cost", trade, 0, sample == null ? null : sample.buy(), sample == null ? 0 : sample.buyCount());
            offerRow(x, y + 85, width, "Second cost", trade, 1, sample == null ? null : sample.second(), sample == null ? 0 : sample.secondCount());
            offerRow(x, y + 126, width, "Result", trade, 2, sample == null ? null : sample.sell(), sample == null ? 0 : sample.sellCount());
        }
        int settingsY = y + (compact ? 46 : 169);
        int column = Math.max(1, (width - 8) / 3);
        field(x, settingsY, column, "Max uses", trade.uses, sample == null ? "Native" : Integer.toString(sample.maxUses()), 6, value -> trade.uses = value);
        field(x + column + 4, settingsY, column, "Villager XP", trade.xp, sample == null ? "Native" : Integer.toString(sample.experience()), 4, value -> trade.xp = value);
        field(x + (column + 4) * 2, settingsY, width - (column + 4) * 2, "Price multiplier", trade.multiplier,
                sample == null ? "Native" : Float.toString(sample.multiplier()), 6, value -> trade.multiplier = value);
        int half = (width - 4) / 2;
        button("Reset trade", x, settingsY + 29, half, () -> {trades.set(selected, trade.nativeIndex == null ? TradeDraft.custom() : new TradeDraft(new VillagerTradePolicy.Rule(trade.nativeIndex, VillagerTradePolicy.Edit.NATIVE))); changed(); clearAndInit();}, canEdit());
        button("Delete trade", x + half + 4, settingsY + 29, width - half - 4, () -> {trades.remove(selected); selected = clamp(selected, trades.size()); changed(); clearAndInit();}, canEdit());
        if (sample != null && !sample.description().isBlank()) label(sample.description(), x, settingsY + 51, width, true);
    }

    private void offerRow(int x, int y, int width, String title, TradeDraft trade, int part, String nativeItem, int nativeCount) {
        int qtyWidth = Math.min(88, Math.max(48, width / 4)), itemWidth = width - qtyWidth - 4;
        String override = trade.item(part);
        String chosen = override == null ? nativeItem : override;
        String label = (override == null ? "Native: " : "") + (chosen == null ? "Choose / keep native" : chosen.isBlank() ? "None" : itemName(chosen));
        int icon = chosen == null || chosen.isBlank() ? 0 : 18;
        int other = (trade.nativeIndex != null ? 42 : 0) + (part == 1 ? 36 : 0);
        label(title, x, y + 4, itemWidth - other);
        var picker = button(label, x + icon, y + 18, itemWidth - icon, () -> pickItem(trade, part, nativeCount), canEdit());
        picker.setTooltip(Tooltip.of(Text.literal(chosen == null ? label : chosen)));
        if (icon != 0) itemIcons.add(new ItemIcon(chosen, x, y + 19));
        int next = x + itemWidth - other;
        if (trade.nativeIndex != null) {
            button("Native", next + 2, y, 40, () -> { trade.item(part, null); trade.count(part, ""); changed(); clearAndInit(); }, canEdit());
            next += 42;
        }
        if (part == 1) button("None", next + 2, y, 34, () -> { trade.item(part, ""); trade.count(part, ""); changed(); clearAndInit(); }, canEdit());
        var quantity = field(x + itemWidth + 4, y + 9, qtyWidth, "Quantity", trade.count(part), nativeCount > 0 ? Integer.toString(nativeCount) : "Native", 2,
                value -> trade.count(part, value));
        if (part == 1 && (chosen == null || chosen.isBlank())) quantity.setEditable(false);
    }

    private void pickItem(TradeDraft trade, int part, int nativeCount) {
        var choices = Registries.ITEM.getIds().stream().filter(id -> Registries.ITEM.get(id) != Items.AIR).sorted(java.util.Comparator.comparing(Identifier::toString))
                .map(id -> new Entry(id.toString(), boundedLabel(itemName(id.toString())), id.toString(), "ITEM",
                        Integer.toString(Registries.ITEM.get(id).getMaxCount()), 0)).toList();
        openCatalog(part == 2 ? "Choose result item" : "Choose cost item", "ITEMS", choices, entry -> {
            trade.item(part, entry.id());
            int maximum = Integer.parseInt(entry.reference());
            int amount;
            try { amount = Integer.parseInt(trade.count(part)); } catch (NumberFormatException ignored) { amount = Math.max(1, nativeCount); }
            trade.count(part, Integer.toString(Math.clamp(amount, 1, Math.min(64, maximum))));
            changed();
        });
    }

    private List<NativeOffer> removedTrades() { return view.originals().stream().filter(row -> trades.stream().noneMatch(trade -> java.util.Objects.equals(trade.nativeIndex, row.index()))).toList(); }
    private void restoreNative() {
        var choices = removedTrades().stream().map(row -> new Entry(Integer.toString(row.index()), boundedLabel(nativeLabel(row)), "Restore the original factory", "TRADE", "", 0)).toList();
        openCatalog("Restore a vanilla trade", "TRADES", choices, entry -> {
            trades.add(new TradeDraft(new VillagerTradePolicy.Rule(Integer.parseInt(entry.id()), VillagerTradePolicy.Edit.NATIVE)));
            selected = trades.size() - 1; tradeOffset = selected; showDetails = true; changed();
        });
    }

    private void openCatalog(String title, String kind, List<Entry> choices, Consumer<Entry> apply) {
        client.setScreen(new CatalogAddPopup(this, Text.literal(title), false, new CatalogAddPopup.Owner() {
            @Override public void requestPage(CatalogAddPopup popup, String query, int requested) {
                String needle = query.toLowerCase(Locale.ROOT);
                var matches = choices.stream().filter(entry -> (entry.id() + " " + entry.label() + " " + entry.description()).toLowerCase(Locale.ROOT).contains(needle)).toList();
                int pages = Math.max(1, (matches.size() + 11) / 12), page = Math.clamp(requested, 0, pages - 1);
                popup.replacePage(new Picker(kind, query, page, pages, matches.subList(page * 12, Math.min((page + 1) * 12, matches.size()))));
            }
            @Override public String validate(Entry entry, String quantity) { return canEdit() ? "" : "Enable Editing before changing trades."; }
            @Override public void add(Entry entry, String quantity) { if (canEdit()) apply.accept(entry); clearAndInit(); }
            @Override public void cancel() { }
            @Override public void drawIcon(DrawContext context, Entry entry, int x, int y) {
                if (entry.kind().equals("ITEM")) Registries.ITEM.getOptionalValue(Identifier.of(entry.id())).ifPresent(item -> context.drawItem(new ItemStack(item), x, y));
            }
        }));
    }

    private void resetLevel() {
        trades.clear(); view.originals().forEach(row -> trades.add(new TradeDraft(new VillagerTradePolicy.Rule(row.index(), VillagerTradePolicy.Edit.NATIVE))));
        draws = "2"; selected = 0; tradeOffset = 0; changed(); clearAndInit();
    }

    private Sample sample(TradeDraft rule) { return rule.nativeIndex == null ? null : view.originals().get(rule.nativeIndex).sample(); }
    private String nativeLabel(NativeOffer row) {
        var sample = row.sample();
        return sample == null ? row.kind() : format(sample.buy(), sample.buyCount()) + (sample.second().isEmpty() ? "" : " + " + format(sample.second(), sample.secondCount())) + " → " + format(sample.sell(), sample.sellCount());
    }
    private String tradeLabel(TradeDraft trade) {
        var sample = sample(trade);
        String buy = trade.buy != null ? trade.buy : sample == null ? null : sample.buy();
        String second = trade.second != null ? trade.second : sample == null ? null : sample.second();
        String sell = trade.sell != null ? trade.sell : sample == null ? null : sample.sell();
        if (buy == null || sell == null) return trade.nativeIndex == null ? "Custom trade" : view.originals().get(trade.nativeIndex).kind();
        return labelAmount(buy, trade.buyCount, sample == null ? 1 : sample.buyCount())
                + (second == null || second.isBlank() ? "" : " + " + labelAmount(second, trade.secondCount, sample == null ? 1 : sample.secondCount()))
                + " → " + labelAmount(sell, trade.sellCount, sample == null ? 1 : sample.sellCount());
    }
    private String labelAmount(String id, String count, int nativeCount) { return (count.isBlank() ? nativeCount : count) + " " + itemName(id); }
    private static String boundedLabel(String label) { return label.substring(0, Math.min(160, label.length())); }
    private String format(String item, int amount) { return amount + " " + itemName(item); }
    private static String itemName(String id) { var key = Identifier.tryParse(id); return key == null ? id : Registries.ITEM.get(key).getName().getString(); }
    private static String professionName(String id) {
        var key = Identifier.of(id); var text = Text.translatable("entity.minecraft.villager." + key.getPath()).getString();
        if (!text.startsWith("entity.minecraft.villager.")) return text;
        String path = key.getPath().replace('_', ' '); return Character.toUpperCase(path.charAt(0)) + path.substring(1);
    }

    private void selectPool(String profession, int level) {
        if (pending != null) return;
        if (dirty) { notice = "Save or discard your level changes before switching."; return; }
        selected = 0; tradeOffset = 0; showDetails = false; send(Action.SELECT, profession, level, "");
    }
    private void save() {
        if (!canEdit()) return;
        try {
            var current = view.pool();
            var pool = new VillagerTradePolicy.Pool(current.profession(), current.level(), current.experimental(), current.fingerprint(),
                    Integer.parseInt(draws), trades.stream().map(TradeDraft::rule).toList());
            send(Action.SAVE, current.profession(), current.level(), JSON.toJson(pool));
        } catch (IllegalArgumentException invalid) { notice = invalid instanceof NumberFormatException ? "Enter valid numeric quantities and settings." : invalid.getMessage(); }
    }
    private void rebuild() {
        if (!canEdit() || dirty) return;
        if (!confirmRebuild) { confirmRebuild = true; notice = "Rebuild every existing villager of this profession on its next interaction. Offers and stock are rerolled; villager level and XP remain."; clearAndInit(); return; }
        send(Action.REBUILD, view.pool().profession(), view.pool().level(), "");
    }
    private void send(Action action, String profession, int level, String data) {
        if (!ClientPlayNetworking.canSend(Request.ID)) { notice = "The trade editor is unavailable on this server."; return; }
        pending = action; pendingTicks = 0; confirmRebuild = false;
        ClientPlayNetworking.send(new Request(token, action, revision, profession, level, data));
        clearAndInit();
    }
    private void changed() {
        dirty = true; confirmRebuild = false;
        if (saveButton != null) saveButton.active = canEdit();
        if (discardButton != null) discardButton.active = pending == null;
        if (rebuildButton != null) rebuildButton.active = false;
        if (selectedTradeButton != null && !trades.isEmpty() && selected < trades.size()) {
            String text = tradeLabel(trades.get(selected));
            selectedTradeButton.setMessage(Text.literal(textRenderer.trimToWidth(text, selectedTradeButton.getWidth() - 8)).formatted(Formatting.GOLD));
            selectedTradeButton.setTooltip(Tooltip.of(Text.literal(text)));
        }
    }
    private boolean canEdit() { return editable && pending == null; }
    private int panelWidth() { return Math.min(960, width - 18); }
    private int left() { return (width - panelWidth()) / 2; }
    private int top() { return Math.max(8, (height - 460) / 2); }
    private int professionWidth() { return Math.clamp(panelWidth() / 5, 85, 145); }
    private int tradeWidth() { return Math.clamp(panelWidth() / 4, 105, 220); }
    private static int clamp(int index, int size) { return size == 0 ? 0 : Math.clamp(index, 0, size - 1); }
    private void label(String text, int x, int y, int width) { label(text, x, y, width, false); }
    private void label(String text, int x, int y, int width, boolean wrap) { labels.add(new Label(text, x, y, Math.max(1, width), wrap)); }
    private ButtonWidget button(String text, int x, int y, int width, Runnable action, boolean active) {
        String visible = textRenderer.trimToWidth(text, Math.max(1, width - 8));
        var button = addDrawableChild(ButtonWidget.builder(Text.literal(visible), ignored -> action.run()).dimensions(x, y, Math.max(1, width), 18).build());
        button.active = active;
        if (!visible.equals(text)) button.setTooltip(Tooltip.of(Text.literal(text)));
        return button;
    }
    private static void selected(ButtonWidget button) { button.setMessage(button.getMessage().copy().formatted(Formatting.GOLD)); }
    private TextFieldWidget field(int x, int y, int width, String caption, String value, String placeholder, int limit, Consumer<String> setter) {
        label(caption, x, y, width);
        var field = addDrawableChild(new TextFieldWidget(textRenderer, x, y + 10, Math.max(1, width), 15, Text.literal(caption)));
        field.setMaxLength(limit); field.setText(value); field.setPlaceholder(Text.literal(placeholder)); field.setEditable(canEdit());
        field.setChangedListener(next -> { setter.accept(next); changed(); });
        return field;
    }
    private void list(int x, int y, int width, int height, List<String> entries, int requested, int selection, IntConsumer pick, IntConsumer scroll) {
        int rows = Math.max(1, (height - 20) / 20), offset = Math.clamp(requested, 0, Math.max(0, entries.size() - rows));
        scroll.accept(offset);
        for (int i = 0; i < rows && offset + i < entries.size(); i++) {
            int index = offset + i;
            var button = button(entries.get(index), x, y + i * 20, width, () -> pick.accept(index), pending == null);
            if (index == selection) selected(button);
        }
        if (entries.size() > rows) {
            int half = (width - 4) / 2;
            button("Up", x, y + rows * 20, half, () -> {scroll.accept(Math.max(0, offset - rows)); clearAndInit();}, offset > 0 && pending == null);
            button("Down", x + half + 4, y + rows * 20, width - half - 4, () -> {scroll.accept(Math.min(entries.size() - rows, offset + rows)); clearAndInit();}, offset + rows < entries.size() && pending == null);
        }
    }

    private void tradeList(int x, int y, int width, int height) {
        int rows = Math.max(1, (height - 20) / 20);
        tradeOffset = Math.clamp(tradeOffset, 0, Math.max(0, trades.size() - rows));
        for (int i = 0; i < rows && tradeOffset + i < trades.size(); i++) {
            int index = tradeOffset + i;
            var trade = trades.get(index);
            var sample = sample(trade);
            String first = trade.buy != null ? trade.buy : sample == null ? null : sample.buy();
            String result = trade.sell != null ? trade.sell : sample == null ? null : sample.sell();
            int rowY = y + i * 20;
            if (first != null) itemIcons.add(new ItemIcon(first, x, rowY + 1));
            if (result != null) itemIcons.add(new ItemIcon(result, x + width - 16, rowY + 1));
            var entry = button(tradeLabel(trade), x + 18, rowY, width - 36, () -> {selected = index; showDetails = true; confirmRebuild = false; clearAndInit();}, pending == null);
            if (index == selected) {
                selected(entry);
                selectedTradeButton = entry;
            }
        }
        if (trades.size() > rows) {
            int half = (width - 4) / 2;
            button("Up", x, y + rows * 20, half, () -> {tradeOffset = Math.max(0, tradeOffset - rows); clearAndInit();}, tradeOffset > 0 && pending == null);
            button("Down", x + half + 4, y + rows * 20, width - half - 4,
                    () -> {tradeOffset = Math.min(trades.size() - rows, tradeOffset + rows); clearAndInit();}, tradeOffset + rows < trades.size() && pending == null);
        }
    }

    @Override public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        int left = left(), top = top(), panel = panelWidth();
        context.drawGuiTexture(net.minecraft.client.gl.RenderPipelines.GUI_TEXTURED, Identifier.ofVanilla("popup/background"), left - 6, top - 6, panel + 12, height - top + 1);
        context.drawTextWithShadow(textRenderer, title, left, top + 4, 0xFFFFFFFF);
        String status = pending != null ? "Waiting for server…" : notice;
        if (!status.isBlank()) {
            int statusX = left + 135, statusWidth = panel - 135;
            var lines = textRenderer.wrapLines(Text.literal(status), statusWidth);
            for (int i = 0; i < Math.min(2, lines.size()); i++) {
                context.drawTextWithShadow(textRenderer, lines.get(i), statusX, top + 3 + i * 10, 0xFFFFCC66);
            }
            if (mouseX >= statusX && mouseX < left + panel && mouseY >= top && mouseY < top + 23) {
                context.drawTooltip(textRenderer, Text.literal(status), mouseX, mouseY);
            }
        }
        context.fill(left + professionWidth() + 2, top + 45, left + professionWidth() + 3, height - 32, 0xFF68756E);
        if (panel >= 445) context.fill(left + professionWidth() + tradeWidth() + 8, top + 45, left + professionWidth() + tradeWidth() + 9, height - 32, 0xFF68756E);
        for (var label : labels) {
            if (label.wrap) {
                int row = label.y;
                for (var line : textRenderer.wrapLines(Text.literal(label.text), label.width)) { if (row + 9 >= height - 30) break; context.drawTextWithShadow(textRenderer, line, label.x, row, 0xFFBDCBC5); row += 11; }
            } else context.drawTextWithShadow(textRenderer, textRenderer.trimToWidth(label.text, label.width), label.x, label.y, 0xFFBDCBC5);
        }
        for (var icon : itemIcons) Registries.ITEM.getOptionalValue(Identifier.of(icon.item)).ifPresent(item -> context.drawItem(new ItemStack(item), icon.x, icon.y));
        super.render(context, mouseX, mouseY, delta);
    }
    @Override public void tick() { if (pending != null && ++pendingTicks > 200) { pending = null; notice = "Server did not answer. Reopen this editor before retrying."; editable = false; clearAndInit(); } }
    @Override public boolean shouldPause() { return false; }
    @Override public CoreMenuScreen parentMenu() { return parent; }
    @Override public void close() {
        if (ClientPlayNetworking.canSend(Request.ID)) ClientPlayNetworking.send(new Request(token, Action.CLOSE, revision, view.pool().profession(), view.pool().level(), ""));
        parent.returnFromCompanion();
    }

    private record Label(String text, int x, int y, int width, boolean wrap) {}
    private record ItemIcon(String item, int x, int y) {}

    private static final class TradeDraft {
        final Integer nativeIndex;
        String buy, second, sell, buyCount, secondCount, sellCount, uses, xp, multiplier;
        TradeDraft(VillagerTradePolicy.Rule rule) {
            nativeIndex = rule.nativeIndex(); var edit = rule.edit();
            buy = edit.buy(); second = edit.second(); sell = edit.sell(); buyCount = string(edit.buyCount()); secondCount = string(edit.secondCount());
            sellCount = string(edit.sellCount()); uses = string(edit.maxUses()); xp = string(edit.experience()); multiplier = string(edit.multiplier());
        }
        static TradeDraft custom() { return new TradeDraft(new VillagerTradePolicy.Rule(null, new VillagerTradePolicy.Edit("minecraft:emerald", 1, "", null, "minecraft:bread", 1, 12, 2, 0.05f))); }
        VillagerTradePolicy.Rule rule() { return new VillagerTradePolicy.Rule(nativeIndex, new VillagerTradePolicy.Edit(buy, number(buyCount), second, number(secondCount), sell, number(sellCount), number(uses), number(xp), multiplier.isBlank() ? null : Float.valueOf(multiplier))); }
        String item(int part) { return switch(part) {case 0 -> buy; case 1 -> second; default -> sell;}; }
        void item(int part, String value) { switch(part) {case 0 -> buy = value; case 1 -> second = value; default -> sell = value;} }
        String count(int part) { return switch(part) {case 0 -> buyCount; case 1 -> secondCount; default -> sellCount;}; }
        void count(int part, String value) { switch(part) {case 0 -> buyCount = value; case 1 -> secondCount = value; default -> sellCount = value;} }
        private static String string(Object value) { return value == null ? "" : value.toString(); }
        private static Integer number(String value) { return value.isBlank() ? null : Integer.valueOf(value); }
    }
}
