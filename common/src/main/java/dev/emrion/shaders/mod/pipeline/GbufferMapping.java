package dev.emrion.shaders.mod.pipeline;

import com.mojang.blaze3d.pipeline.PipelineCache;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import net.minecraft.client.renderer.pipeline.RenderPipelines;
import org.jspecify.annotations.Nullable;

/**
 * Vanilla pipeline to Iris gbuffers program, as Iris's IrisPipelines/ShaderKey, with its default alpha test. MC 26.4 builds most
 * pipelines on demand from a variant; their location ("pipeline/" + kind + "_" + variant) names them.
 */
public final class GbufferMapping {
	private GbufferMapping() {}

	public record Entry(String program, float alphaRef, boolean translucent) {}

	static final float OFF = -1f, NON_ZERO = 0.0001f, ONE_TENTH = 0.1f, HALF = 0.5f;

	private static final Map<String, Entry> BY_NAME = new java.util.HashMap<>();

	private static void put(String program, float alpha, boolean translucent, String... names) {
		for (String n : names) BY_NAME.put(n, new Entry(program, alpha, translucent));
	}

	static {
		put("gbuffers_terrain_solid", OFF, false, "terrain_solid", "block_solid");
		put("gbuffers_terrain_cutout", HALF, false, "terrain_cutout", "block_cutout");
		put("gbuffers_water", NON_ZERO, true, "terrain_translucent");
		put("gbuffers_block", ONE_TENTH, true, "block_translucent");
		put("gbuffers_entities", ONE_TENTH, false, "entity_cutout", "entity_cutout_cull", "entity_cutout_dissolve", "entity_armor_cutout_no_cull",
				"entity_armor_cutout_no_cull_glint", "entity_armor_decal_cutout_no_cull", "entity_end_crystal_beam", "entity_energy_swirl",
				"item_cutout", "item_cutout_glint", "item_cutout_glint_special");
		put("gbuffers_entities", OFF, false, "entity_solid", "entity_solid_glint");
		put("gbuffers_entities_translucent", ONE_TENTH, true, "entity_wolf_armor_cracks", "entity_translucent", "entity_translucent_cull",
				"item_translucent", "item_translucent_glint", "item_translucent_glint_special", "entity_breeze_wind", "entity_banner_pattern",
				"entity_shadow", "text_world", "text_world_grayscale", "text_world_see_through", "text_world_polygon_offset",
				"text_world_grayscale_polygon_offset", "text_world_grayscale_see_through");
		put("gbuffers_spidereyes", NON_ZERO, true, "entity_eyes");
		put("gbuffers_spidereyes", ONE_TENTH, true, "entity_translucent_emissive");
		put("gbuffers_block", OFF, false, "end_portal", "end_gateway");
		put("gbuffers_lightning", OFF, true, "additive_visual_effect__quads", "additive_visual_effect__triangles");
		put("gbuffers_beaconbeam", OFF, false, "beacon_beam__opaque");
		put("gbuffers_beaconbeam", OFF, true, "beacon_beam__translucent");
		put("gbuffers_line", OFF, false, "lines_solid", "lines_solid_with_depth_bias", "lines_translucent", "lines_translucent_no_depth_write");
		put("gbuffers_basic", OFF, false, "leash");
		put("gbuffers_skybasic", OFF, false, "sky_disc", "sky_occluder", "stars");
		put("gbuffers_skybasic", NON_ZERO, false, "sunrise_sunset");
		put("gbuffers_skytextured", OFF, false, "celestial", "end_sky");
		put("gbuffers_particles", ONE_TENTH, false, "particles_opaque");
		put("gbuffers_particles_translucent", ONE_TENTH, true, "particles_translucent");
		put("gbuffers_weather", ONE_TENTH, true, "particles_weather");
		put("gbuffers_clouds", ONE_TENTH, true, "clouds", "clouds_flat");
		put("gbuffers_damagedblock", ONE_TENTH, true, "crumbling");
		put("gbuffers_armor_glint", NON_ZERO, true, "glint", "emberlight/pipeline/entity_glint");
		put("gbuffers_textured", OFF, true, "world_border");
	}

