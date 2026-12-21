package io.github.chronicle.core.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(targets = "net.minecraft.village.TradeOffers$SellMapFactory")
public interface MapTradeFactoryAccessor {
    @Accessor("price") int chronicle$price();
    @Accessor("maxUses") int chronicle$maxUses();
    @Accessor("experience") int chronicle$experience();
    @Accessor("nameKey") String chronicle$nameKey();
}
