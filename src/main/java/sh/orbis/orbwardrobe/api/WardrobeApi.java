package sh.orbis.orbwardrobe.api;

import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.protocol.PlayerSkin;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;

import sh.orbis.orbwardrobe.catalog.WardrobeCatalog;
import sh.orbis.orbwardrobe.render.ClothingThumbnailService;

public interface WardrobeApi {
    WardrobeCatalog getCatalog();

    ClothingThumbnailService getThumbnails();

    PlayerSkin getAppearance(Ref<EntityStore> ref, Store<EntityStore> store);

    boolean previewAppearance(Ref<EntityStore> ref, Store<EntityStore> store, PlayerSkin skin);

    boolean setAppearance(Ref<EntityStore> ref, Store<EntityStore> store, PlayerSkin skin);

    boolean openWardrobe(Ref<EntityStore> ref, Store<EntityStore> store, WardrobeOptions options);

    default boolean openWardrobe(Ref<EntityStore> ref, Store<EntityStore> store) {
        return openWardrobe(ref, store, WardrobeOptions.defaults());
    }

    AutoCloseable onSkinApplied(SkinAppliedListener listener);
}