	/** {@code pipeline/terrain_solid_multi_draw} → {@code terrain_solid}: the table name of a location (terrain carries option suffixes). */
	static String name(RenderPipeline p) {
		String path = p.getLocation().getPath();
		String n = path.startsWith("pipeline/") ? path.substring("pipeline/".length()) : path;
		if (n.startsWith("terrain_")) {
			int end = n.indexOf('_', "terrain_".length());
			return end < 0 ? n : n.substring(0, end);
		}
		return n.startsWith("debug_primitive_") ? "debug_primitive" : n;
	}

	/**
	 * Drawn outside the world phases (GUI, post, blits, OIT and the passes MC opens on its own), or a chunk pipeline (Sodium draws
	 * the chunks with its own, named after these): no gbuffers pipeline is built for them.
	 */
	private static boolean notWorld(RenderPipeline p) {
		String n = name(p);
		return n.startsWith("gui_") || n.startsWith("text_gui") || n.startsWith("oit_") || n.endsWith("_gui") || n.startsWith("terrain_")
				|| Set.of("screen_effect", "entity_outline_blit", "tracy_blit", "panorama", "outline_cull", "outline_no_cull", "lightmap",
						"animate_sprite_blit", "animate_sprite_interpolate", "blit_depth_bounds", "blit_sky", "blit_clouds", "integrate_depth",
						"water_mask").contains(n);
	}

	/** Every vanilla pipeline that may draw in a world phase: MC's precompile lists minus GUI/post/OIT and chunks, plus our glint pipeline. */
	public static List<RenderPipeline> worldPipelines() {
		var context = dev.emrion.shaders.mod.mixin.ShaderManagerAccessor.emrion$compilationContext();
		List<RenderPipeline> out = new ArrayList<>(Stream.concat(RenderPipelines.staticPipelinesToPrecompile(), RenderPipelines.dynamicPipelinesToPrecompile(context))
				.map(PipelineCache.Key::pipeline).distinct()
				// points: pack vertex shaders never write gl_PointSize, which a POINT_LIST pipeline needs (VUID-...-topology-08773)
				.filter(p -> !notWorld(p) && p.getPrimitiveTopology() != com.mojang.renderpearl.api.pipeline.PrimitiveTopology.POINTS).toList());
		out.add(GlintPass.PIPELINE);
		return out;
	}

	/** null for a pipeline the table does not know (it falls back to gbuffers_textured/basic by vertex format, logged once). */
	public static @Nullable Entry get(RenderPipeline p) {
		String n = name(p);
		if (n.equals("debug_primitive")) return new Entry("gbuffers_basic", OFF, false);
		return n.startsWith("oit_") ? null : BY_NAME.get(n);
	}

	/** In the hand phases, entity-like programs become gbuffers_hand / gbuffers_hand_water. */
	public static String handProgram(Entry e) {
		return switch (e.program()) {
			case "gbuffers_entities", "gbuffers_entities_translucent", "gbuffers_block", "gbuffers_spidereyes", "gbuffers_terrain_solid",
					"gbuffers_terrain_cutout" -> e.translucent() ? "gbuffers_hand_water" : "gbuffers_hand";
			default -> e.program();
		};
	}

