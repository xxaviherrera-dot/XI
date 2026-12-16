package vamp.module.setting;

import com.google.gson.annotations.SerializedName;

public final class ColorSetting extends Setting {
   @SerializedName("argb")
   private int argbField;
   @SerializedName("defaultArgb")
   private final int defaultArgbField;

   public ColorSetting(CharSequence var1, int var2) {
      super(var1);
      this.argbField = var2;
      this.defaultArgbField = var2;
   }

   public int getArgb() {
      return this.argbField;
   }

   public void setArgb(int var1) {
      this.argbField = var1;
   }

   public int getDefault() {
      return this.defaultArgbField;
   }
}
