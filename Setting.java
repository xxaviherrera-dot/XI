package vamp.module.setting;

public abstract class Setting {
   private CharSequence name;
   public CharSequence description;

   public Setting(CharSequence var1) {
      this.name = var1;
   }

   public void getDescription(CharSequence var1) {
      this.name = var1;
   }

   public CharSequence getName() {
      return this.name;
   }

   public CharSequence getDescription() {
      return this.description;
   }

   public Setting setDescription(CharSequence var1) {
      this.description = var1;
      return this;
   }
}
