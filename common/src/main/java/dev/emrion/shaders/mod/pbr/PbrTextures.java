package dev.emrion.shaders.mod.pbr;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.mojang.renderpearl.backend.vulkan.VulkanGpuTextureView;
import dev.emrion.shaders.mod.EmrionShadersClient;
import dev.emrion.shaders.mod.mixin.TextureManagerEntryAccessor;
import dev.emrion.shaders.mod.mixin.TextureManagerAccessor;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.ExternalTextureProvider;
import net.minecraft.client.renderer.texture.TextureContents;
import net.minecraft.client.renderer.texture.TextureProvider2d;
import net.minecraft.client.renderer.texture.TextureResources;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;
import org.jspecify.annotations.Nullable;

/** labPBR maps of the draw's Sampler0 (Iris PBRTextureManager); unknown textures get the 1x1 defaults. Render thread only. */
public final class PbrTextures {
	private PbrTextures() {}

	/** A texture's maps: its atlas's PBR atlases, or its own textures; all null = defaults. */
	private record Holder(@Nullable PbrAtlases atlas, @Nullable TextureResources normal, @Nullable TextureResources specular) {}

	private static final Holder NONE = new Holder(null, null, null);
	private static final NextFrameCache<GpuTexture, Holder> CACHE = new NextFrameCache<>();
	/** Iris's defaults: normal (127, 127, 255, 255), specular 0; freed at client shutdown ({@link #closeDefaults}). */
	private static long defaultNormal, defaultSpecular;
	private static final java.util.List<GpuTextureView> DEFAULT_VIEWS = new java.util.ArrayList<>();

	/** Writes the image views of {@code albedo}'s normal and specular map to {@code out[at]} and {@code out[at + 1]}. */
	public static void views(@Nullable GpuTexture albedo, long[] out, int at) {
		Holder h = albedo == null ? NONE : CACHE.get(albedo);
		if (h == null) h = NONE; // queued: loads at the next frame start
		GpuTextureView n = h.atlas != null ? h.atlas.normalsView() : h.normal != null ? h.normal.textureView() : null;
		GpuTextureView s = h.atlas != null ? h.atlas.specularView() : h.specular != null ? h.specular.textureView() : null;
		out[at] = n != null ? ((VulkanGpuTextureView) n).vkImageView() : defaultNormal;
		out[at + 1] = s != null ? ((VulkanGpuTextureView) s).vkImageView() : defaultSpecular;
	}

	/** Frame start (no render pass open; before any {@link #views}): loads the maps of the textures first bound last frame. */
	public static void onNewFrame() {
		if (defaultNormal == 0) {
			defaultNormal = solid("emrion default normals", 0xFFFF7F7F); // ABGR
			defaultSpecular = solid("emrion default specular", 0);
		}
		CACHE.resolve(PbrTextures::load);
	}

	/** Frees every loaded map and forgets every texture (the atlases free their own, see {@link PbrAtlases#releaseLazy}). */
	public static void clear() {
		CACHE.clear(h -> {
			if (h.normal != null) h.normal.close();
			if (h.specular != null) h.specular.close();
		});
	}

	private static Map<GpuTexture, Holder> load(Set<GpuTexture> pending) {
		Map<GpuTexture, Holder> out = new IdentityHashMap<>();
		Minecraft mc = Minecraft.getInstance();
		for (var e : ((TextureManagerAccessor) mc.getTextureManager()).emrion$byPath().entrySet()) {
			var entry = (TextureManagerEntryAccessor) e.getValue();
			GpuTexture g = entry.emrion$current() == null ? null : entry.emrion$current().textureView().texture();
			if (g != null && pending.contains(g)) out.put(g, holder(e.getKey(), entry.emrion$provider(), mc.getResourceManager()));
		}
		for (GpuTexture g : pending) out.putIfAbsent(g, NONE); // not a TextureManager texture
		return out;
	}

	private static Holder holder(Identifier id, Object provider, ResourceManager resources) {
		if (provider instanceof ExternalTextureProvider) { // a TextureAtlas registers itself so since 26.4
			PbrAtlases atlas = PbrAtlases.of(id);
			if (atlas == null) return NONE;
			atlas.build();
			return new Holder(atlas, null, null);
		}
		if (provider != TextureProvider2d.INSTANCE) return NONE; // Iris: SimplePBRLoader is registered for exactly SimpleTexture
		TextureResources n = map(id, "_n", resources), s = map(id, "_s", resources);
		if (n == null && s == null) return NONE;
		EmrionShadersClient.LOG.info("PBR maps for {}: normal {}, specular {}", id, size(n), size(s));
		return new Holder(null, n, s);
	}

	private static @Nullable TextureResources map(Identifier id, String suffix, ResourceManager resources) {
		Identifier location = id.withPath(p -> withSuffix(p, suffix));
		if (resources.getResource(location).isEmpty()) return null;
		try (TextureContents contents = TextureProvider2d.INSTANCE.prepareState(resources, location)) {
			return TextureProvider2d.INSTANCE.createTexture(contents, location);
		} catch (Exception e) {
			EmrionShadersClient.LOG.warn("Could not load PBR map {}: {}", location, e.toString());
			return null;
		}
	}

	/** {@code a/b.png} → {@code a/b_n.png} (Iris's PBRType.appendSuffix). */
	static String withSuffix(String path, String suffix) {
		int dot = path.lastIndexOf('.');
		return dot <= path.lastIndexOf('/') ? path + suffix : path.substring(0, dot) + suffix + path.substring(dot);
	}

	private static String size(@Nullable TextureResources t) {
		return t == null ? "none" : t.texture().getWidth(0) + "x" + t.texture().getHeight(0);
	}

	private static long solid(String label, int abgr) {
		try (NativeImage image = new NativeImage(1, 1, false)) {
			image.setPixelABGR(0, 0, abgr);
			var device = RenderSystem.getDevice();
			GpuTexture tex = device.createTexture(label, GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING, GpuFormat.RGBA8_UNORM, 1, 1, 1, 1);
			image.writeToGpuTexture(device.createCommandEncoder(), tex);
			GpuTextureView view = device.createTextureView(tex);
			DEFAULT_VIEWS.add(view);
			return ((VulkanGpuTextureView) view).vkImageView();
		}
	}

	/** Client shutdown (render thread): frees the default maps (their views and textures). */
	public static void closeDefaults() {
		for (GpuTextureView v : DEFAULT_VIEWS) {
			v.close();
			v.texture().close();
		}
		DEFAULT_VIEWS.clear();
		defaultNormal = defaultSpecular = 0;
	}
}