	/**
	 * Shadow-pass entry: entity-like draws test alpha > 0.1; chunk terrain as Iris with Sodium (SHADOW_SODIUM_TERRAIN_*: cutout > 0.5,
	 * solid untested), which is what Iris renders terrain with. The 0.1 of Iris's vanilla path let mipped foliage cast extra shadow.
	 */
	public static Entry shadow(Entry e) {
		String program = switch (e.program()) {
			case "gbuffers_terrain_solid", "gbuffers_terrain_cutout" -> "shadow_cutout";
			case "gbuffers_water" -> "shadow_water";
			case "gbuffers_block" -> e.translucent() ? "shadow_water" : "shadow_block"; // TRANSLUCENT_BLOCK vs END_PORTAL/END_GATEWAY
			case "gbuffers_entities", "gbuffers_entities_translucent", "gbuffers_spidereyes", "gbuffers_armor_glint", "gbuffers_beaconbeam"
					-> "shadow_entities";
			case "gbuffers_lightning" -> "shadow_lightning";
			default -> "shadow";
		};
		float alpha = switch (program) {
			case "shadow_lightning" -> OFF;
			case "shadow" -> e.program().equals("gbuffers_line") || e.program().equals("gbuffers_basic") ? OFF : NON_ZERO;
			case "shadow_cutout" -> e.program().equals("gbuffers_terrain_cutout") ? HALF : OFF;
			default -> e.program().equals("gbuffers_beaconbeam") ? OFF : ONE_TENTH;
		};
		return new Entry(program, alpha, e.translucent());
	}

	/** In Iris's BLOCK_ENTITIES phase entity draws use gbuffers_block / gbuffers_block_translucent, alpha > 0.1 (ShaderKey BLOCK_ENTITY*, BE_TRANSLUCENT, TEXT_BE). */
	public static Entry blockEntity(Entry e) {
		return switch (e.program()) {
			case "gbuffers_entities" -> new Entry("gbuffers_block", ONE_TENTH, false);
			case "gbuffers_entities_translucent" -> new Entry("gbuffers_block_translucent", ONE_TENTH, true);
			default -> e;
		};
	}

	/** Iris's gbuffers fallback chain, starting at {@code program} itself. */
	public static List<String> chain(String program) {
		List<String> out = new ArrayList<>();
		for (String p = program; p != null; p = FALLBACK.get(p)) out.add(p);
		return out;
	}

	private static final Map<String, String> FALLBACK = Map.ofEntries(
			Map.entry("gbuffers_line", "gbuffers_basic"), Map.entry("gbuffers_textured", "gbuffers_basic"),
			Map.entry("gbuffers_textured_lit", "gbuffers_textured"), Map.entry("gbuffers_skybasic", "gbuffers_basic"),
			Map.entry("gbuffers_skytextured", "gbuffers_textured"), Map.entry("gbuffers_clouds", "gbuffers_textured"),
			Map.entry("gbuffers_terrain", "gbuffers_textured_lit"), Map.entry("gbuffers_terrain_solid", "gbuffers_terrain"),
			Map.entry("gbuffers_terrain_cutout", "gbuffers_terrain"), Map.entry("gbuffers_damagedblock", "gbuffers_terrain"),
			Map.entry("gbuffers_block", "gbuffers_terrain"), Map.entry("gbuffers_block_translucent", "gbuffers_block"),
			Map.entry("gbuffers_beaconbeam", "gbuffers_textured"), Map.entry("gbuffers_item", "gbuffers_textured_lit"),
			Map.entry("gbuffers_entities", "gbuffers_textured_lit"), Map.entry("gbuffers_entities_translucent", "gbuffers_entities"),
			Map.entry("gbuffers_lightning", "gbuffers_entities"), Map.entry("gbuffers_particles", "gbuffers_textured_lit"),
			Map.entry("gbuffers_particles_translucent", "gbuffers_particles"), Map.entry("gbuffers_entities_glowing", "gbuffers_entities"),
			Map.entry("gbuffers_armor_glint", "gbuffers_textured"), Map.entry("gbuffers_spidereyes", "gbuffers_textured"),
			Map.entry("gbuffers_hand", "gbuffers_textured_lit"), Map.entry("gbuffers_weather", "gbuffers_textured_lit"),
			Map.entry("gbuffers_water", "gbuffers_terrain"), Map.entry("gbuffers_hand_water", "gbuffers_hand"),
			Map.entry("shadow_solid", "shadow"), Map.entry("shadow_cutout", "shadow"), Map.entry("shadow_water", "shadow"),
			Map.entry("shadow_entities", "shadow"), Map.entry("shadow_block", "shadow"), Map.entry("shadow_lightning", "shadow_entities"));
}
