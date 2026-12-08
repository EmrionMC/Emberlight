package dev.emrion.shaders.mod.vk;

import static org.lwjgl.vulkan.VK10.*;

import java.nio.LongBuffer;
import java.util.ArrayList;
import java.util.List;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.EXTVertexAttributeDivisor;
import org.lwjgl.vulkan.VkGraphicsPipelineCreateInfo;
import org.lwjgl.vulkan.VkPipelineColorBlendAttachmentState;
import org.lwjgl.vulkan.VkPipelineColorBlendStateCreateInfo;
import org.lwjgl.vulkan.VkPipelineDepthStencilStateCreateInfo;
import org.lwjgl.vulkan.VkPipelineDynamicStateCreateInfo;
import org.lwjgl.vulkan.VkPipelineInputAssemblyStateCreateInfo;
import org.lwjgl.vulkan.VkPipelineMultisampleStateCreateInfo;
import org.lwjgl.vulkan.VkPipelineRasterizationStateCreateInfo;
import org.lwjgl.vulkan.VkPipelineShaderStageCreateInfo;
import org.lwjgl.vulkan.VkPipelineTessellationStateCreateInfo;
import org.lwjgl.vulkan.VkPipelineVertexInputDivisorStateCreateInfoEXT;
import org.lwjgl.vulkan.VkPipelineVertexInputStateCreateInfo;
import org.lwjgl.vulkan.VkPipelineViewportStateCreateInfo;
import org.lwjgl.vulkan.VkVertexInputAttributeDescription;
import org.lwjgl.vulkan.VkVertexInputBindingDescription;
import org.lwjgl.vulkan.VkVertexInputBindingDivisorDescriptionEXT;

/**
 * Raw graphics pipeline for a render pass subpass: an MC pass's ({@link #renderPass}), else subpass 0 of the {@link RawPass} layout
 * of its formats. Viewport and scissor are dynamic (as in MC). Without vertex input it is a
 * fullscreen-triangle pipeline: draw 3 vertices and derive the position from {@code gl_VertexIndex}.
 */
public final class GraphicsPipelineBuilder {
	private record Stage(int stage, long module) {}
	private record Binding(int binding, int stride, int divisor) {}
	private record Attribute(int location, int binding, int format, int offset) {}

	private final List<Stage> stages = new ArrayList<>();
	private final List<Binding> bindings = new ArrayList<>();
	private final List<Attribute> attributes = new ArrayList<>();
	private int[] colorFormats = new int[0];
	private Blend[] blends = new Blend[0];
	private int[] writeMasks;
	private int depthFormat = VK_FORMAT_UNDEFINED;
	private boolean depthTest, depthWrite;
	private int depthCompare = VK_COMPARE_OP_ALWAYS;
	private float depthBiasConstant, depthBiasSlope;
	private int cullMode = VK_CULL_MODE_NONE;
	private int frontFace = VK_FRONT_FACE_CLOCKWISE; // MC renders unflipped with CW front faces
	private int topology = VK_PRIMITIVE_TOPOLOGY_TRIANGLE_LIST;
	private int polygonMode = VK_POLYGON_MODE_FILL;
	private int patchControlPoints;
	private long layout;
	private long renderPass;
	private int subpass;
	private String label;

	public GraphicsPipelineBuilder stage(int vkShaderStage, long module) {
		stages.add(new Stage(vkShaderStage, module));
		return this;
	}

	/** Name for -Demrion.debug.pipelineStats. */
	public GraphicsPipelineBuilder label(String label) {
		this.label = label;
		return this;
	}

	/** Builds for this render pass subpass (an MC pass) instead of the RawPass layout of its formats; colors() still gives the formats. */
	public GraphicsPipelineBuilder renderPass(long renderPass, int subpass) {
		this.renderPass = renderPass;
		this.subpass = subpass;
		return this;
	}

	public GraphicsPipelineBuilder layout(long pipelineLayout) {
		this.layout = pipelineLayout;
		return this;
	}

	/** One color attachment per format; {@code blends[i] == null} means blending off for attachment i. */
	public GraphicsPipelineBuilder colors(int[] formats, Blend... blends) {
		this.colorFormats = formats.clone();
		this.blends = java.util.Arrays.copyOf(blends, formats.length);
		return this;
	}

