package vamp.module;

import vamp.utils.TextValue;

public enum ModuleCategory {
   MISC(TextValue.of("3D Models")),
   DONUT(TextValue.of("Basefinding")),
   RENDER(TextValue.of("Visuals")),
   CLIENT(TextValue.of("Settings")),
   SETTINGS(TextValue.of("Themes"));

   public final CharSequence name;

   private ModuleCategory(CharSequence var3) {
      this.name = var3;
   }
}
