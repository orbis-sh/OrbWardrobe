package sh.orbis.orbwardrobe.ui;

import com.hypixel.hytale.protocol.PlayerSkin;
import com.hypixel.hytale.protocol.packets.interface_.CustomUIEventBindingType;
import com.hypixel.hytale.server.core.Message;
import com.hypixel.hytale.server.core.ui.builder.EventData;
import com.hypixel.hytale.server.core.ui.builder.UICommandBuilder;
import com.hypixel.hytale.server.core.ui.builder.UIEventBuilder;

import sh.orbis.orbwardrobe.catalog.ClothingSlot;
import sh.orbis.orbwardrobe.catalog.WardrobeCatalog;
import sh.orbis.orbwardrobe.catalog.WardrobeCatalog.ColorOption;
import sh.orbis.orbwardrobe.catalog.WardrobeCatalog.Selection;
import sh.orbis.orbwardrobe.catalog.WardrobeCatalog.StyleOption;
import sh.orbis.orbwardrobe.catalog.WardrobeCatalog.WardrobeItem;
import sh.orbis.orbwardrobe.render.ClothingThumbnailService;

import java.util.List;
import java.util.function.Predicate;

public final class WardrobePanel {
    public static final String TILE_UI = "Wardrobe/WardrobeTile.ui";

    private final WardrobeCatalog catalog;
    private final ClothingThumbnailService thumbnails;
    private final List<ClothingSlot> allowedSlots;
    private final Predicate<WardrobeItem> itemFilter;
    private ClothingSlot activeSlot;

    public WardrobePanel(WardrobeCatalog catalog, ClothingThumbnailService thumbnails) {
        this(catalog, thumbnails, List.of(ClothingSlot.values()), item -> true);
    }

    public WardrobePanel(
            WardrobeCatalog catalog,
            ClothingThumbnailService thumbnails,
            List<ClothingSlot> allowedSlots,
            Predicate<WardrobeItem> itemFilter) {
        this.catalog = catalog == null ? WardrobeCatalog.empty() : catalog;
        this.thumbnails = thumbnails;
        this.allowedSlots =
                allowedSlots == null || allowedSlots.isEmpty()
                        ? List.of(ClothingSlot.values())
                        : List.copyOf(allowedSlots);
        this.itemFilter = itemFilter == null ? item -> true : itemFilter;
        this.activeSlot = this.allowedSlots.getFirst();
    }

    public ClothingSlot activeSlot() {
        return activeSlot;
    }

    public boolean hasAnyItems() {
        for (ClothingSlot slot : allowedSlots) {
            if (!itemsFor(slot).isEmpty()) return true;
        }
        return false;
    }

    public boolean selectSlot(String slotKey) {
        ClothingSlot next = ClothingSlot.byKey(slotKey);
        if (next == null || next == activeSlot || !allowedSlots.contains(next)) {
            return false;
        }

        activeSlot = next;
        return true;
    }

    public PlayerSkin skinWithNone(PlayerSkin current) {
        return activeSlot.with(current, null);
    }

    public PlayerSkin skinWithItem(PlayerSkin current, int index) {
        List<WardrobeItem> items = itemsFor(activeSlot);
        if (index < 0 || index >= items.size()) return null;

        WardrobeItem item = items.get(index);
        StyleOption style = item.defaultStyle();
        ColorOption color = item.previewColor(style);

        String encoded =
                item.encode(style == null ? null : style.id(), color == null ? null : color.id());
        return activeSlot.with(current, encoded);
    }

    public PlayerSkin skinWithNextStyle(PlayerSkin current) {
        Selection selection = Selection.parse(activeSlot.get(current));
        WardrobeItem item = findVisibleItem(activeSlot, selection.partId());
        if (item == null || item.styles().size() <= 1) return null;

        StyleOption currentStyle = item.style(selection.styleId());
        int nextIndex = (item.styles().indexOf(currentStyle) + 1) % item.styles().size();
        StyleOption nextStyle = item.styles().get(nextIndex);

        String encoded = item.encode(nextStyle.id(), selection.colorId());
        return activeSlot.with(current, encoded);
    }

