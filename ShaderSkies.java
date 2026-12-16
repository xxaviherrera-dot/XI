package vamp.module.modules.render;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.DepthTestFunction;
import com.mojang.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.systems.GpuDevice;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.vertex.VertexFormat.DrawMode;
import java.awt.Color;
import java.nio.ByteBuffer;
import java.util.List;
import java.util.OptionalInt;
import java.util.function.Supplier;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.Framebuffer;
import net.minecraft.client.gl.UniformType;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.Identifier;
import net.minecraft.world.World;
import org.joml.Matrix4f;
import org.lwjgl.BufferUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import vamp.event.EventHandler;
import vamp.event.EventPriority;
import vamp.event.events.WorldRenderEvent;
import vamp.gui.kui.UiPalette;
import vamp.module.Module;
import vamp.module.ModuleCategory;
import vamp.module.setting.BooleanSetting;
import vamp.module.setting.ColorSetting;
import vamp.module.setting.ModeSetting;
import vamp.module.setting.NumberSetting;
import vamp.module.setting.Setting;
import vamp.module.setting.SettingVisibilityRules;
import vamp.utils.ProjectionInfo;
import vamp.utils.TextValue;

/**
 * Shader Skies: animated skies (assets/vamp/shaders/core/shader_sky.fsh), ported from the Shader Skies mod and
 * extended. Instead of hooking Minecraft's sky renderer, the sky is drawn after the world over every pixel where
 * only sky is visible (depth at the far plane), so it works without mixins and the rain's puddles reflect it.
 * The vanilla sun, moon and stars are covered, as in the original mod.
 */
public final class ShaderSkies extends Module {
   private static final Logger LOGGER = LoggerFactory.getLogger("Vamp");
   private static final List<String> SKIES = List.of("Nebula", "Lines", "Aurora", "Galaxy", "Synthwave", "Twilight", "Void Rift");
   private static final int CONFIG_BYTES = 192;

   /** Colours each sky had in the original mod (colour 1, colour 2), for the "Sky Default" colour mode. */
   private static final float[][][] DEFAULTS = {
      {{0.55F, 0.05F, 0.65F}, {0.05F, 0.35F, 1.0F}},  // nebula
      {{1.0F, 1.0F, 1.0F}, {0.78F, 0.88F, 1.0F}},     // lines
      {{0.1F, 1.0F, 0.45F}, {0.7F, 0.2F, 0.9F}},      // aurora
      {{0.55F, 0.6F, 1.0F}, {1.0F, 0.75F, 0.5F}},     // galaxy
      {{0.95F, 0.2F, 0.75F}, {1.0F, 0.55F, 0.2F}},    // synthwave
      {{0.45F, 0.3F, 0.95F}, {1.0F, 0.5F, 0.35F}},    // twilight
      {{0.7F, 0.25F, 1.0F}, {0.15F, 0.55F, 0.75F}}    // void rift
   };

   private static final RenderPipeline SKY = RenderPipeline.builder(new RenderPipeline.Snippet[0])
      .withLocation(Identifier.of("vamp", "pipeline/shader_sky"))
      .withVertexShader("core/screenquad")
      .withFragmentShader(Identifier.of("vamp", "core/shader_sky"))
      .withSampler("DepthSampler")
      .withUniform("SkyConfig", UniformType.UNIFORM_BUFFER)
      .withBlend(BlendFunction.TRANSLUCENT_PREMULTIPLIED_ALPHA)
      .withColorWrite(true, false)
      .withDepthWrite(false)
      .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
      .withVertexFormat(VertexFormats.EMPTY, DrawMode.TRIANGLES)
      .build();
   private static final Supplier<String> PASS_LABEL = () -> "Vamp shader sky";

