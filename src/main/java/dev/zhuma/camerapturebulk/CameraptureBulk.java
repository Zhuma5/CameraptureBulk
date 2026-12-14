package dev.zhuma.camerapturebulk;

import com.mojang.blaze3d.platform.InputConstants;
import dev.zhuma.camerapturebulk.compat.CameraTooltip;
import dev.zhuma.camerapturebulk.gui.BulkImportScreen;
import dev.zhuma.camerapturebulk.gui.ConfigScreen;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Player;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Client entrypoint: keybind, tick loop, tooltip hint and the /bulkimport shortcut.
 *
 * <p>Everything here is defensive on purpose. A background utility mod should never be able to
 * take the game down with it, so each optional hook is wrapped and failures are only logged.</p>
 */
public final class CameraptureBulk implements ClientModInitializer {
    public static final String MOD_ID = "camerapturebulk";
    public static final Logger LOG = LoggerFactory.getLogger("CameraptureBulk");

    private static KeyMapping openKey;
    /** -1 idle, 0 open now, >0 ticks left before trying. */
    private static int openDelay = -1;

    @Override
    public void onInitializeClient() {
        try {
            CameraptureBridge.detect();
            BulkImportManager.get().init(BulkConfig.load());
        } catch (Throwable t) {
            LOG.error("Could not load the configuration", t);
        }

        try {
            KeyMapping.Category category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));
            openKey = KeyBindingHelper.registerKeyBinding(new KeyMapping(
                    "key." + MOD_ID + ".open",
                    InputConstants.Type.KEYSYM,
                    GLFW.GLFW_KEY_N,
                    category));
        } catch (Throwable t) {
            LOG.error("Could not register the keybind", t);
        }

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            try {
                tick(client);
            } catch (Throwable t) {
                LOG.error("Keybind tick failed", t);
            }
            try {
                BulkImportManager.get().tick();
            } catch (Throwable t) {
                LOG.error("Import tick failed, stopping the run", t);
                BulkImportManager.get().stop(Component.translatable("msg.camerapturebulk.crashed"), true);
            }
        });

        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            try {
                BulkImportManager.get().onDisconnect();
            } catch (Throwable ignored) {
            }
        });

        try {
            ItemTooltipCallback.EVENT.register((stack, context, type, lines) -> {
                try {
                    CameraTooltip.append(stack, lines);
                } catch (Throwable ignored) {
                }
            });
        } catch (Throwable t) {
            LOG.error("Could not register the camera tooltip hint", t);
        }

        try {
            ClientCommandRegistrationCallback.EVENT.register((dispatcher, registries) ->
                    dispatcher.register(ClientCommandManager.literal("bulkimport")
                            .executes(context -> {
                                Minecraft.getInstance().execute(CameraptureBulk::openScreen);
                                return 1;
                            })
                            .then(ClientCommandManager.literal("config").executes(context -> {
                                Minecraft.getInstance().execute(CameraptureBulk::openSettings);
                                return 1;
                            }))));
        } catch (Throwable t) {
            LOG.error("Could not register /bulkimport", t);
        }
    }

    private static void tick(Minecraft client) {
        if (openKey == null) {
            return;
        }

        while (openKey.consumeClick()) {
            openDelay = 1;
        }

        if (openDelay < 0) {
            return;
        }
        if (openDelay > 0) {
            openDelay--;
            return;
        }
        openDelay = -1;
        attemptOpen(client);
    }

    private static void attemptOpen(Minecraft client) {
        BulkConfig config = BulkImportManager.get().config();
        if (config == null) {
            openScreen();
            return;
        }

        if (config.requireCameraToOpen) {
            Player player = client.player;
            if (player == null || !CameraptureBridge.holdsCamera(player)) {
                if (player != null) {
                    player.displayClientMessage(Component.translatable("msg.camerapturebulk.open.camera"), true);
                }
                return;
            }
        }

        // Another mod may have claimed the screen in the tick we waited. Let it have it.
        if (config.collisionGuard && (client.screen != null || client.getOverlay() != null)) {
            return;
        }

        openScreen();
    }

    /** Opens the import screen. Safe to call from anywhere on the client thread. */
    public static void openScreen() {
        Minecraft client = Minecraft.getInstance();
        if (client == null) {
            return;
        }
        try {
            client.setScreen(new BulkImportScreen());
        } catch (Throwable t) {
            LOG.error("Could not open the import screen", t);
        }
    }

    private static void openSettings() {
        Minecraft client = Minecraft.getInstance();
        if (client == null) {
            return;
        }
        try {
            client.setScreen(new ConfigScreen(client.screen));
        } catch (Throwable t) {
            LOG.error("Could not open the settings screen", t);
        }
    }

    public static KeyMapping openKey() {
        return openKey;
    }
}
