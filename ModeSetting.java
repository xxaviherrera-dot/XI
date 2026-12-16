package vamp.module.setting;

import com.google.gson.annotations.SerializedName;
import java.util.List;

public final class ModeSetting extends Setting {
   @SerializedName("modes")
   private List<String> modesField;
   private int index;
   @SerializedName("defaultMode")
   private final String defaultModeField;

   public ModeSetting(CharSequence var1, String var2, List<String> var3) {
      super(var1);
      this.modesField = List.copyOf(var3);
      this.defaultModeField = var2;
      this.index = Math.max(0, this.modesField.indexOf(var2));
   }

   public String getMode() {
      return this.modesField.isEmpty()
         ? ""
         : this.modesField.get(Math.min(this.index, this.modesField.size() - (1)));
   }

   public int getIndex() {
      return this.index;
   }

   public void setIndex(int var1) {
      if (!this.modesField.isEmpty()) {
         this.index = Math.floorMod(var1, this.modesField.size());
      }
   }

   public boolean setMode(String var1) {
      int var2 = this.modesField.indexOf(var1);
      if (var2 >= 0) {
         this.index = var2;
         return true;
      } else {
         return false;
      }
   }

   public List<String> getModes() {
      return this.modesField;
   }

   public void setModes(List<String> var1) {
      if (!var1.isEmpty() && !var1.equals(this.modesField)) {
         String var2 = this.getMode();
         this.modesField = List.copyOf(var1);
         int var3 = this.modesField.indexOf(var2);
         this.index = Math.max(0, var3);
      }
   }

   public void cycleUp() {
      this.setIndex(this.index + (1));
   }

   public void cycleDown() {
      this.setIndex(this.index - (1));
   }

   public String getDefaultMode() {
      return this.defaultModeField;
   }
}
