package vamp.module.modules.render;

import com.google.gson.annotations.SerializedName;
import vamp.event.EventHandler;
import vamp.event.events.HudRenderEvent;
import vamp.event.events.MouseButtonEvent;
import vamp.gui.VampClickGuiScreen;
import vamp.gui.kui.MinecraftUiRenderer;
import vamp.gui.kui.HudLayoutEditor;
import vamp.gui.kui.HudDisplaySettings;
import vamp.module.ModuleCategory;
import vamp.module.Module;
import vamp.module.setting.NumberSetting;
import vamp.module.setting.StringValueSetting;
import vamp.module.setting.Setting;
import vamp.module.setting.BooleanSetting;
import vamp.utils.TextValue;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.util.Window;
import net.minecraft.client.gui.screen.ChatScreen;

public final class HUDModule extends Module {
   public static final BooleanSetting HIDE_POTION_HUD = new BooleanSetting(
         TextValue.of("Hide Potion HUD"),
         true
      )
      .setDescription(
         TextValue.of(
            "Hides the full vanilla status-effect overlay"
         )
      );
   @SerializedName("showTime")
   private final BooleanSetting showTimeField = new BooleanSetting(
         TextValue.of("Time"), true
      )
      .setDescription(TextValue.of("Clock next to the Vamp name"));
   @SerializedName("showInfo")
   private final BooleanSetting showInfoField = new BooleanSetting(
         TextValue.of("Info"), true
      )
      .setDescription(TextValue.of("FPS, ping and server"));
   @SerializedName("showPlayer")
   private final BooleanSetting showPlayerField = new BooleanSetting(
         TextValue.of("Player"), false
      )
      .setDescription(TextValue.of("Your head, name and health"));
   @SerializedName("showCoordinates")
   private final BooleanSetting showCoordinatesField = new BooleanSetting(
         TextValue.of("Show Coordinates"),
         true
      )
      .setDescription(TextValue.of("Position and compass"));
   @SerializedName("showDirection")
   private final BooleanSetting showDirectionField = new BooleanSetting(
         TextValue.of("Direction"), true
      )
      .setDescription(
         TextValue.of("Facing direction")
      );
   @SerializedName("showModules")
   private final BooleanSetting showModulesField = new BooleanSetting(
         TextValue.of("Modules"), true
      )
      .setDescription(
         TextValue.of("Active module list")
      );
   @SerializedName("rainbow")
   private final BooleanSetting rainbowField = new BooleanSetting(
         TextValue.of("Rainbow HUD"), false
      )
      .setDescription(
         TextValue.of(
            "Soft flowing rainbow on the module list and accents"
         )
      );
   @SerializedName("rainbowSpeed")
   private final NumberSetting rainbowSpeedField = new NumberSetting(
         TextValue.of("Rainbow Speed"),
         0.1,
         5.0,
         1.0,
         0.1
      )
      .getValue(TextValue.of("How fast the rainbow flows"));
   @SerializedName("hudScale")
   private final NumberSetting hudScaleField = new NumberSetting(
         TextValue.of("HUD Scale"),
         60.0,
         160.0,
         100.0,
         5.0
      )
      .getValue(TextValue.of("Size of the HUD in percent"));
   @SerializedName("opacity")
   private final NumberSetting opacityField = new NumberSetting(
         TextValue.of("Background Opacity"),
         0.0,
         1.0,
         1.0,
         0.05
      )
      .getValue(
         TextValue.of("1 = solid panels, lower = see-through")
      );
   @SerializedName("customIp")
   final StringValueSetting customIpField = new StringValueSetting(
         TextValue.of("Custom IP"),
         ""
      )
      .setDescription(
         TextValue.of(
            "Server name shown in the HUD; blank uses the connected server"
         )
      );
   @SerializedName("spoofPing")
   final BooleanSetting spoofPingField = new BooleanSetting(
         TextValue.of("Ping Spoof"), false
      )
      .setDescription(
         TextValue.of(
            "Display a custom ping value in this HUD only"
         )
      );
   @SerializedName("spoofedPing")
   final NumberSetting spoofedPingField = new NumberSetting(
         TextValue.of("Spoofed Ping"),
         0.0,
         9999.0,
         50.0,
         1.0
      )
      .getValue(
         TextValue.of(
            "Ping value shown in the HUD while Ping Spoof is enabled"
         )
      );
   private final HudLayoutEditor hud = new HudLayoutEditor();
   @SerializedName("options")
   private final HudDisplaySettings optionsField = new HudDisplaySettings();
   private final HUDHelper data = new HUDHelper(this);
   @SerializedName("shown")
   private float shownField;
   @SerializedName("last")
   private long lastField;

