package dev.emrion.shaders.mod.mixin;

import com.mojang.blaze3d.pipeline.PipelineCache;
import com.mojang.renderpearl.api.pipeline.CompiledRenderPipeline;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.ShaderSource;
import java.util.Map;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Why: PackManager compiles missing vanilla pipelines without blocking, so it has to see what MC already has. */
@Mixin(PipelineCache.class)
public interface PipelineCacheAccessor {
	@Accessor("cache")
	Map<PipelineCache.Key, CompiledRenderPipeline> emrion$cache();

	@Accessor("pipelineBuilder")
	com.mojang.blaze3d.pipeline.PipelineBuilder emrion$pipelineBuilder();

	@Accessor("shaderSource")
	ShaderSource emrion$shaderSource();
}
