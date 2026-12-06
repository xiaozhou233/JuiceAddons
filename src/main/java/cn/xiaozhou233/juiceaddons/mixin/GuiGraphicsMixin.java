package cn.xiaozhou233.juiceaddons.mixin;

import cn.xiaozhou233.juiceaddons.render.GuiGraphicsExt;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.textures.GpuSampler;
import com.mojang.blaze3d.textures.GpuTextureView;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Exposes the private coloured texture blit used internally by
 * {@link GuiGraphicsExtractor}. See {@link GuiGraphicsExt}.
 */
@Mixin(GuiGraphicsExtractor.class)
public abstract class GuiGraphicsMixin implements GuiGraphicsExt {

    @Shadow
    private void innerBlit(RenderPipeline pipeline,
                           GpuTextureView textureView,
                           GpuSampler sampler,
                           int x0, int y0, int x1, int y1,
                           float u0, float u1, float v0, float v1,
                           int color) {
        throw new AssertionError("Mixin shadow not transformed");
    }

    @Override
    public void juiceaddons$blitTextured(RenderPipeline pipeline,
                                         GpuTextureView textureView,
                                         GpuSampler sampler,
                                         int x0, int y0, int x1, int y1,
                                         float u0, float u1, float v0, float v1,
                                         int color) {
        this.innerBlit(pipeline, textureView, sampler, x0, y0, x1, y1,
                u0, u1, v0, v1, color);
    }
}
