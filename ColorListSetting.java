package vamp.module.setting;

import com.google.gson.annotations.SerializedName;
import java.awt.Color;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.minecraft.item.Item;

public final class ColorListSetting extends Setting {
   private final List<ItemToggleOption> entries = new ArrayList<>();
   @SerializedName("colorOnly")
   private boolean colorOnlyField;
   @SerializedName("pickerOnly")
   private boolean pickerOnlyField;

   public ColorListSetting(CharSequence var1) {
      super(var1);
   }

   public ColorListSetting colorOnly() {
      this.colorOnlyField = true;
      return this;
   }

   public boolean isColorOnly() {
      return ((this.colorOnlyField && !this.entries.isEmpty()));
   }

   public ColorListSetting pickerOnly() {
      this.pickerOnlyField = true;
      return this;
   }

   public boolean isPickerOnly() {
      return this.pickerOnlyField;
   }

   public ColorListSetting add(String var1, String var2, Item var3, boolean var4, Color var5) {
      this.entries.add(new ItemToggleOption(var1, var2, var3, var4, var5));
      return this;
   }

   public List<ItemToggleOption> entries() {
      return Collections.unmodifiableList(this.entries);
   }

   public ItemToggleOption get(String var1) {
      for (ItemToggleOption var3 : this.entries) {
         if (var3.id.equals(var1)) {
            return var3;
         }
      }

      return null;
   }

   public int selectedCount() {
      int var1 = 0;

      for (ItemToggleOption var3 : this.entries) {
         if (var3.enabled) {
            var1++;
         }
      }

      return var1;
   }

   public void clear() {
      for (ItemToggleOption var2 : this.entries) {
         var2.enabled = false;
      }
   }

   public void reset() {
      for (ItemToggleOption var2 : this.entries) {
         var2.performAction0218();
      }
   }
}
