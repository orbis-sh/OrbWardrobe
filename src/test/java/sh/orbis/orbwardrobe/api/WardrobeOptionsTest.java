package sh.orbis.orbwardrobe.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import sh.orbis.orbwardrobe.catalog.ClothingSlot;

import java.util.List;
import java.util.Set;

class WardrobeOptionsTest {
    @Test
    void defaultsAllowAllSlotsInAutoSaveMode() {
        WardrobeOptions options = WardrobeOptions.defaults();

        assertEquals("WARDROBE", options.title());
        assertEquals(List.of(ClothingSlot.values()), options.allowedSlots());
        assertFalse(options.isDraftMode());
        assertTrue(options.previewCamera());
    }

    @Test
    void builderPreservesEnumOrderAndEnablesDraftModeWithConfirm() {
        WardrobeOptions options =
                WardrobeOptions.builder()
                        .title("HATTER")
                        .allowedSlots(Set.of(ClothingSlot.CAPE, ClothingSlot.HEAD))
                        .confirmLabel("BUY")
                        .onConfirm((ref, store, before, after) -> ConfirmResult.accept())
                        .previewCamera(false)
                        .build();

        assertEquals("HATTER", options.title());
        assertEquals(List.of(ClothingSlot.HEAD, ClothingSlot.CAPE), options.allowedSlots());
        assertTrue(options.isDraftMode());
        assertEquals("BUY", options.confirmLabel());
        assertFalse(options.previewCamera());
    }

    @Test
    void emptyAllowedSlotsIsRejected() {
        assertThrows(
                IllegalArgumentException.class,
                () -> WardrobeOptions.builder().allowedSlots(Set.of()));
    }
}
