package vamp.module.setting;

import com.google.gson.annotations.SerializedName;
import java.util.Arrays;
import java.util.List;

public final class EnumSetting<T extends Enum<T>> extends Setting {
   public int index;
   @SerializedName("possibleValues")
   private final List<T> possibleValuesField;
   @SerializedName("originalValue")
   private final int originalValueField;

   public EnumSetting(CharSequence var1, T var2, Class<T> var3) {
      super(var1);
      this.possibleValuesField = Arrays.asList((T[])var3.getEnumConstants());
      this.index = this.possibleValuesField.indexOf(var2);
      this.originalValueField = this.index;
   }

   public Enum<T> getValue() {
      return this.possibleValuesField.get(this.index);
   }

   public void setMode(Enum<T> var1) {
      this.index = this.possibleValuesField.indexOf(var1);
   }

   public void setModeIndex(int var1) {
      this.index = var1;
   }

   public int getModeIndex() {
      return this.index;
   }

   public int getOriginalValue() {
      return this.originalValueField;
   }

   public void cycleUp() {
      if (this.index < this.possibleValuesField.size() - (1)) {
         this.index += 1;
      } else {
         this.index = 0;
      }
   }

   public void cycleDown() {
      if (this.index > 0) {
         this.index -= 1;
      } else {
         this.index = this.possibleValuesField.size() - (1);
      }
   }

   public boolean isMode(Enum<T> var1) {
      return ((this.index == this.possibleValuesField.indexOf(var1)));
   }

   public List<T> getPossibleValues() {
      return this.possibleValuesField;
   }

   public EnumSetting<T> setDescription(CharSequence var1) {
      super.setDescription(var1);
      return this;
   }
}
