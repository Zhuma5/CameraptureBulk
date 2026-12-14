package dev.zhuma.camerapturebulk.compat;

import dev.zhuma.camerapturebulk.BulkConfig;
import dev.zhuma.camerapturebulk.BulkImportManager;
import dev.zhuma.camerapturebulk.CameraptureBulk;
import dev.zhuma.camerapturebulk.CameraptureBridge;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/**
 * Adds one grey hint line to the Camerapture camera's tooltip. Purely a Fabric event, so
 * Camerapture itself is never patched.
 */
public final class CameraTooltip {
    private CameraTooltip() {
    }

    public static void append(ItemStack stack, List<Component> lines) {
        if (stack == null || stack.isEmpty() || lines == null) {
            return;
        }

        BulkConfig config = BulkImportManager.get().config();
        if (config == null || !config.showCameraTooltip) {
            return;
        }

        Item camera = CameraptureBridge.cameraItem();
        if (camera == null || !stack.is(camera)) {
            return;
        }

        KeyMapping key = CameraptureBulk.openKey();
        Component keyName = key != null ? key.getTranslatedKeyMessage() : Component.literal("N");
        lines.add(Component.translatable("tooltip.camerapturebulk.camera", keyName).withStyle(ChatFormatting.DARK_GRAY));
    }
}
