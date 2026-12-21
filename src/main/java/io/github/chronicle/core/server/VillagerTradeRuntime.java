package io.github.chronicle.core.server;

import com.google.gson.Gson;
import io.github.chronicle.core.ChronicleCore;
import io.github.chronicle.core.books.BookConfig;
import io.github.chronicle.core.menu.CoreMenuModel.Fact;
import io.github.chronicle.core.mixin.MerchantOffersAccessor;
import io.github.chronicle.core.mixin.TradeOfferConstructor;
import io.github.chronicle.core.network.VillagerTradeEditorPayloads;
import io.github.chronicle.core.network.VillagerTradeEditorPayloads.Request;
import io.github.chronicle.core.network.VillagerTradeEditorPayloads.Response;
import io.github.chronicle.core.persistence.AtomicDataFile;
import io.github.chronicle.core.trade.NativeTradeCatalog;
import io.github.chronicle.core.trade.VillagerTradePolicy;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;
import net.minecraft.village.TradeOffer;
import net.minecraft.village.TradeOfferList;
import net.minecraft.village.TradeOffers;
import net.minecraft.village.TradedItem;

/** Server-owned profession pools and opt-in, per-villager saved-offer refreshes. */
public final class VillagerTradeRuntime {
    private static final String TOOL = "chronicle_core:villager_trades";
    private static final String FILE = "villager-trades.json";
    private static final Gson JSON = new Gson();
    private static final Map<MinecraftServer, Runtime> WORLDS = new IdentityHashMap<>();
    private static final Map<ServerPlayerEntity, UUID> EDITORS = new IdentityHashMap<>();

    private VillagerTradeRuntime() {}

    public static void register() {
        VillagerTradeEditorPayloads.register();
        GameSetupTools.register(new GameSetupTools.Tool(TOOL, "Villager trades",
                "Rebalance the trade pool for each profession and level. Rebuild saved villager offers explicitly when needed.",
                List.of(new GameSetupTools.Verb("open", "Edit villager trades", GameSetupTools.Guard.EDIT, false)),
                source -> {
                    var state = runtime(source.getServer());
                    return new GameSetupTools.Status(state.revision, List.of(new Fact("Custom trade pools", Integer.toString(state.policy.pools().size()))), Map.of());
                }, (source, verb) -> open(source)));
        CampaignRuntimeLifecycle.onLoad(VillagerTradeRuntime::load);
        CampaignRuntimeLifecycle.onClose(server -> { WORLDS.remove(server); EDITORS.keySet().removeIf(player -> player.getEntityWorld().getServer() == server); });
        ServerDisconnects.register((handler, server) -> EDITORS.remove(handler.player));
        ServerPlayNetworking.registerGlobalReceiver(Request.ID, (request, context) -> context.server().execute(() -> receive(context.player(), request)));
        ScenarioContentRuntime.registerExtension(TOOL, new ScenarioContentRuntime.ExtensionAdapter() {
            @Override public void validate(String text) { VillagerTradePolicy.decode(text.getBytes(StandardCharsets.UTF_8)); }
            @Override public String capture(MinecraftServer server) {
                var policy = runtime(server).policy.portable();
                return policy.pools().isEmpty() ? null : new String(VillagerTradePolicy.encode(policy), StandardCharsets.UTF_8);
            }
            @Override public void initialize(Path directory, String initial, boolean legacy) throws IOException {
                if (initial == null) return;
                var policy = VillagerTradePolicy.decode(initial.getBytes(StandardCharsets.UTF_8)).portable();
                var file = new AtomicDataFile(directory.resolve(FILE), VillagerTradePolicy.MAX_BYTES);
                if (file.load() == null) file.save(VillagerTradePolicy.encode(policy));
            }
            @Override public void verify(Path directory) throws IOException {
                byte[] bytes = new AtomicDataFile(directory.resolve(FILE), VillagerTradePolicy.MAX_BYTES).load();
                if (bytes != null) VillagerTradePolicy.decode(bytes);
                else if (ScenarioAuthoringProfiles.active().map(profile -> profile.content().extensions().containsKey(TOOL)).orElse(false)) {
                    throw new IOException("Restore the profile's villager trade settings.");
                }
            }
        });
    }

