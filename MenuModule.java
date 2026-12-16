package vamp.module.modules.client;

import vamp.module.ButtonModule;
import vamp.module.Module;
import vamp.module.ModuleCategory;
import vamp.module.setting.BooleanSetting;
import vamp.module.setting.KeybindSetting;
import vamp.module.setting.NumberSetting;
import vamp.module.setting.Setting;
import vamp.utils.TextValue;

/**
 * Settings of the Vamp menu itself: a button in the Settings tab (right-click opens these). Only Size, Sounds, Player Preview and
 * Blur Background are shown; the rest is fixed (Right Shift opens the menu, the head follows the mouse, ...).
 */
public final class MenuModule extends Module implements ButtonModule {
   /** Fixed menu behaviour (these used to be hidden settings). Right Shift opens the menu. */
   public static final int OPEN_KEY = 344;
   public static final double SOUND_VOLUME = 70.0;
   public static final boolean HEAD_FOLLOWS_MOUSE = true;
   public static final boolean REMEMBER_TAB = false;

   public static final BooleanSetting sounds = new BooleanSetting(TextValue.of("Sounds"), true)
      .setDescription(TextValue.of("Clicks, toggles and typing sounds"));
   public static final BooleanSetting playerPreview = new BooleanSetting(TextValue.of("Player Preview"), true)
      .setDescription(TextValue.of("Your player next to an open tab"));
   public static final BooleanSetting blurBackground = new BooleanSetting(TextValue.of("Blur Background"), true)
      .setDescription(TextValue.of("Blur the world behind the menu"));

   public MenuModule() {
      super(TextValue.of("Menu"), TextValue.of("Size, sounds, preview, blur"), -1, ModuleCategory.CLIENT);
      this.addSettings(new Setting[]{
         VampPlusModule.guiSize, sounds, playerPreview, blurBackground
      });
   }

   @Override
   public void toggle() {
      // a button, not a module
   }

   /** A button, never "on": an old saved state can't leave it stuck in the HUD module list. */
   @Override
   public boolean isEnabled() {
      return false;
   }
}
