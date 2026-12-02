package sh.orbis.orbwardrobe.ui;

import com.hypixel.hytale.codec.Codec;
import com.hypixel.hytale.codec.KeyedCodec;
import com.hypixel.hytale.codec.builder.BuilderCodec;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.logger.HytaleLogger;
import com.hypixel.hytale.protocol.PlayerSkin;
import com.hypixel.hytale.protocol.packets.interface_.CustomPageLifetime;
import com.hypixel.hytale.protocol.packets.interface_.CustomUIEventBindingType;
import com.hypixel.hytale.server.core.entity.entities.player.pages.InteractiveCustomUIPage;
import com.hypixel.hytale.server.core.ui.builder.EventData;
import com.hypixel.hytale.server.core.ui.builder.UICommandBuilder;
import com.hypixel.hytale.server.core.ui.builder.UIEventBuilder;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;

import sh.orbis.orbwardrobe.WardrobeService;
import sh.orbis.orbwardrobe.api.ConfirmResult;
import sh.orbis.orbwardrobe.api.WardrobeOptions;

public final class WardrobePage extends InteractiveCustomUIPage<WardrobePage.Action> {
    private static final HytaleLogger LOGGER = HytaleLogger.forEnclosingClass();

    private final WardrobeService service;
    private final WardrobeOptions options;
    private final WardrobePanel panel;

    private PlayerSkin originalSkin;
    private PlayerSkin currentSkin;
    private boolean confirmed;
    private boolean cleanedUp;

    public WardrobePage(PlayerRef player, WardrobeService service, WardrobeOptions options) {
        super(player, CustomPageLifetime.CanDismiss, Action.CODEC);
        this.service = service;
        this.options = options == null ? WardrobeOptions.defaults() : options;
        this.panel =
                new WardrobePanel(
                        service.getCatalog(),
                        service.getThumbnails(),
                        this.options.allowedSlots(),
                        this.options.itemFilter());
    }

    @Override
    public void build(
            Ref<EntityStore> ref,
            UICommandBuilder commands,
            UIEventBuilder events,
            Store<EntityStore> store) {
        PlayerSkin liveSkin = service.getAppearance(ref, store);
        originalSkin = liveSkin == null ? new PlayerSkin() : liveSkin.clone();
        currentSkin = originalSkin.clone();

        commands.append("Wardrobe/WardrobePage.ui");
        commands.set("#WardrobeTitle.Text", options.title());
        commands.set("#WardrobeActions.Visible", options.isDraftMode());
        if (options.confirmLabel() != null) {
            commands.set("#WardrobeConfirm.Text", options.confirmLabel());
        }

        bind(events, "#WardrobePanel #CloseButton", "wardrobe:close");
        bind(events, "#WardrobeStyleBtn", "wardrobe:style");
        bind(events, "#WardrobeCancel", "wardrobe:close");
        bind(events, "#WardrobeConfirm", "wardrobe:confirm");

        panel.rebuild(commands, events, currentSkin);

        if (options.previewCamera()) {
            WardrobeCamera.apply(ref, store);
        }
    }

