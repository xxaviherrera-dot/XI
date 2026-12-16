package vamp.module.setting;

import com.google.gson.annotations.SerializedName;

public final class ButtonSetting extends Setting {
   @SerializedName("action")
   private final Runnable actionField;

   public ButtonSetting(CharSequence var1, Runnable var2) {
      super(var1);
      this.actionField = var2;
   }

   public void run() {
      try {
         this.actionField.run();
      } catch (Throwable var2) {
         System.err.println("Vamp: action failed: " + var2);
      }
   }
}
