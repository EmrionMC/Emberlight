package dev.emrion.shaders.mod.mixin;

import net.minecraft.client.renderer.ShaderManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Why: GbufferMapping lists the world pipelines the way MC's precompile does, which needs MC's compilation context. */
@Mixin(ShaderManager.class)
public interface ShaderManagerAccessor {
	@Invoker("preparePipelineCompilationContext")
	static ShaderManager.PipelineCompilationContext emrion$compilationContext() {
		throw new AssertionError();
	}
}
