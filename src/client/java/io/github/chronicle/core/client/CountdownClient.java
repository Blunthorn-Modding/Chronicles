package io.github.chronicle.core.client;

import io.github.chronicle.core.network.CountdownPayloads;
import io.github.chronicle.core.network.CountdownPayloads.View;
import io.github.chronicle.core.play.PublicCountdown;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.text.Text;

/** Shared client entry point for the general hotkey and companion screens. */
public final class CountdownClient {
    private static View state;
    private CountdownClient() { }

    public static void register() {
        KeyBinding key = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.chronicle.countdown.open",
                InputUtil.Type.KEYSYM, InputUtil.GLFW_KEY_U, ChronicleCoreClient.KEY_CATEGORY));
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (key.wasPressed()) {
                if (client.player != null && client.currentScreen == null) open(null, "Countdown");
            }
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> state = null);
        ClientPlayNetworking.registerGlobalReceiver(View.ID, (view, context) -> context.client().execute(() -> {
            state = view;
            if (context.client().currentScreen instanceof CountdownScreen screen) screen.accept(view);
        }));
    }

    public static boolean canManage() {
        return state != null && state.available() && state.manager()
                && ClientPlayNetworking.canSend(CountdownPayloads.Request.ID);
    }

    public static Text buttonTitle() {
        return state != null && state.remaining() > 0
                ? Text.translatable("chronicle.countdown.running", PublicCountdown.time(state.remaining()))
                : Text.translatable("chronicle.countdown.title");
    }

    public static void open(Screen parent, String suggestedLabel) {
        if (canManage()) MinecraftClient.getInstance().setScreen(new CountdownScreen(parent, suggestedLabel, state));
    }
}
