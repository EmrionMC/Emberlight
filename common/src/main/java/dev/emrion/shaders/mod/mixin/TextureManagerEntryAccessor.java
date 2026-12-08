package dev.emrion.shaders.mod.mixin;

import net.minecraft.client.renderer.texture.TextureHandle;
import net.minecraft.client.renderer.texture.TextureProvider;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Why: TextureManager.Entry is private; PbrTextures needs its provider and the loaded handle (null until loaded). */
@Mixin(targets = "net.minecraft.client.renderer.texture.TextureManager$Entry")
public interface TextureManagerEntryAccessor {
	@Accessor("provider")
	TextureProvider<?, ?> emrion$provider();

	@Accessor("current")
	@Nullable TextureHandle emrion$current();
}
