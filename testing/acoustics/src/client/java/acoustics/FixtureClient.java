package acoustics;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.gui.screen.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screen.multiplayer.ConnectScreen;
import net.minecraft.client.network.ServerAddress;
import net.minecraft.client.network.ServerInfo;
import java.util.Map;
public final class FixtureClient implements ClientModInitializer {
 private boolean connecting, ready;
 public void onInitializeClient() { Guard.root(); ClientTickEvents.END_CLIENT_TICK.register(this::tick); }
 private void tick(MinecraftClient c) {
  if(!connecting && (c.currentScreen instanceof TitleScreen || c.currentScreen instanceof AccessibilityOnboardingScreen)) {
   connecting=true;
   var info=new ServerInfo("Acoustic test", "127.0.0.1:25575", ServerInfo.ServerType.OTHER);
   ConnectScreen.connect(new TitleScreen(),c,ServerAddress.parse(info.address),info,false,null);
  }
  if(c.world!=null && c.player!=null && !ready) { ready=true; c.setScreen(null); Guard.write("client-ready.json",Map.of("name",c.player.getName().getString())); }
  if(ready) ListenerController.tick(c);
 }
}
