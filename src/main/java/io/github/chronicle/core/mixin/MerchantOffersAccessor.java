package io.github.chronicle.core.mixin;

import net.minecraft.entity.passive.MerchantEntity;
import net.minecraft.village.TradeOfferList;
import net.minecraft.village.TradeOffers;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(MerchantEntity.class)
public interface MerchantOffersAccessor {
    @Accessor("offers") TradeOfferList chronicle$offers();
    @Accessor("offers") void chronicle$offers(TradeOfferList offers);
    @Invoker("fillRecipesFromPool") void chronicle$draw(TradeOfferList offers, TradeOffers.Factory[] factories, int draws);
}
