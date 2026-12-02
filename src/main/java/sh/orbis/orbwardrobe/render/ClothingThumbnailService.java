package sh.orbis.orbwardrobe.render;

import com.hypixel.hytale.server.core.asset.common.CommonAsset;
import com.hypixel.hytale.server.core.asset.common.CommonAssetModule;
import com.hypixel.hytale.server.core.asset.common.CommonAssetRegistry;
import com.hypixel.hytale.server.core.asset.common.asset.FileCommonAsset;

import sh.orbis.orbwardrobe.catalog.ClothingSlot;
import sh.orbis.orbwardrobe.catalog.WardrobeCatalog;
import sh.orbis.orbwardrobe.catalog.WardrobeCatalog.ColorOption;
import sh.orbis.orbwardrobe.catalog.WardrobeCatalog.StyleOption;
import sh.orbis.orbwardrobe.catalog.WardrobeCatalog.WardrobeItem;
import sh.orbis.orbwardrobe.render.BlockyModel.BoneTransform;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import javax.imageio.ImageIO;

public final class ClothingThumbnailService {
    /** bump when camera framing, shading... bla bla */
    public static final String RENDERER_VERSION = "v1";

    public static final String ASSET_PREFIX = "UI/Custom/OrbWardrobe/Icons/";
    public static final String PLAYER_SKELETON_ASSET = "Characters/Player.blockymodel";

    @FunctionalInterface
    public interface AssetSource {
        byte[] read(String commonRelativePath);
    }

    @FunctionalInterface
    public interface AssetPublisher {
        void publish(Path file, String assetPath, byte[] pngBytes);
    }

    public record BuildSummary(
            int total, int rendered, int cached, int failed, long elapsedMillis) {}

    private final Map<String, String> assetPaths = new ConcurrentHashMap<>();

    public String iconPath(ClothingSlot slot, String partId) {
        if (slot == null || partId == null) return null;
        return assetPaths.get(key(slot, partId));
    }

    public String iconPath(ClothingSlot slot, String partId, String styleId) {
        if (slot == null || partId == null) return null;
        if (styleId == null || styleId.isBlank()) return iconPath(slot, partId);

        String path = assetPaths.get(key(slot, partId, styleId));
        return path != null ? path : iconPath(slot, partId);
    }

    public int count() {
        return assetPaths.size();
    }

    public BuildSummary generateAndRegister(
            WardrobeCatalog catalog, Path cacheDir, String packName) {
        CommonAssetModule assetModule = CommonAssetModule.get();
        AssetSource source = ClothingThumbnailService::readFromCommonAssetRegistry;
        AssetPublisher publisher =
                assetModule == null
                        ? (file, assetPath, bytes) -> {}
                        : (file, assetPath, bytes) ->
                                assetModule.addCommonAsset(
                                        packName,
                                        new FileCommonAsset(file, assetPath, bytes),
                                        false);
        return generate(catalog, cacheDir, source, publisher, BlockyModelRenderer.DEFAULT_SIZE);
    }