	/** Per-attachment colour write mask (default 0xF everywhere); 0 leaves an attachment untouched. */
	public GraphicsPipelineBuilder writeMasks(int[] masks) {
		this.writeMasks = masks.clone();
		return this;
	}

	public GraphicsPipelineBuilder depth(int format, boolean test, boolean write, int compareOp) {
		this.depthFormat = format;
		this.depthTest = test;
		this.depthWrite = write;
		this.depthCompare = compareOp;
		return this;
	}

	public GraphicsPipelineBuilder depthWrite(boolean write) {
		this.depthWrite = write;
		return this;
	}

	public GraphicsPipelineBuilder depthBias(float constant, float slope) {
		this.depthBiasConstant = constant;
		this.depthBiasSlope = slope;
		return this;
	}

	public GraphicsPipelineBuilder cull(int cullMode) {
		this.cullMode = cullMode;
		return this;
	}

	public GraphicsPipelineBuilder frontFace(int frontFace) {
		this.frontFace = frontFace;
		return this;
	}

	public GraphicsPipelineBuilder topology(int topology) {
		this.topology = topology;
		return this;
	}

	/** Tessellation: topology becomes PATCH_LIST with this many control points per patch. */
	public GraphicsPipelineBuilder patches(int controlPoints) {
		this.topology = VK_PRIMITIVE_TOPOLOGY_PATCH_LIST;
		this.patchControlPoints = controlPoints;
		return this;
	}

	public GraphicsPipelineBuilder polygonMode(int polygonMode) {
		this.polygonMode = polygonMode;
		return this;
	}

	/** {@code divisor == 0}: per vertex; {@code >= 1}: per instance with that divisor. */
	public GraphicsPipelineBuilder vertexBinding(int binding, int stride, int divisor) {
		bindings.add(new Binding(binding, stride, divisor));
		return this;
	}

	public GraphicsPipelineBuilder attribute(int location, int binding, int vkFormat, int offset) {
		attributes.add(new Attribute(location, binding, vkFormat, offset));
		return this;
	}

	private static boolean canBlend(VulkanContext ctx, int format, MemoryStack stack) {
		var props = org.lwjgl.vulkan.VkFormatProperties.malloc(stack);
		vkGetPhysicalDeviceFormatProperties(ctx.vk.getPhysicalDevice(), format, props);
		return (props.optimalTilingFeatures() & VK_FORMAT_FEATURE_COLOR_ATTACHMENT_BLEND_BIT) != 0;
	}

