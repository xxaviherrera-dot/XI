package vamp.module.modules.client;

import vamp.VampClient;
import vamp.gui.VampClickGuiScreen;
import vamp.gui.kui.UiPalette;
import vamp.module.ModuleCategory;
import vamp.module.Module;
import vamp.module.setting.ColorSetting;
import vamp.module.setting.NumberSetting;
import vamp.module.setting.Setting;
import vamp.module.setting.BooleanSetting;
import vamp.module.setting.EnumSetting;
import vamp.utils.TextValue;

/**
 * Vamp Client internal settings module.
 * Registered in modulesField so GUI keybind and settings page can find it,
 * but filtered from visible module lists by VampUiController.
 * Keybind 344 = Right Shift (GLFW_KEY_RIGHT_SHIFT).
 */
public final class VampPlusModule extends Module {
    public static final EnumSetting<UiPalette> theme = new EnumSetting<>(
            TextValue.of("Theme"),
            UiPalette.Black,
            UiPalette.class
        )
        .setDescription(
            TextValue.of("Accent, gradient and lighting colors of the client")
        );
    public static final ColorSetting customAccent = new ColorSetting(TextValue.of("Accent Color"), 0xFFA020F0);
    public static final ColorSetting customHighlight = new ColorSetting(TextValue.of("Highlight Color"), 0xFFC060FF);
    public static final ColorSetting customBackground = new ColorSetting(TextValue.of("Background Color"), 0xFF2B1450);
    public static final NumberSetting guiSize = new NumberSetting(
            TextValue.of("GUI Size"),
            70.0,
            140.0,
            100.0,
            5.0
        )
        .getValue(TextValue.of("Scale of the Vamp menu in percent"));

    public VampPlusModule() {
        super(
            TextValue.of("XI+"),
            TextValue.of("Settings for the client"),
            344, // GLFW_KEY_RIGHT_SHIFT
            ModuleCategory.CLIENT
        );
        // menu size, background, transparency and animations are shown in the Menu module (Settings tab)
        this.addSettings(new Setting[]{ theme, customAccent, customHighlight, customBackground });
    }

    /** The menu key is set in the Menu module. */
    @Override
    public int getKeybind() {
        return MenuModule.OPEN_KEY;
    }

    @Override
    public void onEnable() {
        if (!this.mc.isRunning()) {
            super.onEnable();
            return;
        }
        if (!(this.mc.currentScreen instanceof VampClickGuiScreen)) {
            VampClient.INSTANCE.screen = this.mc.currentScreen;
        }
        if (VampClient.INSTANCE.GUI != null) {
            VampClient.INSTANCE.GUI.prepareOpen();
            this.mc.execute(() -> {
                if (this.isEnabled()) {
                    this.mc.setScreen(VampClient.INSTANCE.GUI);
                }
            });
        }
        super.onEnable();
    }

    @Override
    public void onDisable() {
        if (this.mc.currentScreen instanceof VampClickGuiScreen) {
            VampClient.INSTANCE.GUI.requestClose();
        }
        super.onDisable();
    }
}
