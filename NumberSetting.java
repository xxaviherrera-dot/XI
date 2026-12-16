package vamp.module.setting;

import com.google.gson.annotations.SerializedName;

public class NumberSetting extends Setting {
   private final double min;
   private final double max;
   private double value;
   @SerializedName("format")
   private final double formatField;
   @SerializedName("defaultValue")
   private final double defaultValueField;

   public NumberSetting(CharSequence var1, double var2, double var4, double var6, double var8) {
      super(var1);
      this.min = var2;
      this.max = var4;
      this.value = var6;
      this.formatField = var8;
      this.defaultValueField = var6;
   }

   public double getValue() {
      return this.value;
   }

   public double getDefaultValue() {
      return this.defaultValueField;
   }

   public double getFormat() {
      return this.formatField;
   }

   public double getMin() {
      return this.min;
   }

   public double getMax() {
      return this.max;
   }

   public int getIntValue() {
      return (int)this.value;
   }

   public float getFloatValue() {
      return (float)this.value;
   }

   public long getLongValue() {
      return (long)this.value;
   }

   public void getValue(double var1) {
      double var3 = 1.0 / this.formatField;
      this.value = (double)Math.round(Math.max(this.min, Math.min(this.max, var1)) * var3) / var3;
   }

   public NumberSetting getValue(CharSequence var1) {
      super.setDescription(var1);
      return this;
   }
}
