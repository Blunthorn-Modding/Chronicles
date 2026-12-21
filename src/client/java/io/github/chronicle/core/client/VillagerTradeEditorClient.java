package io.github.chronicle.core.client;

import io.github.chronicle.core.network.VillagerTradeEditorPayloads.Response;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

final class VillagerTradeEditorClient {
    private VillagerTradeEditorClient() {}
    static void register() {
        ClientPlayNetworking.registerGlobalReceiver(Response.ID, (response, context) -> context.client().execute(() -> {
            var client = context.client();
            if (response.open() && client.currentScreen instanceof CoreMenuScreen parent) {
                client.setScreen(new VillagerTradeEditorScreen(parent, response));
            } else if (client.currentScreen instanceof VillagerTradeEditorScreen editor) {
                editor.accept(response);
            }
        }));
    }
}
