# OrbWardrobe

Standalone clothing wardrobe, 3D cosmetic thumbnail renderer, and appearance API for Hytale servers.

Depends only on `Hytale:CosmeticsModule`, so it works on its own or alongside mods like `OrbAvatars`.

## Preview

![OrbWardrobe Preview](https://r2.fivemanage.com/VJdNoSHjH9jhJaSolZqCa/j4x8dLLNsbX4.png)

![OrbWardrobe Clothing Shop](https://r2.fivemanage.com/VJdNoSHjH9jhJaSolZqCa/E0bmiETlQSDc.png)

## What's included

- Loads clothing and accessories from Hytale's live `CosmeticRegistry` across 10 slots (tops, outer, pants, socks, shoes, hats, face, ears, gloves, capes).
- Renders 128x128 3D thumbnails for every item and style variant on startup, cached on disk under `icon-cache/` and registered under `UI/Custom/OrbWardrobe/Icons/`.
- Standalone wardrobe UI (`/wardrobe`) supporting auto-save mode (closets/mirrors) and draft + confirm mode (clothing shops) with automatic revert on cancel or `Esc`.
- Front-facing preview camera (`WardrobeCamera`) that frames the player while browsing and resets on close.
- Reusable `WardrobePanel` controller so other pages can embed the same wardrobe grid.

## Depending on OrbWardrobe

`manifest.json`:

```json
"Dependencies": {
  "Orbis:OrbWardrobe": "*"
}
```

`pom.xml`:

```xml
<dependency>
  <groupId>sh.orbis</groupId>
  <artifactId>OrbWardrobe</artifactId>
  <version>0.1.0-SNAPSHOT</version>
  <scope>system</scope>
  <systemPath>${project.basedir}/../OrbWardrobe/target/OrbWardrobe-0.1.0-SNAPSHOT.jar</systemPath>
</dependency>
```

## API usage

Get the API via `OrbWardrobePlugin.instance.getApi()`. Player calls (`getAppearance`, `previewAppearance`, `setAppearance`, `openWardrobe`) must run on the player's world thread.

### Open the default wardrobe (auto-save)

```java
WardrobeApi wardrobe = OrbWardrobePlugin.instance.getApi();
wardrobe.openWardrobe(ref, store);
```

### Clothing shop (draft mode + confirm callback)

Setting `confirmLabel` or `onConfirm` puts the page in draft mode: clicking items only previews them, pressing `Esc` or Cancel reverts to `originalSkin`, and confirming runs your callback before saving.

```java
WardrobeApi wardrobe = OrbWardrobePlugin.instance.getApi();

WardrobeOptions shop =
        WardrobeOptions.builder()
                .title("CLOTHING SHOP")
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

wardrobe.openWardrobe(ref, store, shop);
```

### Personal closet (filtered, auto-save)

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

### Read or update appearance from code

```java
WardrobeApi wardrobe = OrbWardrobePlugin.instance.getApi();

PlayerSkin current = wardrobe.getAppearance(ref, store);
PlayerSkin updated = ClothingSlot.OVERTOP.with(current, "PlainHoodie.Red");

wardrobe.setAppearance(ref, store, updated);
```

### Sync with another persistence mod

```java
AutoCloseable handle =
        OrbWardrobePlugin.instance
                .getApi()
                .onSkinApplied((ref, store, skin) -> saveAppearance(ref, store, skin));

// on shutdown
handle.close();
```

## `WardrobeOptions`

| Option | Default | Notes |
| --- | --- | --- |
| `title(String)` | `"WARDROBE"` | Panel header title |
| `allowedSlots(Collection<ClothingSlot>)` | All 10 slots | Restricts visible category tabs |
| `itemFilter(Predicate<WardrobeItem>)` | All items | Filter items per shop or unlocked list |
| `confirmLabel(String)` | `null` | Enables draft mode with Cancel/Confirm buttons |
| `onConfirm(WardrobeConfirmHandler)` | `null` | Return `ConfirmResult.accept()` or `ConfirmResult.reject("reason")` |
| `previewCamera(boolean)` | `true` | Front-facing camera around the player while open |

## Build

Requires Java 25, Maven, and `../../Server/HytaleServer.jar`.

```sh
make test    # run tests
make build   # test, package, and copy JAR to ../../mods/
make format  # format with google-java-format --aosp
```
