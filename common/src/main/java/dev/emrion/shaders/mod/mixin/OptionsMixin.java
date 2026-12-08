package dev.emrion.shaders.mod.mixin;

import dev.emrion.shaders.mod.EmrionShadersClient;
import dev.emrion.shaders.mod.runtime.GeometryHooks;
import net.minecraft.client.Options;
import net.minecraft.client.renderer.state.OptionsRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Why: MC 26.4 draws the sky in its own pass only with improved fog; without it the sky goes into the main pass. A pack needs
 * the sky phase before the opaque one (as on 26.3), so improved fog is on for the level while a pack renders.
 */
@Mixin(Options.class)
public class OptionsMixin {
	@Inject(method = "extractRenderState", at = @At("TAIL"))
	private void emrion$skyPass(OptionsRenderState state, CallbackInfo ci) {
		if (EmrionShadersClient.active() && GeometryHooks.packRendering()) state.improvedFog = true;
	}
}
