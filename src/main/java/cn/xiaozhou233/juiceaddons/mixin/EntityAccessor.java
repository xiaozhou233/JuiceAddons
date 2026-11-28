package cn.xiaozhou233.juiceaddons.mixin;

import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * Exposes {@link Entity#setSharedFlag(int, boolean)}.
 * <p>
 * In 26.2 {@code Entity.setGlowingTag} is a no-op on the client and
 * {@code setSharedFlag} is {@code protected}, so client-side glow needs this
 * accessor to write the "glowing" shared flag (index 6) directly.
 */
@Mixin(Entity.class)
public interface EntityAccessor {
    @Invoker("setSharedFlag")
    void callSetSharedFlag(int flag, boolean value);
}
