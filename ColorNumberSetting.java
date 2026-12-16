package vamp.module.setting;

import java.awt.Color;

public final class ColorNumberSetting extends NumberSetting {
   public ColorNumberSetting(CharSequence var1, Color var2) {
      super(
         var1,
         0.0,
         16777215.0,
         calculateValue0013(var2),
         1.0
      );
   }

   public Color getColor() {
      return new Color(this.getIntValue());
   }

   public void setColor(Color var1) {
      if (var1 != null) {
         this.getValue((double)(var1.getRGB() & (16777215)));
      }
   }

   private static double calculateValue0013(Color var0) {
      return (double)(var0.getRGB() & (16777215));
   }
}
