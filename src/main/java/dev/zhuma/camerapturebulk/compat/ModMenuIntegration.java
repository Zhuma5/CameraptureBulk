package dev.zhuma.camerapturebulk.compat;

import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;
import dev.zhuma.camerapturebulk.gui.ConfigScreen;

/**
 * Only loaded when Mod Menu is installed. The class is registered as the "modmenu" entrypoint, so
 * nothing here is touched on a vanilla launcher.
 */
public final class ModMenuIntegration implements ModMenuApi {
    @Override
    public ConfigScreenFactory<?> getModConfigScreenFactory() {
        return ConfigScreen::new;
    }
}