    public PlayerSkin skinWithColor(PlayerSkin current, int colorIndex) {
        Selection selection = Selection.parse(activeSlot.get(current));
        WardrobeItem item = findVisibleItem(activeSlot, selection.partId());
        if (item == null) return null;

        StyleOption style = item.style(selection.styleId());
        if (style == null || colorIndex < 0 || colorIndex >= style.colors().size()) return null;

        ColorOption chosen = style.colors().get(colorIndex);
        String encoded = item.encode(style.id(), chosen.id());
        return activeSlot.with(current, encoded);
    }

    public void rebuild(UICommandBuilder commands, UIEventBuilder events, PlayerSkin currentSkin) {
        rebuildCategoryTabs(commands, events);

        List<WardrobeItem> items = itemsFor(activeSlot);
        Selection current = Selection.parse(activeSlot.get(currentSkin));
        WardrobeItem equipped = findVisibleItem(activeSlot, current.partId());

        commands.set("#WardrobeCategoryTitle.Text", activeSlot.label());
        commands.set(
                "#WardrobeCount.Text", items.size() + (items.size() == 1 ? " item" : " items"));

        commands.clear("#WardrobeGrid");

        commands.append("#WardrobeGrid", TILE_UI);
        String noneTile = "#WardrobeGrid[0]";
        commands.set(
                noneTile + " #TileButton.TooltipText",
                "None (remove " + activeSlot.label().toLowerCase() + ")");
        commands.set(noneTile + " #SelectedFrame.Visible", current.partId() == null);
        commands.set(noneTile + " #Icon.Visible", false);
        commands.set(noneTile + " #NoneLabel.Visible", true);
        bind(events, noneTile + " #TileButton", "wardrobe:none");

        for (int i = 0; i < items.size(); i++) {
            WardrobeItem item = items.get(i);
            commands.append("#WardrobeGrid", TILE_UI);
            String tile = "#WardrobeGrid[" + (i + 1) + "]";
            String iconPath =
                    thumbnails == null ? null : thumbnails.iconPath(activeSlot, item.id());
            boolean isSelected = equipped != null && equipped.id().equals(item.id());

            commands.set(tile + " #TileButton.TooltipText", displayMessage(item));
            commands.set(tile + " #SelectedFrame.Visible", isSelected);
            commands.set(tile + " #NoneLabel.Visible", false);

            if (iconPath != null) {
                commands.set(tile + " #Icon.Visible", true);
                commands.set(tile + " #Icon.AssetPath", iconPath);
            } else {
                commands.set(tile + " #Icon.Visible", false);
                commands.set(tile + " #NoneLabel.Visible", true);
                commands.set(tile + " #NoneLabel.Text", item.displayName());
            }

            bind(events, tile + " #TileButton", "wardrobe:item", String.valueOf(i));
        }

        commands.clear("#WardrobeColors");

        if (equipped == null) {
            commands.set("#WardrobeSelectedName.Text", "None equipped");
            commands.set("#WardrobeStyleBtn.Visible", false);
            return;
        }

        StyleOption activeStyle = equipped.style(current.styleId());
        commands.set("#WardrobeSelectedName.Text", displayMessage(equipped));

        boolean hasMultipleStyles = equipped.styles().size() > 1;
        commands.set("#WardrobeStyleBtn.Visible", hasMultipleStyles);

        if (hasMultipleStyles && activeStyle != null) {
            int styleIdx = equipped.styles().indexOf(activeStyle) + 1;
            commands.set(
                    "#WardrobeStyleBtn.Text", "STYLE " + styleIdx + "/" + equipped.styles().size());
        }

        List<ColorOption> colors = activeStyle == null ? List.of() : activeStyle.colors();
        String selectedColorId = current.colorId();

        for (int i = 0; i < colors.size(); i++) {
            ColorOption color = colors.get(i);
            boolean isColorSelected =
                    selectedColorId != null ? selectedColorId.equals(color.id()) : i == 0;
            String swatchId = "WardrobeSwatch" + i;

            commands.appendInline(
                    "#WardrobeColors", buildSwatchMarkup(swatchId, color.hex(), isColorSelected));
            bind(events, "#" + swatchId, "wardrobe:color", String.valueOf(i));
        }
    }

