package dev.emrion.shaders.mod.vk;

import static org.lwjgl.vulkan.VK10.*;

import com.mojang.renderpearl.api.commands.RenderPassDescriptor;
import com.mojang.renderpearl.api.pipeline.RenderPassLayout;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.backend.vulkan.VulkanConst;
import java.nio.LongBuffer;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.KHRPushDescriptor;
import org.lwjgl.vulkan.VkCommandBuffer;
import org.lwjgl.vulkan.VkDescriptorImageInfo;
import org.lwjgl.vulkan.VkFramebufferCreateInfo;
import org.lwjgl.vulkan.VkRect2D;
import org.lwjgl.vulkan.VkRenderPassBeginInfo;
import org.lwjgl.vulkan.VkViewport;
import org.lwjgl.vulkan.VkWriteDescriptorSet;

/**
 * Raw passes on MC 26.4's render pass model: a {@link RenderPassLayout} per attachment format set (one subpass), its VkRenderPass
 * from MC's RenderPassCache (every attachment loaded and stored, GENERAL layout like MC's own), a framebuffer per pass. Pipelines
 * built by {@link GraphicsPipelineBuilder} without an explicit render pass get the matching layout ({@link #register}).
 */
public final class RawPass {
	private RawPass() {}

	/** Push descriptors (our compute and helper passes); MC 26.4 no longer enables them itself. */
	public static final com.mojang.renderpearl.backend.vulkan.init.FeatureSet FEATURE_SET = new com.mojang.renderpearl.backend.vulkan.init.FeatureSet(
			"Emberlight push descriptors", java.util.Set.of("VK_KHR_push_descriptor"), java.util.Set.of());
	/** Whether MC enabled {@link #FEATURE_SET} on the device (VulkanBackendRtMixin). */
	public static boolean supported;

	/** Colour attachments per subpass we allow (RenderPassLayoutSubpassMixin raises MC's 5); GL guarantees packs 8 draw buffers. */
	public static final int MAX_COLOR_ATTACHMENTS = 8;

	/**
	 * Startup check that RenderPassLayoutSubpassMixin still lifts MC's subpass limit: false (and an error in the log) if a subpass
	 * with {@link #MAX_COLOR_ATTACHMENTS} colour attachments cannot be built, e.g. because MC changed that check.
	 */
	public static boolean checkColorLimit() {
		try {
			var b = RenderPassLayout.builder("emberlight limit check");
			var sub = b.withSubpass("emberlight limit check");
			for (int i = 0; i < MAX_COLOR_ATTACHMENTS; i++) sub.withColorAttachment(b.withAttachment(GpuFormat.RGBA8_UNORM), i);
			return b.build().subpass(0).colorAttachments().size() == MAX_COLOR_ATTACHMENTS;
		} catch (RuntimeException e) {
			dev.emrion.shaders.mod.EmrionShadersClient.LOG.error("Emberlight: MC's render pass colour attachment limit could not be raised to {} "
					+ "(RenderPassLayoutSubpassMixin no longer applies; MC changed RenderPassLayout.Builder.Subpass). Packs writing more than 5 "
					+ "targets will fail.", MAX_COLOR_ATTACHMENTS, e);
			return false;
		}
	}

	private static final Map<String, RenderPassLayout> LAYOUTS = new ConcurrentHashMap<>();
	private static final Map<Long, RenderPassLayout> PIPELINE_LAYOUTS = new ConcurrentHashMap<>();
	private static final Map<Integer, GpuFormat> GPU_FORMATS = new HashMap<>();
	static {
		for (GpuFormat f : GpuFormat.values()) {
			try {
				GPU_FORMATS.putIfAbsent(VulkanConst.toVk(f), f);
			} catch (RuntimeException ignored) { // a format without a Vulkan equivalent
			}
		}
	}

