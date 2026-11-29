package cn.xiaozhou233.juiceaddons.mixin;

import net.minecraft.world.entity.projectile.FishingHook;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Exposes {@link FishingHook}'s private {@code biting} field.
 * <p>
 * The synced {@code DATA_BITING} accessor is private as well, so reading the
 * field directly is the smallest accessor possible.
 */
@Mixin(FishingHook.class)
public interface FishingHookAccessor {
    @Accessor("biting")
    boolean juiceaddons$isBiting();
}