    private void rebuildCategoryTabs(UICommandBuilder commands, UIEventBuilder events) {
        commands.clear("#WardrobeTabsTop");
        commands.clear("#WardrobeTabsBottom");

        int count = allowedSlots.size();
        boolean singleRow = count <= 5;
        commands.set("#WardrobeTabsBottom.Visible", !singleRow);

        int topRowCount = singleRow ? count : 5;
        int bottomRowCount = singleRow ? 0 : count - 5;

        for (int i = 0; i < count; i++) {
            ClothingSlot slot = allowedSlots.get(i);
            boolean isTop = i < 5;
            String parent = isTop ? "#WardrobeTabsTop" : "#WardrobeTabsBottom";
            int indexInRow = isTop ? i : i - 5;
            int rowSize = isTop ? topRowCount : bottomRowCount;
            String tabId = "WardrobeTab" + i;
            boolean active = slot == activeSlot;

            commands.appendInline(parent, buildTabMarkup(tabId, active, indexInRow < rowSize - 1));
            commands.set("#" + tabId + ".Text", slot.label());
            bind(events, "#" + tabId, "wardrobe:slot", slot.key());
        }
    }

    private List<WardrobeItem> itemsFor(ClothingSlot slot) {
        return catalog.items(slot).stream().filter(itemFilter).toList();
    }

    private WardrobeItem findVisibleItem(ClothingSlot slot, String partId) {
        WardrobeItem item = catalog.find(slot, partId);
        if (item == null || !itemFilter.test(item)) return null;
        return item;
    }

    private static void bind(UIEventBuilder events, String selector, String action) {
        events.addEventBinding(
                CustomUIEventBindingType.Activating,
                selector,
                EventData.of("Action", action),
                false);
    }

    private static void bind(UIEventBuilder events, String selector, String action, String value) {
        events.addEventBinding(
                CustomUIEventBindingType.Activating,
                selector,
                EventData.of("Action", action).append("Value", value),
                false);
    }

    private static Message displayMessage(WardrobeItem item) {
        if (item.translationKey() != null && !item.translationKey().isBlank()) {
            return Message.translation(item.translationKey());
        }
        return Message.raw(item.displayName());
    }

    private static String buildTabMarkup(String id, boolean active, boolean rightGap) {
        String bg = active ? "#2d4c6b" : "#162231";
        String hover = active ? "#355b80" : "#22344b";
        String textColor = active ? "#e8c88e" : "#b8cbe0";
        String anchor = rightGap ? "(Height: 32, Right: 4)" : "(Height: 32)";
        return "TextButton #"
                + id
                + " { FlexWeight: 1; Anchor: "
                + anchor
                + "; Style: (Default: (Background: "
                + bg
                + ", LabelStyle: (FontSize: 12, RenderBold: true, TextColor: "
                + textColor
                + ", HorizontalAlignment: Center, VerticalAlignment: Center)), Hovered:"
                + " (Background: "
                + hover
                + "), Pressed: (Background: #2d4c6b)); }";
    }

    private static String buildSwatchMarkup(String id, String hex, boolean selected) {
        String safeHex = sanitizeHex(hex);
        String border = selected ? "#e8a93b" : "#2b3d54";
        return "Button #"
                + id
                + " { Anchor: (Width: 28, Height: 28, Right: 5, Bottom: 5); Padding: (Full: 3);"
                + " Style: (Default: (Background: "
                + border
                + "), Hovered: (Background: #ffffff), Pressed: (Background: #e8a93b)); Group {"
                + " Anchor: (Full: 0); Background: "
                + safeHex
                + "; } }";
    }

    private static String sanitizeHex(String hex) {
        if (hex != null && hex.matches("#[0-9a-fA-F]{6}([0-9a-fA-F]{2})?")) return hex;
        return "#7b8fa6";
    }
}
