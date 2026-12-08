/*
 * MIT License
 *
 * Copyright (c) 2025 Clickism
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL
 * THE AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR
 * OTHER LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE,
 * ARISING FROM, OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR
 * OTHER DEALINGS IN THE SOFTWARE.
 */

package dev.emrion.shaders.mod.update;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import dev.emrion.shaders.mod.EmrionShadersClient;
import dev.emrion.shaders.mod.platform.Platform;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import org.jspecify.annotations.Nullable;

/**
 * Checks Modrinth for a newer Emberlight build for this loader and Minecraft version, once per session on the first world or
 * server join, and says so in chat (VoxelMap's ModrinthUpdateChecker, MIT, adapted). Changelogs of every newer version show in
 * the link's tooltip. Release users only hear about releases, beta users about betas and releases; alpha builds see everything.
 * Network errors and a missing project (404, e.g. while Modrinth reviews it) stay silent. Off with {@code updates.check=false}
 * in config/emberlight.properties.
 */
public class ModrinthUpdateChecker {
	/** Modrinth endpoint listing a project's versions (slug or project id). */
	private static final String API_URL = "https://api.modrinth.com/v2/project/{id}/version";
	static final String PROJECT = "emberlight";

	private static final int GREEN = 0xA8E6CF;
	private static final int RED = 0xFF9AA2;

	private final String projectId;
	private final String loader;
	private final @Nullable String minecraftVersion;

	/** One Modrinth version: the normalized version string and its changelog (may span lines). */
	public record VersionInfo(String version, @Nullable String changelog) {}

	/** The latest compatible version and every one newer than the installed version, oldest first. */
	public record UpdateResult(String latestVersion, List<VersionInfo> updates) {}

	/** {@code minecraftVersion}: only versions for it (null: any). */
	public ModrinthUpdateChecker(String projectId, String loader, @Nullable String minecraftVersion) {
		this.projectId = projectId;
		this.loader = loader;
		this.minecraftVersion = minecraftVersion;
	}

	/** Fetches the version list in the background; {@code consumer} runs (off the render thread) only if a result exists. */
	public void checkUpdates(String installedModVersion, Consumer<UpdateResult> consumer) {
		try {
			HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
			HttpRequest request = HttpRequest.newBuilder().uri(URI.create(API_URL.replace("{id}", projectId)))
					.header("User-Agent", "EmrionMC/Emberlight/" + installedModVersion).timeout(Duration.ofSeconds(15)).GET().build();
			client.sendAsync(request, HttpResponse.BodyHandlers.ofString()).thenAcceptAsync(response -> {
				if (response.statusCode() != 200) return; // 404 while the project is under review: nothing to say
				UpdateResult result = buildUpdateResult(installedModVersion, JsonParser.parseString(response.body()).getAsJsonArray());
				if (result != null) consumer.accept(result);
			}).exceptionally(t -> {
				EmrionShadersClient.LOG.debug("Update check failed", t);
				return null;
			});
		} catch (RuntimeException e) {
			EmrionShadersClient.LOG.debug("Update check failed", e);
		}
	}

	/** Every compatible version, the latest of them, and those newer than the installed version (oldest first). */
	protected @Nullable UpdateResult buildUpdateResult(String installedModVersion, JsonArray versions) {
		String installedRaw = getRawVersion(installedModVersion);
		Set<String> types = allowedTypes(installedRaw);
		List<VersionInfo> compatible = versions.asList().stream()
				.map(JsonElement::getAsJsonObject)
				.filter(this::isVersionCompatible)
				.filter(v -> !v.has("version_type") || types.contains(v.get("version_type").getAsString()))
				.map(v -> new VersionInfo(getRawVersion(v.get("version_number").getAsString()),
						v.has("changelog") && !v.get("changelog").isJsonNull() ? v.get("changelog").getAsString() : null))
				.toList();
		if (compatible.isEmpty()) return null;
		String latest = compatible.stream().map(VersionInfo::version).max(ModrinthUpdateChecker::compareVersions).orElse(null);
		if (latest == null) return null;
		List<VersionInfo> updates = compatible.stream()
				.filter(v -> compareVersions(v.version(), installedRaw) > 0)
				.sorted(Comparator.comparing(VersionInfo::version, ModrinthUpdateChecker::compareVersions))
				.toList();
		return new UpdateResult(latest, updates);
	}

	/** The Modrinth version types a user of {@code installedRaw} hears about: never a less stable one than they run. */
	static Set<String> allowedTypes(String installedRaw) {
		String v = installedRaw.toLowerCase(java.util.Locale.ROOT);
		if (v.contains("alpha")) return Set.of("release", "beta", "alpha");
		if (v.contains("beta")) return Set.of("release", "beta");
		return Set.of("release");
	}

	/** Modrinth version objects list their game versions and loaders. */
	protected boolean isVersionCompatible(JsonObject version) {
		JsonArray gameVersions = version.get("game_versions").getAsJsonArray();
		JsonArray loaders = version.get("loaders").getAsJsonArray();
		return (minecraftVersion == null || gameVersions.contains(new JsonPrimitive(minecraftVersion))) && loaders.contains(new JsonPrimitive(loader));
	}