   private static volatile HUDModule instance;

   // ---- Edit HUD screen (vamp.gui.HudEditorScreen) talks to the layout editor through these
   public static void editorPress(double x, double y) {
      HUDModule m = instance;
      if (m != null) m.hud.mousePressed(x, y);
   }

   public static void editorRelease() {
      HUDModule m = instance;
      if (m != null) m.hud.mouseReleased();
   }

   public static void editorResetAt(double x, double y) {
      HUDModule m = instance;
      if (m != null) m.hud.resetAt(x, y);
   }

   public static void editorResetAll() {
      HUDModule m = instance;
      if (m != null) m.hud.resetLayout();
   }

   public HUDModule() {
      super(
         TextValue.of("HUD"),
         TextValue.of(
            "Clean solid HUD"
         ),
         -1,
         ModuleCategory.CLIENT
      );
      Setting[] var10001 = new Setting[]{
         this.showTimeField, this.showInfoField, this.showPlayerField, this.showCoordinatesField, this.showDirectionField,
         this.showModulesField, this.rainbowField, this.rainbowSpeedField, this.hudScaleField, this.opacityField,
         HIDE_POTION_HUD, this.customIpField, this.spoofPingField, this.spoofedPingField
      };
      this.addSettings(var10001);
      instance = this;

      try {
         this.hud
            .setFile(
               FabricLoader.getInstance()
                  .getConfigDir()
                  .resolve("vamp-hud-layout.txt")
            );
      } catch (Throwable var2) {
      }
   }

   @EventHandler
   public void onRender2D(HudRenderEvent var1) {
      if (!this.mc.options.hudHidden && this.mc.getWindow() != null) {
         long var2 = System.nanoTime();
         float var4 = this.lastField == (0L)
            ? 0.01600000075995922F
            : Math.min(
               0.10000000149011612F, (float)(var2 - this.lastField) / 1000000000.0F
            );
         this.lastField = var2;
         boolean var5 = this.mc.currentScreen instanceof VampClickGuiScreen;
         float var6 = var5 ? 0.0F : 1.0F;
         this.shownField = this.shownField
            + (var6 - this.shownField)
               * (
                  1.0F
                     - (float)Math.exp((double)(-(var5 ? 14.0F : 7.0F) * var4))
               );
         if (!(this.shownField < 0.009999999776482582F)) {
            this.optionsField.watermark = true; // always shown (no setting)
            this.optionsField.time = this.showTimeField.getValue();
            this.optionsField.info = this.showInfoField.getValue();
            this.optionsField.player = this.showPlayerField.getValue();
            this.optionsField.coords = this.showCoordinatesField.getValue();
            this.optionsField.direction = this.showDirectionField.getValue();
            this.optionsField.netherCoords = false;
            this.optionsField.modules = this.showModulesField.getValue();
            this.optionsField.scale = (float)(
               this.hudScaleField.getValue() / 100.0
            );
            this.optionsField.opacity = (float)this.opacityField.getValue();
            this.optionsField.rainbow = this.rainbowField.getValue();
            this.optionsField.rainbowSpeed = (float)this.rainbowSpeedField.getValue();
            Window var7 = this.mc.getWindow();
            int var8 = var7.getFramebufferWidth();
            int var9 = var7.getFramebufferHeight();
            float var10 = (float)var7.getScaleFactor();
            double var11 = this.mc.mouse.getX() * (double)var8 / (double)Math.max(1, var7.getWidth());
            double var13 = this.mc.mouse.getY() * (double)var9 / (double)Math.max(1, var7.getHeight());
            // edit frames only in the Edit HUD screen (dragging with chat open never received clicks)
            boolean var15 = this.mc.currentScreen instanceof vamp.gui.HudEditorScreen;
            var1.context.getMatrices().pushMatrix();
            var1.context.getMatrices().scale(1.0F / var10, 1.0F / var10);

            try {
               this.hud
                  .render(
                     new MinecraftUiRenderer(var1.context, var10),
                     var8,
                     var9,
                     this.data,
                     this.optionsField,
                     this.shownField,
                     var15,
                     var11,
                     var13
                  );
            } finally {
               var1.context.getMatrices().popMatrix();
            }
         }
      }
   }