    @Override
    public void handleDataEvent(Ref<EntityStore> ref, Store<EntityStore> store, Action data) {
        if (data.action == null) return;

        UICommandBuilder commands = new UICommandBuilder();
        UIEventBuilder events = new UIEventBuilder();
        boolean dirty = false;

        commands.set("#WardrobeStatus.Visible", false);
        commands.set("#WardrobeStatus.Text", "");

        switch (data.action) {
            case "wardrobe:close" -> {
                cleanup(ref, store);
                close();
                return;
            }

            case "wardrobe:slot" -> {
                if (panel.selectSlot(data.value)) {
                    dirty = true;
                }
            }

            case "wardrobe:none" -> {
                PlayerSkin candidate = panel.skinWithNone(currentSkin);
                if (applyCandidate(ref, store, candidate, commands)) {
                    dirty = true;
                }
            }

            case "wardrobe:item" -> {
                int idx = parseIndex(data.value);
                PlayerSkin candidate = panel.skinWithItem(currentSkin, idx);
                if (candidate != null && applyCandidate(ref, store, candidate, commands)) {
                    dirty = true;
                }
            }

            case "wardrobe:style" -> {
                PlayerSkin candidate = panel.skinWithNextStyle(currentSkin);
                if (candidate != null && applyCandidate(ref, store, candidate, commands)) {
                    dirty = true;
                }
            }

            case "wardrobe:color" -> {
                int idx = parseIndex(data.value);
                PlayerSkin candidate = panel.skinWithColor(currentSkin, idx);
                if (candidate != null && applyCandidate(ref, store, candidate, commands)) {
                    dirty = true;
                }
            }

            case "wardrobe:confirm" -> {
                if (!options.isDraftMode()) return;

                if (options.confirmHandler() != null) {
                    ConfirmResult result;
                    try {
                        result =
                                options.confirmHandler()
                                        .onConfirm(
                                                ref,
                                                store,
                                                originalSkin.clone(),
                                                currentSkin.clone());
                    } catch (RuntimeException error) {
                        LOGGER.atWarning().withCause(error).log(
                                "Wardrobe confirm handler failed for %s", playerRef.getUuid());
                        showStatus(commands, "Couldn't confirm changes.");
                        break;
                    }

                    if (result == null || !result.allowed()) {
                        String msg =
                                result != null
                                                && result.errorMessage() != null
                                                && !result.errorMessage().isBlank()
                                        ? result.errorMessage()
                                        : "Couldn't confirm changes.";
                        showStatus(commands, msg);
                        break;
                    }
                }

                if (!service.setAppearance(ref, store, currentSkin)) {
                    showStatus(commands, "Couldn't save that appearance.");
                    break;
                }

                confirmed = true;
                cleanup(ref, store);
                close();
                return;
            }

            default -> {
                return;
            }
        }

        if (dirty) {
            panel.rebuild(commands, events, currentSkin);
            sendUpdate(commands, events, false);
        } else {
            sendUpdate(commands);
        }
    }

    @Override
    public void onDismiss(Ref<EntityStore> ref, Store<EntityStore> store) {
        cleanup(ref, store);
    }

    private boolean applyCandidate(
            Ref<EntityStore> ref,
            Store<EntityStore> store,
            PlayerSkin candidate,
            UICommandBuilder commands) {
        boolean applied =
                options.isDraftMode()
                        ? service.previewAppearance(ref, store, candidate)
                        : service.setAppearance(ref, store, candidate);

        if (!applied) {
            showStatus(commands, "Couldn't apply that item.");
            return false;
        }

        currentSkin = candidate;
        return true;
    }

    private void cleanup(Ref<EntityStore> ref, Store<EntityStore> store) {
        if (cleanedUp) return;
        cleanedUp = true;

        if (options.isDraftMode() && !confirmed && originalSkin != null) {
            service.previewAppearance(ref, store, originalSkin);
        }

        if (options.previewCamera()) {
            WardrobeCamera.reset(ref, store);
        }
    }

    private static void showStatus(UICommandBuilder commands, String text) {
        commands.set("#WardrobeStatus.Visible", true);
        commands.set("#WardrobeStatus.Text", text);
    }

    private static void bind(UIEventBuilder events, String selector, String action) {
        events.addEventBinding(
                CustomUIEventBindingType.Activating,
                selector,
                EventData.of("Action", action),
                false);
    }

    private static int parseIndex(String value) {
        if (value == null) return -1;
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException ignored) {
            return -1;
        }
    }

    public static final class Action {
        public static final BuilderCodec<Action> CODEC =
                BuilderCodec.builder(Action.class, Action::new)
                        .append(
                                new KeyedCodec<>("Action", Codec.STRING),
                                (d, v) -> d.action = v,
                                d -> d.action)
                        .add()
                        .append(
                                new KeyedCodec<>("Value", Codec.STRING),
                                (d, v) -> d.value = v,
                                d -> d.value)
                        .add()
                        .build();

        private String action;
        private String value;
    }
}
