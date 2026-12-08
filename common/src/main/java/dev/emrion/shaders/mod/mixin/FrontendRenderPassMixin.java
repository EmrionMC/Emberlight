package dev.emrion.shaders.mod.mixin;

import com.mojang.renderpearl.frontend.FrontendRenderPass;
import dev.emrion.shaders.mod.pipeline.GeometryPipelines;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Why: atlasSize and the PBR maps need the bound Sampler0; our translucent pass needs MC's water mask (GeometryHooks.splitMainPass). */
@Mixin(FrontendRenderPass.class)
public class FrontendRenderPassMixin {
	@Inject(method = "setUniform(Ljava/lang/String;Ljava/lang/Object;)V", at = @At("HEAD"))
	private void emrion$sampler0(String name, @Nullable Object value, CallbackInfo ci) {
		if (name.equals("Sampler0") || name.equals("u_BlockTex")) GeometryPipelines.sampler0(value); // u_BlockTex: Sodium terrain
		else if (name.equals("WaterMaskSampler")) dev.emrion.shaders.mod.runtime.GeometryHooks.waterMask = value;
	}

	@Inject(method = "close", at = @At("HEAD"))
	private void emrion$terrainStats(CallbackInfo ci) {
		if (dev.emrion.shaders.mod.debug.TerrainStats.ENABLED) dev.emrion.shaders.mod.debug.TerrainStats.passEnd();
	}
}
