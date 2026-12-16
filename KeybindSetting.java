package vamp.module.setting;

import com.google.gson.annotations.SerializedName;

public final class KeybindSetting extends Setting {
   @SerializedName("moduleKey")
   private final boolean moduleKeyField;
   @SerializedName("defaultValue")
   private final int defaultValueField;
   @SerializedName("listening")
   private boolean listeningField;
   private int value;

   public KeybindSetting(CharSequence var1, int var2, boolean var3) {
      super(var1);
      this.value = var2;
      this.defaultValueField = var2;
      this.moduleKeyField = var3;
   }

   public boolean isModuleKey() {
      return this.moduleKeyField;
   }

   public boolean isListening() {
      return this.listeningField;
   }

   public int getDefaultValue() {
      return this.defaultValueField;
   }

   public void setListening(boolean var1) {
      this.listeningField = var1;
   }

   public int getValue() {
      return this.value;
   }

   public void setValue(int var1) {
      this.value = var1;
   }

   public void toggleListening() {
      this.listeningField = ((!this.listeningField));
   }

   public KeybindSetting setDescription(CharSequence var1) {
      super.setDescription(var1);
      return this;
   }
}