    public BuildSummary generate(
            WardrobeCatalog catalog,
            Path cacheDir,
            AssetSource source,
            AssetPublisher publisher,
            int iconSize) {
        long startNanos = System.nanoTime();
        assetPaths.clear();

        try {
            Files.createDirectories(cacheDir);
        } catch (IOException ignored) {
            // todo: add something here?
        }

        Map<String, BoneTransform> skeleton = loadSkeleton(source);
        Map<String, BufferedImage> gradientCache = new ConcurrentHashMap<>();
        Map<String, BufferedImage> textureCache = new ConcurrentHashMap<>();

        record RenderTask(WardrobeItem item, StyleOption style, boolean isDefault) {}

        List<RenderTask> tasks = new ArrayList<>();
        for (ClothingSlot slot : ClothingSlot.values()) {
            for (WardrobeItem item : catalog.items(slot)) {
                StyleOption defaultStyle = item.defaultStyle();
                if (item.styles().isEmpty()) {
                    tasks.add(new RenderTask(item, null, true));
                    continue;
                }
                for (StyleOption style : item.styles()) {
                    tasks.add(new RenderTask(item, style, style == defaultStyle));
                }
            }
        }

        AtomicInteger rendered = new AtomicInteger();
        AtomicInteger cached = new AtomicInteger();
        AtomicInteger failed = new AtomicInteger();

        record PublishedIcon(
                String defaultKey,
                String styleKey,
                String assetPath,
                Path cacheFile,
                byte[] bytes) {}

        List<PublishedIcon> results =
                tasks.parallelStream()
                        .map(
                                task -> {
                                    WardrobeItem item = task.item();
                                    StyleOption style = task.style();

                                    try {
                                        if (style == null || style.modelPath() == null) {
                                            failed.incrementAndGet();
                                            return null;
                                        }

                                        ColorOption color = item.previewColor(style);
                                        String modelPath = normalizeCommonPath(style.modelPath());
                                        String baseTexPath =
                                                color != null && !color.gradient()
                                                        ? normalizeCommonPath(color.texturePath())
                                                        : normalizeCommonPath(
                                                                style.greyscaleTexturePath());
                                        String gradTexPath =
                                                color != null && color.gradient()
                                                        ? normalizeCommonPath(color.texturePath())
                                                        : null;

                                        if (modelPath == null || baseTexPath == null) {
                                            failed.incrementAndGet();
                                            return null;
                                        }

                                        byte[] modelBytes = source.read(modelPath);
                                        byte[] texBytes = source.read(baseTexPath);
                                        byte[] gradBytes =
                                                gradTexPath == null
                                                        ? null
                                                        : source.read(gradTexPath);

                                        if (modelBytes == null || texBytes == null) {
                                            failed.incrementAndGet();
                                            return null;
                                        }

                                        String fingerprint =
                                                fingerprint(
                                                        iconSize,
                                                        item.slot().previewYawDegrees(),
                                                        item.slot().previewPitchDegrees(),
                                                        modelBytes,
                                                        texBytes,
                                                        gradBytes);
                                        String safeBase =
                                                task.isDefault() || style.id() == null
                                                        ? sanitizeId(item.id())
                                                        : sanitizeId(item.id())
                                                                + "__"
                                                                + sanitizeId(style.id());
                                        Path slotCacheDir = cacheDir.resolve(item.slot().key());
                                        Path cacheFile =
                                                slotCacheDir.resolve(
                                                        safeBase + "_" + fingerprint + ".png");
                                        String assetPath =
                                                ASSET_PREFIX
                                                        + item.slot().key()
                                                        + "/"
                                                        + safeBase
                                                        + ".png";

                                        byte[] pngBytes;

                                        if (Files.isRegularFile(cacheFile)) {
                                            pngBytes = Files.readAllBytes(cacheFile);
                                            cached.incrementAndGet();
                                        } else {
                                            BlockyModel model = BlockyModel.parse(modelBytes);
                                            BufferedImage baseTex =
                                                    loadImageCached(
                                                            baseTexPath, texBytes, textureCache);
                                            if (baseTex == null) {
                                                failed.incrementAndGet();
                                                return null;
                                            }

                                            BufferedImage finalTex;
                                            if (gradBytes != null) {
                                                BufferedImage gradImg =
                                                        loadImageCached(
                                                                gradTexPath,
                                                                gradBytes,
                                                                gradientCache);
                                                finalTex = GradientTinter.apply(baseTex, gradImg);
                                            } else {
                                                finalTex = GradientTinter.copyToArgb(baseTex);
                                            }

                                            BufferedImage icon =
                                                    BlockyModelRenderer.render(
                                                            model,
                                                            finalTex,
                                                            skeleton,
                                                            iconSize,
                                                            item.slot().previewYawDegrees(),
                                                            item.slot().previewPitchDegrees());
                                            pngBytes = BlockyModelRenderer.toPngBytes(icon);

                                            writeCacheAtomically(
                                                    slotCacheDir, cacheFile, safeBase, pngBytes);
                                            rendered.incrementAndGet();
                                        }

                                        String defaultKey =
                                                task.isDefault()
                                                        ? key(item.slot(), item.id())
                                                        : null;
                                        String styleKey =
                                                style.id() != null && !style.id().isBlank()
                                                        ? key(item.slot(), item.id(), style.id())
                                                        : null;

                                        return new PublishedIcon(
                                                defaultKey,
                                                styleKey,
                                                assetPath,
                                                cacheFile,
                                                pngBytes);
                                    } catch (Exception ignored) {
                                        failed.incrementAndGet();
                                        return null;
                                    }
                                })
                        .filter(r -> r != null)
                        .toList();

        for (PublishedIcon icon : results) {
            publisher.publish(icon.cacheFile(), icon.assetPath(), icon.bytes());
            if (icon.defaultKey() != null) {
                assetPaths.put(icon.defaultKey(), icon.assetPath());
            }
            if (icon.styleKey() != null) {
                assetPaths.put(icon.styleKey(), icon.assetPath());
            }
        }

        long elapsedMs = (System.nanoTime() - startNanos) / 1_000_000L;
        return new BuildSummary(
                tasks.size(), rendered.get(), cached.get(), failed.get(), elapsedMs);
    }

