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
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.vertex.VertexFormat.DrawMode;
import java.awt.Color;
import java.nio.ByteBuffer;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.Set;
import java.util.function.Supplier;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.Framebuffer;
import net.minecraft.client.gl.SimpleFramebuffer;
import net.minecraft.client.gl.UniformType;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.render.entity.state.LivingEntityRenderState;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.client.util.BufferAllocator;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.Entity;
import net.minecraft.util.Identifier;
import org.joml.Matrix4f;
import org.joml.Matrix4fStack;
import org.lwjgl.BufferUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import vamp.gui.kui.UiPalette;
import vamp.module.Module;
import vamp.module.ModuleCategory;
import vamp.module.setting.BooleanSetting;
import vamp.module.setting.ColorSetting;
import vamp.module.setting.ModeSetting;
import vamp.module.setting.NumberSetting;
import vamp.module.setting.Setting;
import vamp.module.setting.SettingVisibilityRules;
import vamp.utils.TextValue;

/**
 * Chams: players (and your first-person hands and held items) drawn as a one-colour silhouette with a
 * pattern on it, an outline and a soft glow, optionally visible through walls.
 *
 * Bodies: while a player is drawn, its posed model is recorded with a pattern texture in place of the skin
 * (red = pattern line, green = plain), the normal model is hidden, and after the world the recorded bodies
 * are drawn into their own buffer and run through the chams shader. Hands: captured exactly like Glass Hands
 * and run through the same shader, with the pattern made in screen space.
 */
public final class Chams extends Module {
   private static final Logger LOGGER = LoggerFactory.getLogger("Vamp");
   private static final List<String> PATTERNS = List.of("None", "Shattered", "Scales", "Hex Shield", "Circuit", "Galaxy", "Hologram", "Molten");

   private static final RenderPipeline COMPOSITE = RenderPipeline.builder(new RenderPipeline.Snippet[0])
      .withLocation(Identifier.of("vamp", "pipeline/chams"))
      .withVertexShader("core/screenquad")
      .withFragmentShader(Identifier.of("vamp", "core/chams"))
      .withSampler("MaskSampler")
      .withUniform("ChamsConfig", UniformType.UNIFORM_BUFFER)
      .withBlend(BlendFunction.TRANSLUCENT_PREMULTIPLIED_ALPHA)
      .withColorWrite(true, false)
      .withDepthWrite(false)
      .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
      .withVertexFormat(VertexFormats.EMPTY, DrawMode.TRIANGLES)
      .build();
   private static final Supplier<String> PASS_LABEL = () -> "Vamp chams";

   /** The enabled instance; read by the render mixins. */
   public static volatile Chams active;

   // who
   private final BooleanSetting self = new BooleanSetting(TextValue.of("Self"), true);
   private final BooleanSetting others = new BooleanSetting(TextValue.of("Others"), true);
   private final BooleanSetting hands = new BooleanSetting(TextValue.of("Hands"), true);
   private final BooleanSetting throughWalls = new BooleanSetting(TextValue.of("Through Walls"), false);
   // fill
   private final ModeSetting fillMode = new ModeSetting(TextValue.of("Color Mode"), "Theme", List.of("Theme", "Custom", "Rainbow"));
   private final ColorSetting fillColor = new ColorSetting(TextValue.of("Color"), 0xFF9D6BFF);
   private final NumberSetting fillOpacity = new NumberSetting(TextValue.of("Fill Opacity"), 0.0, 1.0, 1.0, 0.05);
   private final NumberSetting shading = new NumberSetting(TextValue.of("Shading"), 0.0, 1.0, 0.55, 0.05);
   // pattern
   private final ModeSetting pattern = new ModeSetting(TextValue.of("Pattern"), "Shattered", PATTERNS);
   private final ModeSetting patternMode = new ModeSetting(TextValue.of("Pattern Color Mode"), "Theme", List.of("Theme", "Custom", "Rainbow"));
   private final ColorSetting patternColor = new ColorSetting(TextValue.of("Pattern Color"), 0xFFFFFFFF);
   private final NumberSetting patternOpacity = new NumberSetting(TextValue.of("Pattern Opacity"), 0.0, 1.0, 1.0, 0.05);
   private final NumberSetting patternScale = new NumberSetting(TextValue.of("Pattern Scale"), 1.0, 5.0, 3.0, 1.0);
   // outline
   private final BooleanSetting outline = new BooleanSetting(TextValue.of("Outline"), true);
   private final NumberSetting outlineWidth = new NumberSetting(TextValue.of("Outline Width"), 1.0, 6.0, 2.0, 0.5);
   private final ModeSetting outlineMode = new ModeSetting(TextValue.of("Outline Color Mode"), "Theme", List.of("Theme", "Custom", "Rainbow"));
   private final ColorSetting outlineColor = new ColorSetting(TextValue.of("Outline Color"), 0xFFFFFFFF);
   private final NumberSetting glow = new NumberSetting(TextValue.of("Glow"), 0.0, 16.0, 6.0, 1.0);
   private final BooleanSetting pulse = new BooleanSetting(TextValue.of("Pulse"), false);

