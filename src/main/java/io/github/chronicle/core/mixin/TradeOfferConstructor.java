package io.github.chronicle.core.mixin;

import java.util.Optional;
import net.minecraft.item.ItemStack;
import net.minecraft.village.TradeOffer;
import net.minecraft.village.TradedItem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(TradeOffer.class)
public interface TradeOfferConstructor {
    @Invoker("<init>")
    static TradeOffer chronicle$create(TradedItem first, Optional<TradedItem> second, ItemStack sell,
                                       int uses, int maximum, boolean reward, int special, int demand, float multiplier, int experience) {
        throw new AssertionError("Mixin constructor was not applied.");
    }
}
