package vamp.module.setting;

import com.google.gson.annotations.SerializedName;
import java.awt.Color;
import net.minecraft.item.Item;

public final class ItemToggleOption {
   public final String id;
   @SerializedName("displayName")
   public final String displayNameField;
   public final Item item;
   @SerializedName("defaultEnabled")
   public final boolean defaultEnabledField;
   @SerializedName("defaultColor")
   public final Color defaultColorField;
   public boolean enabled;
   public Color color;

   public ItemToggleOption(String var1, String var2, Item var3, boolean var4, Color var5) {
      this.id = var1;
      this.displayNameField = var2;
      this.item = var3;
      this.defaultEnabledField = var4;
      this.defaultColorField = var5;
      this.enabled = var4;
      this.color = var5;
   }

   public String id() {
      return this.id;
   }

   public String displayName() {
      return this.displayNameField;
   }

   public Item item() {
      return this.item;
   }

   public boolean enabled() {
      return this.enabled;
   }

   public Color color() {
      return this.color;
   }

   public void setEnabled(boolean var1) {
      this.enabled = var1;
   }

   public void toggle() {
      this.enabled = ((!this.enabled));
   }

   public void setColor(Color var1) {
      this.color = new Color(var1.getRed(), var1.getGreen(), var1.getBlue());
   }

   public void performAction0218() {
      this.enabled = this.defaultEnabledField;
      this.color = this.defaultColorField;
   }
}
