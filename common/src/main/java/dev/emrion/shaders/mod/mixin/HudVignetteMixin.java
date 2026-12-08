package dev.emrion.shaders.mod.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import dev.emrion.shaders.mod.framegen.HudlessVignette;
import dev.emrion.shaders.mod.runtime.GeometryHooks;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Why: with frame generation or HDR the vignette belongs to the HUD-less scene image, not the GUI ({@link HudlessVignette}). */
@Mixin(Hud.class)
abstract class HudVignetteMixin {
	@WrapOperation(method = "extractVignette", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;blit(Lcom/mojang/renderpearl/api/pipeline/RenderPipeline;Lnet/minecraft/resources/Identifier;IIFFIIIII)V"))
	private void emrion$deferVignette(GuiGraphicsExtractor graphics, RenderPipeline pipeline, Identifier texture, int x, int y, float u, float v,
	                                  int width, int height, int textureWidth, int textureHeight, int color, Operation<Void> original) {
		// shaders.properties vignette (Iris default false): the pack does its own, so MC's is off as under Iris
		if (!GeometryHooks.draws("vignette")) return;
		if (!HudlessVignette.defer(color)) original.call(graphics, pipeline, texture, x, y, u, v, width, height, textureWidth, textureHeight, color);
	}
}
