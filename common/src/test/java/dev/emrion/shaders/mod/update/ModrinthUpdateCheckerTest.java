package dev.emrion.shaders.mod.update;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;

class ModrinthUpdateCheckerTest {
    private static final String MINECRAFT_VERSION = "26.3";
    private static final String LOADER = "fabric";

    private final ModrinthUpdateChecker checker = new ModrinthUpdateChecker("emberlight", LOADER, MINECRAFT_VERSION);

    @Test
    void olderCompatibleVersionDoesNotTriggerNotification() {
        ModrinthUpdateChecker.UpdateResult result = checker.buildUpdateResult(
                "0.1.0-alpha.9",
                versions(version("0.1.0-alpha.8", MINECRAFT_VERSION, LOADER))
        );

        assertNotNull(result);
        assertEquals("0.1.0-alpha.8", result.latestVersion());
        assertTrue(result.updates().isEmpty());
        assertFalse(ModrinthUpdateChecker.shouldNotifyAboutUpdate("0.1.0-alpha.9", result));
    }

    @Test
    void equalCompatibleVersionDoesNotTriggerNotification() {
        ModrinthUpdateChecker.UpdateResult result = checker.buildUpdateResult(
                "0.1.0-alpha.9",
                versions(version("0.1.0-alpha.9", MINECRAFT_VERSION, LOADER))
        );

        assertNotNull(result);
        assertTrue(result.updates().isEmpty());
        assertFalse(ModrinthUpdateChecker.shouldNotifyAboutUpdate("0.1.0-alpha.9", result));
    }

    @Test
    void newerCompatibleVersionTriggersNotification() {
        ModrinthUpdateChecker.UpdateResult result = checker.buildUpdateResult(
                "0.1.0-alpha.9",
                versions(
                        version("0.1.0-alpha.8", MINECRAFT_VERSION, LOADER),
                        version("0.1.0-alpha.10", MINECRAFT_VERSION, LOADER)
                )
        );

        assertNotNull(result);
        assertEquals("0.1.0-alpha.10", result.latestVersion());
        assertEquals(1, result.updates().size());
        assertEquals("0.1.0-alpha.10", result.updates().getFirst().version());
        assertTrue(ModrinthUpdateChecker.shouldNotifyAboutUpdate("0.1.0-alpha.9", result));
    }

    @Test
    void versionsForAnotherMinecraftVersionOrLoaderAreIgnored() {
        ModrinthUpdateChecker.UpdateResult result = checker.buildUpdateResult(
                "0.1.0-alpha.9",
                versions(
                        version("0.1.0-alpha.11", "26.4", LOADER),
                        version("0.1.0-alpha.11", MINECRAFT_VERSION, "neoforge")
                )
        );

        assertNull(result);
    }

    @Test
    void versionSegmentsAreComparedNumerically() {
        assertTrue(ModrinthUpdateChecker.compareVersions("0.1.0-alpha.10", "0.1.0-alpha.9") > 0);
        assertTrue(ModrinthUpdateChecker.compareVersions("0.1.0-alpha.8", "0.1.0-alpha.9") < 0);
        assertEquals(0, ModrinthUpdateChecker.compareVersions("0.1.0-alpha.9", "0.1.0-alpha.9"));
    }

    @Test
    void releaseUsersOnlyHearAboutReleases() {
        ModrinthUpdateChecker.UpdateResult result = checker.buildUpdateResult(
                "0.1.0",
                versions(version("0.1.1-alpha.1", MINECRAFT_VERSION, LOADER, "alpha"), version("0.1.1-beta.1", MINECRAFT_VERSION, LOADER, "beta"))
        );

        assertNull(result);
    }

    @Test
    void alphaUsersHearAboutNewerAlphasBetasAndReleases() {
        ModrinthUpdateChecker.UpdateResult result = checker.buildUpdateResult(
                "0.1.0-alpha.3",
                versions(
                        version("0.1.0-alpha.4", MINECRAFT_VERSION, LOADER, "alpha"),
                        version("0.1.0-beta.1", MINECRAFT_VERSION, LOADER, "beta"),
                        version("0.1.0", MINECRAFT_VERSION, LOADER, "release")
                )
        );

        assertNotNull(result);
        assertEquals("0.1.0", result.latestVersion());
        assertEquals(3, result.updates().size());
        assertTrue(ModrinthUpdateChecker.shouldNotifyAboutUpdate("0.1.0-alpha.3+mc26.3", result));
    }

    @Test
    void releaseIsNewerThanItsPreReleases() {
        assertTrue(ModrinthUpdateChecker.compareVersions("0.1.0", "0.1.0-alpha.3") > 0);
        assertTrue(ModrinthUpdateChecker.compareVersions("0.1.0-beta.1", "0.1.0-alpha.9") > 0);
        assertEquals("0.1.0-alpha.3", ModrinthUpdateChecker.getRawVersion("v0.1.0-alpha.3+mc26.3"));
    }

    private static JsonArray versions(JsonObject... versions) {
        JsonArray array = new JsonArray();
        for (JsonObject version : versions) {
            array.add(version);
        }
        return array;
    }

    private static JsonObject version(String versionNumber, String minecraftVersion, String loader) {
        return version(versionNumber, minecraftVersion, loader, "alpha");
    }

    private static JsonObject version(String versionNumber, String minecraftVersion, String loader, String type) {
        JsonObject version = new JsonObject();
        version.addProperty("version_type", type);
        version.addProperty("version_number", versionNumber);
        version.add("game_versions", strings(minecraftVersion));
        version.add("loaders", strings(loader));
        version.addProperty("changelog", "Changes");
        return version;
    }

    private static JsonArray strings(String value) {
        JsonArray array = new JsonArray();
        array.add(value);
        return array;
    }
}