    private static Map<String, BoneTransform> loadSkeleton(AssetSource source) {
        byte[] bytes = source.read(PLAYER_SKELETON_ASSET);
        if (bytes == null) return Map.of();
        try {
            return BlockyModel.parse(bytes).computeSkeleton();
        } catch (RuntimeException ignored) {
            return Map.of();
        }
    }

    private static BufferedImage loadImageCached(
            String path, byte[] bytes, Map<String, BufferedImage> cache) {
        return cache.computeIfAbsent(
                path,
                k -> {
                    try {
                        return ImageIO.read(new ByteArrayInputStream(bytes));
                    } catch (IOException e) {
                        return null;
                    }
                });
    }

    private static void writeCacheAtomically(
            Path slotCacheDir, Path target, String safeId, byte[] pngBytes) throws IOException {
        Files.createDirectories(slotCacheDir);

        String prefix = safeId + "_";
        int expectedLength = prefix.length() + 16 + 4;
        try (var stream = Files.list(slotCacheDir)) {
            stream.filter(
                            p -> {
                                String name = p.getFileName().toString();
                                if (name.length() != expectedLength
                                        || !name.startsWith(prefix)
                                        || !name.endsWith(".png")
                                        || p.equals(target)) {
                                    return false;
                                }
                                for (int i = prefix.length(); i < prefix.length() + 16; i++) {
                                    char c = name.charAt(i);
                                    boolean hex = (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f');
                                    if (!hex) return false;
                                }
                                return true;
                            })
                    .forEach(
                            old -> {
                                try {
                                    Files.deleteIfExists(old);
                                } catch (IOException ignored) {
                                }
                            });
        } catch (IOException ignored) {
        }

        Path tmp = slotCacheDir.resolve(target.getFileName() + ".tmp");
        Files.write(tmp, pngBytes);
        Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
    }

    private static byte[] readFromCommonAssetRegistry(String commonRelativePath) {
        if (commonRelativePath == null) return null;

        CommonAsset asset = CommonAssetRegistry.getByName(commonRelativePath);
        if (asset == null) return null;

        try {
            return asset.getBlob().join();
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    static String normalizeCommonPath(String path) {
        if (path == null || path.isBlank()) return null;

        String normalized = path.replace('\\', '/');
        while (normalized.startsWith("/")) normalized = normalized.substring(1);
        if (normalized.startsWith("Common/")) normalized = normalized.substring("Common/".length());

        return normalized;
    }

    private static String sanitizeId(String id) {
        return id.replaceAll("[^A-Za-z0-9._-]", "_");
    }

    private static String key(ClothingSlot slot, String partId) {
        return slot.key() + ":" + partId;
    }

    private static String key(ClothingSlot slot, String partId, String styleId) {
        return slot.key() + ":" + partId + ":" + styleId;
    }

    private static String fingerprint(
            int size, float yaw, float pitch, byte[] model, byte[] tex, byte[] grad) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            md.update(
                    (RENDERER_VERSION + ":" + size + ":" + yaw + ":" + pitch)
                            .getBytes(StandardCharsets.UTF_8));
            md.update((byte) 0);
            md.update(model);
            md.update((byte) 0);
            md.update(tex);
            if (grad != null) {
                md.update((byte) 0);
                md.update(grad);
            }
            byte[] digest = md.digest();
            return HexFormat.of().formatHex(digest, 0, 8);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}
