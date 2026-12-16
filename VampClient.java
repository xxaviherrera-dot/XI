package vamp;

import vamp.gui.VampClickGuiScreen;
import vamp.manager.EventBus;
import vamp.manager.ProfileManager;
import vamp.module.ModuleRegistry;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;

public final class VampClient {
    public ProfileManager settingsManager;
    public ModuleRegistry MODULE_MANAGER;
    public EventBus EVENT_BUS;
    public static MinecraftClient mc;
    public String version;
    public static VampClient INSTANCE;
    public VampClickGuiScreen GUI;
    public Screen screen;

    public VampClient() {
        try {
            INSTANCE = this;
            this.version = "1.0.0";
            this.screen = null;
            this.EVENT_BUS = new EventBus();
            this.MODULE_MANAGER = new ModuleRegistry();
            this.GUI = new VampClickGuiScreen();
            this.settingsManager = new ProfileManager();
            this.getSettingsManager().loadProfile();
            mc = MinecraftClient.getInstance();
        } catch (Throwable var2) {
            var2.printStackTrace(System.err);
        }
    }

    public ProfileManager getSettingsManager() {
        return this.settingsManager;
    }

    public ModuleRegistry getModuleManager() {
        return this.MODULE_MANAGER;
    }

    public EventBus getEventBus() {
        return this.EVENT_BUS;
    }
}
