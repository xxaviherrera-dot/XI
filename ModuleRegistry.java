package vamp.module;

import com.google.gson.annotations.SerializedName;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import vamp.VampClient;
import vamp.event.EventHandler;
import vamp.event.events.KeyPressEvent;
import vamp.event.events.MouseButtonEvent;
import vamp.gui.VampClickGuiScreen;
import vamp.module.modules.client.VampPlusModule;
import vamp.module.modules.render.FogBlur;
import vamp.module.modules.render.GlassHands;
import vamp.module.modules.render.HUDModule;
import vamp.module.modules.render.TargetHUDModule;
import vamp.module.modules.render.WorldCubes;
import vamp.module.setting.KeybindSetting;
import vamp.utils.TextValue;
import net.minecraft.client.gui.screen.ChatScreen;

public final class ModuleRegistry {
    @SerializedName("modules")
    private final List<Module> modulesField = new ArrayList<>();
    @SerializedName("modulesByClass")
    private final Map<Class<?>, Module> modulesByClassField = new HashMap<>();
    @SerializedName("modulesByCategory")
    private final Map<ModuleCategory, List<Module>> modulesByCategoryField = new EnumMap<>(ModuleCategory.class);

    public ModuleRegistry() {
        this.registerModules();
        this.finishSetup();
    }

    public void registerModules() {
        // Only visual / GUI modules — no cheats
        this.register(new VampPlusModule()); // in modulesField so GUI/keybind resolves it
        this.register(new vamp.module.modules.client.MenuModule());
        this.register(new vamp.module.modules.client.ConfigsModule());
        this.register(new HUDModule());
        this.register(new TargetHUDModule());
        this.register(new WorldCubes());
        this.register(new FogBlur());
        this.register(new GlassHands());
        this.register(new vamp.module.modules.render.ShaderSkies()); // before Rain, so puddles reflect the sky
        this.register(new vamp.module.modules.render.ShaderRain());
        this.register(new vamp.module.modules.render.Chams());
        this.register(new vamp.module.modules.render.SwingSpeed());
        this.register(new vamp.module.modules.world.TimeChanger());
        // visuals from the visuals mod, each as its own module in the Visuals tab
        vamp.visuals.VisualBridgeModule.registerAll(this);
    }

    public void finishSetup() {
        VampClient.INSTANCE.getEventBus().register(this);

        for (Module var2 : this.modulesField) {
            if (var2 instanceof ButtonModule) {
                continue; // buttons have no keybind
            }
            var2.addSetting(
                new KeybindSetting(
                        TextValue.of("Keybind"),
                        var2.getKeybind(),
                        true
                    )
                    .setDescription(
                        TextValue.of("Key to enable the module")
                    )
            );
        }
    }

    public List<Module> getEnabledModules() {
        return this.modulesField.stream().filter(Module::isEnabled).toList();
    }

    public List<Module> getAllModules() {
        return this.modulesField;
    }

    public List<Module> getModulesByCategory(ModuleCategory var1) {
        return this.modulesByCategoryField.getOrDefault(var1, List.of());
    }

    public Module getModuleByClass(Class<? extends Module> var1) {
        Module var2 = this.modulesByClassField.get(var1);
        if (var2 != null) {
            return var2;
        } else {
            for (Module var4 : this.modulesField) {
                if (var1.isInstance(var4)) {
                    return var4;
                }
            }
            return null;
        }
    }

    public void register(Module var1) {
        VampClient.INSTANCE.getEventBus().register(var1);
        this.modulesField.add(var1);
        this.modulesByClassField.put(var1.getClass(), var1);
        this.modulesByCategoryField.computeIfAbsent(var1.getCategory(), var0 -> new ArrayList<>()).add(var1);
    }

    // Keep these method aliases for compatibility with copied GUI code
    public List<Module> b() { return getEnabledModules(); }
    public List<Module> c() { return getAllModules(); }
    public List<Module> a(ModuleCategory cat) { return getModulesByCategory(cat); }
    public void a(Module m) { register(m); }

    @EventHandler
    public void a(KeyPressEvent var1) {
        if (var1.mode == 1
            && VampClient.mc != null && VampClient.mc.player != null && VampClient.mc.currentScreen == null) {
            vamp.manager.ConfigStore.onKey(var1.key); // configs bound to this key
        }
        if (var1.mode == 1
            && (VampClient.mc == null || !(VampClient.mc.currentScreen instanceof VampClickGuiScreen var2) || !var2.isTyping())) {
            this.modulesField
                .forEach(
                    var1x -> {
                        boolean var2x;
                        if (var1x.getKeybind() == var1.key
                            && (
                                (var2x = var1x instanceof VampPlusModule)
                                    || VampClient.mc.player != null
                                        && VampClient.mc.options != null
                                        && !(VampClient.mc.currentScreen instanceof ChatScreen)
                            )) {
                            var1x.toggle();
                        }
                    }
                );
        }
    }

    @EventHandler
    public void onMouseButton(MouseButtonEvent var1) {
        if (var1.actions == 1
            && var1.button >= 0
            && var1.button <= 7
            && !(VampClient.mc.currentScreen instanceof VampClickGuiScreen)
            && !(VampClient.mc.currentScreen instanceof ChatScreen)) {
            this.modulesField
                .forEach(
                    var1x -> {
                        boolean var2;
                        if (var1x.getKeybind() == var1.button
                            && (
                                (var2 = var1x instanceof VampPlusModule)
                                    || VampClient.mc.player != null && VampClient.mc.options != null
                            )) {
                            var1x.toggle();
                        }
                    }
                );
        }
    }
}