   private static SimpleFramebuffer hand;
   private static SimpleFramebuffer bodyFb;
   private static GpuBuffer configBuffer;
   private static GpuBufferSlice configSlice;
   private static ByteBuffer configData;
   private static boolean capturing;
   private static boolean warned;

   // bodies of this frame
   private static final Set<Object> bodyStates = Collections.newSetFromMap(new IdentityHashMap<>());
   private static boolean worldPass;
   private static boolean shadersOk;
   private static boolean bodyRecorded;
   private static BufferAllocator bodyAllocator;
   private static VertexConsumerProvider.Immediate bodyImmediate;

   // pattern textures, made on first use for each pattern and scale
   private static final Map<String, Identifier> patternTextures = new HashMap<>();

   public Chams() {
      super(TextValue.of("Chams"), TextValue.of("Colored players"), -1, ModuleCategory.RENDER);
      this.addSettings(new Setting[]{
         this.self, this.others, this.hands, this.throughWalls,
         this.fillMode, this.fillColor, this.fillOpacity, this.shading,
         this.pattern, this.patternMode, this.patternColor, this.patternOpacity, this.patternScale,
         this.outline, this.outlineWidth, this.outlineMode, this.outlineColor, this.glow, this.pulse
      });
      SettingVisibilityRules.set(this.fillColor, () -> this.fillMode.getMode().equals("Custom"));
      SettingVisibilityRules.set(this.patternMode, this::hasPattern);
      SettingVisibilityRules.set(this.patternColor, () -> this.hasPattern() && this.patternMode.getMode().equals("Custom"));
      SettingVisibilityRules.set(this.patternOpacity, this::hasPattern);
      SettingVisibilityRules.set(this.patternScale, this::hasPattern);
      SettingVisibilityRules.set(this.outlineWidth, this.outline::getValue);
      SettingVisibilityRules.set(this.outlineMode, this.outline::getValue);
      SettingVisibilityRules.set(this.outlineColor, () -> this.outline.getValue() && this.outlineMode.getMode().equals("Custom"));
      SettingVisibilityRules.set(this.glow, this.outline::getValue);
   }

   private boolean hasPattern() {
      return !this.pattern.getMode().equals("None");
   }

   @Override
   public void onEnable() {
      active = this;
      super.onEnable();
   }

   @Override
   public void onDisable() {
      active = null;
      if (RenderSystem.isOnRenderThread()) {
         release();
      } else {
         MinecraftClient.getInstance().execute(Chams::releaseIfOff);
      }
      super.onDisable();
   }

   private static void releaseIfOff() {
      if (active == null) {
         release();
      }
   }

   // ------------------------------------------------------------------ bodies (called by the mixins)

   /** Marks a player's render state as chams for this frame; set by PlayerEntityRendererGlassBodyMixin. */
   public static void applyBody(Entity entity, PlayerEntityRenderState state) {
      Chams module = active;
      if (module == null) {
         return;
      }
      MinecraftClient mc = MinecraftClient.getInstance();
      boolean isMe = entity == mc.player;
      if (isMe ? module.self.getValue() : module.others.getValue()) {
         bodyStates.add(state);
      }
   }

