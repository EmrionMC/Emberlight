package dev.emrion.shaders.mod.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.emrion.shaders.mod.autotest.AutoTest;
import net.minecraft.client.gui.screens.worldselection.WorldOpenFlows;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Why: the autotest world is a throwaway copy (runClient -Pcompare copies it before every start), so a world from an older
 * game version must load without the "create backup" question, which nobody answers in an unattended run.
 */
@Mixin(WorldOpenFlows.class)
abstract class AutoTestWorldOpenMixin {
	@ModifyExpressionValue(method = "openWorldCheckVersionCompatibility", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/level/storage/LevelSummary$BackupStatus;shouldBackup()Z"))
	private boolean emrion$noBackupQuestion(boolean ask) {
		return ask && !AutoTest.ACTIVE;
	}
}
