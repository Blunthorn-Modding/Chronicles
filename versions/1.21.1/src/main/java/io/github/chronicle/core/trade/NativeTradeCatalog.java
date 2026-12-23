package io.github.chronicle.core.trade;

import com.google.gson.Gson;
import io.github.chronicle.core.mixin.MapTradeFactoryAccessor;
import io.github.chronicle.core.mixin.TypedTradeFactoryAccessor;
import io.github.chronicle.core.network.VillagerTradeEditorPayloads.NativeOffer;
import io.github.chronicle.core.network.VillagerTradeEditorPayloads.Sample;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeSet;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.resource.featuretoggle.FeatureFlags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.random.Random;
import net.minecraft.village.TradeOffer;
import net.minecraft.village.TradeOffers;
import net.minecraft.village.TradedItem;
import net.minecraft.village.VillagerProfession;
import net.minecraft.village.VillagerType;

/** Describes the actual native pool without generating a map or calling arbitrary mod factories. */
public final class NativeTradeCatalog {
    private static final Gson JSON = new Gson();
    private NativeTradeCatalog() {}

    public record Pool(TradeOffers.Factory[] factories, List<NativeOffer> originals, String fingerprint) {
        public VillagerTradePolicy.Pool vanilla(String profession, int level, boolean experimental) {
            var rules = originals.stream().map(row -> new VillagerTradePolicy.Rule(row.index(), VillagerTradePolicy.Edit.NATIVE)).toList();
            return new VillagerTradePolicy.Pool(profession, level, experimental, fingerprint, 2, rules);
        }
    }

    public static boolean experimental(ServerWorld world) { return world.getEnabledFeatures().contains(FeatureFlags.TRADE_REBALANCE); }

    public static List<String> professions(ServerWorld world) {
        var keys = new TreeSet<String>();
        for (var key : TradeOffers.PROFESSION_TO_LEVELED_TRADE.keySet()) keys.add(Registries.VILLAGER_PROFESSION.getId(key).toString());
        if (experimental(world)) for (var key : TradeOffers.REBALANCED_PROFESSION_TO_LEVELED_TRADE.keySet()) keys.add(Registries.VILLAGER_PROFESSION.getId(key).toString());
        keys.remove(Registries.VILLAGER_PROFESSION.getId(VillagerProfession.NONE).toString());
        keys.remove(Registries.VILLAGER_PROFESSION.getId(VillagerProfession.NITWIT).toString());
        return List.copyOf(keys);
    }

    public static TradeOffers.Factory[] factories(String profession, int level, boolean experimental) {
        var key = Registries.VILLAGER_PROFESSION.getOrEmpty(Identifier.of(profession)).orElseThrow();
        var levels = experimental ? TradeOffers.REBALANCED_PROFESSION_TO_LEVELED_TRADE.get(key) : null;
        if (levels == null) levels = TradeOffers.PROFESSION_TO_LEVELED_TRADE.get(key);
        var factories = levels == null ? null : levels.get(level);
        return factories == null ? new TradeOffers.Factory[0] : factories;
    }

    public static Pool describe(ServerWorld world, String profession, int level, boolean experimental) {
        var factories = factories(profession, level, experimental);
        if (factories.length > VillagerTradePolicy.MAX_ENTRIES) throw new IllegalStateException("This profession's native trade pool exceeds the editor limit.");
        var villager = new VillagerEntity(EntityType.VILLAGER, world);
        var lookup = Registries.VILLAGER_PROFESSION;
        villager.setVillagerData(villager.getVillagerData().withProfession(lookup.getOrEmpty(Identifier.of(profession)).orElseThrow()).withLevel(level));
        var types = Registries.VILLAGER_TYPE;
        villager.setVillagerData(villager.getVillagerData().withType(VillagerType.PLAINS));
        var rows = new ArrayList<NativeOffer>();
        var identity = new ArrayList<String>();
        for (int i = 0; i < factories.length; i++) {
            var factory = factories[i];
            var sample = sample(factory, villager, Random.create(0x6327L + i));
            var kind = sample == null ? "Native or modded trade " + (i + 1) : "Native trade";
            rows.add(new NativeOffer(i, kind, sample));
            String type = factory.getClass().getName();
            int lambda = type.indexOf("$$Lambda");
            if (lambda >= 0) type = type.substring(0, lambda) + "$$Lambda";
            type = FabricLoader.getInstance().getMappingResolver().unmapClassName("intermediary", type);
            identity.add(type + ":" + (sample == null ? "" : sample.buy() + "/" + sample.buyCount() + "/" + sample.second() + "/"
                    + sample.secondCount() + "/" + sample.sell() + "/" + sample.sellCount() + "/" + sample.maxUses() + "/"
                    + sample.experience() + "/" + sample.multiplier()));
        }
        try {
            var digest = MessageDigest.getInstance("SHA-256").digest(JSON.toJson(identity).getBytes(StandardCharsets.UTF_8));
            return new Pool(factories.clone(), List.copyOf(rows), HexFormat.of().formatHex(digest));
        } catch (NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
    }

    private static Sample sample(TradeOffers.Factory factory, VillagerEntity villager, Random random) {
        if (factory instanceof TypedTradeFactoryAccessor typed) {
            Map<VillagerType, TradeOffers.Factory> choices = typed.chronicle$factories();
            var selected = choices.get(VillagerType.PLAINS);
            if (selected == null) selected = choices.entrySet().stream().sorted(Map.Entry.comparingByKey(java.util.Comparator.comparing(key -> Registries.VILLAGER_TYPE.getId(key).toString())))
                    .map(Map.Entry::getValue).findFirst().orElse(null);
            var example = selected == null ? null : sample(selected, villager, random);
            if (example == null) return null;
            return new Sample(example.buy(), example.buyCount(), example.second(), example.secondCount(), example.sell(), example.sellCount(),
                    example.maxUses(), example.experience(), example.multiplier(), "Varies by villager type. " + example.description());
        }
        if (factory instanceof MapTradeFactoryAccessor map) {
            var offer = new TradeOffer(new TradedItem(Items.EMERALD, map.chronicle$price()), Optional.of(new TradedItem(Items.COMPASS)),
                    new ItemStack(Items.FILLED_MAP), map.chronicle$maxUses(), map.chronicle$experience(), 0.2f);
            return sampleOffer(offer, Text.translatable(map.chronicle$nameKey()).getString());
        }
        if (factory instanceof TradeFactoryPreview) {
            var offer = factory.create(villager, random);
            if (offer != null) return sampleOffer(offer, offer.getSellItem().getName().getString());
        }
        return null;
    }

    private static Sample sampleOffer(TradeOffer offer, String description) {
        var first = offer.getOriginalFirstBuyItem();
        var second = offer.getDisplayedSecondBuyItem();
        var result = offer.getSellItem();
        return new Sample(id(first), first.getCount(), second.isEmpty() ? "" : id(second), second.getCount(), id(result), result.getCount(),
                offer.getMaxUses(), offer.getMerchantExperience(), offer.getPriceMultiplier(), description);
    }

    private static String id(ItemStack stack) { return Registries.ITEM.getId(stack.getItem()).toString(); }
}
