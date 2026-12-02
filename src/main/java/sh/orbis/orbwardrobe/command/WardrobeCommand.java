package sh.orbis.orbwardrobe.command;

import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.server.core.command.system.CommandContext;
import com.hypixel.hytale.server.core.command.system.basecommands.AbstractPlayerCommand;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;

import sh.orbis.orbwardrobe.OrbWardrobePlugin;

public final class WardrobeCommand extends AbstractPlayerCommand {
    public WardrobeCommand() {
        super("wardrobe", "Open the clothing wardrobe.");
        requireNoPermission();
    }

    @Override
    protected void execute(
            CommandContext context,
            Store<EntityStore> store,
            Ref<EntityStore> ref,
            PlayerRef playerRef,
            World world) {
        OrbWardrobePlugin.instance.getApi().openWardrobe(ref, store);
    }
}