   private final ModeSetting sky = new ModeSetting(TextValue.of("Sky"), "Nebula", SKIES);
   private final NumberSetting speed = new NumberSetting(TextValue.of("Speed"), 0.0, 3.0, 1.0, 0.05);
   private final NumberSetting amount = new NumberSetting(TextValue.of("Amount"), 1.0, 12.0, 5.0, 1.0);
   private final NumberSetting glow = new NumberSetting(TextValue.of("Glow"), 0.0, 3.0, 1.0, 0.05);
   private final NumberSetting wiggle = new NumberSetting(TextValue.of("Wiggle"), 0.0, 1.0, 0.3, 0.05);
   private final BooleanSetting stars = new BooleanSetting(TextValue.of("Stars"), true);
   private final ModeSetting colorMode = new ModeSetting(TextValue.of("Color Mode"), "Theme", List.of("Theme", "Custom", "Sky Default", "Rainbow"));
   private final ColorSetting color1 = new ColorSetting(TextValue.of("Color 1"), 0xFF9D6BFF);
   private final ColorSetting color2 = new ColorSetting(TextValue.of("Color 2"), 0xFF5AC8FF);
   private final NumberSetting opacity = new NumberSetting(TextValue.of("Opacity"), 0.1, 1.0, 1.0, 0.05);
   private final NumberSetting dayFade = new NumberSetting(TextValue.of("Day Fade"), 0.0, 1.0, 0.0, 0.05);
   private final BooleanSetting overworldOnly = new BooleanSetting(TextValue.of("Overworld Only"), true);

   private GpuBuffer configBuffer;
   private GpuBufferSlice configSlice;
   private ByteBuffer configData;
   private boolean warned;
   private float skyTime;
   private long lastNanos;

   public ShaderSkies() {
      super(TextValue.of("Shader Skies"), TextValue.of("Animated shader skies"), -1, ModuleCategory.RENDER);
      this.addSettings(new Setting[]{
         this.sky, this.speed, this.amount, this.glow, this.wiggle, this.stars,
         this.colorMode, this.color1, this.color2, this.opacity, this.dayFade, this.overworldOnly
      });
      SettingVisibilityRules.set(this.color1, () -> this.colorMode.getMode().equals("Custom"));
      SettingVisibilityRules.set(this.color2, () -> this.colorMode.getMode().equals("Custom"));
   }

   @Override
   public void onDisable() {
      if (RenderSystem.isOnRenderThread()) {
         this.release();
      } else {
         MinecraftClient.getInstance().execute(() -> {
            if (!this.isEnabled()) {
               this.release();
            }
         });
      }
      super.onDisable();
   }

   private void release() {
      if (this.configBuffer != null) {
         this.configBuffer.close();
         this.configBuffer = null;
      }
      this.configSlice = null;
      this.configData = null;
   }

   // HIGH: runs before Rain and other world effects, so they draw on top of the sky
   @EventHandler(priority = EventPriority.HIGH)
   public void onWorldRender(WorldRenderEvent e) {
      MinecraftClient mc = MinecraftClient.getInstance();
      ClientWorld world = mc.world;
      if (world == null || mc.player == null || mc.gameRenderer.isRenderingPanorama()) {
         return;
      }
      if (RenderSystem.outputColorTextureOverride != null || RenderSystem.outputDepthTextureOverride != null || ShaderPackCheck.inUse()) {
         return;
      }
      if (this.overworldOnly.getValue() && world.getRegistryKey() != World.OVERWORLD) {
         return;
      }
      Framebuffer fb = mc.getFramebuffer();
      if (fb.getColorAttachment() == null || fb.getDepthAttachmentView() == null || fb.textureWidth <= 0 || fb.textureHeight <= 0) {
         return;
      }
      long now = System.nanoTime();
      float dt = this.lastNanos == 0L ? 0.0F : Math.min(0.1F, (now - this.lastNanos) / 1.0E9F);
      this.lastNanos = now;
      this.skyTime = (this.skyTime + dt * this.speed.getFloatValue()) % 100000.0F;

      float alpha = this.opacity.getFloatValue() * (1.0F - this.dayFade.getFloatValue() * daylight(world, e.tickDelta));
      if (alpha < 0.01F) {
         return;
      }
      GpuDevice device = RenderSystem.getDevice();
      if (!this.ready(device)) {
         return;
      }
      if (this.configBuffer == null) {
         this.configBuffer = device.createBuffer(() -> "Vamp shader sky config", 136, (long)CONFIG_BYTES);
         this.configSlice = this.configBuffer.slice();
         this.configData = BufferUtils.createByteBuffer(CONFIG_BYTES);
      }
      this.writeConfig(e, alpha);
      CommandEncoder encoder = device.createCommandEncoder();
      encoder.writeToBuffer(this.configSlice, this.configData);
      try (RenderPass pass = encoder.createRenderPass(PASS_LABEL, fb.getColorAttachmentView(), OptionalInt.empty())) {
         pass.setPipeline(SKY);
         pass.setUniform("SkyConfig", this.configSlice);
         pass.bindTexture("DepthSampler", fb.getDepthAttachmentView(), RenderSystem.getSamplerCache().get(FilterMode.NEAREST));
         pass.draw(0, 3);
      }
   }

