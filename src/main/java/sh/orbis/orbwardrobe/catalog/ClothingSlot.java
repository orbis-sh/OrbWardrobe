package sh.orbis.orbwardrobe.catalog;

import com.hypixel.hytale.protocol.PlayerSkin;
import com.hypixel.hytale.server.core.cosmetics.CosmeticType;

public enum ClothingSlot {
    UNDERTOP("Tops", "undertops", CosmeticType.UNDERTOPS, 28f, 16f),
    OVERTOP("Outer", "overtops", CosmeticType.OVERTOPS, 28f, 16f),
    PANTS("Pants", "pants", CosmeticType.PANTS, 26f, 14f),
    OVERPANTS("Socks", "overpants", CosmeticType.OVERPANTS, 26f, 14f),
    SHOES("Shoes", "shoes", CosmeticType.SHOES, 32f, 20f),
    HEAD("Hats", "head", CosmeticType.HEAD_ACCESSORY, 28f, 16f),
    FACE("Face", "face", CosmeticType.FACE_ACCESSORY, 22f, 12f),
    EARS("Ears", "ears", CosmeticType.EAR_ACCESSORY, 36f, 14f),
    GLOVES("Gloves", "gloves", CosmeticType.GLOVES, 30f, 18f),
    CAPE("Capes", "capes", CosmeticType.CAPES, 152f, 16f);

    private final String label;
    private final String key;
    private final CosmeticType cosmeticType;
    private final float previewYawDegrees;
    private final float previewPitchDegrees;

    ClothingSlot(
            String label,
            String key,
            CosmeticType cosmeticType,
            float previewYawDegrees,
            float previewPitchDegrees) {
        this.label = label;
        this.key = key;
        this.cosmeticType = cosmeticType;
        this.previewYawDegrees = previewYawDegrees;
        this.previewPitchDegrees = previewPitchDegrees;
    }

    public String label() {
        return label;
    }

    public String key() {
        return key;
    }

    public CosmeticType cosmeticType() {
        return cosmeticType;
    }

    public float previewYawDegrees() {
        return previewYawDegrees;
    }

    public float previewPitchDegrees() {
        return previewPitchDegrees;
    }

    public String get(PlayerSkin skin) {
        if (skin == null) return null;
        return switch (this) {
            case UNDERTOP -> skin.undertop;
            case OVERTOP -> skin.overtop;
            case PANTS -> skin.pants;
            case OVERPANTS -> skin.overpants;
            case SHOES -> skin.shoes;
            case HEAD -> skin.headAccessory;
            case FACE -> skin.faceAccessory;
            case EARS -> skin.earAccessory;
            case GLOVES -> skin.gloves;
            case CAPE -> skin.cape;
        };
    }

    public PlayerSkin with(PlayerSkin original, String value) {
        PlayerSkin copy = original == null ? new PlayerSkin() : original.clone();
        switch (this) {
            case UNDERTOP -> copy.undertop = value;
            case OVERTOP -> copy.overtop = value;
            case PANTS -> copy.pants = value;
            case OVERPANTS -> copy.overpants = value;
            case SHOES -> copy.shoes = value;
            case HEAD -> copy.headAccessory = value;
            case FACE -> copy.faceAccessory = value;
            case EARS -> copy.earAccessory = value;
            case GLOVES -> copy.gloves = value;
            case CAPE -> copy.cape = value;
        }
        return copy;
    }

    public static ClothingSlot byKey(String key) {
        if (key == null) return null;
        for (ClothingSlot slot : values()) {
            if (slot.key.equals(key)) return slot;
        }
        return null;
    }
}
