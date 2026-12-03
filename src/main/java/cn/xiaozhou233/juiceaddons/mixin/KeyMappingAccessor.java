package cn.xiaozhou233.juiceaddons.mixin;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Exposes the key a {@link KeyMapping} is bound to so modules can feed clicks
 * through the same {@link KeyMapping#click(InputConstants.Key)} path the mouse
 * handler uses, instead of sending packets directly.
 */
@Mixin(KeyMapping.class)
public interface KeyMappingAccessor {
    @Accessor("key")
    InputConstants.Key juiceaddons$getKey();
}