   public static void beginWorldPass() {
      worldPass = true;
      discardBody();
      Chams module = active;
      shadersOk = false;
      if (module != null && !ShaderPackCheck.inUse()) {
         GpuDevice device = RenderSystem.getDevice();
         shadersOk = device != null && ready(device);
      }
   }

   public static void endWorldPass() {
      worldPass = false;
      bodyStates.clear();
   }

   /** True while this body's normal model must not be drawn because the chams version replaces it. */
   public static boolean hidesBody(LivingEntityRenderState state) {
      return worldPass && shadersOk && state != null && bodyStates.contains(state);
   }

   public static boolean wantsBody(PlayerEntityRenderState state) {
      return hidesBody(state);
   }

   public static boolean hasBody() {
      return bodyRecorded;
   }

   /** Called while a chams player is submitted for drawing: remember the posed body with the pattern texture. */
   public static void recordBody(PlayerEntityRenderState state, PlayerEntityModel model, MatrixStack matrices, int light) {
      Chams module = active;
      if (module == null) {
         return;
      }
      try {
         if (bodyImmediate == null) {
            bodyAllocator = new BufferAllocator(1 << 17);
            bodyImmediate = VertexConsumerProvider.immediate(bodyAllocator);
         }
         model.setAngles(state);
         // the outer skin layer (hat, jacket, sleeves, trousers) sits a little outside the body and is normally
         // see-through; with a solid pattern it would make the player look bigger, so only the base body is drawn
         boolean hat = model.hat.visible, jacket = model.jacket.visible, ls = model.leftSleeve.visible, rs = model.rightSleeve.visible;
         boolean lp = model.leftPants.visible, rp = model.rightPants.visible;
         model.hat.visible = false;
         model.jacket.visible = false;
         model.leftSleeve.visible = false;
         model.rightSleeve.visible = false;
         model.leftPants.visible = false;
         model.rightPants.visible = false;
         try {
            VertexConsumer consumer = bodyImmediate.getBuffer(RenderLayers.entityTranslucent(module.patternTexture()));
            model.render(matrices, consumer, light, OverlayTexture.DEFAULT_UV, -1);
         } finally {
            model.hat.visible = hat;
            model.jacket.visible = jacket;
            model.leftSleeve.visible = ls;
            model.rightSleeve.visible = rs;
            model.leftPants.visible = lp;
            model.rightPants.visible = rp;
         }
         bodyRecorded = true;
      } catch (RuntimeException e) {
         LOGGER.warn("Chams body failed, using the normal body", e);
         shadersOk = false;
         discardBody();
      }
   }

   // ------------------------------------------------------------------ the player beside the menu

   /** True for the menu's player model while Chams is on for yourself: its normal body is replaced by drawPreview. */
   public static boolean hidesPreview(LivingEntityRenderState state) {
      Chams module = active;
      return module != null && module.self.getValue() && PreviewMarks.has(state) && QueueHelper.available();
   }