    private static void load(MinecraftServer server) {
        var storage = new AtomicDataFile(ScenarioAuthoringProfiles.contentFile(FILE), VillagerTradePolicy.MAX_BYTES);
        try {
            byte[] bytes = storage.load();
            var policy = bytes == null ? VillagerTradePolicy.EMPTY : VillagerTradePolicy.decode(bytes);
            var state = new Runtime(storage, policy);
            // Authored overrides must continue to refer to the same native definitions after a restart.
            for (var pool : policy.pools()) state.validate(server.getOverworld(), pool);
            WORLDS.put(server, state);
            ChronicleCore.LOGGER.info("Chronicle villager trades ready: {} custom pools", policy.pools().size());
        } catch (IOException | RuntimeException failure) {
            throw new IllegalStateException("Villager trade settings could not be loaded. Existing data was preserved: " + failure.getMessage(), failure);
        }
    }

    private static Runtime runtime(MinecraftServer server) {
        var state = WORLDS.get(server);
        if (state == null) throw new IllegalStateException("Villager trade settings are unavailable.");
        return state;
    }

    private static String open(ServerCommandSource source) {
        var player = source.getPlayer();
        if (player == null || !ServerPlayNetworking.canSend(player, Response.ID)) throw new IllegalStateException("Open this editor using the matching Chronicle client.");
        var professions = NativeTradeCatalog.professions(source.getServer().getOverworld());
        if (professions.isEmpty()) throw new IllegalStateException("No villager professions are available.");
        UUID token = UUID.randomUUID();
        EDITORS.put(player, token);
        send(player, token, professions.getFirst(), 1, true, "");
        return "Opened villager trade editor.";
    }

    private static void receive(ServerPlayerEntity player, Request request) {
        if (!request.token().equals(EDITORS.get(player))) return;
        if (request.action() == VillagerTradeEditorPayloads.Action.CLOSE) { EDITORS.remove(player); return; }
        var source = player.getCommandSource();
        if (!source.hasPermissionLevel(2)) { EDITORS.remove(player); return; }
        var server = source.getServer();
        var world = server.getOverworld();
        var state = runtime(server);
        if (!NativeTradeCatalog.professions(world).contains(request.profession())) return;
        String notice = "";
        try {
            if (request.action() != VillagerTradeEditorPayloads.Action.SELECT) {
                String denied = GameSetupTools.guardReason(source, GameSetupTools.Guard.EDIT);
                if (denied != null) throw new IllegalStateException(denied);
                if (RuntimeHolds.reason(server) != null) throw new IllegalStateException("Finish pending Chronicle operations first.");
                if (request.revision() != state.revision) throw new IllegalStateException("Another editor changed the trades. The latest settings are shown.");
                if (request.action() == VillagerTradeEditorPayloads.Action.SAVE) {
                    var pool = JSON.fromJson(BookConfig.strictObject(request.data()), VillagerTradePolicy.Pool.class);
                    if (pool == null || !pool.profession().equals(request.profession()) || pool.level() != request.level() || pool.experimental() != NativeTradeCatalog.experimental(world)) {
                        throw new IllegalArgumentException("Choose the current profession and level.");
                    }
                    var base = state.validate(world, pool);
                    state.save(state.policy.withPool(pool, pool.equals(base.vanilla(pool.profession(), pool.level(), pool.experimental()))));
                    notice = "Trade pool saved. Future rolls use these settings.";
                } else if (request.action() == VillagerTradeEditorPayloads.Action.REBUILD) {
                    state.save(state.policy.requestRefresh(request.profession()));
                    notice = "Existing villagers of this profession will rebuild their unlocked offers once when next approached to trade.";
                }
            }
        } catch (IOException | RuntimeException failure) {
            notice = Objects.requireNonNullElse(failure.getMessage(), "Trade change was rejected.");
        }
        send(player, request.token(), request.profession(), request.level(), false, notice);
    }

