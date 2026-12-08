package dev.emrion.shaders.mod.framegen;

import static org.lwjgl.vulkan.VK10.*;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.backend.vulkan.VulkanGpuSampler;
import com.mojang.renderpearl.backend.vulkan.VulkanGpuTextureView;
import dev.emrion.shaders.mod.hdr.Hdr;
import dev.emrion.shaders.mod.vk.Blend;
import dev.emrion.shaders.mod.vk.Descriptors;
import dev.emrion.shaders.mod.vk.GraphicsPipelineBuilder;
import dev.emrion.shaders.mod.vk.RawCommands;
import dev.emrion.shaders.mod.vk.RawPass;
import dev.emrion.shaders.mod.vk.ShaderModules;
import dev.emrion.shaders.mod.vk.VulkanContext;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import org.lwjgl.system.MemoryStack;

/**
 * MC draws its vignette with the GUI, so the HUD-less mask (pixels where the frame with GUI differs from the copy taken before
 * the GUI: frame generation's GUI composition, HDR's paper-white GUI) counted every pixel it darkened by one code value as GUI.
 * The texture is 0 in the middle, so that was a hard-edged, screen-centred ellipse: HDR left the outside unexpanded (darker),
 * frame generation pasted the real frame there (a seam while moving). It grows as the vignette fades in daylight.
 * While a HUD-less copy can be taken, the vignette goes into the scene right before that copy instead.
 */
public final class HudlessVignette {
	private static final Identifier TEXTURE = Identifier.withDefaultNamespace("textures/misc/vignette.png");
	private static boolean pending;
	private static int color;
	private static long setLayout, layout, pipeline;

	private HudlessVignette() {}

	/** Hud.extractVignette's blit (GUI extraction, before the frame renders): true = MC skips it and {@link #draw} applies it. */
	public static boolean defer(int argb) {
		color = argb;
		return pending = Hdr.active() || FrameGenConfig.effective() != FrameGenConfig.Mode.OFF;
	}

	/** GameRenderer.extract HEAD: a deferral whose frame never rendered (panorama capture) must not draw in a later frame. */
	public static void frameStart() {
		pending = false;
	}

	/** GameRenderer.render before the GUI, ahead of the HUD-less copies. */
	public static void draw(RenderTarget main) {
		if (!pending) return;
		pending = false;
		if (main.getColorTextureView() == null) return;
		VulkanContext ctx = VulkanContext.get();
		if (pipeline == 0) {
			setLayout = new Descriptors.LayoutBuilder().add(0, VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER, VK_SHADER_STAGE_FRAGMENT_BIT).build(ctx, true);
			layout = Descriptors.pipelineLayout(ctx, 24, setLayout);
			long vs = ShaderModules.create(ctx, ShaderModules.resource("/assets/emberlight/spv/fullscreen.vert.spv"));
			long fs = ShaderModules.create(ctx, ShaderModules.resource("/assets/emberlight/spv/hud_vignette.frag.spv"));
			pipeline = new GraphicsPipelineBuilder().stage(VK_SHADER_STAGE_VERTEX_BIT, vs).stage(VK_SHADER_STAGE_FRAGMENT_BIT, fs).layout(layout)
					.colors(new int[] {VK_FORMAT_R8G8B8A8_UNORM}, Blend.of(VK_BLEND_FACTOR_ZERO, VK_BLEND_FACTOR_ONE_MINUS_SRC_COLOR, VK_BLEND_FACTOR_ZERO, VK_BLEND_FACTOR_ONE))
					.build(ctx, ctx.pipelineCache().handle);
			ShaderModules.destroy(ctx, vs);
			ShaderModules.destroy(ctx, fs);
		}
		long tex = ((VulkanGpuTextureView) Minecraft.getInstance().getTextureManager().getTexture(TEXTURE).textureView()).vkImageView();
		long linear = ((VulkanGpuSampler) RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR)).vkSampler(); // the texture has blur
		var cb = RawCommands.begin(ctx);
		RawPass.begin(cb, pipeline, main.width, main.height, ((VulkanGpuTextureView) main.getColorTextureView()).vkImageView());
		vkCmdBindPipeline(cb, VK_PIPELINE_BIND_POINT_GRAPHICS, pipeline);
		RawPass.pushImages(cb, VK_PIPELINE_BIND_POINT_GRAPHICS, layout, VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER, linear, tex);
		try (MemoryStack stack = MemoryStack.stackPush()) {
			vkCmdPushConstants(cb, layout, VK_SHADER_STAGE_ALL, 0, stack.floats((color >> 16 & 255) / 255f, (color >> 8 & 255) / 255f,
					(color & 255) / 255f, 1f, main.width, main.height));
		}
		vkCmdDraw(cb, 3, 1, 0, 0);
		RawPass.end(cb);
		RawCommands.submit(ctx, cb);
	}

	/** Client stopping: before MC destroys the device. */
	public static void shutdown() {
		if (pipeline == 0) return;
		VulkanContext ctx = VulkanContext.get();
		long p = pipeline, l = layout, s = setLayout;
		ctx.destroyLater(() -> {
			vkDestroyPipeline(ctx.vk, p, null);
			vkDestroyPipelineLayout(ctx.vk, l, null);
			vkDestroyDescriptorSetLayout(ctx.vk, s, null);
		});
		pipeline = layout = setLayout = 0;
	}
}
