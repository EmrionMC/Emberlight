package dev.emrion.shaders.mod.mixin.bbe;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.emrion.shaders.mod.vertex.EmrionVertexFormats;
import net.minecraft.core.BlockPos;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.level.BlockAndLightGetter;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Why: Better Block Entities bakes vanilla's entity diffuse light (0.4 + 0.6 x two fixed lamps) into the chest, shulker, bell...
 * quads it meshes, as MC does for block entities without shaders. With a pack the pack lights block entities from their
 * normals, so that baked shade came on top: the chest walls of a storage were up to half as bright as without BBE.
 */
@Pseudo
@Mixin(targets = "betterblockentities.client.chunk.util.QuadLighter", remap = false)
public class QuadLighterMixin {
	@Inject(method = "computeDirectionalLight", at = @At("HEAD"), cancellable = true, require = 0)
	private static void emrion$noBakedShade(CallbackInfoReturnable<Float> cir) {
		if (EmrionVertexFormats.active()) cir.setReturnValue(1f);
	}

	/**
	 * Why: BBE lights each half of a double chest with its own block's light, vanilla lights the whole chest with the max of
	 * both. Next to a torch one half got more block light than the other, and packs that skip rain puddles under bright
	 * block light (Complementary) left that half dry: half the lid glossy, half plain wood.
	 */
	@WrapOperation(method = "shadeEntityQuad", require = 0, at = @At(value = "INVOKE", target = "Lnet/minecraft/util/LightCoordsUtil;getLightCoords(Lnet/minecraft/util/LightCoordsUtil$BrightnessGetter;Lnet/minecraft/world/level/BlockAndLightGetter;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/core/BlockPos;)I"))
	private int emrion$doubleChestLight(LightCoordsUtil.BrightnessGetter getter, BlockAndLightGetter level, BlockState state, BlockPos pos, Operation<Integer> original) {
		int light = original.call(getter, level, state, pos);
		if (!EmrionVertexFormats.active() || !(state.getBlock() instanceof ChestBlock) || state.getValue(ChestBlock.TYPE) == ChestType.SINGLE) return light;
		BlockPos other = pos.relative(ChestBlock.getConnectedDirection(state));
		return LightCoordsUtil.max(light, original.call(getter, level, level.getBlockState(other), other));
	}
}