   /** 1 at noon, 0 at night, smooth around sunrise and sunset (time 0 = sunrise, 6000 = noon). */
   private static float daylight(ClientWorld world, float tickDelta) {
      double tod = (((world.getTimeOfDay() % 24000L) + 24000L) % 24000L) / 24000.0;
      float sun = (float)Math.sin(tod * Math.PI * 2.0);
      return Math.max(0.0F, Math.min(1.0F, sun * 2.0F + 0.5F));
   }

   private boolean ready(GpuDevice device) {
      if (device.precompilePipeline(SKY).isValid()) {
         this.warned = false;
         return true;
      }
      if (!this.warned) {
         this.warned = true;
         LOGGER.warn("Shader sky did not compile; the normal sky is kept");
      }
      return false;
   }

   private void writeConfig(WorldRenderEvent e, float alpha) {
      new Matrix4f(ProjectionInfo.projection).invert().get(0, this.configData);
      new Matrix4f(e.matrix4f).invert().get(64, this.configData);
      this.vec(128, this.skyTime, this.amount.getFloatValue(), this.glow.getFloatValue(), this.wiggle.getFloatValue());
      int index = Math.max(0, SKIES.indexOf(this.sky.getMode()));
      float[] a;
      float[] b;
      switch (this.colorMode.getMode()) {
         case "Custom" -> {
            a = rgb(this.color1.getArgb());
            b = rgb(this.color2.getArgb());
         }
         case "Sky Default" -> {
            a = DEFAULTS[index][0];
            b = DEFAULTS[index][1];
         }
         case "Rainbow" -> {
            float h = (float)((System.currentTimeMillis() % 20000L) / 20000.0);
            a = rgb(Color.HSBtoRGB(h, 0.7F, 1.0F));
            b = rgb(Color.HSBtoRGB(h + 0.33F, 0.7F, 1.0F));
         }
         default -> {
            // theme: the accent, and the accent turned a little around the colour wheel
            int accent = UiPalette.accent(1.0F);
            a = rgb(accent);
            float[] hsb = Color.RGBtoHSB(accent >> 16 & 0xFF, accent >> 8 & 0xFF, accent & 0xFF, null);
            b = rgb(Color.HSBtoRGB(hsb[0] - 0.12F, Math.min(1.0F, hsb[1] * 0.9F), Math.max(0.75F, hsb[2])));
         }
      }
      this.vec(144, a[0], a[1], a[2], alpha);
      this.vec(160, b[0], b[1], b[2], (float)index);
      this.vec(176, this.stars.getValue() ? 1.0F : 0.0F, 0.0F, 0.0F, 0.0F);
   }

   private static float[] rgb(int argb) {
      return new float[]{(argb >> 16 & 0xFF) / 255.0F, (argb >> 8 & 0xFF) / 255.0F, (argb & 0xFF) / 255.0F};
   }

   private void vec(int offset, float x, float y, float z, float w) {
      this.configData.putFloat(offset, x);
      this.configData.putFloat(offset + 4, y);
      this.configData.putFloat(offset + 8, z);
      this.configData.putFloat(offset + 12, w);
   }
}
