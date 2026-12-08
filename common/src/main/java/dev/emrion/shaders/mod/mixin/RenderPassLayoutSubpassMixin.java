package dev.emrion.shaders.mod.mixin;

import com.mojang.renderpearl.api.pipeline.RenderPassLayout;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/**
 * Why: MC caps a subpass at 5 colour attachments (highest location 4); a pack's gbuffers and composite passes write up to 8, as
 * under GL. RawPass.checkColorLimit verifies at startup that this still takes effect.
 */
@Mixin(RenderPassLayout.Builder.Subpass.class)
public class RenderPassLayoutSubpassMixin {
	private static final int RawPass_MAX_LOCATION = dev.emrion.shaders.mod.vk.RawPass.MAX_COLOR_ATTACHMENTS - 1;

	@ModifyConstant(method = "withColorAttachment(Lcom/mojang/renderpearl/api/pipeline/RenderPassLayout$Builder$Attachment;I)Lcom/mojang/renderpearl/api/pipeline/RenderPassLayout$Builder$Subpass;",
			constant = @Constant(intValue = 4))
	private int emrion$maxColorIndex(int max) {
		return Math.max(max, RawPass_MAX_LOCATION);
	}
}
