package sh.orbis.orbwardrobe.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.hypixel.hytale.assetstore.AssetPack;
import com.hypixel.hytale.server.core.cosmetics.CosmeticRegistry;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import sh.orbis.orbwardrobe.catalog.ClothingSlot;
import sh.orbis.orbwardrobe.catalog.WardrobeCatalog;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

class ClothingThumbnailServiceTest {
    @Test
    void gradientTinterAppliesLutOnlyToGreyscalePixels() {
        BufferedImage grey = new BufferedImage(3, 1, BufferedImage.TYPE_INT_ARGB);
        grey.setRGB(0, 0, 0xFF808080);
        grey.setRGB(1, 0, 0xFFFF2040);
        grey.setRGB(2, 0, 0x00808080);

        BufferedImage lut = new BufferedImage(256, 16, BufferedImage.TYPE_INT_RGB);
        lut.setRGB(128, 0, 0x11AA55);

        BufferedImage out = GradientTinter.apply(grey, lut);
        assertEquals(0xFF11AA55, out.getRGB(0, 0));
        assertEquals(0xFFFF2040, out.getRGB(1, 0));
        assertEquals(0, (out.getRGB(2, 0) >>> 24) & 0xFF);
    }

    @Test
    void mapUvMatchesHytaleMirrorAndClockwiseRotationRules() {
        var layout = new BlockyModel.FaceLayout(88, 30, true, false, 90);
        double[] c0 = BlockyModelRenderer.mapUv(layout, 0, 0);
        double[] c1 = BlockyModelRenderer.mapUv(layout, 8, 0);
        double[] c2 = BlockyModelRenderer.mapUv(layout, 8, 12);
        double[] c3 = BlockyModelRenderer.mapUv(layout, 0, 12);

        assertEquals(88.0, c0[0]);
        assertEquals(30.0, c0[1]);
        assertEquals(88.0, c1[0]);
        assertEquals(22.0, c1[1]);
        assertEquals(76.0, c2[0]);
        assertEquals(22.0, c2[1]);
        assertEquals(76.0, c3[0]);
        assertEquals(30.0, c3[1]);
    }

    @Test
    void rendersAndCachesAllInstalledClothingItemsWithoutDuplicateColors(@TempDir Path tempDir)
            throws Exception {
        Path assetsZip = Path.of("../../Assets.zip").toAbsolutePath().normalize();
        assertTrue(Files.isRegularFile(assetsZip), "Expected Assets.zip at " + assetsZip);

        try (var fs = java.nio.file.FileSystems.newFileSystem(assetsZip);
                ZipFile zip = new ZipFile(assetsZip.toFile())) {
            AssetPack pack =
                    new AssetPack(
                            assetsZip, "Hytale:Hytale", fs.getPath("/"), fs, true, null, null);
            CosmeticRegistry registry = new CosmeticRegistry(pack);
            WardrobeCatalog catalog = WardrobeCatalog.fromRegistry(registry);

            assertTrue(
                    catalog.totalItemCount() > 400,
                    "Expected >400 clothing items, got " + catalog.totalItemCount());

            for (ClothingSlot slot : ClothingSlot.values()) {
                for (var item : catalog.items(slot)) {
                    for (var style : item.styles()) {
                        Set<String> seen = new HashSet<>();
                        for (var color : style.colors()) {
                            assertTrue(
                                    seen.add(color.id()),
                                    "Duplicate color " + color.id() + " on " + item.id());
                        }
                    }
                }
            }

            Map<String, byte[]> zipCache = new ConcurrentHashMap<>();
            ClothingThumbnailService.AssetSource source =
                    relPath ->
                            zipCache.computeIfAbsent(
                                    relPath,
                                    p -> {
                                        synchronized (zip) {
                                            ZipEntry entry = zip.getEntry("Common/" + p);
                                            if (entry == null) return new byte[0];
                                            try (var in = zip.getInputStream(entry)) {
                                                return in.readAllBytes();
                                            } catch (IOException e) {
                                                return new byte[0];
                                            }
                                        }
                                    });
            ClothingThumbnailService.AssetSource safeSource =
                    p -> {
                        byte[] b = source.read(p);
                        return b == null || b.length == 0 ? null : b;
                    };

            ClothingThumbnailService service = new ClothingThumbnailService();

            var first = service.generate(catalog, tempDir, safeSource, (f, path, bytes) -> {}, 128);
            assertEquals(0, first.cached());
            assertTrue(first.rendered() > 600);
            assertEquals(0, first.failed());

            String defaultHoodie = service.iconPath(ClothingSlot.OVERTOP, "PlainHoodie", "Default");
            String bunnyHoodie = service.iconPath(ClothingSlot.OVERTOP, "PlainHoodie", "Bunny");
            assertTrue(defaultHoodie != null && bunnyHoodie != null);
            assertTrue(!defaultHoodie.equals(bunnyHoodie));

            var second =
                    service.generate(catalog, tempDir, safeSource, (f, path, bytes) -> {}, 128);
            assertEquals(0, second.rendered());
            assertEquals(first.rendered(), second.cached());
        }
    }
}
