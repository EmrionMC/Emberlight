package dev.emrion.shaders.mod.mixin;

import java.util.Map;
import net.minecraft.client.gui.components.debug.DebugScreenEntries;
import net.minecraft.client.gui.components.debug.DebugScreenEntry;
import net.minecraft.client.gui.components.debug.DebugScreenEntryStatus;
import net.minecraft.client.gui.components.debug.DebugScreenProfile;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Why: Fabric has no API for F3 entries (NeoForge: RegisterDebugEntriesEvent); MC's immutable profiles. */
@Mixin(DebugScreenEntries.class)
public interface DebugScreenEntriesAccessor {
	@Accessor("PROFILES")
	@Mutable
	static void emrion$setProfiles(Map<DebugScreenProfile, Map<net.minecraft.resources.ResourceKey<DebugScreenEntry>, DebugScreenEntryStatus>> profiles) {
		throw new AssertionError();
	}
}