   /**
    * Chams on the menu's player model: the base body (no outer skin layer) drawn twice through the render queue,
    * with the pattern's shaded fill in the fill colour, then its lines in the pattern colour.
    */
   public static void drawPreview(PlayerEntityRenderState state, PlayerEntityModel model, MatrixStack matrices,
                                  net.minecraft.client.render.command.OrderedRenderCommandQueue queue, int light) {
      Chams module = active;
      if (module == null) {
         return;
      }
      int pattern = PATTERNS.indexOf(module.pattern.getMode());
      double cells = 512.0 / (8.0 * (2.0 + module.patternScale.getIntValue() * 1.5));
      int fill = module.color(module.fillMode, module.fillColor, UiPalette.accent(1.0F), 0.0F);
      int line = module.color(module.patternMode, module.patternColor, UiPalette.light(1.0F), 0.15F);
      int fillArgb = ((int)(255 * Math.max(0.15F, module.fillOpacity.getFloatValue())) << 24) | (fill & 0xFFFFFF);
      Identifier fillTex = pattern > 0 ? vamp.visuals.PatternTex.get(pattern, cells, false) : vamp.visuals.PatternTex.get(1, cells, false);
      QueueHelper.submit(queue, matrices, RenderLayers.entityTranslucent(fillTex), (entry, vc) ->
         renderBase(state, model, entry, vc, light, pattern > 0 ? fillArgb : fillArgb));
      if (pattern > 0 && module.patternOpacity.getFloatValue() > 0.01F) {
         int lineArgb = ((int)(255 * module.patternOpacity.getFloatValue()) << 24) | (line & 0xFFFFFF);
         Identifier lineTex = vamp.visuals.PatternTex.get(pattern, cells, true);
         QueueHelper.submit(queue, matrices, RenderLayers.entityTranslucent(lineTex), (entry, vc) ->
            renderBase(state, model, entry, vc, light, lineArgb));
      }
   }

   private static void renderBase(PlayerEntityRenderState state, PlayerEntityModel model, MatrixStack.Entry entry, VertexConsumer vc, int light, int argb) {
      MatrixStack ms = new MatrixStack();
      ms.peek().getPositionMatrix().set(entry.getPositionMatrix());
      ms.peek().getNormalMatrix().set(entry.getNormalMatrix());
      model.setAngles(state); // the model is shared, so pose it again for this player
      boolean hat = model.hat.visible, jacket = model.jacket.visible, ls = model.leftSleeve.visible, rs = model.rightSleeve.visible;
      boolean lp = model.leftPants.visible, rp = model.rightPants.visible;
      model.hat.visible = false;
      model.jacket.visible = false;
      model.leftSleeve.visible = false;
      model.rightSleeve.visible = false;
      model.leftPants.visible = false;
      model.rightPants.visible = false;
      try {
         model.render(ms, vc, light, OverlayTexture.DEFAULT_UV, argb);
      } finally {
         model.hat.visible = hat;
         model.jacket.visible = jacket;
         model.leftSleeve.visible = ls;
         model.rightSleeve.visible = rs;
         model.leftPants.visible = lp;
         model.rightPants.visible = rp;
      }
   }

   private static void discardBody() {
      bodyRecorded = false;
      bodyImmediate = null;
      if (bodyAllocator != null) {
         bodyAllocator.close();
         bodyAllocator = null;
      }
   }

   /** After the world is drawn: draw the recorded bodies into their own buffer and run the chams shader over them. */
   public static void renderBodies(Matrix4f positionMatrix) {
      if (!bodyRecorded || bodyImmediate == null) {
         return;
      }
      bodyRecorded = false;
      MinecraftClient mc = MinecraftClient.getInstance();
      Framebuffer main = mc.getFramebuffer();
      Chams module = active;
      GpuDevice device = RenderSystem.getDevice();
      boolean ok = module != null && shadersOk && !capturing
         && RenderSystem.outputColorTextureOverride == null && RenderSystem.outputDepthTextureOverride == null
         && main.getColorAttachment() != null && main.getDepthAttachmentView() != null
         && main.textureWidth > 0 && main.textureHeight > 0;

      Matrix4fStack modelView = RenderSystem.getModelViewStack();
      modelView.pushMatrix();
      modelView.mul(positionMatrix);
      try {
         if (!ok) {
            bodyImmediate.draw(); // never let a player vanish: draw the recorded body plainly
            return;
         }
         ensureShared(device);
         if (bodyFb == null) {
            bodyFb = new SimpleFramebuffer("Vamp chams body", main.textureWidth, main.textureHeight, true);
         } else if (bodyFb.textureWidth != main.textureWidth || bodyFb.textureHeight != main.textureHeight) {
            bodyFb.resize(main.textureWidth, main.textureHeight);
         }
         device.createCommandEncoder().clearColorAndDepthTextures(bodyFb.getColorAttachment(), 0, bodyFb.getDepthAttachment(), 1.0);
         RenderSystem.outputColorTextureOverride = bodyFb.getColorAttachmentView();
         // through walls: test only against the bodies themselves; otherwise walls and mobs still hide them
         RenderSystem.outputDepthTextureOverride = module.throughWalls.getValue() ? bodyFb.getDepthAttachmentView() : main.getDepthAttachmentView();
         try {
            bodyImmediate.draw();
         } finally {
            RenderSystem.outputColorTextureOverride = null;
            RenderSystem.outputDepthTextureOverride = null;
         }
      } finally {
         modelView.popMatrix();
      }
      if (ok) {
         module.compose(bodyFb.getColorAttachmentView(), false);
      }
   }

