package vamp.module.modules.render;

import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.LivingEntity;
import vamp.module.Module;
import vamp.module.ModuleCategory;
import vamp.module.setting.BooleanSetting;
import vamp.module.setting.NumberSetting;
import vamp.module.setting.Setting;
import vamp.utils.TextValue;

/** Swing Speed: makes the hand / arm swing animation faster or slower (yours, or everyone's). */
public final class SwingSpeed extends Module {
   public static final NumberSetting speed = new NumberSetting(TextValue.of("Speed"), 0.25, 3.0, 1.0, 0.05);
   public static final BooleanSetting onlyMe = new BooleanSetting(TextValue.of("Only Me"), true);
   private static volatile SwingSpeed instance;

   public SwingSpeed() {
      super(TextValue.of("Swing Speed"), TextValue.of("Hand swing speed"), -1, ModuleCategory.RENDER);
      this.addSettings(new Setting[]{speed, onlyMe});
      instance = this;
   }

   /** Swing length in ticks for this entity (vanilla is 6). Higher speed = shorter swing. */
   public static int duration(LivingEntity entity, int vanilla) {
      SwingSpeed s = instance;
      if (s == null || !s.isEnabled()) {
         return vanilla;
      }
      if (onlyMe.getValue() && entity != MinecraftClient.getInstance().player) {
         return vanilla;
      }
      return Math.max(1, (int)Math.round(vanilla / Math.max(0.05, speed.getValue())));
   }
}
