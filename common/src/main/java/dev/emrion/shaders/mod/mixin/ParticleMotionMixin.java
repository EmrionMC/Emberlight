package dev.emrion.shaders.mod.mixin;

import dev.emrion.shaders.mod.upscale.ObjectMotion;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.renderer.state.level.QuadParticleRenderState;
import net.minecraft.util.Mth;
import org.joml.Quaternionf;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Why: particles have no per-object motion of their own; each billboard is handed to {@link ObjectMotion} with how far it
 * moved since the last frame's extract (every SingleQuadParticle: bubbles, smoke, flames, drops, dust, portal...).
 */
@Mixin(SingleQuadParticle.class)
public abstract class ParticleMotionMixin extends Particle {
	@Unique private double emrion$lastX, emrion$lastY, emrion$lastZ;
	@Unique private int emrion$lastFrame = Integer.MIN_VALUE;

	private ParticleMotionMixin() {
		super(null, 0, 0, 0);
	}

	@Inject(method = "extractRotatedQuad(Lnet/minecraft/client/renderer/state/level/QuadParticleRenderState;Lorg/joml/Quaternionf;FFFF)V", at = @At("HEAD"))
	private void emrion$motion(QuadParticleRenderState state, Quaternionf q, float x, float y, float z, float partialTick, CallbackInfo ci) {
		if (!ObjectMotion.enabled()) return;
		double wx = Mth.lerp(partialTick, xo, this.x), wy = Mth.lerp(partialTick, yo, this.y), wz = Mth.lerp(partialTick, zo, this.z);
		if (emrion$lastFrame == ObjectMotion.frame - 1)
			ObjectMotion.particle(x, y, z, q, ((SingleQuadParticle) (Object) this).getQuadSize(partialTick), (float) (wx - emrion$lastX),
					(float) (wy - emrion$lastY), (float) (wz - emrion$lastZ));
		emrion$lastX = wx;
		emrion$lastY = wy;
		emrion$lastZ = wz;
		emrion$lastFrame = ObjectMotion.frame;
	}
}
