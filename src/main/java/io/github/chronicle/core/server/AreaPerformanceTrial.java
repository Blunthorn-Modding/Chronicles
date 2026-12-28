package io.github.chronicle.core.server;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonParser;
import io.github.chronicle.core.areas.*;
import io.github.chronicle.core.authoring.*;
import io.github.chronicle.core.play.*;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.block.Blocks;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.WorldSavePath;
import net.minecraft.util.math.BlockPos;

import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/** Headless, opt-in trial. Refuses existing worlds and requires an explicit disposable marker. */
public final class AreaPerformanceTrial {
    private static final UUID ACTOR = UUID.fromString("fbd81c1d-e6b5-435a-b601-6002e7e65aa9");
    private static final List<Map<String,Object>> results = new ArrayList<>();
    private static int stage, ticks, startedTick;
    private static long started;
    private static UUID operation;
    private static boolean event, complete, initialized;
    private static Path root;
    private static final String recoveryMode = Objects.toString(System.getenv("CHRONICLE_AREA_PERFORMANCE_RECOVERY"), "");
    private static boolean restarted, interrupted, deliberatelyRecovered;
    private static Object ecology, ecologyPosition;
    private AreaPerformanceTrial() { }
    public static void register() {
        if (!AreaPerformanceMetrics.ENABLED) return;
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            try { tick(server); }
            catch (Exception failure) {
                try { write(server, "FAIL: " + failure); } catch (Exception ignored) { }
                complete = true;
                io.github.chronicle.core.ChronicleCore.LOGGER.error("Area performance trial failed", failure);
            }
        });
    }
    private static void tick(MinecraftServer server) throws Exception {
        if (complete || ++ticks < 6) return;
        if (!initialized) { setup(server); initialized = true; return; }
        if (operation != null) {
            if (interrupted) return;
            if (!recoveryMode.isEmpty() && !restarted && interruptAtBoundary(server)) return;
            boolean done = event ? EventWorldBatches.status(server, operation).orElse(null) == EventWorldBatches.Status.WORLD_COMMITTED
                    : WorldAreaOperations.complete(server, operation);
            if (!done) {
                if(restarted && event && EventWorldBatches.status(server,operation).orElse(null)==EventWorldBatches.Status.CONFLICT && !deliberatelyRecovered) {
                    // This is the existing deliberate recovery action: retain evidence and restart from PREVERIFY.
                    var entry=eventEntry(server);
                    EventWorldBatches.resume(server,operation,entry.planSha256(),()->true);
                    deliberatelyRecovered=true;
                    return;
                }
                if (!WorldAreaOperations.problem(server).isBlank() || !EventWorldBatches.problem(server).isBlank())
                    throw new IllegalStateException(WorldAreaOperations.problem(server) + EventWorldBatches.problem(server));
                if (ticks - startedTick > 6000) throw new IllegalStateException("Trial operation timed out");
                return;
            }
            long elapsed = System.nanoTime() - started;
            var row = new LinkedHashMap<String,Object>();
            row.put("case", names().get(stage)); row.put("elapsedMillis", elapsed / 1_000_000.0);
            row.put("ticks", ticks - startedTick); row.put("metrics", AreaPerformanceMetrics.snapshot());
            verify(server, stage); row.put("terrainVerified", true); if(stage<7)row.put("heightmapAndSkylightVerified",true); if((stage==7||stage==8)&&net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("chronicle_journey"))row.put("journeyCannonVerified",true); results.add(row); write(server, "IN_PROGRESS");
            if (restarted) { complete=true;write(server,"PASS");return; }
            operation = null; stage++;
        }
        if (stage == names().size()) { complete = true; write(server, "PASS"); return; }
        begin(server);
    }
    private static List<String> names() {
        var names=new ArrayList<>(List.of("dense-open", "dense-restore", "unchanged", "sparse-open", "sparse-restore", "event-two-open", "event-two-restore", "containers-end", "containers-start"));
        if(net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("quiet_below")) names.addAll(List.of("owned-sculk-remove","sculk-restore"));
        return names;
    }
    private static void setup(MinecraftServer server) throws Exception {
        Path candidate = server.getSavePath(WorldSavePath.ROOT).toAbsolutePath().normalize().getParent();
        if (!server.isDedicated() || !server.isOnlineMode() || server.getServerPort() != 25668
                || !"127.0.0.1".equals(server.getServerIp()) || candidate == null
                || !candidate.equals(Path.of(System.getProperty("user.dir")).toAbsolutePath().normalize())
                || !candidate.getParent().getFileName().toString().equals("region-state-performance")
                || !candidate.getParent().getParent().getFileName().toString().equals("test-runs")
                || !Files.isRegularFile(candidate.resolve(".area-performance-fixture"))) throw new IllegalStateException("Unsafe area performance fixture");
        root=candidate;
        var recovery=root.resolve("area-performance-recovery.json");
        if(!recoveryMode.isEmpty() && Files.isRegularFile(recovery)) {
            var saved=JsonParser.parseString(Files.readString(recovery)).getAsJsonObject();
            operation=UUID.fromString(saved.get("operation").getAsString());event=saved.get("event").getAsBoolean();stage=saved.get("stage").getAsInt();
            // Fixture loading simulates the operator returning to the affected terrain; the engine remains loaded-only.
            for(int x=0;x<=4;x++)for(int z=0;z<=2;z++)server.getOverworld().getChunk(x,z);
            restarted=true;AreaPerformanceMetrics.reset();started=System.nanoTime();startedTick=ticks;
            if(event) { var entry=eventEntry(server);EventWorldBatches.resume(server,operation,entry.planSha256(),()->true); }
            else WorldAreaOperations.commitPrepared(server,operation);
            return;
        }
        if(!AreaChanges.catalog(server).areas().isEmpty()) throw new IllegalStateException("Trial requires an empty catalog");
        for (String id : List.of("perf_a", "perf_b")) {
            int x = id.equals("perf_a") ? 5 : 45;
            var region = (AuthoringSite.Region) AuthoringRuntime.get(server).service().put(
                    new AuthoringSite.Region(id, "minecraft:overworld", 1, new BlockPosition(x,80,5), new BlockPosition(x+19,99,44)), false);
            AreaBounds bounds = AreaBounds.from(region);
            var world = server.getOverworld();
            for (int i=0; i<bounds.cells(); i++) world.setBlockState(WorldAreaOperations.position(bounds,i), Blocks.STONE.getDefaultState(), 18);
            AreaCatalogService catalog = catalog(server);
            SnapshotRef start = AreaChanges.snapshots(server).put(snapshot(bounds, false, false));
            var area = catalog.create(id, id, region, AreaState.START, start, catalog.state().revision());
            catalog.replaceSnapshot(id, area.revision(), region, AreaState.END, AreaChanges.snapshots(server).put(snapshot(bounds,true,false)));
        }
        AreaPerformanceMetrics.save(server);
        if(!recoveryMode.isEmpty()) stage=recoveryMode.startsWith("event")?5:recoveryMode.equals("direct-containers")?7:0;
    }
    private static AreaSnapshot snapshot(AreaBounds bounds, boolean open, boolean sparse) {
        int[] cells = new int[bounds.cells()];
        if (open) for (int i=0;i<cells.length;i++) if (!sparse || i%10==0) cells[i]=1;
        return new AreaSnapshot(bounds, List.of("{\"Name\":\"minecraft:stone\"}","{\"Name\":\"minecraft:air\"}"), cells, Map.of());
    }
    private static void begin(MinecraftServer server) throws Exception {
        if (stage==7) prepareContainers(server);
        if (stage==9) prepareSculk(server);
        if(!recoveryMode.isEmpty()) AreaPerformanceMetrics.save(server);
        if (stage==3 || stage==5) {
            var area = AreaChanges.catalog(server).areas().get("perf_a");
            var region=(AuthoringSite.Region)AuthoringRuntime.get(server).service().state().sites().get("perf_a");
            catalog(server).replaceSnapshot(area.id(),area.revision(),region,AreaState.END,
                    AreaChanges.snapshots(server).put(snapshot(area.bounds(),true,stage==3)));
        }
        event=stage==5||stage==6; AreaState state=(stage==0||stage==3||stage==5||stage==7||stage==9)?AreaState.END:AreaState.START;
        AreaPerformanceMetrics.reset(); started=System.nanoTime(); startedTick=ticks;
        AreaPerformanceMetrics.suspendBeforeCommit=recoveryMode.equals("event-saved")&&!restarted;
        UUID id=UUID.randomUUID();
        if (event) {
            operation=id;
            List<EventRegionChange> changes = new ArrayList<>();
            for (String areaId:List.of("perf_a","perf_b")) {
                AreaChange area=AreaChanges.catalog(server).areas().get(areaId);
                changes.add(new EventRegionChange(new EventRegionReference(area.bounds().regionId(),area.bounds().regionRevision()),area.id(),area.revision(),state,area.requireSnapshot(state)));
            }
            EventWorldBatches.preflight(server,id,ACTOR,changes,()->true,prepared->{
                try { EventWorldBatches.commit(server,id,prepared.sha256(),()->true); }
                catch(Exception failure) { throw new IllegalStateException(failure); }
            },message->{throw new IllegalStateException(message);});
        } else {
            operation=UUID.nameUUIDFromBytes((id+":area").getBytes(java.nio.charset.StandardCharsets.UTF_8));
            WorldAreaOperations.prepareDeparture(server,id,ACTOR,"perf_a",state,Set.of(ACTOR),Set.of(),prepared->{
                try { WorldAreaOperations.commitPrepared(server,prepared.operation().operationId()); }
                catch(Exception failure) { throw new IllegalStateException(failure); }
            },message->{throw new IllegalStateException(message);});
        }
    }
    private static void verify(MinecraftServer server,int stage) {
        if(stage>=7) {
            try {
                var area=AreaChanges.catalog(server).areas().get("perf_a");
                var expected=AreaChanges.snapshots(server).load(area.requireSnapshot(stage%2==1?AreaState.END:AreaState.START));
                for(int i=0;i<expected.cells();i++) if(!expected.cell(i).equals(AreaChanges.captureCell(server,server.getOverworld(),WorldAreaOperations.position(area.bounds(),i),area.bounds(),false)))
                    throw new IllegalStateException("Container/state evidence changed at "+i);
                var b=area.bounds();
                if(!server.getOverworld().getEntitiesByClass(net.minecraft.entity.ItemEntity.class,
                        new net.minecraft.util.math.Box(b.min().x(),b.min().y(),b.min().z(),b.max().x()+1,b.max().y()+1,b.max().z()+1),e->true).isEmpty())
                    throw new IllegalStateException("Replacement dropped discarded items");
                if(stage>=9) {
                    boolean owned=(boolean)ecology.getClass().getMethod("owns",ecologyPosition.getClass()).invoke(ecology,ecologyPosition);
                    if(owned)throw new IllegalStateException("Removed sculk ownership survived, or restoration invented ownership");
                }
                return;
            } catch(Exception failure) { throw new IllegalStateException(failure); }
        }
        boolean open=stage==0||stage==3||stage==5;
        for(String id:stage>=5?List.of("perf_a","perf_b"):List.of("perf_a")) {
            var bounds=AreaChanges.catalog(server).areas().get(id).bounds();
            for(int i=0;i<bounds.cells();i++) {
                boolean air=open&&(stage!=3||i%10==0);
                if(!server.getOverworld().getBlockState(WorldAreaOperations.position(bounds,i)).isOf(air?Blocks.AIR:Blocks.STONE))
                    throw new IllegalStateException("Wrong terrain in "+id+" at "+i);
            }
            int x=bounds.min().x()+10,z=bounds.min().z()+20;
            int top=server.getOverworld().getTopY(net.minecraft.world.Heightmap.Type.WORLD_SURFACE,x,z);
            if(open?top>bounds.min().y():top!=bounds.max().y()+1)
                throw new IllegalStateException("Heightmap did not follow replacement in "+id+": "+top);
            int light=server.getOverworld().getLightLevel(net.minecraft.world.LightType.SKY,new BlockPos(x,90,z));
            if(light!=(open?15:0))throw new IllegalStateException("Skylight did not follow replacement in "+id+": "+light);
        }
    }
    private static void prepareContainers(MinecraftServer server) throws Exception {
        var area=AreaChanges.catalog(server).areas().get("perf_a");
        var region=(AuthoringSite.Region)AuthoringRuntime.get(server).service().state().sites().get("perf_a");
        var bounds=area.bounds();
        setContainers(server,false);
        var before=readSnapshot(server,bounds);
        area=catalog(server).replaceSnapshot(area.id(),area.revision(),region,AreaState.START,AreaChanges.snapshots(server).put(before));
        setContainers(server,true);
        var after=readSnapshot(server,bounds);
        catalog(server).replaceSnapshot(area.id(),area.revision(),region,AreaState.END,AreaChanges.snapshots(server).put(after));
        for(int i=0;i<before.cells();i++) {
            var pos=WorldAreaOperations.position(bounds,i);
            if(!before.cell(i).equals(after.cell(i))) WorldAreaOperations.writeCell(server,server.getOverworld(),pos,before.cell(i));
        }
        var b=bounds;
        if(!server.getOverworld().getEntitiesByClass(net.minecraft.entity.ItemEntity.class,
                new net.minecraft.util.math.Box(b.min().x(),b.min().y(),b.min().z(),b.max().x()+1,b.max().y()+1,b.max().z()+1),e->true).isEmpty())
            throw new IllegalStateException("Fixture setup produced items before the measured operation");
    }
    private static void setContainers(MinecraftServer server,boolean end) {
        var world=server.getOverworld();
        var blocks=List.of(Blocks.CHEST,Blocks.BARREL,Blocks.SHULKER_BOX);
        for(int n=0;n<blocks.size();n++) {
            var pos=new BlockPos(6+n,81,6);
            if(end&&n==1&&world.getBlockEntity(pos) instanceof net.minecraft.inventory.Inventory inventory) inventory.clear();
            world.setBlockState(pos,end&&n==1?Blocks.AIR.getDefaultState():blocks.get(n).getDefaultState(),18);
            if(world.getBlockEntity(pos) instanceof net.minecraft.inventory.Inventory inventory) {
                inventory.clear();inventory.setStack(0,new net.minecraft.item.ItemStack(end?net.minecraft.item.Items.EMERALD:net.minecraft.item.Items.DIAMOND,end?4:2));
                world.getBlockEntity(pos).markDirty();
            }
        }
        var pos=new BlockPos(10,81,6);
        world.setBlockState(pos,Blocks.OAK_SIGN.getDefaultState(),18);
        var sign=(net.minecraft.block.entity.SignBlockEntity)world.getBlockEntity(pos);
        sign.setText(sign.getFrontText().withMessage(0,net.minecraft.text.Text.literal(end?"END":"START")),true);
        sign.markDirty();
        if(net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("chronicle_journey")) {
            var cannon=net.minecraft.registry.Registries.BLOCK.get(net.minecraft.util.Identifier.of("chronicle_journey","cannon"));
            if(!net.minecraft.registry.Registries.BLOCK.getId(cannon).toString().equals("chronicle_journey:cannon"))
                throw new IllegalStateException("Journey cannon is not registered");
            world.setBlockState(new BlockPos(11,81,6),cannon.getDefaultState().with(net.minecraft.state.property.Properties.HORIZONTAL_FACING,
                    end?net.minecraft.util.math.Direction.EAST:net.minecraft.util.math.Direction.WEST),18);
        }
    }
    private static AreaSnapshot readSnapshot(MinecraftServer server,AreaBounds bounds) {
        var palette=new ArrayList<String>();var lookup=new HashMap<String,Integer>();
        var entities=new HashMap<Integer,String>();int[] cells=new int[bounds.cells()];
        for(int i=0;i<cells.length;i++) {
            var cell=AreaChanges.captureCell(server,server.getOverworld(),WorldAreaOperations.position(bounds,i),bounds,false);
            Integer index=lookup.get(cell.blockStateJson());
            if(index==null){index=palette.size();palette.add(cell.blockStateJson());lookup.put(cell.blockStateJson(),index);}
            cells[i]=index;if(cell.blockEntityNbt()!=null)entities.put(i,cell.blockEntityNbt());
        }
        return new AreaSnapshot(bounds,palette,cells,entities);
    }
    private static void prepareSculk(MinecraftServer server) throws Exception {
        var world=server.getOverworld();var pos=new BlockPos(15,81,15);
        world.setBlockState(pos,Blocks.SCULK.getDefaultState(),18);
        Class<?> type=Class.forName("io.github.chronicle.quietbelow.ecology.QuietBelowEcology");
        ecology=field(runtime(type,server),"engine");
        Class<?> position=Class.forName("io.github.chronicle.quietbelow.ecology.EcologyTerrain$Pos");
        ecologyPosition=position.getConstructor(int.class,int.class,int.class).newInstance(pos.getX(),pos.getY(),pos.getZ());
        Class<?> setup=Class.forName("io.github.chronicle.quietbelow.ecology.EcologyEngine$Setup");
        Class<?> source=Class.forName("io.github.chronicle.quietbelow.ecology.EcologyEngine$Area");
        Object pins=setup.getConstructor(String.class,long.class,String.class,long.class,String.class).newInstance("perf_source",1L,"perf_heart",1L,"minecraft:overworld");
        Object rootPosition=position.getConstructor(int.class,int.class,int.class).newInstance(pos.getX()-1,pos.getY(),pos.getZ());
        Object bounds=source.getConstructor(position,position).newInstance(rootPosition,ecologyPosition);
        ecology.getClass().getMethod("configure",setup,source,position).invoke(ecology,pins,bounds,rootPosition);
        Object adapter=Class.forName("io.github.chronicle.quietbelow.ecology.QuietBelowEcology$Adapter").getConstructor(net.minecraft.server.world.ServerWorld.class).newInstance(world);
        Class<?> terrain=Class.forName("io.github.chronicle.quietbelow.ecology.EcologyTerrain");
        for(int i=0;i<4;i++)ecology.getClass().getMethod("index",terrain).invoke(ecology,adapter);
        if(!(boolean)ecology.getClass().getMethod("owns",position).invoke(ecology,ecologyPosition))throw new IllegalStateException("Sculk fixture did not adopt its source");
        var area=AreaChanges.catalog(server).areas().get("perf_a");
        var region=(AuthoringSite.Region)AuthoringRuntime.get(server).service().state().sites().get("perf_a");
        var before=readSnapshot(server,area.bounds());
        area=catalog(server).replaceSnapshot(area.id(),area.revision(),region,AreaState.START,AreaChanges.snapshots(server).put(before));
        // Build the target without publishing a native world write that would pre-remove ownership.
        int[] indices=before.paletteIndices();var palette=new ArrayList<>(before.palette());
        int stone=palette.indexOf("{\"Name\":\"minecraft:stone\"}");
        if(stone<0){stone=palette.size();palette.add("{\"Name\":\"minecraft:stone\"}");}
        for(int i=0;i<indices.length;i++)if(WorldAreaOperations.position(area.bounds(),i).equals(pos))indices[i]=stone;
        var after=new AreaSnapshot(area.bounds(),palette,indices,before.blockEntities());
        catalog(server).replaceSnapshot(area.id(),area.revision(),region,AreaState.END,AreaChanges.snapshots(server).put(after));
        boolean refused=false;
        try { AreaWorldPolicies.validateCell(world,pos,new AreaCell("{\"Name\":\"quiet_below:relic_heart\"}",null),new AreaCell("{\"Name\":\"minecraft:air\"}",null)); }
        catch(IllegalStateException expected){refused=expected.getMessage().contains("Heart");}
        if(!refused)throw new IllegalStateException("Unique Heart policy did not refuse replacement");
    }
    private static AreaCatalogService catalog(MinecraftServer server) throws Exception {
        Field worlds=AreaChanges.class.getDeclaredField("WORLDS"); worlds.setAccessible(true);
        Object runtime=((Map<?,?>)worlds.get(null)).get(server);
        Field catalog=runtime.getClass().getDeclaredField("catalog");catalog.setAccessible(true);
        return (AreaCatalogService)catalog.get(runtime);
    }
    private static Object field(Object owner,String name) throws Exception {
        var field=owner.getClass().getDeclaredField(name);field.setAccessible(true);return field.get(owner);
    }
    private static Object runtime(Class<?> type,MinecraftServer server) throws Exception {
        var field=type.getDeclaredField("WORLDS");field.setAccessible(true);return ((Map<?,?>)field.get(null)).get(server);
    }
    private static EventBatchFiles.Entry eventEntry(MinecraftServer server) throws Exception {
        return ((EventBatchFiles.Journal)field(runtime(EventWorldBatches.class,server),"journal")).entries().get(operation);
    }
    private static boolean interruptAtBoundary(MinecraftServer server) throws Exception {
        boolean at=false;
        if(event) {
            var active=field(runtime(EventWorldBatches.class,server),"applying");
            if(active!=null) {
                var entry=(EventBatchFiles.Entry)field(active,"entry");
                at=recoveryMode.equals("event-saved")?entry.phase()==EventBatchFiles.Phase.TERRAIN_SAVED:
                        entry.step()==EventBatchFiles.Step.WRITE&&entry.cursor()>=4096;
            }
        } else {
            var active=field(runtime(WorldAreaOperations.class,server),"applying");
            if(active!=null) at=recoveryMode.equals("direct-containers")?(boolean)field(active,"finalVerify"):
                    !(boolean)field(active,"verifying")&&(int)field(active,"cursor")>0;
        }
        if(!at)return false;
        AreaPerformanceMetrics.suspended=true;interrupted=true;
        Files.writeString(root.resolve("area-performance-recovery.json"),new GsonBuilder().create().toJson(
                Map.of("operation",operation.toString(),"event",event,"stage",stage,"boundary",recoveryMode)));
        return true;
    }
    private static void write(MinecraftServer server,String status) throws Exception {
        if(root==null) return;
        var report=new LinkedHashMap<String,Object>();report.put("result",status);
        report.put("variant",System.getenv("CHRONICLE_AREA_PERFORMANCE_TRIAL"));report.put("cases",results);
        report.put("restarted",restarted);report.put("deliberateRecovery",deliberatelyRecovered);
        Files.writeString(root.resolve("area-performance-results.json"),new GsonBuilder().setPrettyPrinting().create().toJson(report));
    }
}
