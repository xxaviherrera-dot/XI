package vamp.module;

import com.google.gson.annotations.SerializedName;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import vamp.VampClient;
import vamp.manager.EventBus;
import vamp.module.setting.Setting;
import net.minecraft.client.MinecraftClient;

public abstract class Module implements Serializable {
    @SerializedName("settings")
    private final List<Setting> settingsField = new ArrayList<>();
    protected final EventBus EVENT_BUS = VampClient.INSTANCE.getEventBus();
    protected MinecraftClient mc = MinecraftClient.getInstance();
    private CharSequence name;
    private CharSequence description;
    private boolean enabled;
    @SerializedName("keybind")
    private int keybindField;
    @SerializedName("category")
    private ModuleCategory categoryField;

    public Module(CharSequence var1, CharSequence var2, int var3, ModuleCategory var4) {
        this.name = var1;
        this.description = var2;
        this.enabled = false;
        this.keybindField = var3;
        this.categoryField = var4;
    }

    public void toggle() {
        this.enabled = !this.enabled;
        if (this.enabled) {
            this.onEnable();
        } else {
            this.onDisable();
        }
    }

    public CharSequence getName() {
        return this.name;
    }

    public boolean isEnabled() {
        return this.enabled;
    }

    public CharSequence getDescription() {
        return this.description;
    }

    public int getKeybind() {
        return this.keybindField;
    }

    public ModuleCategory getCategory() {
        return this.categoryField;
    }

    public void setCategory(ModuleCategory var1) {
        this.categoryField = var1;
    }

    public void setName(CharSequence var1) {
        this.name = var1;
    }

    public void setDescription(CharSequence var1) {
        this.description = var1;
    }

    public void setKeybind(int var1) {
        this.keybindField = var1;
    }

    public List<Setting> getSettings() {
        return this.settingsField;
    }

    public void onEnable() {
    }

    public void onDisable() {
    }

    public void addSetting(Setting var1) {
        this.settingsField.add(var1);
    }

    public void addSettings(Setting... var1) {
        this.settingsField.addAll(Arrays.asList(var1));
    }

    public void toggle(boolean var1) {
        if (this.enabled != var1) {
            this.enabled = var1;
            if (var1) {
                this.onEnable();
            } else {
                this.onDisable();
            }
        }
    }

    public void setEnabled(boolean var1) {
        this.enabled = var1;
    }
}
