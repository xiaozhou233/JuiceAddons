package cn.xiaozhou233.juiceaddons.mixin;

import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * Exposes {@link Minecraft#startUseItem()}, which is private in 26.2.
 * <p>
 * Calling it reproduces exactly what a right click does, including the
 * {@code hitResult} / hand checks and the swing packet.
 */
@Mixin(Minecraft.class)
public interface MinecraftAccessor {
    @Invoker("startUseItem")
    void juiceaddons$startUseItem();
}