   @EventHandler
   public void onMouseButton(MouseButtonEvent var1) {
      if (var1.button == 0) {
         if (var1.actions == (1) && this.mc.currentScreen instanceof ChatScreen) {
            Window var2 = this.mc.getWindow();
            double var3 = this.mc.mouse.getX() * (double)var2.getFramebufferWidth() / (double)Math.max(1, var2.getWidth());
            double var5 = this.mc.mouse.getY() * (double)var2.getFramebufferHeight() / (double)Math.max(1, var2.getHeight());
            this.hud.mousePressed(var3, var5);
         } else if (var1.actions == 0) {
            this.hud.mouseReleased();
         }
      }
   }
   static net.minecraft.client.MinecraftClient access$000(HUDModule instance) { return instance.mc; }
   static net.minecraft.client.MinecraftClient access$100(HUDModule instance) { return instance.mc; }
   static net.minecraft.client.MinecraftClient access$200(HUDModule instance) { return instance.mc; }
   static net.minecraft.client.MinecraftClient access$300(HUDModule instance) { return instance.mc; }
   static net.minecraft.client.MinecraftClient access$400(HUDModule instance) { return instance.mc; }
   static net.minecraft.client.MinecraftClient access$500(HUDModule instance) { return instance.mc; }
   static net.minecraft.client.MinecraftClient access$600(HUDModule instance) { return instance.mc; }
   static net.minecraft.client.MinecraftClient access$700(HUDModule instance) { return instance.mc; }
   static net.minecraft.client.MinecraftClient access$800(HUDModule instance) { return instance.mc; }
   static net.minecraft.client.MinecraftClient access$900(HUDModule instance) { return instance.mc; }
   static net.minecraft.client.MinecraftClient access$1000(HUDModule instance) { return instance.mc; }
   static net.minecraft.client.MinecraftClient access$1100(HUDModule instance) { return instance.mc; }
   static net.minecraft.client.MinecraftClient access$1200(HUDModule instance) { return instance.mc; }
   static net.minecraft.client.MinecraftClient access$1300(HUDModule instance) { return instance.mc; }
   static net.minecraft.client.MinecraftClient access$1400(HUDModule instance) { return instance.mc; }
   static net.minecraft.client.MinecraftClient access$1500(HUDModule instance) { return instance.mc; }
   static net.minecraft.client.MinecraftClient access$1600(HUDModule instance) { return instance.mc; }
   static net.minecraft.client.MinecraftClient access$1700(HUDModule instance) { return instance.mc; }
   static net.minecraft.client.MinecraftClient access$1800(HUDModule instance) { return instance.mc; }
   static net.minecraft.client.MinecraftClient access$1900(HUDModule instance) { return instance.mc; }
}
