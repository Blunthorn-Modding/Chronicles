package io.github.chronicle.core.mixin;

import java.util.Map;
import net.minecraft.entity.attribute.EntityAttributeInstance;
import net.minecraft.entity.attribute.EntityAttributeModifier;
import net.minecraft.util.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(EntityAttributeInstance.class)
public interface PersistentAttributeAccessor {
    @Accessor("persistentModifiers")
    Map<Identifier, EntityAttributeModifier> chronicle$persistentModifiers();
}
