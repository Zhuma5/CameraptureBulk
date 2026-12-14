package dev.zhuma.camerapturebulk;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Path;

/**
 * Thin compatibility layer around Camerapture.
 *
 * <p>Camerapture is an intermediary-mapped mod, so instead of compiling against it (which would
 * pull intermediary class names into this project) and instead of shipping mixins (which would
 * break the moment Camerapture changes a method), we look up the two members we actually need:</p>
 *
 * <ul>
 *     <li>{@code PictureTaker#tryUploadFile(Path)} — hands one file to Camerapture's own pipeline,
 *     so the image is encoded, chunked and sent exactly like a normal import;</li>
 *     <li>{@code PictureTaker#picture} — non-null while Camerapture is busy reading/compressing/
 *     sending. We wait for it to become null before starting the next file, which guarantees only
 *     one upload is ever in flight.</li>
 * </ul>
 *
 * <p>Nothing here sends custom packets. If the lookup fails the mod simply reports that it is
 * unavailable instead of misbehaving.</p>
 */
public final class CameraptureBridge {
    private static boolean probed;
    private static boolean available;
    private static String problem = "not probed yet";

    private static Object pictureTaker;
    private static Method tryUploadFile;
    private static Field pictureField;

    private static boolean cameraResolved;
    private static Item cameraItem;

    private CameraptureBridge() {
    }

    public static void detect() {
        if (probed) {
            return;
        }
        probed = true;

        if (FabricLoader.getInstance().getModContainer("camerapture").isEmpty()) {
            problem = "Camerapture is not installed";
            return;
        }

        try {
            Class<?> takerClass = Class.forName("me.chrr.camerapture.picture.PictureTaker");
            pictureTaker = takerClass.getMethod("getInstance").invoke(null);
            tryUploadFile = takerClass.getMethod("tryUploadFile", Path.class);

            pictureField = takerClass.getDeclaredField("picture");
            pictureField.setAccessible(true);

            available = true;
            problem = "";
            CameraptureBulk.LOG.info("Hooked into Camerapture {}", FabricLoader.getInstance()
                    .getModContainer("camerapture")
                    .map(container -> container.getMetadata().getVersion().getFriendlyString())
                    .orElse("?"));
        } catch (Throwable t) {
            available = false;
            problem = t.getClass().getSimpleName() + (t.getMessage() == null ? "" : ": " + t.getMessage());
            CameraptureBulk.LOG.error("Could not hook into Camerapture", t);
        }
    }

    public static boolean isAvailable() {
        detect();
        return available;
    }

    public static String problem() {
        detect();
        return problem;
    }

    public static Item cameraItem() {
        if (!cameraResolved) {
            cameraResolved = true;
            try {
                cameraItem = BuiltInRegistries.ITEM
                        .getOptional(Identifier.fromNamespaceAndPath("camerapture", "camera"))
                        .orElse(null);
            } catch (Throwable t) {
                cameraItem = null;
            }
        }
        return cameraItem;
    }

    public static boolean holdsCamera(Player player) {
        Item camera = cameraItem();
        if (camera == null) {
            return false;
        }
        ItemStack main = player.getMainHandItem();
        ItemStack off = player.getOffhandItem();
        return (!main.isEmpty() && main.is(camera)) || (!off.isEmpty() && off.is(camera));
    }

    public static boolean isCreative(Player player) {
        return player.getAbilities().instabuild;
    }

    /** Paper currently in the player's inventory. One sheet is used per photo by the server. */
    public static int paperCount(Player player) {
        int total = 0;
        var inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (!stack.isEmpty() && stack.is(Items.PAPER)) {
                total += stack.getCount();
            }
        }
        return total;
    }

    /** Empty slots in the main inventory and hotbar (the places a new picture can go). */
    public static int freeSlots(Player player) {
        int free = 0;
        var inventory = player.getInventory();
        int limit = Math.min(36, inventory.getContainerSize());
        for (int slot = 0; slot < limit; slot++) {
            if (inventory.getItem(slot).isEmpty()) {
                free++;
            }
        }
        return free;
    }

    /**
     * True when the last sheet of a paper stack is about to be used up. The server consumes the
     * paper before it inserts the picture, so that slot becomes free in the same step.
     */
    public static boolean paperWillFreeASlot(Player player) {
        var inventory = player.getInventory();
        int limit = Math.min(36, inventory.getContainerSize());
        for (int slot = 0; slot < limit; slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (!stack.isEmpty() && stack.is(Items.PAPER) && stack.getCount() == 1) {
                return true;
            }
        }
        return false;
    }

    /** Whether one more picture can be stored (either an empty slot, or paper that frees one). */
    public static boolean hasRoomForAPicture(Player player) {
        return freeSlots(player) > 0 || paperWillFreeASlot(player);
    }

    /** True while Camerapture is still reading, compressing or sending a picture. */
    public static boolean isBusy() {
        if (!available) {
            return false;
        }
        try {
            return pictureField.get(pictureTaker) != null;
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * Hands the file to Camerapture.
     *
     * @return true when the call went through. Camerapture swallows its own image errors, so a
     *         file it could not read simply never produces an upload; the manager notices that on
     *         the next tick (the picture field stays null) and moves on.
     */
    public static boolean upload(Path path) {
        if (!available) {
            return false;
        }
        try {
            tryUploadFile.invoke(pictureTaker, path);
            return true;
        } catch (Throwable t) {
            CameraptureBulk.LOG.warn("Camerapture could not start an upload for {}", path, t);
            return false;
        }
    }
}
