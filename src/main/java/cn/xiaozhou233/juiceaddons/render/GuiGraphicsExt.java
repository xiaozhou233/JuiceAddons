package cn.xiaozhou233.juiceaddons.render;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.textures.GpuSampler;
import com.mojang.blaze3d.textures.GpuTextureView;

/**
 * Additional low-level GUI drawing operations used by {@link Render2D}.
 * <p>
 * Vanilla's public {@code blit} overloads always tint the texture white. The
 * ClickGUI needs to tint a white anti-aliasing mask with arbitrary theme
 * colours, so {@code GuiGraphicsMixin} exposes vanilla's private coloured
 * blit through this interface.
 */
public interface GuiGraphicsExt {

    void juiceaddons$blitTextured(RenderPipeline pipeline,
                                  GpuTextureView textureView,
                                  GpuSampler sampler,
                                  int x0, int y0, int x1, int y1,
                                  float u0, float u1, float v0, float v1,
                                  int color);
}
