package vamp.module.modules.client;

import vamp.module.ButtonModule;
import vamp.module.Module;
import vamp.module.ModuleCategory;
import vamp.module.setting.Setting;
import vamp.module.setting.StringValueSetting;
import vamp.utils.TextValue;

/** The Configs button (Settings tab): its page saves, loads, shares and binds configs (see VampUiController). */
public final class ConfigsModule extends Module implements ButtonModule {
   public static final StringValueSetting configName = new StringValueSetting(TextValue.of("Config Name"), "")
      .setDescription(TextValue.of("Type a name, then press Save"));

   public ConfigsModule() {
      super(TextValue.of("Configs"), TextValue.of("Save and share setups"), -1, ModuleCategory.CLIENT);
      this.addSettings(new Setting[]{configName});
   }

   @Override
   public void toggle() {
      // a button, not a module: it can't be switched on
   }

   /** A button, never "on": an old saved state can't leave it stuck in the HUD module list. */
   @Override
   public boolean isEnabled() {
      return false;
   }
}
