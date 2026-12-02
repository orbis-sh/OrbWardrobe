package sh.orbis.orbwardrobe;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import com.hypixel.hytale.server.core.plugin.JavaPlugin;
import com.hypixel.hytale.server.core.plugin.JavaPluginInit;

import org.junit.jupiter.api.Test;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

class PluginManifestTest {
    @Test
    void manifestPointsToPluginAndUsesBuildVersion() throws Exception {
        try (var stream = getClass().getResourceAsStream("/manifest.json")) {
            assertNotNull(stream);
            var manifest =
                    JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8))
                            .getAsJsonObject();

            assertEquals("Orbis", manifest.get("Group").getAsString());
            assertEquals("OrbWardrobe", manifest.get("Name").getAsString());
            assertEquals(
                    System.getProperty("orbwardrobe.version"),
                    manifest.get("Version").getAsString());
            assertTrue(manifest.getAsJsonObject("Dependencies").has("Hytale:CosmeticsModule"));
            assertTrue(manifest.get("IncludesAssetPack").getAsBoolean());

            var entrypoint =
                    Class.forName(
                            manifest.get("Main").getAsString(), false, getClass().getClassLoader());
            assertTrue(JavaPlugin.class.isAssignableFrom(entrypoint));
            assertNotNull(entrypoint.getConstructor(JavaPluginInit.class));
        }
    }
}
