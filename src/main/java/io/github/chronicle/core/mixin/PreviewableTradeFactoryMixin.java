package io.github.chronicle.core.mixin;

import io.github.chronicle.core.trade.TradeFactoryPreview;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(targets = {
        "net.minecraft.village.TradeOffers$BuyItemFactory",
        "net.minecraft.village.TradeOffers$SellItemFactory",
        "net.minecraft.village.TradeOffers$SellEnchantedToolFactory",
        "net.minecraft.village.TradeOffers$SellDyedArmorFactory",
        "net.minecraft.village.TradeOffers$ProcessItemFactory",
        "net.minecraft.village.TradeOffers$TypeAwareBuyForOneEmeraldFactory",
        "net.minecraft.village.TradeOffers$EnchantBookFactory",
        "net.minecraft.village.TradeOffers$SellSuspiciousStewFactory",
        "net.minecraft.village.TradeOffers$SellPotionHoldingItemFactory",
        "net.minecraft.village.TradeOffers$EmptyFactory"
})
abstract class PreviewableTradeFactoryMixin implements TradeFactoryPreview {}
