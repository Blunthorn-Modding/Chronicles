package acoustics;
import com.google.gson.JsonObject;
import com.sonicether.soundphysics.SoundPhysicsMod;
import net.minecraft.client.MinecraftClient;
import java.nio.file.*;
import java.util.*;
public final class ListenerController {
 private static String last="";
 private static long ticks;
 public static void tick(MinecraftClient client) {
  if(++ticks%2!=0)return;
  Path command=Guard.root().resolve("listener.json");
  if(!Files.isRegularFile(command))return;
  try {
   JsonObject c=Guard.JSON.fromJson(Files.readString(command),JsonObject.class);
   String id=c.get("id").getAsString(); if(last.equals(id))return; last=id;
   String action=c.get("action").getAsString();
   if(action.equals("inspect")) {
    var config=SoundPhysicsMod.CONFIG;
    Guard.write("listener-ack.json",Map.of("id",id,"enabled",config.enabled.get(),"reverb_gain",config.reverbGain.get(),"block_absorption",config.blockAbsorption.get(),"non_full_block_occlusion_factor",config.nonFullBlockOcclusionFactor.get(),"world",client.world.getRegistryKey().getValue().toString(),"x",client.player.getX(),"y",client.player.getY(),"z",client.player.getZ()));
   } else if(action.equals("profile")) {
    var config=SoundPhysicsMod.CONFIG;
    String profile=c.get("profile").getAsString();
    config.enabled.set(!profile.equals("off"));
    config.reverbGain.set(profile.equals("council")?0.35F:1F);
    config.blockAbsorption.set(profile.equals("council")?2F:1F);
    config.nonFullBlockOcclusionFactor.set(profile.equals("council")?1F:0.25F);
    config.environmentEvaluationRayCount.set(32); config.environmentEvaluationRayBounces.set(4);
    config.simpleVoiceChatIntegration.set(true); config.hearSelf.set(false);
    LoopbackCapture.reloadReverb();
    Guard.write("listener-ack.json",Map.of("id",id,"profile",profile,"enabled",config.enabled.get(),"reverb_gain",config.reverbGain.get(),"block_absorption",config.blockAbsorption.get(),"non_full_block_occlusion_factor",config.nonFullBlockOcclusionFactor.get()));
   } else if(action.equals("begin")) {
    ClientObservations.reset();
    LoopbackCapture.begin(Guard.root().resolve(c.get("file").getAsString()));
    Guard.write("listener-ack.json",Map.of("id",id,"recording",true));
   } else if(action.equals("end")) {
    var data=new LinkedHashMap<String,Object>(LoopbackCapture.end()); data.put("observations",ClientObservations.snapshot()); data.put("id",id); Guard.write("listener-ack.json",data);
   } else if(action.equals("stop")) { LoopbackCapture.shutdown(); client.scheduleStop(); }
  } catch(Throwable e) { e.printStackTrace(); Guard.write("failure.json",Map.of("error",e.toString())); }
 }
}
