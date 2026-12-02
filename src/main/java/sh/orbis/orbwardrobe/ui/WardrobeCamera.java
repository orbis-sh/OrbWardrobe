package sh.orbis.orbwardrobe.ui;

import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.protocol.AttachedToType;
import com.hypixel.hytale.protocol.ClientCameraView;
import com.hypixel.hytale.protocol.Direction;
import com.hypixel.hytale.protocol.Position;
import com.hypixel.hytale.protocol.PositionDistanceOffsetType;
import com.hypixel.hytale.protocol.PositionType;
import com.hypixel.hytale.protocol.RotationType;
import com.hypixel.hytale.protocol.ServerCameraSettings;
import com.hypixel.hytale.protocol.packets.camera.SetServerCamera;
import com.hypixel.hytale.server.core.entity.entities.Player;
import com.hypixel.hytale.server.core.entity.entities.player.CameraManager;
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;

import org.joml.Vector2f;
import org.joml.Vector3d;
import org.joml.Vector3f;

import java.util.Set;

public final class WardrobeCamera {
    private static final double FORWARD_DISTANCE = 2.6;
    private static final double CAMERA_HEIGHT = 1.35;
    private static final float CAMERA_PITCH = -0.08f;

    private WardrobeCamera() {}

    public static void apply(Ref<EntityStore> ref, Store<EntityStore> store) {
        PlayerRef playerRef = store.getComponent(ref, PlayerRef.getComponentType());
        TransformComponent transform =
                store.getComponent(ref, TransformComponent.getComponentType());
        if (playerRef == null || transform == null) return;

        Vector3d pos = transform.getPosition();
        float playerYaw = transform.getRotation().yaw();

        double forwardX = -Math.sin(playerYaw);
        double forwardZ = -Math.cos(playerYaw);
        float lookBackYaw = (float) (playerYaw + Math.PI);

        ServerCameraSettings settings = new ServerCameraSettings();
        settings.isFirstPerson = false;
        settings.hideHeldItem = true;
        settings.displayReticle = false;
        settings.attachedToType = AttachedToType.None;
        settings.positionDistanceOffsetType = PositionDistanceOffsetType.None;
        settings.positionType = PositionType.Custom;
        settings.position =
                new Position(
                        pos.x + forwardX * FORWARD_DISTANCE,
                        pos.y + CAMERA_HEIGHT,
                        pos.z + forwardZ * FORWARD_DISTANCE);
        settings.rotationType = RotationType.Custom;
        settings.rotation = new Direction(lookBackYaw, CAMERA_PITCH, 0f);
        settings.lookMultiplier = new Vector2f(0f, 0f);
        settings.movementMultiplier = new Vector3f(0f, 0f, 0f);

        playerRef
                .getPacketHandler()
                .writeNoCache(new SetServerCamera(ClientCameraView.Custom, true, settings));

        Player player = store.getComponent(ref, Player.getComponentType());
        if (player != null) {
            player.getHudManager().setVisibleHudComponents(playerRef, Set.of());
        }
    }

    public static void reset(Ref<EntityStore> ref, Store<EntityStore> store) {
        PlayerRef playerRef = store.getComponent(ref, PlayerRef.getComponentType());
        if (playerRef == null) return;

        CameraManager cameraManager = store.getComponent(ref, CameraManager.getComponentType());
        if (cameraManager != null) {
            cameraManager.resetCamera(playerRef);
        } else {
            playerRef
                    .getPacketHandler()
                    .writeNoCache(new SetServerCamera(ClientCameraView.Custom, false, null));
        }

        Player player = store.getComponent(ref, Player.getComponentType());
        if (player != null) {
            player.getHudManager().resetVisibleHudComponents(playerRef);
        }
    }
}
