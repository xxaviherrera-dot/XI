package vamp.module.setting;

import com.google.gson.annotations.SerializedName;

public final class BooleanSetting extends Setting {
   private boolean value;
   @SerializedName("defaultValue")
   private final boolean defaultValueField;

   public BooleanSetting(CharSequence var1, boolean var2) {
      super(var1);
      this.value = var2;
      this.defaultValueField = var2;
   }

   public void toggle() {
      this.setValue(((!this.value)));
   }

   public void setValue(boolean var1) {
      this.value = var1;
   }

   public boolean getDefaultValue() {
      return this.defaultValueField;
   }

   public boolean getValue() {
      return this.value;
   }

   public BooleanSetting setDescription(CharSequence var1) {
      super.setDescription(var1);
      return this;
   }
}
