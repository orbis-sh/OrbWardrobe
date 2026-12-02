package sh.orbis.orbwardrobe;

import com.hypixel.hytale.server.core.cosmetics.CosmeticsModule;
import com.hypixel.hytale.server.core.plugin.JavaPlugin;
import com.hypixel.hytale.server.core.plugin.JavaPluginInit;

import sh.orbis.orbwardrobe.api.WardrobeApi;
import sh.orbis.orbwardrobe.catalog.WardrobeCatalog;
import sh.orbis.orbwardrobe.command.WardrobeCommand;

import java.nio.file.Path;

public final class OrbWardrobePlugin extends JavaPlugin {
    public static OrbWardrobePlugin instance;

    private final WardrobeService wardrobeService = new WardrobeService();

    public OrbWardrobePlugin(JavaPluginInit init) {
        super(init);
        instance = this;
    }

    public WardrobeApi getApi() {
        return wardrobeService;
    }

    @Override
    protected void setup() {
        getCommandRegistry().registerCommand(new WardrobeCommand());
    }

    @Override
    protected void start() {
        initializeThumbnails();
        getLogger().atInfo().log("OrbWardrobe %s started", getManifest().getVersion());
    }

    private void initializeThumbnails() {
        CosmeticsModule cosmetics = CosmeticsModule.get();
        if (cosmetics == null || cosmetics.getRegistry() == null) {
            getLogger().atWarning().log("CosmeticsModule unavailable; wardrobe thumbnails skipped");
            return;
        }

        try {
            WardrobeCatalog catalog = WardrobeCatalog.fromRegistry(cosmetics.getRegistry());
            wardrobeService.setCatalog(catalog);

            Path cacheDir = getDataDirectory().resolve("icon-cache");
            var summary =
                    wardrobeService
                            .getThumbnails()
                            .generateAndRegister(catalog, cacheDir, getIdentifier().toString());

            getLogger()
                    .atInfo()
                    .log(
                            "Wardrobe thumbnails ready: %d/%d icons (%d rendered, %d cached, %d"
                                    + " failed) in %dms",
                            wardrobeService.getThumbnails().count(),
                            summary.total(),
                            summary.rendered(),
                            summary.cached(),
                            summary.failed(),
                            summary.elapsedMillis());
        } catch (RuntimeException error) {
            getLogger()
                    .atWarning()
                    .withCause(error)
                    .log(
                            "Failed to generate wardrobe thumbnails; wardrobe will fall back to"
                                    + " text tiles");
        }
    }
}
