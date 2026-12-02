package sh.orbis.orbwardrobe;

import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.logger.HytaleLogger;
import com.hypixel.hytale.protocol.PlayerSkin;
import com.hypixel.hytale.server.core.asset.type.model.config.Model;
import com.hypixel.hytale.server.core.cosmetics.CosmeticsModule;
import com.hypixel.hytale.server.core.entity.entities.Player;
import com.hypixel.hytale.server.core.modules.entity.component.ModelComponent;
import com.hypixel.hytale.server.core.modules.entity.player.PlayerSkinComponent;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;

import sh.orbis.orbwardrobe.api.SkinAppliedListener;
import sh.orbis.orbwardrobe.api.WardrobeApi;
import sh.orbis.orbwardrobe.api.WardrobeOptions;
import sh.orbis.orbwardrobe.catalog.WardrobeCatalog;
import sh.orbis.orbwardrobe.render.ClothingThumbnailService;
import sh.orbis.orbwardrobe.ui.WardrobePage;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;

public final class WardrobeService implements WardrobeApi {
    private static final HytaleLogger LOGGER = HytaleLogger.forEnclosingClass();

    private final ClothingThumbnailService thumbnails = new ClothingThumbnailService();
    private final List<SkinAppliedListener> listeners = new CopyOnWriteArrayList<>();
    private volatile WardrobeCatalog catalog = WardrobeCatalog.empty();

    void setCatalog(WardrobeCatalog catalog) {
        this.catalog = catalog == null ? WardrobeCatalog.empty() : catalog;
    }

    @Override
    public WardrobeCatalog getCatalog() {
        return catalog;
    }

    @Override
    public ClothingThumbnailService getThumbnails() {
        return thumbnails;
    }

    @Override
    public PlayerSkin getAppearance(Ref<EntityStore> ref, Store<EntityStore> store) {
        store.assertThread();

        PlayerSkinComponent skinComponent =
                store.getComponent(ref, PlayerSkinComponent.getComponentType());
        if (skinComponent == null || skinComponent.getPlayerSkin() == null) {
            return null;
        }

        return skinComponent.getPlayerSkin().clone();
    }

    @Override
    public boolean previewAppearance(
            Ref<EntityStore> ref, Store<EntityStore> store, PlayerSkin skin) {
        return applySkinInternal(ref, store, skin, false);
    }

    @Override
    public boolean setAppearance(Ref<EntityStore> ref, Store<EntityStore> store, PlayerSkin skin) {
        return applySkinInternal(ref, store, skin, true);
    }

    @Override
    public boolean openWardrobe(
            Ref<EntityStore> ref, Store<EntityStore> store, WardrobeOptions options) {
        store.assertThread();

        if (!ref.isValid()) return false;

        PlayerRef playerRef = store.getComponent(ref, PlayerRef.getComponentType());
        Player player = store.getComponent(ref, Player.getComponentType());
        if (playerRef == null || player == null) return false;

        WardrobePage page = new WardrobePage(playerRef, this, options);
        player.getPageManager().openCustomPage(ref, store, page);
        return true;
    }

    @Override
    public AutoCloseable onSkinApplied(SkinAppliedListener listener) {
        Objects.requireNonNull(listener, "listener");
        listeners.add(listener);
        return () -> listeners.remove(listener);
    }

    private boolean applySkinInternal(
            Ref<EntityStore> ref, Store<EntityStore> store, PlayerSkin skin, boolean persist) {
        if (skin == null || !ref.isValid()) return false;

        try {
            store.assertThread();

            CosmeticsModule cosmetics = CosmeticsModule.get();
            if (cosmetics == null) return false;

            Model model = cosmetics.createModel(skin);
            if (model == null) return false;

            PlayerSkin copy = skin.clone();
            PlayerSkinComponent skinComponent = new PlayerSkinComponent(copy);
            skinComponent.setNetworkOutdated();

            store.putComponent(ref, PlayerSkinComponent.getComponentType(), skinComponent);
            store.putComponent(ref, ModelComponent.getComponentType(), new ModelComponent(model));

            if (persist) {
                Player player = store.getComponent(ref, Player.getComponentType());
                if (player != null) {
                    player.markNeedsSave();
                }

                for (SkinAppliedListener listener : listeners) {
                    try {
                        listener.onSkinApplied(ref, store, copy.clone());
                    } catch (RuntimeException error) {
                        LOGGER.atWarning().withCause(error).log("Wardrobe skin listener failed");
                    }
                }
            }

            return true;
        } catch (RuntimeException error) {
            LOGGER.atWarning().withCause(error).log("Failed to apply wardrobe appearance");
            return false;
        }
    }
}