	/** One subpass: colour location i writes {@code colorFormats[i]} (VK_FORMAT_UNDEFINED: unused), then the depth attachment if any. */
	public static RenderPassLayout layout(int[] colorFormats, int depthFormat) {
		return LAYOUTS.computeIfAbsent(Arrays.toString(colorFormats) + "/" + depthFormat, key -> {
			var b = RenderPassLayout.builder("emberlight " + key);
			var sub = b.withSubpass("emberlight " + key);
			for (int i = 0; i < colorFormats.length; i++)
				sub.withColorAttachment(colorFormats[i] == VK_FORMAT_UNDEFINED ? null : b.withAttachment(gpu(colorFormats[i])), i);
			if (depthFormat != VK_FORMAT_UNDEFINED) sub.withDepthAttachment(b.withAttachment(gpu(depthFormat)));
			return b.build();
		});
	}

	private static GpuFormat gpu(int vkFormat) {
		GpuFormat f = GPU_FORMATS.get(vkFormat);
		if (f == null) throw new IllegalArgumentException("no MC format for VkFormat " + vkFormat);
		return f;
	}

	/** {@code pipeline} was built for {@code layout}'s subpass 0 ({@link #begin} opens that layout for it). */
	static void register(long pipeline, RenderPassLayout layout) {
		PIPELINE_LAYOUTS.put(pipeline, layout);
	}

	/**
	 * Begins {@code pipeline}'s render pass over {@code views} (its colour locations in order, 0 for an unused location; the depth
	 * view last), loading and storing every attachment, and sets the full-size viewport and scissor.
	 */
	public static void begin(VkCommandBuffer cb, long pipeline, int width, int height, long... views) {
		RenderPassLayout layout = PIPELINE_LAYOUTS.get(pipeline);
		if (layout == null) throw new IllegalStateException("pipeline " + pipeline + " has no render pass layout");
		VulkanContext ctx = VulkanContext.get();
		int n = layout.attachmentFormats().size();
		var attachments = new java.util.ArrayList<RenderPassDescriptor.Attachment>(n);
		for (int i = 0; i < n; i++) attachments.add(new RenderPassDescriptor.Attachment(null, true, true, null));
		long renderPass = ctx.device.renderpassCache().getRenderPass(layout, attachments);
		try (MemoryStack stack = MemoryStack.stackPush()) {
			LongBuffer used = stack.mallocLong(n);
			for (long v : views) if (v != 0) used.put(v);
			if (used.position() != n) throw new IllegalStateException(used.position() + " attachments for a render pass of " + n);
			used.flip();
			LongBuffer fb = stack.mallocLong(1);
			VulkanContext.check(vkCreateFramebuffer(ctx.vk, VkFramebufferCreateInfo.calloc(stack).sType$Default().renderPass(renderPass)
					.pAttachments(used).width(width).height(height).layers(1), null, fb), "vkCreateFramebuffer");
			long framebuffer = fb.get(0);
			ctx.destroyLater(() -> vkDestroyFramebuffer(ctx.vk, framebuffer, null));
			var begin = VkRenderPassBeginInfo.calloc(stack).sType$Default().renderPass(renderPass).framebuffer(framebuffer);
			begin.renderArea().extent().set(width, height);
			vkCmdBeginRenderPass(cb, begin, VK_SUBPASS_CONTENTS_INLINE);
			vkCmdSetViewport(cb, 0, VkViewport.calloc(1, stack).width(width).height(height).maxDepth(1.0F));
			var scissor = VkRect2D.calloc(1, stack);
			scissor.extent().set(width, height);
			vkCmdSetScissor(cb, 0, scissor);
		}
	}

	public static void end(VkCommandBuffer cb) {
		vkCmdEndRenderPass(cb);
	}

	/** Pushes {@code views[i]} at binding i of set 0 as {@code type} (combined image sampler or storage image). */
	public static void pushImages(VkCommandBuffer cb, int bindPoint, long layout, int type, long sampler, long... views) {
		try (MemoryStack stack = MemoryStack.stackPush()) {
			var writes = VkWriteDescriptorSet.calloc(views.length, stack);
			for (int i = 0; i < views.length; i++) {
				var image = VkDescriptorImageInfo.calloc(1, stack).sampler(sampler).imageView(views[i]).imageLayout(VK_IMAGE_LAYOUT_GENERAL);
				writes.get(i).sType$Default().dstBinding(i).descriptorType(type).descriptorCount(1).pImageInfo(image);
			}
			KHRPushDescriptor.vkCmdPushDescriptorSetKHR(cb, bindPoint, layout, 0, writes);
		}
	}
}
