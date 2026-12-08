package dev.emrion.shaders.mod.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.emrion.shaders.mod.vertex.EmrionVertexFormats;
import dev.emrion.shaders.mod.vertex.EntityIds;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.layers.EquipmentLayerRenderer;
import net.minecraft.client.resources.model.EquipmentClientInfo;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.equipment.EquipmentAsset;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.item.equipment.trim.ArmorTrim;

/**
 * Why: Iris (MixinEquipmentLayerRenderer) draws worn armour, elytra and horse armour with currentRenderedItemId = the item's id,
 * and an armour trim with the id of minecraft:trim_&lt;material&gt; (packs make trims glow by it: Complementary GLOWING_ARMOR_TRIM).
 */
@Mixin(EquipmentLayerRenderer.class)
public class EquipmentLayerRendererMixin {
	@WrapMethod(method = "renderLayers(Lnet/minecraft/client/resources/model/EquipmentClientInfo$LayerType;Lnet/minecraft/resources/ResourceKey;Lnet/minecraft/client/model/Model;Ljava/lang/Object;Lnet/minecraft/world/item/ItemStack;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/resources/Identifier;II)I")
	private int emrion$armourId(EquipmentClientInfo.LayerType type, ResourceKey<EquipmentAsset> asset, Model<?> model, Object state, ItemStack stack,
			PoseStack poseStack, SubmitNodeCollector collector, int light, Identifier texture, int outline, int order, Operation<Integer> original) {
		emrion$armourItem = -1;
		if (!EmrionVertexFormats.active() || stack.isEmpty()) {
			return original.call(type, asset, model, state, stack, poseStack, collector, light, texture, outline, order);
		}
		int item = EntityIds.item;
		Identifier id = stack.get(DataComponents.ITEM_MODEL);
		EntityIds.item = emrion$armourItem = EmrionVertexFormats.ids().item(id != null ? id : BuiltInRegistries.ITEM.getKey(stack.getItem()));
		try {
			return original.call(type, asset, model, state, stack, poseStack, collector, light, texture, outline, order);
		} finally {
			EntityIds.item = item;
			emrion$armourItem = -1;
		}
	}

	/** The worn item's id while its layers are submitted (-1: not ours); the trim submit switches away from it and back. */
	@Unique
	private int emrion$armourItem = -1;

	@Inject(method = "renderLayers(Lnet/minecraft/client/resources/model/EquipmentClientInfo$LayerType;Lnet/minecraft/resources/ResourceKey;Lnet/minecraft/client/model/Model;Ljava/lang/Object;Lnet/minecraft/world/item/ItemStack;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/resources/Identifier;II)I",
			at = @At(value = "FIELD", target = "Lnet/minecraft/client/renderer/entity/layers/EquipmentLayerRenderer;trimTextureLookup:Ljava/util/function/Function;"))
	private void emrion$trimId(CallbackInfoReturnable<Integer> cir, @Local ArmorTrim trim) {
		if (emrion$armourItem < 0) return;
		String palette = trim.material().value().paletteId().getPath();
		EntityIds.item = EmrionVertexFormats.ids().item(Identifier.withDefaultNamespace("trim_" + palette.substring(palette.lastIndexOf('/') + 1)));
	}

	@Inject(method = "renderLayers(Lnet/minecraft/client/resources/model/EquipmentClientInfo$LayerType;Lnet/minecraft/resources/ResourceKey;Lnet/minecraft/client/model/Model;Ljava/lang/Object;Lnet/minecraft/world/item/ItemStack;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/resources/Identifier;II)I",
			at = @At(value = "INVOKE", ordinal = 1, shift = At.Shift.AFTER,
					target = "Lnet/minecraft/client/renderer/OrderedSubmitNodeCollector;submitModel(Lnet/minecraft/client/model/Model;Ljava/lang/Object;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/rendertype/RenderType;IIILnet/minecraft/client/renderer/texture/UvMapping;I)V"))
	private void emrion$trimDone(CallbackInfoReturnable<Integer> cir) {
		if (emrion$armourItem >= 0) EntityIds.item = emrion$armourItem; // the trim's glint again as the armour
	}
}
