package sh.orbis.orbwardrobe.catalog;

import com.hypixel.hytale.server.core.cosmetics.CosmeticRegistry;
import com.hypixel.hytale.server.core.cosmetics.PlayerSkinGradientSet;
import com.hypixel.hytale.server.core.cosmetics.PlayerSkinPart;
import com.hypixel.hytale.server.core.cosmetics.PlayerSkinPartTexture;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class WardrobeCatalog {
    public record ColorOption(String id, String hex, String texturePath, boolean gradient) {}

    public record StyleOption(
            String id, String modelPath, String greyscaleTexturePath, List<ColorOption> colors) {

        public String displayName() {
            if (id == null || id.isBlank()) return "Default";
            return formatDisplayName(id);
        }
    }

    public record WardrobeItem(
            ClothingSlot slot,
            String id,
            String displayName,
            String translationKey,
            List<StyleOption> styles) {

        public StyleOption defaultStyle() {
            return styles.isEmpty() ? null : styles.getFirst();
        }

        public StyleOption style(String styleId) {
            if (styleId != null) {
                for (StyleOption style : styles) {
                    if (styleId.equals(style.id())) return style;
                }
            }
            return defaultStyle();
        }

        public ColorOption defaultColor(StyleOption style) {
            if (style == null || style.colors().isEmpty()) return null;
            return style.colors().getFirst();
        }

        public ColorOption previewColor(StyleOption style) {
            if (style == null || style.colors().isEmpty()) return null;

            ColorOption fallback = style.colors().getFirst();

            for (String preferred : PREFERRED_PREVIEW_COLORS) {
                for (ColorOption option : style.colors()) {
                    if (option.id().equalsIgnoreCase(preferred)) return option;
                }
            }

            for (ColorOption option : style.colors()) {
                if (!isVeryDark(option.hex())) return option;
            }

            return fallback;
        }

        public String encode(String styleId, String colorId) {
            StyleOption resolvedStyle = style(styleId);
            String resolvedColor = colorId;

            if (resolvedStyle != null && !resolvedStyle.colors().isEmpty()) {
                boolean found = false;

                if (resolvedColor != null) {
                    for (ColorOption option : resolvedStyle.colors()) {
                        if (resolvedColor.equals(option.id())) {
                            found = true;
                            break;
                        }
                    }
                }

                if (!found) resolvedColor = resolvedStyle.colors().getFirst().id();
            }

            StringBuilder encoded = new StringBuilder(id);

            if (resolvedColor != null && !resolvedColor.isEmpty()) {
                encoded.append('.').append(resolvedColor);
                if (resolvedStyle != null
                        && resolvedStyle.id() != null
                        && !resolvedStyle.id().isEmpty()) {
                    encoded.append('.').append(resolvedStyle.id());
                }
            } else if (resolvedStyle != null
                    && resolvedStyle.id() != null
                    && !resolvedStyle.id().isEmpty()) {
                encoded.append("..").append(resolvedStyle.id());
            }

            return encoded.toString();
        }
    }

    public record Selection(String partId, String colorId, String styleId) {
        public static Selection parse(String raw) {
            if (raw == null || raw.isBlank()) return new Selection(null, null, null);

            String[] parts = raw.split("\\.", -1);
            String partId = parts.length > 0 && !parts[0].isEmpty() ? parts[0] : null;
            String colorId = parts.length > 1 && !parts[1].isEmpty() ? parts[1] : null;
            String styleId = parts.length > 2 && !parts[2].isEmpty() ? parts[2] : null;

            return new Selection(partId, colorId, styleId);
        }
    }

    private static final List<String> PREFERRED_PREVIEW_COLORS =
            List.of(
                    "Default", "Blue", "Brown", "Red", "Green", "Tan", "Cream", "White", "Orange",
                    "Yellow", "Purple", "Gold", "Grey");

    private final EnumMap<ClothingSlot, List<WardrobeItem>> itemsBySlot;
    private final EnumMap<ClothingSlot, Map<String, WardrobeItem>> indexBySlot;

    private WardrobeCatalog(EnumMap<ClothingSlot, List<WardrobeItem>> itemsBySlot) {
        this.itemsBySlot = itemsBySlot;
        this.indexBySlot = new EnumMap<>(ClothingSlot.class);
        for (ClothingSlot slot : ClothingSlot.values()) {
            List<WardrobeItem> list = itemsBySlot.getOrDefault(slot, List.of());
            Map<String, WardrobeItem> map = new LinkedHashMap<>();
            for (WardrobeItem item : list) {
                map.put(item.id(), item);
            }
            indexBySlot.put(slot, Map.copyOf(map));
        }
    }

    public static WardrobeCatalog empty() {
        EnumMap<ClothingSlot, List<WardrobeItem>> map = new EnumMap<>(ClothingSlot.class);
        for (ClothingSlot slot : ClothingSlot.values()) {
            map.put(slot, List.of());
        }
        return new WardrobeCatalog(map);
    }

    public static WardrobeCatalog fromRegistry(CosmeticRegistry registry) {
        if (registry == null) return empty();
        Map<String, PlayerSkinGradientSet> gradientSets = registry.getGradientSets();
        EnumMap<ClothingSlot, List<WardrobeItem>> bySlot = new EnumMap<>(ClothingSlot.class);

        for (ClothingSlot slot : ClothingSlot.values()) {
            Map<String, ?> raw = registry.getByType(slot.cosmeticType());
            List<WardrobeItem> items = new ArrayList<>();
            if (raw != null) {
                for (Object value : raw.values()) {
                    if (value instanceof PlayerSkinPart part) {
                        WardrobeItem item = toItem(slot, part, gradientSets);
                        if (item != null) items.add(item);
                    }
                }
            }
            items.sort(
                    Comparator.comparing(WardrobeItem::displayName, String.CASE_INSENSITIVE_ORDER)
                            .thenComparing(WardrobeItem::id));
            bySlot.put(slot, List.copyOf(items));
        }
        return new WardrobeCatalog(bySlot);
    }

    public List<WardrobeItem> items(ClothingSlot slot) {
        return itemsBySlot.getOrDefault(slot, List.of());
    }

    public WardrobeItem find(ClothingSlot slot, String partId) {
        if (slot == null || partId == null) return null;
        return indexBySlot.getOrDefault(slot, Map.of()).get(partId);
    }

    public int totalItemCount() {
        int sum = 0;
        for (List<WardrobeItem> list : itemsBySlot.values()) sum += list.size();
        return sum;
    }

    private static WardrobeItem toItem(
            ClothingSlot slot,
            PlayerSkinPart part,
            Map<String, PlayerSkinGradientSet> gradientSets) {
        if (part == null || part.getId() == null || part.getId().isBlank()) return null;

        PlayerSkinGradientSet gradientSet =
                part.getGradientSet() == null || gradientSets == null
                        ? null
                        : gradientSets.get(part.getGradientSet());

        List<StyleOption> styles = new ArrayList<>();
        Map<String, PlayerSkinPart.Variant> variants = part.getVariants();

        if (variants != null && !variants.isEmpty()) {
            List<Map.Entry<String, PlayerSkinPart.Variant>> sortedVariants =
                    new ArrayList<>(variants.entrySet());
            sortedVariants.sort(Map.Entry.comparingByKey(String.CASE_INSENSITIVE_ORDER));

            for (Map.Entry<String, PlayerSkinPart.Variant> entry : sortedVariants) {
                PlayerSkinPart.Variant variant = entry.getValue();
                String model = firstNonBlank(variant.getModel(), part.getModel());
                if (model == null) continue;

                String greyscale =
                        firstNonBlank(variant.getGreyscaleTexture(), part.getGreyscaleTexture());
                List<ColorOption> colors =
                        buildColors(greyscale, variant.getTextures(), gradientSet);
                if (colors.isEmpty() && greyscale == null) continue;

                styles.add(new StyleOption(entry.getKey(), model, greyscale, List.copyOf(colors)));
            }
        } else if (part.getModel() != null && !part.getModel().isBlank()) {
            String greyscale = firstNonBlank(part.getGreyscaleTexture(), null);
            List<ColorOption> colors = buildColors(greyscale, part.getTextures(), gradientSet);

            if (!colors.isEmpty() || greyscale != null) {
                styles.add(new StyleOption(null, part.getModel(), greyscale, List.copyOf(colors)));
            }
        }

        if (styles.isEmpty()) return null;

        String displayName = formatDisplayName(part.getId());
        return new WardrobeItem(
                slot, part.getId(), displayName, part.getName(), List.copyOf(styles));
    }

    private static List<ColorOption> buildColors(
            String greyscaleTexture,
            Map<String, PlayerSkinPartTexture> fixedTextures,
            PlayerSkinGradientSet gradientSet) {
        Map<String, ColorOption> byId = new LinkedHashMap<>();

        if (fixedTextures != null && !fixedTextures.isEmpty()) {
            for (Map.Entry<String, PlayerSkinPartTexture> entry : fixedTextures.entrySet()) {
                PlayerSkinPartTexture tex = entry.getValue();
                if (tex == null || tex.getTexture() == null || tex.getTexture().isBlank()) continue;

                byId.putIfAbsent(
                        entry.getKey(),
                        new ColorOption(
                                entry.getKey(),
                                firstHex(tex.getBaseColor()),
                                tex.getTexture(),
                                false));
            }
        }

        if (greyscaleTexture != null && gradientSet != null && gradientSet.getGradients() != null) {
            for (Map.Entry<String, PlayerSkinPartTexture> entry :
                    gradientSet.getGradients().entrySet()) {
                PlayerSkinPartTexture grad = entry.getValue();
                if (grad == null || grad.getTexture() == null || grad.getTexture().isBlank())
                    continue;

                byId.putIfAbsent(
                        entry.getKey(),
                        new ColorOption(
                                entry.getKey(),
                                firstHex(grad.getBaseColor()),
                                grad.getTexture(),
                                true));
            }
        }

        List<ColorOption> colors = new ArrayList<>(byId.values());
        colors.sort(Comparator.comparing(ColorOption::id, String.CASE_INSENSITIVE_ORDER));
        return colors;
    }

    private static boolean isVeryDark(String hex) {
        if (hex == null || !hex.startsWith("#") || hex.length() < 7) return false;
        try {
            int r = Integer.parseInt(hex.substring(1, 3), 16);
            int g = Integer.parseInt(hex.substring(3, 5), 16);
            int b = Integer.parseInt(hex.substring(5, 7), 16);
            return (r + g + b) < 110;
        } catch (NumberFormatException ignored) {
            return false;
        }
    }

    private static String firstHex(String[] baseColors) {
        if (baseColors != null) {
            for (String hex : baseColors) {
                if (hex != null
                        && hex.startsWith("#")
                        && (hex.length() == 7 || hex.length() == 9)) {
                    return hex;
                }
            }
        }
        return "#7b8fa6";
    }

    private static String firstNonBlank(String a, String b) {
        if (a != null && !a.isBlank()) return a;
        if (b != null && !b.isBlank()) return b;
        return null;
    }

    static String formatDisplayName(String id) {
        if (id == null || id.isBlank()) return "";

        String spaced =
                id.replace('_', ' ')
                        .replace('-', ' ')
                        .replaceAll("(?<=[a-z0-9])(?=[A-Z])", " ")
                        .replaceAll("\\s+", " ")
                        .trim();
        if (spaced.isEmpty()) return id;

        StringBuilder sb = new StringBuilder(spaced.length());
        boolean capNext = true;

        for (int i = 0; i < spaced.length(); i++) {
            char c = spaced.charAt(i);
            if (Character.isWhitespace(c)) {
                capNext = true;
                sb.append(c);
            } else if (capNext) {
                sb.append(Character.toUpperCase(c));
                capNext = false;
            } else {
                sb.append(c);
            }
        }

        return sb.toString();
    }
}
