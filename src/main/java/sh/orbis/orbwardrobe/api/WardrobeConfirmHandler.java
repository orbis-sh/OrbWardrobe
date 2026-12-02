package sh.orbis.orbwardrobe.api;

import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.protocol.PlayerSkin;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;

@FunctionalInterface
public interface WardrobeConfirmHandler {
    ConfirmResult onConfirm(
            Ref<EntityStore> ref,
            Store<EntityStore> store,
            PlayerSkin originalSkin,
            PlayerSkin nextSkin);
}