	public long build(VulkanContext ctx, long pipelineCache) {
		try (MemoryStack stack = MemoryStack.stackPush()) {
			var stageInfos = VkPipelineShaderStageCreateInfo.calloc(stages.size(), stack);
			for (Stage s : stages) stageInfos.get().sType$Default().stage(s.stage).module(s.module).pName(stack.UTF8("main"));
			stageInfos.flip();

			var bindingInfos = VkVertexInputBindingDescription.calloc(bindings.size(), stack);
			var divisors = VkVertexInputBindingDivisorDescriptionEXT.calloc(bindings.size(), stack);
			for (Binding b : bindings) {
				bindingInfos.get().binding(b.binding).stride(b.stride).inputRate(b.divisor > 0 ? VK_VERTEX_INPUT_RATE_INSTANCE : VK_VERTEX_INPUT_RATE_VERTEX);
				if (b.divisor > 1) divisors.get().binding(b.binding).divisor(b.divisor);
			}
			bindingInfos.flip();
			divisors.flip();
			var attributeInfos = VkVertexInputAttributeDescription.calloc(attributes.size(), stack);
			for (Attribute a : attributes) attributeInfos.get().location(a.location).binding(a.binding).format(a.format).offset(a.offset);
			attributeInfos.flip();
			var vertexInput = VkPipelineVertexInputStateCreateInfo.calloc(stack).sType$Default()
					.pVertexBindingDescriptions(bindingInfos).pVertexAttributeDescriptions(attributeInfos);
			if (divisors.remaining() > 0) {
				vertexInput.pNext(VkPipelineVertexInputDivisorStateCreateInfoEXT.calloc(stack).sType$Default().pVertexBindingDivisors(divisors));
			}

			var blendStates = VkPipelineColorBlendAttachmentState.calloc(colorFormats.length, stack);
			for (int i = 0; i < colorFormats.length; i++) {
				var att = blendStates.get(i).colorWriteMask(writeMasks == null ? 0xF : writeMasks[i]);
				Blend b = blends[i];
				// GL ignores blending on integer targets (Shrimple's uvec4 gbuffer); Vulkan forbids it where the format cannot blend
				if (b != null && canBlend(ctx, colorFormats[i], stack)) {
					att.blendEnable(true).srcColorBlendFactor(b.srcColor()).dstColorBlendFactor(b.dstColor()).colorBlendOp(b.colorOp())
							.srcAlphaBlendFactor(b.srcAlpha()).dstAlphaBlendFactor(b.dstAlpha()).alphaBlendOp(b.alphaOp());
				}
			}

			// no explicit pass: the layout of our formats, which RawPass.begin opens for this pipeline (compatible with any load/store ops)
			var rawLayout = renderPass == 0 ? RawPass.layout(colorFormats, depthFormat) : null;
			long pass = rawLayout != null ? ctx.device.renderpassCache().getRenderPass(rawLayout) : renderPass;
			var info = VkGraphicsPipelineCreateInfo.calloc(1, stack).sType$Default()
					.renderPass(pass).subpass(rawLayout != null ? 0 : subpass)
					.flags(label != null ? dev.emrion.shaders.mod.debug.PipelineStats.flags() : 0)
					.pStages(stageInfos)
					.pVertexInputState(vertexInput)
					.pInputAssemblyState(VkPipelineInputAssemblyStateCreateInfo.calloc(stack).sType$Default().topology(topology))
					.pViewportState(VkPipelineViewportStateCreateInfo.calloc(stack).sType$Default().viewportCount(1).scissorCount(1))
					.pRasterizationState(VkPipelineRasterizationStateCreateInfo.calloc(stack).sType$Default()
							.polygonMode(polygonMode).cullMode(cullMode).frontFace(frontFace).lineWidth(1.0F)
							.depthBiasEnable(depthBiasConstant != 0 || depthBiasSlope != 0)
							.depthBiasConstantFactor(depthBiasConstant).depthBiasSlopeFactor(depthBiasSlope))
					.pMultisampleState(VkPipelineMultisampleStateCreateInfo.calloc(stack).sType$Default().rasterizationSamples(VK_SAMPLE_COUNT_1_BIT))
					.pDepthStencilState(VkPipelineDepthStencilStateCreateInfo.calloc(stack).sType$Default()
							.depthTestEnable(depthTest).depthWriteEnable(depthWrite).depthCompareOp(depthCompare))
					.pColorBlendState(VkPipelineColorBlendStateCreateInfo.calloc(stack).sType$Default().pAttachments(blendStates))
					.pDynamicState(VkPipelineDynamicStateCreateInfo.calloc(stack).sType$Default()
							.pDynamicStates(stack.ints(VK_DYNAMIC_STATE_VIEWPORT, VK_DYNAMIC_STATE_SCISSOR)))
					.layout(layout);
			if (patchControlPoints > 0)
				info.pTessellationState(VkPipelineTessellationStateCreateInfo.calloc(stack).sType$Default().patchControlPoints(patchControlPoints)
						// GL's tessellator winds triangles from a lower-left domain origin; Vulkan's default (upper-left) flips them, culling the front faces
						.pNext(org.lwjgl.vulkan.VkPipelineTessellationDomainOriginStateCreateInfo.calloc(stack).sType$Default()
								.domainOrigin(org.lwjgl.vulkan.VK11.VK_TESSELLATION_DOMAIN_ORIGIN_LOWER_LEFT)));
			LongBuffer p = stack.mallocLong(1);
			VulkanContext.check(vkCreateGraphicsPipelines(ctx.vk, pipelineCache, info, null, p), "vkCreateGraphicsPipelines");
			if (label != null) dev.emrion.shaders.mod.debug.PipelineStats.log(ctx.vk, p.get(0), label);
			if (rawLayout != null) RawPass.register(p.get(0), rawLayout);
			return p.get(0);
		}
	}
}