   // ------------------------------------------------------------------ first-person hands (called by the mixin)

   public static boolean beginCapture() {
      Chams module = active;
      if (module == null || capturing || !module.hands.getValue()) {
         return false;
      }
      if (RenderSystem.outputColorTextureOverride != null || RenderSystem.outputDepthTextureOverride != null) {
         return false;
      }
      MinecraftClient mc = MinecraftClient.getInstance();
      Framebuffer main = mc.getFramebuffer();
      if (mc.world == null || mc.gameRenderer.isRenderingPanorama() || main.getColorAttachment() == null
         || main.textureWidth <= 0 || main.textureHeight <= 0 || ShaderPackCheck.inUse()) {
         return false;
      }
      GpuDevice device = RenderSystem.getDevice();
      if (!ready(device)) {
         return false;
      }
      ensureShared(device);
      if (hand == null) {
         hand = new SimpleFramebuffer("Vamp chams hands", main.textureWidth, main.textureHeight, true);
      } else if (hand.textureWidth != main.textureWidth || hand.textureHeight != main.textureHeight) {
         hand.resize(main.textureWidth, main.textureHeight);
      }
      device.createCommandEncoder().clearColorAndDepthTextures(hand.getColorAttachment(), 0, hand.getDepthAttachment(), 1.0);
      RenderSystem.outputColorTextureOverride = hand.getColorAttachmentView();
      RenderSystem.outputDepthTextureOverride = hand.getDepthAttachmentView();
      capturing = true;
      return true;
   }

   public static void endCapture(boolean drawn) {
      if (!capturing) {
         return;
      }
      capturing = false;
      RenderSystem.outputColorTextureOverride = null;
      RenderSystem.outputDepthTextureOverride = null;
      Chams module = active;
      if (drawn && module != null) {
         module.compose(hand.getColorAttachmentView(), true);
      }
   }

   // ------------------------------------------------------------------ shader

   private static boolean ready(GpuDevice device) {
      if (device.precompilePipeline(COMPOSITE).isValid()) {
         warned = false;
         return true;
      }
      if (!warned) {
         warned = true;
         LOGGER.warn("Chams shader did not compile; players are drawn as usual");
      }
      return false;
   }

   private static void ensureShared(GpuDevice device) {
      if (configBuffer == null) {
         configBuffer = device.createBuffer(() -> "Vamp chams config", 136, 80L);
         configSlice = configBuffer.slice();
         configData = BufferUtils.createByteBuffer(80);
      }
   }

