package acoustics;

import de.maxhenkel.voicechat.api.VoicechatServerApi;
import de.maxhenkel.voicechat.api.VoicechatPlugin;
import de.maxhenkel.voicechat.api.events.EventRegistration;
import de.maxhenkel.voicechat.api.events.VoicechatServerStartedEvent;
import de.maxhenkel.voicechat.api.events.VoicechatServerStoppedEvent;

public final class FixtureVoicePlugin implements VoicechatPlugin {
    @Override public String getPluginId() { return "acoustics_fixture"; }
    @Override public void registerEvents(EventRegistration registration) {
        registration.registerEvent(VoicechatServerStartedEvent.class, event -> FixtureServer.voice = event.getVoicechat());
        registration.registerEvent(VoicechatServerStoppedEvent.class, event -> FixtureServer.voice = null);
        if (net.fabricmc.loader.api.FabricLoader.getInstance().getEnvironmentType() == net.fabricmc.api.EnvType.CLIENT) {
            try {
                Class.forName("acoustics.ClientObservations").getMethod("register", EventRegistration.class).invoke(null, registration);
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("Failed to register acoustic observations", e);
            }
        }
    }
}