    private static void send(ServerPlayerEntity player, UUID token, String profession, int level, boolean open, String notice) {
        var server = player.getEntityWorld().getServer();
        var world = server.getOverworld();
        var state = runtime(server);
        boolean experimental = NativeTradeCatalog.experimental(world);
        var catalog = state.catalog(world, profession, level, experimental);
        var pool = state.policy.pool(profession, level, experimental);
        if (pool == null) pool = catalog.vanilla(profession, level, experimental);
        var view = new VillagerTradeEditorPayloads.View(NativeTradeCatalog.professions(world), pool, catalog.originals(), state.policy.refreshRequests().containsKey(profession));
        boolean editable = GameSetupTools.guardReason(player.getCommandSource(), GameSetupTools.Guard.EDIT) == null && RuntimeHolds.reason(server) == null;
        ServerPlayNetworking.send(player, new Response(token, open, state.revision, JSON.toJson(view), notice.substring(0, Math.min(512, notice.length())), editable));
    }

    /** Called at the native villager roll. Other merchants and unedited profession pools remain vanilla. */
    public static boolean fill(VillagerEntity villager) {
        if (!(villager.getEntityWorld() instanceof ServerWorld world)) return false;
        var state = WORLDS.get(world.getServer());
        String profession = profession(villager);
        if (state == null || profession == null) return false;
        int level = villager.getVillagerData().level();
        boolean experimental = NativeTradeCatalog.experimental(world);
        var policy = state.policy.pool(profession, level, experimental);
        if (policy == null) return false;
        var accessor = (MerchantOffersAccessor) villager;
        var offers = accessor.chronicle$offers();
        if (offers == null) { offers = new TradeOfferList(); accessor.chronicle$offers(offers); }
        draw(villager, offers, state, world, profession, level, experimental);
        return true;
    }

    /** Refresh a saved villager once for an explicitly requested generation. Never resets XP or profession. */
    public static String refresh(VillagerEntity villager, String stamp) {
        if (!(villager.getEntityWorld() instanceof ServerWorld world) || villager.isBaby() || villager.hasCustomer()) return stamp;
        var state = WORLDS.get(world.getServer());
        String profession = profession(villager);
        if (state == null || profession == null) return stamp;
        String generation = state.policy.refreshRequests().get(profession);
        if (generation == null || generation.equals(stamp)) return stamp;
        var accessor = (MerchantOffersAccessor) villager;
        if (accessor.chronicle$offers() != null) {
            var offers = new TradeOfferList();
            for (int level = 1; level <= villager.getVillagerData().level(); level++) {
                draw(villager, offers, state, world, profession, level, NativeTradeCatalog.experimental(world));
            }
            accessor.chronicle$offers(offers);
        }
        return generation;
    }

    private static String profession(VillagerEntity villager) {
        return villager.getVillagerData().profession().getKey().map(key -> key.getValue().toString()).orElse(null);
    }

    private static void draw(VillagerEntity villager, TradeOfferList offers, Runtime state, ServerWorld world,
                             String profession, int level, boolean experimental) {
        var configured = state.policy.pool(profession, level, experimental);
        var accessor = (MerchantOffersAccessor) villager;
        if (configured == null) {
            accessor.chronicle$draw(offers, NativeTradeCatalog.factories(profession, level, experimental), 2);
            return;
        }
        var base = state.validate(world, configured);
        var factories = new ArrayList<TradeOffers.Factory>();
        for (var rule : configured.rules()) {
            if (rule.nativeIndex() == null) factories.add((entity, random) -> apply(null, rule.edit()));
            else {
                var original = base.factories()[rule.nativeIndex()];
                if (rule.edit().equals(VillagerTradePolicy.Edit.NATIVE)) factories.add(original);
                else factories.add((entity, random) -> {
                    var offer = original.create(entity, random);
                    return offer == null ? null : apply(offer, rule.edit());
                });
            }
        }
        accessor.chronicle$draw(offers, factories.toArray(TradeOffers.Factory[]::new), configured.draws());
    }