   private void compose(GpuTextureView mask, boolean handsMode) {
      Framebuffer main = MinecraftClient.getInstance().getFramebuffer();
      CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
      float scale = Math.max(1.0F, (float)main.textureHeight / 1080.0F);
      float time = (float)((System.nanoTime() / 1.0E9) % 10000.0);

      putColor(0, this.color(this.fillMode, this.fillColor, UiPalette.accent(1.0F), 0.0F), this.fillOpacity.getFloatValue());
      putColor(16, this.color(this.patternMode, this.patternColor, UiPalette.light(1.0F), 0.15F),
         this.hasPattern() ? this.patternOpacity.getFloatValue() : 0.0F);
      putColor(32, this.color(this.outlineMode, this.outlineColor, UiPalette.light(1.0F), 0.3F),
         this.outline.getValue() ? 1.0F : 0.0F);
      configData.putFloat(48, this.outlineWidth.getFloatValue() * scale);
      configData.putFloat(52, this.glow.getFloatValue() * scale);
      configData.putFloat(56, this.shading.getFloatValue());
      configData.putFloat(60, time);
      configData.putFloat(64, handsMode ? 1.0F : 0.0F);
      configData.putFloat(68, (float)PATTERNS.indexOf(this.pattern.getMode()));
      configData.putFloat(72, (6.0F + this.patternScale.getFloatValue() * 5.0F) * scale);
      configData.putFloat(76, this.pulse.getValue() ? 1.0F : 0.0F);
      encoder.writeToBuffer(configSlice, configData);

      try (RenderPass pass = encoder.createRenderPass(PASS_LABEL, main.getColorAttachmentView(), OptionalInt.empty())) {
         pass.setPipeline(COMPOSITE);
         pass.setUniform("ChamsConfig", configSlice);
         pass.bindTexture("MaskSampler", mask, RenderSystem.getSamplerCache().get(FilterMode.LINEAR));
         pass.draw(0, 3);
      }
   }

   private int color(ModeSetting mode, ColorSetting custom, int theme, float hueShift) {
      String m = mode.getMode();
      if (m.equals("Custom")) {
         return custom.getArgb();
      }
      if (m.equals("Rainbow")) {
         float h = (float)((System.currentTimeMillis() % 5000L) / 5000.0) + hueShift;
         return Color.HSBtoRGB(h - (float)Math.floor(h), 0.6F, 1.0F);
      }
      return theme;
   }

   private static void putColor(int offset, int argb, float w) {
      configData.putFloat(offset, (float)(argb >> 16 & 0xFF) / 255.0F);
      configData.putFloat(offset + 4, (float)(argb >> 8 & 0xFF) / 255.0F);
      configData.putFloat(offset + 8, (float)(argb & 0xFF) / 255.0F);
      configData.putFloat(offset + 12, w);
   }

   // ------------------------------------------------------------------ pattern textures

   /** Texture for the body: red = pattern line, green = per-cell value, blue = 1 (tells the shader how lit it is). */
   private Identifier patternTexture() {
      String name = this.pattern.getMode();
      int scale = this.patternScale.getIntValue();
      String key = name.toLowerCase(java.util.Locale.ROOT).replace(' ', '_') + "_v2_" + scale;
      Identifier id = patternTextures.get(key);
      if (id == null) {
         id = Identifier.of("vamp", "chams/" + key);
         MinecraftClient.getInstance().getTextureManager().registerTexture(id, makePattern(PATTERNS.indexOf(name), scale, "Vamp chams " + key));
         patternTextures.put(key, id);
      }
      return id;
   }

   static NativeImageBackedTexture makePattern(int pattern, int scale, String label) {
      int size = 512;
      NativeImage img = new NativeImage(size, size, false);
      // one skin pixel = 8 texels; cells are a few skin pixels wide
      double cell = 8.0 * (2.0 + scale * 1.5);
      for (int y = 0; y < size; y++) {
         for (int x = 0; x < size; x++) {
            double[] v = PatternMath.sample(pattern, x / cell, y / cell);
            int r = (int)Math.round(255 * Math.max(0.0, Math.min(1.0, v[0])));
            int g = (int)Math.round(255 * Math.max(0.0, Math.min(1.0, v[1])));
            img.setColorArgb(x, y, 0xFF0000FF | (r << 16) | (g << 8));
         }
      }
      return new NativeImageBackedTexture(() -> label, img);
   }

   private static void release() {
      if (capturing) {
         capturing = false;
         RenderSystem.outputColorTextureOverride = null;
         RenderSystem.outputDepthTextureOverride = null;
      }
      discardBody();
      bodyStates.clear();
      if (bodyFb != null) {
         bodyFb.delete();
         bodyFb = null;
      }
      if (hand != null) {
         hand.delete();
         hand = null;
      }
      if (configBuffer != null) {
         configBuffer.close();
         configBuffer = null;
      }
      configSlice = null;
      configData = null;
   }
}
