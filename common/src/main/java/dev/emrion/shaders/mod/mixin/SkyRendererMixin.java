package dev.emrion.shaders.mod.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import dev.emrion.shaders.mod.EmrionShadersClient;
import dev.emrion.shaders.mod.runtime.GeometryHooks;
import dev.emrion.shaders.mod.runtime.HorizonBox;
import net.minecraft.client.renderer.pipeline.RenderPipelines;
import net.minecraft.client.renderer.SkyRenderer;
import org.jspecify.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Matrix4fStack;
import org.joml.Vector4f;
import org.joml.Vector3fc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Why: the sky phase (closing it): Iris's renderStage per sky part, sun/moon/stars toggles, sunPathRotation tilt and the horizon cone.
 */
@Mixin(SkyRenderer.class)
public class SkyRendererMixin {
	/** The sky phase pass is opened by LevelRendererMixin (MC 26.4's sky pass; OptionsMixin keeps it separate while a pack renders). */
	@Inject(method = "render", at = @At("RETURN"))
	private void emrion$skyEnd(CallbackInfo ci) {
		if (EmrionShadersClient.active()) GeometryHooks.closePhase();
	}

	@Inject(method = "renderSkyDisc", at = @At("HEAD"))
	private void emrion$disc(RenderPass pass, Vector3fc skyColor, CallbackInfo ci) {
		GeometryHooks.stage(GeometryHooks.SKY);
		if (GeometryHooks.inPhase() && GeometryHooks.draws("sky")) HorizonBox.draw(pass); // Iris draws it before the sky
	}

	@Shadow private void buildSkyDisc(VertexConsumer builder, float yy) {}

	@Unique private @Nullable GpuBuffer emrion$bottomDisc;

	/**
	 * Why: 26.4's sky occluder is a fullscreen triangle without vertices, which a pack's gbuffers_skybasic cannot draw. While a
	 * pack renders we draw the dark disc below the horizon instead, as MC did up to 26.3 (and as packs expect for the VOID stage).
	 */
	@Inject(method = "renderSkyOccluder", at = @At("HEAD"), cancellable = true)
	private void emrion$darkDisc(RenderPass pass, Vector4f color, CallbackInfo ci) {
		GeometryHooks.stage(GeometryHooks.VOID);
		if (!GeometryHooks.inPhase()) return;
		ci.cancel();
		if (emrion$bottomDisc == null) {
			try (ByteBufferBuilder bytes = ByteBufferBuilder.exactlySized(10 * DefaultVertexFormat.POSITION.getVertexSize())) {
				BufferBuilder builder = new BufferBuilder(bytes, PrimitiveTopology.TRIANGLE_FAN, DefaultVertexFormat.POSITION);
				buildSkyDisc(builder, -16.0F);
				try (MeshData mesh = builder.buildOrThrow()) {
					emrion$bottomDisc = RenderSystem.getDevice().createBuffer(() -> "Emberlight dark disc", 32, mesh.vertexBuffer());
				}
			}
		}
		Matrix4fStack modelView = RenderSystem.getModelViewStack();
		modelView.pushMatrix();
		modelView.translate(0.0F, 12.0F, 0.0F);
		pass.setPipeline(RenderSystem.getCompiledPipeline(RenderPipelines.sky(new RenderPipelines.SkyParameters(SkyRenderer.SkyElement.SKY_DISC)), pass.activeSubpass()));
		RenderSystem.bindDefaultUniforms(pass);
		pass.setUniform("DynamicTransforms", RenderSystem.getDynamicUniforms().writeTransform(new Matrix4f(modelView), new Vector4f(0.0F, 0.0F, 0.0F, 1.0F)));
		pass.setVertexBuffer(0, emrion$bottomDisc.slice());
		pass.draw(10, 1, 0, 0);
		modelView.popMatrix();
	}

	@Inject(method = "close", at = @At("TAIL"))
	private void emrion$closeDisc(CallbackInfo ci) {
		if (emrion$bottomDisc != null) emrion$bottomDisc.close();
		emrion$bottomDisc = null;
	}

	@Inject(method = "renderSunriseAndSunset", at = @At("HEAD"))
	private void emrion$sunset(CallbackInfo ci) {
		GeometryHooks.stage(GeometryHooks.SUNSET);
	}

	@Inject(method = "renderSun", at = @At("HEAD"), cancellable = true)
	private void emrion$sun(CallbackInfo ci) {
		if (GeometryHooks.inPhase() && !GeometryHooks.draws("sun")) ci.cancel();
		else GeometryHooks.stage(GeometryHooks.SUN);
	}

	@Inject(method = "renderMoon", at = @At("HEAD"), cancellable = true)
	private void emrion$moon(CallbackInfo ci) {
		if (GeometryHooks.inPhase() && !GeometryHooks.draws("moon")) ci.cancel();
		else GeometryHooks.stage(GeometryHooks.MOON);
	}

	@Inject(method = "renderStars", at = @At("HEAD"), cancellable = true)
	private void emrion$stars(CallbackInfo ci) {
		if (GeometryHooks.inPhase() && !GeometryHooks.draws("stars")) ci.cancel();
		else GeometryHooks.stage(GeometryHooks.STARS);
	}

	@WrapOperation(method = "renderSunMoonAndStars", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;rotateDegrees(Lcom/mojang/math/Axis;F)V", ordinal = 0))
	private void emrion$sunPath(PoseStack pose, Axis axis, float degrees, Operation<Void> original) {
		original.call(pose, axis, degrees);
		if (GeometryHooks.inPhase()) pose.rotateDegrees(Axis.ZP, GeometryHooks.sunPathRotation());
	}
}
