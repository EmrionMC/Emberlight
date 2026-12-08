package dev.emrion.shaders.mod.compat;

/**
 * Sodium's chunk renderer. Sodium (a required dependency) replaces vanilla meshing; compat.sodium holds
 * the code that needs Sodium's types.
 */
public final class SodiumTerrain {
	private SodiumTerrain() {}

	/**
	 * Sodium's terrain pipelines (solid, cutout, translucent; {@code waterMask} is part of Sodium's cache key), created now so we can
	 * build ours at pack load (Sodium caches them in a static map by these parameters, so its renderers later draw with these same objects).
	 */
	/** Every variant Sodium may draw with while a pack renders: both water mask states, our vertex format and its compact one. */
	public static java.util.List<com.mojang.blaze3d.pipeline.RenderPipeline> allPipelines() {
		var all = new java.util.ArrayList<com.mojang.blaze3d.pipeline.RenderPipeline>();
		for (boolean waterMask : new boolean[] {false, true}) {
			all.addAll(pipelines(waterMask));
			all.addAll(pipelines(waterMask, net.caffeinemc.mods.sodium.client.render.chunk.vertex.format.ChunkMeshFormats.COMPACT));
		}
		return all;
	}

	public static java.util.List<com.mojang.blaze3d.pipeline.RenderPipeline> pipelines(boolean waterMask) {
		return pipelines(waterMask, dev.emrion.shaders.mod.compat.sodium.EmrionChunkVertex.INSTANCE);
	}

	/**
	 * The same in {@code vertexType}: Sodium's renderer keeps the compact format for the first frames after a pack is switched on,
	 * until its chunk rebuild recreates it in ours.
	 */
	public static java.util.List<com.mojang.blaze3d.pipeline.RenderPipeline> pipelines(boolean waterMask,
			net.caffeinemc.mods.sodium.client.render.chunk.vertex.format.ChunkVertexType vertexType) {
		try {
			var mc = net.minecraft.client.Minecraft.getInstance();
			var out = new java.util.ArrayList<com.mojang.blaze3d.pipeline.RenderPipeline>();
			for (var pass : net.caffeinemc.mods.sodium.client.render.chunk.terrain.DefaultTerrainRenderPasses.ALL)
				// the same parameters ShaderChunkRenderer.begin uses while a pack renders
				out.add(net.caffeinemc.mods.sodium.client.render.chunk.shader.SodiumTerrainPipelines.compileProgram(
							new net.caffeinemc.mods.sodium.client.render.chunk.shader.ShaderCompilationParameters(pass, null, mc.options.improvedFog().get(),
									false, waterMask, // cloudsInFog: GameRendererMixin turns improved transparency off while a pack renders
									net.caffeinemc.mods.sodium.client.SodiumClientMod.options().performance.useSphericalRenderFog,
									vertexType)));
			return out;
		} catch (RuntimeException e) {
			dev.emrion.shaders.mod.EmrionShadersClient.LOG.warn("Could not create Sodium's terrain pipelines at pack load; they are built on first use", e);
			return java.util.List.of();
		}
	}
}
