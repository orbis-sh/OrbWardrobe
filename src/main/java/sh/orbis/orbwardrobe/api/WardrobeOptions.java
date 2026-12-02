package sh.orbis.orbwardrobe.api;

import sh.orbis.orbwardrobe.catalog.ClothingSlot;
import sh.orbis.orbwardrobe.catalog.WardrobeCatalog.WardrobeItem;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.function.Predicate;

public final class WardrobeOptions {
    private static final WardrobeOptions DEFAULTS = builder().build();

    private final String title;
    private final List<ClothingSlot> allowedSlots;
    private final Predicate<WardrobeItem> itemFilter;
    private final String confirmLabel;
    private final WardrobeConfirmHandler confirmHandler;
    private final boolean previewCamera;

    private WardrobeOptions(Builder builder) {
        this.title = builder.title;
        this.allowedSlots = List.copyOf(builder.allowedSlots);
        this.itemFilter = builder.itemFilter;
        this.confirmLabel = builder.confirmLabel;
        this.confirmHandler = builder.confirmHandler;
        this.previewCamera = builder.previewCamera;
    }

    public static WardrobeOptions defaults() {
        return DEFAULTS;
    }

    public static Builder builder() {
        return new Builder();
    }

    public String title() {
        return title;
    }

    public List<ClothingSlot> allowedSlots() {
        return allowedSlots;
    }

    public Predicate<WardrobeItem> itemFilter() {
        return itemFilter;
    }

    public String confirmLabel() {
        return confirmLabel;
    }

    public WardrobeConfirmHandler confirmHandler() {
        return confirmHandler;
    }

    public boolean isDraftMode() {
        return confirmLabel != null || confirmHandler != null;
    }

    public boolean previewCamera() {
        return previewCamera;
    }

    public static final class Builder {
        private String title = "WARDROBE";
        private List<ClothingSlot> allowedSlots = List.of(ClothingSlot.values());
        private Predicate<WardrobeItem> itemFilter = item -> true;
        private String confirmLabel;
        private WardrobeConfirmHandler confirmHandler;
        private boolean previewCamera = true;

        private Builder() {}

        public Builder title(String title) {
            if (title != null && !title.isBlank()) {
                this.title = title;
            }
            return this;
        }

        public Builder allowedSlots(Collection<ClothingSlot> slots) {
            Objects.requireNonNull(slots, "slots");

            LinkedHashSet<ClothingSlot> ordered = new LinkedHashSet<>();
            for (ClothingSlot slot : ClothingSlot.values()) {
                if (slots.contains(slot)) {
                    ordered.add(slot);
                }
            }

            if (ordered.isEmpty()) {
                throw new IllegalArgumentException("At least one clothing slot is required.");
            }

            this.allowedSlots = new ArrayList<>(ordered);
            return this;
        }

        public Builder itemFilter(Predicate<WardrobeItem> itemFilter) {
            this.itemFilter = Objects.requireNonNull(itemFilter, "itemFilter");
            return this;
        }

        public Builder confirmLabel(String confirmLabel) {
            this.confirmLabel =
                    confirmLabel == null || confirmLabel.isBlank() ? null : confirmLabel;
            return this;
        }

        public Builder onConfirm(WardrobeConfirmHandler confirmHandler) {
            this.confirmHandler = confirmHandler;
            return this;
        }

        public Builder previewCamera(boolean previewCamera) {
            this.previewCamera = previewCamera;
            return this;
        }

        public WardrobeOptions build() {
            return new WardrobeOptions(this);
        }
    }
}
