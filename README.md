# OrbWardrobe

Standalone clothing wardrobe, rendered 3D cosmetic thumbnails, and appearance API for Hytale servers.

Works on its own with no Orbis mod dependencies (depends only on `Hytale:CosmeticsModule`), and integrates automatically with mods like `OrbAvatars` via the `onSkinApplied` hook.

## Preview

![OrbWardrobe Preview](https://r2.fivemanage.com/VJdNoSHjH9jhJaSolZqCa/j4x8dLLNsbX4.png)

![OrbWardrobe Clothing Shop](https://r2.fivemanage.com/VJdNoSHjH9jhJaSolZqCa/E0bmiETlQSDc.png)

## Features

- **Cosmetic catalog (`WardrobeCatalog`)** loaded from Hytale's live `CosmeticRegistry` across 10 clothing/accessory slots (`ClothingSlot`): Tops, Outer, Pants, Socks, Shoes, Hats, Face, Ears, Gloves, and Capes.
- **CPU 3D thumbnail renderer (`ClothingThumbnailService`)** that renders, caches on disk (`icon-cache/`), and registers 128×128 PNG icons under `UI/Custom/OrbWardrobe/Icons/`.
- **Standalone wardrobe UI (`WardrobePage`)** supporting both instant auto-save (closets/mirrors) and draft + confirm mode (clothing stores/vendors) with automatic revert on cancel or `Esc`.
- **Front-facing preview camera (`WardrobeCamera`)** that detaches and frames the player while browsing and resets cleanly on close/dismiss.
- **Reusable panel controller (`WardrobePanel`)** so other UIs (such as `OrbAvatars`'s `AvatarSelectPage`) can embed the same wardrobe grid without duplicating code or thumbnails.
- **`/wardrobe` command** to open the full wardrobe directly in-game.

## Depending on OrbWardrobe

Add `Orbis:OrbWardrobe` to your mod's `manifest.json`:

```json
"Dependencies": {
  "Orbis:OrbWardrobe": "*"
}
```

And in `pom.xml`:

```xml
<dependency>
  <groupId>sh.orbis</groupId>
  <artifactId>OrbWardrobe</artifactId>
  <version>0.1.0-SNAPSHOT</version>
  <scope>system</scope>
  <systemPath>${project.basedir}/../OrbWardrobe/target/OrbWardrobe-0.1.0-SNAPSHOT.jar</systemPath>
</dependency>
```

## API Usage

Obtain the API from `OrbWardrobePlugin.instance.getApi()`. All player-state calls (`getAppearance`, `setAppearance`, `openWardrobe`) must run on the player's world thread.

### 1. Open the default wardrobe (auto-save)

```java
WardrobeApi wardrobe = OrbWardrobePlugin.instance.getApi();
wardrobe.openWardrobe(ref, store);
```

### 2. Clothing store / vendor (draft mode + payment confirmation)

Setting `confirmLabel(...)` or `onConfirm(...)` enables **draft mode**: clicking items only previews them on the player. Pressing `Esc` or **Cancel** automatically reverts to `originalSkin`. Clicking the confirm button runs your handler before saving.

```java
WardrobeApi wardrobe = OrbWardrobePlugin.instance.getApi();

WardrobeOptions tailorShop =
        WardrobeOptions.builder()
                .title("TAILOR SHOP")
                .allowedSlots(
                        Set.of(
                                ClothingSlot.UNDERTOP,
                                ClothingSlot.OVERTOP,
                                ClothingSlot.PANTS,
                                ClothingSlot.SHOES))
                .itemFilter(item -> shopPrices.containsKey(item.id()))
                .confirmLabel("BUY OUTFIT")
                .previewCamera(true)
                .onConfirm((playerRef, playerStore, before, after) -> {
                    int cost = calculateCost(before, after);
                    if (cost > 0 && !economy.withdraw(playerRef, playerStore, cost)) {
                        return ConfirmResult.reject("You need " + cost + " coins.");
                    }
                    return ConfirmResult.accept();
                })
                .build();

wardrobe.openWardrobe(ref, store, tailorShop);
```

### 3. Personal closet (owned items only, auto-save)

```java
Set<String> owned = getOwnedCosmeticIds(playerRef.getUuid());

wardrobe.openWardrobe(
        ref,
        store,
        WardrobeOptions.builder()
                .title("MY CLOSET")
                .itemFilter(item -> owned.contains(item.id()))
                .previewCamera(true)
                .build());
```

### 4. Read or update appearance from code

```java
WardrobeApi wardrobe = OrbWardrobePlugin.instance.getApi();

PlayerSkin current = wardrobe.getAppearance(ref, store);
PlayerSkin updated = ClothingSlot.OVERTOP.with(current, "PlainHoodie.Red");

wardrobe.setAppearance(ref, store, updated);
```

`setAppearance(...)` validates the skin with `CosmeticsModule.createModel(skin)`, updates `PlayerSkinComponent` (marked network-outdated) and `ModelComponent`, marks the player for save, and notifies registered `SkinAppliedListener`s.

### 5. Listen for saved skin changes (for avatar/persistence mods)

```java
AutoCloseable registration =
        OrbWardrobePlugin.instance
                .getApi()
                .onSkinApplied((ref, store, skin) -> saveAppearanceToCustomStore(ref, store, skin));

// On plugin shutdown:
registration.close();
```

### 6. Inspect the catalog

```java
WardrobeCatalog catalog = wardrobe.getCatalog();

for (WardrobeItem hat : catalog.items(ClothingSlot.HEAD)) {
    String id = hat.id();
    String name = hat.displayName();
}
```

## `WardrobeOptions` Reference

| Option | Default | Description |
| --- | --- | --- |
| `title(String)` | `"WARDROBE"` | Header title displayed at the top of the panel. |
| `allowedSlots(Collection<ClothingSlot>)` | All 10 slots | Restricts visible category tabs (preserves `ClothingSlot` order). |
| `itemFilter(Predicate<WardrobeItem>)` | All items | Filters which items appear in each category (e.g. store stock or unlocked items). |
| `confirmLabel(String)` | `null` | Label for the confirm button. Setting this (or `onConfirm`) enables draft mode with Cancel/Confirm and revert-on-dismiss. |
| `onConfirm(WardrobeConfirmHandler)` | `null` | Runs when the player confirms in draft mode. Return `ConfirmResult.accept()` or `ConfirmResult.reject("reason")`. |
| `previewCamera(boolean)` | `true` | Positions a front-facing camera in front of the player while open and resets it on close/dismiss. |

## Build

Requires Java 25, Maven, and the installed server at `../../Server/HytaleServer.jar`.

```sh
make test    # Run tests
make build   # Test, package, and copy the JAR to ../../mods/
make format  # Format Java sources with google-java-format --aosp
make clean   # Clean target/
```

Stop the server before installing, then install `OrbWardrobe` before any mods that depend on it (such as `OrbAvatars`).

## Layout

```text
src/main/java/sh/orbis/orbwardrobe/
  OrbWardrobePlugin.java              Plugin entrypoint and startup thumbnail generation
  WardrobeService.java                WardrobeApi implementation
  api/
    WardrobeApi.java                  Public API interface
    WardrobeOptions.java              Builder for standalone wardrobe/shop sessions
    WardrobeConfirmHandler.java       Confirm callback for draft/store mode
    ConfirmResult.java                Accept/reject result with optional error message
    SkinAppliedListener.java          Hook notified when a skin is persisted
  catalog/
    ClothingSlot.java                 Supported wearable slots and PlayerSkin accessors
    WardrobeCatalog.java              Structured view of Hytale's CosmeticRegistry
  render/
    BlockyModel.java                  .blockymodel parser and skeleton solver
    BlockyModelRenderer.java          2x supersampled CPU orthographic renderer
    GradientTinter.java               Greyscale LUT gradient tinting
    ClothingThumbnailService.java     Disk-cached CommonAsset thumbnail generator
  ui/
    WardrobePanel.java                Reusable panel controller (tabs, grid, styles, colors)
    WardrobePage.java                 Standalone dismissible wardrobe/shop page
    WardrobeCamera.java               Front-facing player preview camera + HUD toggle
  command/
    WardrobeCommand.java              /wardrobe command
src/main/resources/
  manifest.json
  Common/UI/Custom/Wardrobe/
    WardrobePage.ui                   Standalone wardrobe/shop layout
    WardrobeTile.ui                   Shared item thumbnail tile
    WardrobeStyleTile.ui              Variant style thumbnail tile
    WardrobeTab.ui                    Category tab button
```
