package vamp.module.modules.world;

import vamp.module.Module;
import vamp.module.ModuleCategory;
import vamp.module.setting.NumberSetting;
import vamp.module.setting.Setting;
import vamp.utils.TextValue;

/**
 * Time Changer: shows the world at the time you pick and keeps it there (only for you; the server's time is untouched).
 * Its page shows the sky at that time (VampUiController.drawSunPreview), the time slider and the keybind.
 */
public final class TimeChanger extends Module {
   /** Minecraft time of day in ticks: 0 = sunrise, 6000 = noon, 12000 = sunset, 18000 = midnight. */
   public static final NumberSetting time = new NumberSetting(TextValue.of("Time"), 0.0, 24000.0, 6000.0, 100.0);
   private static volatile TimeChanger instance;

   public TimeChanger() {
      super(TextValue.of("Time Changer"), TextValue.of("Pick the time of day"), -1, ModuleCategory.RENDER);
      this.addSettings(new Setting[]{time});
      instance = this;
   }

   public static boolean active() {
      TimeChanger t = instance;
      return t != null && t.isEnabled();
   }

   /** The time to show, keeping the day count of the real time (so moon phases still change day to day). */
   public static long override(long real) {
      long day = Math.floorDiv(real, 24000L);
      return day * 24000L + Math.round(time.getValue()) % 24000L;
   }
}
