package vamp.module.setting;

import com.google.gson.annotations.SerializedName;
import java.util.Random;

public class RangeSetting extends Setting {
   private final double min;
   private final double max;
   @SerializedName("step")
   private final double stepField;
   @SerializedName("defaultMin")
   private final double defaultMinField;
   @SerializedName("defaultMax")
   private final double defaultMaxField;
   @SerializedName("currentMin")
   private double currentMinField;
   @SerializedName("currentMax")
   private double currentMaxField;

   public RangeSetting(CharSequence var1, double var2, double var4, double var6, double var8, double var10) {
      super(var1);
      this.min = var2;
      this.max = var4;
      this.stepField = var6;
      this.currentMinField = var8;
      this.currentMaxField = var10;
      this.defaultMinField = var8;
      this.defaultMaxField = var10;
   }

   public int getMinInt() {
      return (int)this.currentMinField;
   }

   public float getMinFloat() {
      return (float)this.currentMinField;
   }

   public long getMinLong() {
      return (long)this.currentMinField;
   }

   public int getMaxInt() {
      return (int)this.currentMaxField;
   }

   public float getMaxFloat() {
      return (float)this.currentMaxField;
   }

   public long getMaxLong() {
      return (long)this.currentMaxField;
   }

   public double getMinValue() {
      return this.min;
   }

   public double getMaxValue() {
      return this.max;
   }

   public double getCurrentMin() {
      return this.currentMinField;
   }

   public double getCurrentMax() {
      return this.currentMaxField;
   }

   public double getDefaultMin() {
      return this.defaultMinField;
   }

   public double getDefaultMax() {
      return this.defaultMaxField;
   }

   public double getStep() {
      return this.stepField;
   }

   public double getRandomDoubleInRange() {
      return this.getCurrentMax() > this.getCurrentMin() ? new Random().nextDouble(this.getCurrentMin(), this.getCurrentMax()) : this.getCurrentMin();
   }

   public int getRandomIntInRange() {
      return this.getCurrentMax() > this.getCurrentMin() ? new Random().nextInt(this.getMinInt(), this.getMaxInt()) : this.getMinInt();
   }

   public float getRandomFloatInRange() {
      return this.getCurrentMax() > this.getCurrentMin() ? new Random().nextFloat(this.getMinFloat(), this.getMaxFloat()) : this.getMinFloat();
   }

   public long getRandomLongInRange() {
      return this.getCurrentMax() > this.getCurrentMin() ? new Random().nextLong(this.getMinLong(), this.getMaxLong()) : this.getMinLong();
   }

   public void setCurrentMin(double var1) {
      double var3 = 1.0 / this.stepField;
      this.currentMinField = (double)Math.round(Math.max(this.min, Math.min(this.max, var1)) * var3) / var3;
   }

   public void setCurrentMax(double var1) {
      double var3 = 1.0 / this.stepField;
      this.currentMaxField = (double)Math.round(Math.max(this.min, Math.min(this.max, var1)) * var3) / var3;
   }
}
