package vamp.module.setting;

import com.google.gson.annotations.SerializedName;
import net.minecraft.item.Item;

public class ItemSetting extends Setting {
   @SerializedName("defaultValue")
   private final Item defaultValueField;
   private Item value;

   public ItemSetting(CharSequence var1, Item var2) {
      super(var1);
      this.value = var2;
      this.defaultValueField = var2;
   }

   public Item getItem() {
      return this.value;
   }

   public void setItem(Item var1) {
      this.value = var1;
   }

   public Item getDefaultValue() {
      return this.defaultValueField;
   }

   public void resetValue() {
      this.value = this.defaultValueField;
   }
}
