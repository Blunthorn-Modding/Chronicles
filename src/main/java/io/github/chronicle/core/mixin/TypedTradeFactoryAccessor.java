package io.github.chronicle.core.mixin;

import java.util.Map;
import net.minecraft.registry.RegistryKey;
import net.minecraft.village.TradeOffers;
import net.minecraft.village.VillagerType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(targets = "net.minecraft.village.TradeOffers$TypedWrapperFactory")
public interface TypedTradeFactoryAccessor {
    @Accessor("typeToFactory") Map<RegistryKey<VillagerType>, TradeOffers.Factory> chronicle$factories();
}