    static TradeOffer apply(TradeOffer original, VillagerTradePolicy.Edit edit) {
        var first = traded(original == null ? null : original.getFirstBuyItem(), edit.buy(), edit.buyCount());
        var second = original == null ? Optional.<TradedItem>empty() : original.getSecondBuyItem();
        if ("".equals(edit.second())) second = Optional.empty();
        else if (edit.second() != null || edit.secondCount() != null && second.isPresent()) second = Optional.of(traded(second.orElse(null), edit.second(), edit.secondCount()));
        ItemStack sell = edit.sell() != null ? new ItemStack(item(edit.sell()), edit.sellCount()) : original.copySellItem();
        if (edit.sell() == null && edit.sellCount() != null) sell = sell.copyWithCount(Math.min(edit.sellCount(), sell.getMaxCount()));
        int uses = edit.maxUses() != null ? edit.maxUses() : original.getMaxUses();
        int xp = edit.experience() != null ? edit.experience() : original.getMerchantExperience();
        float multiplier = edit.multiplier() != null ? edit.multiplier() : original.getPriceMultiplier();
        return TradeOfferConstructor.chronicle$create(first, second, sell, 0, uses, original == null || original.shouldRewardPlayerExperience(), 0, 0, multiplier, xp);
    }

    private static TradedItem traded(TradedItem nativeItem, String id, Integer count) {
        if (id != null) return new TradedItem(item(id), count);
        if (count == null) return nativeItem;
        return new TradedItem(nativeItem.item(), Math.min(count, nativeItem.itemStack().getMaxCount()), nativeItem.components());
    }

    private static Item item(String id) {
        var item = Registries.ITEM.getOptionalValue(Identifier.of(id)).orElseThrow(() -> new IllegalArgumentException("Unknown trade item " + id + "."));
        if (item == Items.AIR) throw new IllegalArgumentException("Air cannot be traded.");
        return item;
    }

    private static void checkStack(String replacement, Integer count, String sample) {
        if (replacement != null && !replacement.isEmpty() && count > new ItemStack(item(replacement)).getMaxCount()) {
            throw new IllegalArgumentException("Quantity exceeds the stack limit of " + replacement + ".");
        }
        if (replacement == null && count != null && sample != null && !sample.isEmpty() && count > new ItemStack(item(sample)).getMaxCount()) {
            throw new IllegalArgumentException("Quantity exceeds the stack limit of " + sample + ".");
        }
    }

    private static final class Runtime {
        private final AtomicDataFile storage;
        private final Map<String, NativeTradeCatalog.Pool> catalog = new HashMap<>();
        private VillagerTradePolicy policy;
        private long revision;
        Runtime(AtomicDataFile storage, VillagerTradePolicy policy) { this.storage = storage; this.policy = policy; }

        NativeTradeCatalog.Pool catalog(ServerWorld world, String profession, int level, boolean experimental) {
            String key = profession + "/" + level + "/" + experimental;
            var existing = catalog.get(key);
            if (existing == null || !Arrays.equals(existing.factories(), NativeTradeCatalog.factories(profession, level, experimental))) {
                existing = NativeTradeCatalog.describe(world, profession, level, experimental);
                catalog.put(key, existing);
            }
            return existing;
        }

        NativeTradeCatalog.Pool validate(ServerWorld world, VillagerTradePolicy.Pool pool) {
            var base = catalog(world, pool.profession(), pool.level(), pool.experimental());
            if (!pool.fingerprint().equals(base.fingerprint())) throw new IllegalStateException("Native trades changed for " + pool.profession() + " level " + pool.level() + ". Review the saved policy against the matching mod set.");
            for (var rule : pool.rules()) {
                VillagerTradeEditorPayloads.Sample sample = null;
                if (rule.nativeIndex() != null) {
                    if (rule.nativeIndex() >= base.originals().size()) throw new IllegalArgumentException("Native trade no longer exists.");
                    sample = base.originals().get(rule.nativeIndex()).sample();
                }
                var edit = rule.edit();
                checkStack(edit.buy(), edit.buyCount(), sample == null ? null : sample.buy());
                checkStack(edit.second(), edit.secondCount(), sample == null ? null : sample.second());
                checkStack(edit.sell(), edit.sellCount(), sample == null ? null : sample.sell());
                if (edit.second() == null && edit.secondCount() != null && (rule.nativeIndex() == null || sample != null && sample.second().isEmpty())) {
                    throw new IllegalArgumentException("Choose a second item before setting its quantity.");
                }
            }
            return base;
        }

        void save(VillagerTradePolicy replacement) throws IOException {
            storage.save(VillagerTradePolicy.encode(replacement));
            policy = replacement;
            revision++;
        }
    }
}
