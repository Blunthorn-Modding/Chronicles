package io.github.chronicle.core.client;

import io.github.chronicle.core.network.CountdownPayloads.Request;
import io.github.chronicle.core.network.CountdownPayloads.View;
import io.github.chronicle.core.play.PublicCountdown;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import java.util.UUID;

/** Compact vanilla-widget countdown controls. Live clock updates leave draft inputs alone. */
public final class CountdownScreen extends Screen {
    private final Screen parent;
    private final String suggestedLabel;
    private View state;
    private final UUID expected;
    private UUID pending;
    private int waiting;
    private boolean form;
    private String label, minutes = "5", seconds = "0", error = "";
    private ButtonWidget submit, stop, replace;
    private TextFieldWidget minuteField, secondField;
    private int left, top, panelWidth, panelHeight;

    CountdownScreen(Screen parent, String suggestedLabel, View state) {
        super(Text.translatable("chronicle.countdown.title"));
        this.parent = parent;
        this.suggestedLabel = suggestedLabel;
        this.state = state;
        expected = state.revision();
        form = !state.present();
        label = suggestedLabel;
    }

    public Screen parentScreen() { return parent; }

    void accept(View view) {
        state = view;
        if (pending != null && pending.equals(view.response())) {
            pending = null;
            waiting = 0;
            if (view.error().isEmpty()) { close(); return; }
            error = view.error();
        }
        if (!view.manager()) error = "Countdown access changed.";
        else if (!expected.equals(view.revision()) && pending == null)
            error = "Countdown changed. Close and reopen.";
        updateButtons();
    }

    @Override protected void init() {
        submit = stop = replace = null;
        panelWidth = Math.min(290, width - 20);
        panelHeight = form ? 184 : 136;
        left = (width - panelWidth) / 2;
        top = (height - panelHeight) / 2;
        int x = left + 10, w = panelWidth - 20, half = (w - 4) / 2;
        if (form) {
            field(x, top + 32, w, "chronicle.countdown.label", label, PublicCountdown.MAX_LABEL, value -> label = value);
            minuteField = field(x, top + 66, half, "chronicle.countdown.minutes", minutes, 3, value -> minutes = value);
            secondField = field(x + half + 4, top + 66, half, "chronicle.countdown.seconds", seconds, 2, value -> seconds = value);
            int presetWidth = (w - 12) / 4;
            int[] presets = {1, 2, 5, 10};
            for (int i = 0; i < presets.length; i++) {
                int value = presets[i];
                button(Text.translatable("chronicle.countdown.preset", value), x + i * (presetWidth + 4),
                        top + 92, presetWidth, () -> {
                            minuteField.setText(Integer.toString(value)); secondField.setText("0");
                        });
            }
            button(Text.translatable("gui.cancel"), x, top + 150, half, () -> {
                if (state.present() && expected.equals(state.revision()) && pending == null) {
                    form = false; error = ""; clearAndInit();
                } else close();
            });
            submit = button(Text.translatable(state.present() ? "chronicle.countdown.replace" : "chronicle.countdown.start"),
                    x + half + 4, top + 150, half, () -> send(false));
        } else {
            stop = button(Text.translatable(state.remaining() == 0 ? "chronicle.countdown.dismiss" : "chronicle.countdown.stop"),
                    x, top + 78, half, () -> send(true));
            replace = button(Text.translatable("chronicle.countdown.new"), x + half + 4, top + 78, half, () -> {
                label = suggestedLabel; minutes = "5"; seconds = "0"; form = true; clearAndInit();
            });
            button(Text.translatable("gui.done"), x, top + 102, w, this::close);
        }
        updateButtons();
    }

    private TextFieldWidget field(int x, int y, int w, String key, String value, int max,
                                  java.util.function.Consumer<String> changed) {
        var field = addDrawableChild(new TextFieldWidget(textRenderer, x, y, w, 18, Text.translatable(key)));
        field.setMaxLength(max); field.setText(value);
        field.setChangedListener(next -> { changed.accept(next); if (expected.equals(state.revision())) error = ""; updateButtons(); });
        return field;
    }

    private ButtonWidget button(Text label, int x, int y, int w, Runnable action) {
        return addDrawableChild(ButtonWidget.builder(label, ignored -> action.run()).dimensions(x, y, w, 20).build());
    }

    private int duration() {
        try {
            int m = Integer.parseInt(minutes), s = Integer.parseInt(seconds);
            if (m < 0 || m > 999 || s < 0 || s > 59) return 0;
            return m * 60 + s;
        } catch (NumberFormatException exception) { return 0; }
    }

    private boolean usable() {
        return pending == null && state.manager() && state.available() && expected.equals(state.revision())
                && ClientPlayNetworking.canSend(Request.ID);
    }

    private void updateButtons() {
        if (submit != null) submit.active = usable() && duration() > 0;
        if (replace != null) replace.active = usable();
        if (stop != null) {
            stop.active = usable() && state.present();
            stop.setMessage(Text.translatable(state.remaining() == 0 ? "chronicle.countdown.dismiss" : "chronicle.countdown.stop"));
        }
    }

    private void send(boolean stopping) {
        if (!usable() || !stopping && duration() <= 0) return;
        pending = UUID.randomUUID(); waiting = 0;
        ClientPlayNetworking.send(new Request(pending, expected, stopping, stopping ? "" : label, stopping ? 0 : duration()));
        updateButtons();
    }

    @Override public void tick() {
        if (pending != null && ++waiting >= 200) {
            pending = null;
            error = "No response. Close and reopen to check the countdown.";
            updateButtons();
        }
    }

    @Override public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        context.drawGuiTexture(RenderPipelines.GUI_TEXTURED, Identifier.ofVanilla("popup/background"),
                left, top, panelWidth, panelHeight);
        int x = left + 10, center = width / 2;
        context.drawTextWithShadow(textRenderer, title, x, top + 9, 0xFFFFFFFF);
        if (form) {
            context.drawTextWithShadow(textRenderer, Text.translatable("chronicle.countdown.label"), x, top + 21, 0xFFFFFFFF);
            context.drawTextWithShadow(textRenderer, Text.translatable("chronicle.countdown.minutes"), x, top + 55, 0xFFFFFFFF);
            context.drawTextWithShadow(textRenderer, Text.translatable("chronicle.countdown.seconds"),
                    center + 2, top + 55, 0xFFFFFFFF);
            context.drawTextWithShadow(textRenderer, Text.translatable(state.present() ? "chronicle.countdown.replace_hint" : "chronicle.countdown.public"),
                    x, top + 119, 0xFFBBBBBB);
        } else {
            context.drawCenteredTextWithShadow(textRenderer, textRenderer.trimToWidth(state.label(), panelWidth - 24), center, top + 28, 0xFFFFFFFF);
            context.drawCenteredTextWithShadow(textRenderer, PublicCountdown.time(state.remaining()), center, top + 43, 0xFFFFDD99);
            if (state.remaining() == 0 || state.paused())
                context.drawCenteredTextWithShadow(textRenderer, Text.translatable(state.remaining() == 0 ? "chronicle.countdown.finished" : "chronicle.countdown.paused"),
                        center, top + 57, 0xFFBBBBBB);
        }
        if (!error.isBlank()) context.drawTextWithShadow(textRenderer, textRenderer.trimToWidth(error, panelWidth - 20),
                x, top + (form ? 133 : 67), 0xFFFFAAAA);
        super.render(context, mouseX, mouseY, delta);
    }

    @Override public boolean shouldPause() { return false; }
    @Override public void close() { client.setScreen(parent); }
}
