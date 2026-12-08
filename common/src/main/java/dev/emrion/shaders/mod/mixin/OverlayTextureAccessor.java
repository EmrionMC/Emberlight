package dev.emrion.shaders.mod.mixin;

import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.renderer.texture.OverlayTexture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Why: since 26.4 the overlay texture keeps only a private view; the gbuffers bind it as an extra sampler. */
@Mixin(OverlayTexture.class)
public interface OverlayTextureAccessor {
	@Accessor("textureView")
	GpuTextureView emrion$textureView();
}
