package io.github.chronicle.core.client.hud;

import io.github.chronicle.core.ChronicleCore;
import io.github.chronicle.core.stats.FoodCapacity;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.Identifier;

/**
 * Replaces only the vanilla food layer while authoritative food capacity differs from twenty.
 * The ordinary vanilla layer remains untouched for every normal-capacity player. A configured
 * optional editor element takes over only after it actually renders.
 */
public final class FoodHud {
    public static final Identifier ID = Identifier.of(ChronicleCore.MOD_ID, "expanded_food");
    private static boolean registered;

    private FoodHud() { }

    public static synchronized void register() {
        if (registered) return;
        registered = true;
        registerFancyElementIfAvailable();
    }

    /** Called by the 1.21.1 HUD mixin. Returns true when vanilla food must be suppressed. */
    public static boolean renderReplacement(DrawContext context, PlayerEntity player) {
        if (FoodCapacity.capacity(player) == 20) return false;
        if (!fancyElementRenderedRecently()) ChronicleFoodRenderer.render(context, player);
        return true;
    }

    /** Extra upward displacement beyond vanilla's one food row for air bubbles. */
    public static int additionalStatusHeight(PlayerEntity player) {
        if (FoodCapacity.capacity(player) == 20 || fancyElementRenderedRecently()) return 0;
        return Math.max(0, ChronicleFoodRenderer.height(player) - 10);
    }

    static boolean shouldRenderCustom() {
        MinecraftClient client = MinecraftClient.getInstance();
        return shouldRenderCustom(client.player);
    }

    private static boolean shouldRenderCustom(ClientPlayerEntity player) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (player == null || client.options.hudHidden || player.isSpectator() || player.hasVehicle()) return false;
        if (FoodCapacity.capacity(player) == 20) return false;
        return !fancyElementRenderedRecently();
    }

    private static void registerFancyElementIfAvailable() {
        if (!FabricLoader.getInstance().isModLoaded("fancymenu") || !FabricLoader.getInstance().isModLoaded("spiffyhud")) return;
        try {
            Class.forName("io.github.chronicle.core.client.hud.ChronicleFancyFood")
                    .getMethod("register").invoke(null);
        } catch (ReflectiveOperationException | LinkageError | RuntimeException failure) {
            ChronicleCore.LOGGER.warn("Chronicle expanded-food editor element is unavailable; using the native HUD fallback", failure);
        }
    }

    private static boolean fancyElementRenderedRecently() {
        if (!FabricLoader.getInstance().isModLoaded("fancymenu") || !FabricLoader.getInstance().isModLoaded("spiffyhud")) return false;
        try {
            return (boolean) Class.forName("io.github.chronicle.core.client.hud.ChronicleFancyFood")
                    .getMethod("renderedRecently").invoke(null);
        } catch (ReflectiveOperationException | LinkageError ignored) {
            return false;
        }
    }

}