	/** Drops a leading non-digit prefix and the build metadata after '+'. */
	public static String getRawVersion(@Nullable String version) {
		if (version == null || version.isEmpty()) return "";
		return version.replaceAll("^\\D+", "").split("\\+")[0];
	}

	/**
	 * Compares versions segment by segment (split at '.' and '-'), numerically where a segment starts with digits, so 1.16.10 is
	 * newer than 1.16.9; a missing segment counts as 0 and a word as -1, so 0.1.0 is newer than 0.1.0-alpha.3.
	 */
	public static int compareVersions(String a, String b) {
		String[] as = a.split("[.\\-]");
		String[] bs = b.split("[.\\-]");
		for (int i = 0, len = Math.max(as.length, bs.length); i < len; i++) {
			String sa = i < as.length ? as[i] : "0";
			String sb = i < bs.length ? bs[i] : "0";
			int na = parseLeadingInt(sa), nb = parseLeadingInt(sb);
			if (na != nb) return Integer.compare(na, nb);
			int cmp = sa.compareTo(sb);
			if (cmp != 0) return cmp;
		}
		return 0;
	}

	private static int parseLeadingInt(String segment) {
		int end = 0;
		while (end < segment.length() && Character.isDigit(segment.charAt(end))) end++;
		if (end == 0) return -1;
		try {
			return Integer.parseInt(segment.substring(0, end));
		} catch (NumberFormatException e) {
			return -1;
		}
	}

	static boolean shouldNotifyAboutUpdate(String installedModVersion, UpdateResult result) {
		return compareVersions(result.latestVersion(), getRawVersion(installedModVersion)) > 0 && !result.updates().isEmpty();
	}

	/** Tooltip with each newer version's changelog: "version:" in red, its lines in green. */
	public static Component buildAggregatedChangelogHover(List<VersionInfo> updates) {
		if (updates == null || updates.isEmpty()) return Component.translatable("emberlight.update.noChangelogAvailable");
		var out = Component.translatable("emberlight.update.changes").setStyle(Style.EMPTY.withColor(RED)).copy().append("\n");
		for (int i = 0; i < updates.size(); i++) {
			VersionInfo v = updates.get(i);
			if (i > 0) out.append(Component.literal("\n"));
			out.append(Component.literal(v.version() + ":").setStyle(Style.EMPTY.withColor(RED)));
			String[] lines = (v.changelog() == null ? "" : v.changelog()).split("\\R", -1);
			if (lines.length == 0 || lines.length == 1 && lines[0].isBlank()) {
				out.append(Component.literal("\n ").append(Component.translatable("emberlight.update.noChangelogProvided")).setStyle(Style.EMPTY.withColor(GREEN)));
				continue;
			}
			for (String line : lines) out.append(Component.literal("\n " + line).setStyle(Style.EMPTY.withColor(GREEN)));
		}
		return out;
	}

	private static boolean checked;

	/** Render thread, every client tick: the first time a world is joined this session, checks Modrinth in the background. */
	public static void onClientTick(Minecraft mc) {
		if (checked || mc.level == null || mc.player == null) return;
		checked = true;
		if (!enabled()) return;
		String modVersion = Platform.get().modVersions().get(EmrionShadersClient.MOD_ID);
		if (modVersion == null) return;
		String loader = Platform.get().isModLoaded("neoforge") ? "neoforge" : "fabric";
		new ModrinthUpdateChecker(PROJECT, loader, SharedConstants.getCurrentVersion().name()).checkUpdates(modVersion, result -> {
			if (!shouldNotifyAboutUpdate(modVersion, result)) {
				EmrionShadersClient.LOG.info("Emberlight is up to date.");
				return;
			}
			String url = "https://modrinth.com/mod/" + PROJECT + "/version/" + result.latestVersion();
			Style text = Style.EMPTY.withColor(TextColor.fromRgb(GREEN));
			Style link = Style.EMPTY.withColor(TextColor.fromRgb(RED)).withUnderlined(true).withClickEvent(new ClickEvent.OpenUrl(URI.create(url)))
					.withHoverEvent(new HoverEvent.ShowText(buildAggregatedChangelogHover(result.updates())));
			Component msg = Component.translatable("emberlight.update.prefix", result.latestVersion()).setStyle(text).copy()
					.append(Component.translatable("emberlight.update.link").setStyle(link))
					.append(Component.translatable("emberlight.update.suffix").setStyle(text));
			mc.execute(() -> mc.gui.hud.getChat().addClientSystemMessage(msg));
		});
	}

	/** {@code updates.check} in config/emberlight.properties, default on. */
	private static boolean enabled() {
		var p = new java.util.Properties();
		try (var in = java.nio.file.Files.newInputStream(EmrionShadersClient.configFile())) {
			p.load(in);
		} catch (java.io.IOException e) { // no config yet: defaults
		}
		return !"false".equalsIgnoreCase(p.getProperty("updates.check", "true").trim());
	}
}
