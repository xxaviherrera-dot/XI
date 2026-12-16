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
import java.nio.ByteBuffer;
import java.util.List;
import java.util.OptionalInt;
import java.util.function.Supplier;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.Framebuffer;
import net.minecraft.client.gl.SimpleFramebuffer;
import net.minecraft.client.gl.UniformType;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.render.entity.state.LivingEntityRenderState;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import net.minecraft.client.util.BufferAllocator;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.Entity;
import org.joml.Matrix4f;
import org.joml.Matrix4fStack;
import net.minecraft.util.Identifier;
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
 * Glass Hands: your hands and held items turn into frosted glass. The hand is drawn into its own buffer,
 * the scene behind it is blurred, and the two are combined with a tint and a glowing edge.
 * HeldItemRendererGlassMixin calls beginCapture / endCapture around the hand drawing.
 *
 * In third person (F5) the same treatment is given to your whole body: the body is drawn into its own buffer
 * (instead of the world), and then goes through exactly the same glass shader as the hands.
 */
public final class GlassHands extends Module {
   private static final Logger LOGGER = LoggerFactory.getLogger("Vamp");

   private static final RenderPipeline COMPOSITE = RenderPipeline.builder(new RenderPipeline.Snippet[0])
      .withLocation(Identifier.of("vamp", "pipeline/glass_hands"))
      .withVertexShader("core/screenquad")
      .withFragmentShader(Identifier.of("vamp", "core/glass_hands"))
      .withSampler("HandSampler")
      .withSampler("BlurSampler")
      .withUniform("GlassConfig", UniformType.UNIFORM_BUFFER)
      .withBlend(BlendFunction.TRANSLUCENT_PREMULTIPLIED_ALPHA)
      .withColorWrite(true, false)
      .withDepthWrite(false)
      .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
      .withVertexFormat(VertexFormats.EMPTY, DrawMode.TRIANGLES)
      .build();
   private static final Supplier<String> PASS_LABEL = () -> "Vamp glass hands";
   private static final Supplier<String> BUFFER_LABEL = () -> "Vamp glass hands config";

   /** The enabled instance; read by the hand-render mixin. */
   public static volatile GlassHands active;

   private final BooleanSetting glassBody = new BooleanSetting(TextValue.of("Glass Body (F5)"), true);
   private final NumberSetting strength = new NumberSetting(TextValue.of("Blur Strength"), 2.0, 40.0, 14.0, 1.0);
   private final NumberSetting quality = new NumberSetting(TextValue.of("Quality"), 1.0, 5.0, 3.0, 1.0);
   private final NumberSetting saturation = new NumberSetting(TextValue.of("Saturation"), 0.0, 2.0, 0.7, 0.1);
   private final ModeSetting tintMode = new ModeSetting(TextValue.of("Tint Mode"), "Theme", List.of("Theme", "Custom"));
   private final ColorSetting tintColor = new ColorSetting(TextValue.of("Tint Color"), 0xFFA020F0);
   private final NumberSetting tintIntensity = new NumberSetting(TextValue.of("Tint Intensity"), 0.0, 1.0, 0.2, 0.01);
   private final NumberSetting detail = new NumberSetting(TextValue.of("Hand Detail"), 0.0, 1.0, 0.6, 0.05);
   private final BooleanSetting edgeGlow = new BooleanSetting(TextValue.of("Edge Glow"), true);
   private final NumberSetting edgeStrength = new NumberSetting(TextValue.of("Edge Strength"), 0.0, 1.0, 0.6, 0.05);
   private final NumberSetting edgeReach = new NumberSetting(TextValue.of("Edge Width"), 1.0, 6.0, 2.0, 0.5);
   private final ModeSetting edgeMode = new ModeSetting(TextValue.of("Edge Color Mode"), "Theme", List.of("Theme", "Custom"));
   private final ColorSetting edgeColor = new ColorSetting(TextValue.of("Edge Color"), 0xFFC060FF);
   private final BooleanSetting shimmer = new BooleanSetting(TextValue.of("Shimmer"), true);
   private final NumberSetting shimmerSpeed = new NumberSetting(TextValue.of("Shimmer Speed"), 0.1, 2.0, 0.5, 0.1);

   private static SimpleFramebuffer hand;
   private static BlurChain blur;
   private static GpuBuffer configBuffer;
   private static GpuBufferSlice configSlice;
   private static ByteBuffer configData;
   private static boolean capturing;
   private static boolean warned;

   public GlassHands() {
      super(TextValue.of("Glass Hands"), TextValue.of("Frosted hands"), -1, ModuleCategory.RENDER);
      this.addSettings(new Setting[]{
         this.glassBody, this.strength, this.quality, this.saturation, this.tintMode, this.tintColor, this.tintIntensity, this.detail,
         this.edgeGlow, this.edgeStrength, this.edgeReach, this.edgeMode, this.edgeColor, this.shimmer, this.shimmerSpeed
      });
      SettingVisibilityRules.set(this.tintColor, () -> this.tintMode.getMode().equals("Custom"));
      SettingVisibilityRules.set(this.edgeStrength, this.edgeGlow::getValue);
      SettingVisibilityRules.set(this.edgeReach, this.edgeGlow::getValue);
      SettingVisibilityRules.set(this.edgeMode, this.edgeGlow::getValue);
      SettingVisibilityRules.set(this.edgeColor, () -> this.edgeGlow.getValue() && this.edgeMode.getMode().equals("Custom"));
      SettingVisibilityRules.set(this.shimmer, this.edgeGlow::getValue);
      SettingVisibilityRules.set(this.shimmerSpeed, () -> this.edgeGlow.getValue() && this.shimmer.getValue());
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
         MinecraftClient.getInstance().execute(GlassHands::releaseIfOff);
      }
      super.onDisable();
   }

   private static void releaseIfOff() {
      if (active == null) {
         release();
      }
   }

   // ------------------------------------------------------------------ glass body (third person)

   /** The render state of your own character while it should be glass; set by PlayerEntityRendererGlassBodyMixin. */
   public static volatile PlayerEntityRenderState localBodyState;
   private static boolean worldPass;
   private static boolean bodyShadersOk;
   private static boolean bodyRecorded;
   private static BufferAllocator bodyAllocator;
   private static VertexConsumerProvider.Immediate bodyImmediate;
   private static SimpleFramebuffer bodyFb;

   public static void applyBodyGlass(Entity entity, PlayerEntityRenderState state) {
      GlassHands module = active;
      MinecraftClient mc = MinecraftClient.getInstance();
      boolean mine = module != null && module.glassBody.getValue() && entity == mc.player
         && !mc.options.getPerspective().isFirstPerson();
      if (mine) {
         localBodyState = state;
      } else if (localBodyState == state) {
         localBodyState = null;
      }
   }

   /** Start of a world pass: drop anything left over and check the glass shaders are usable. */
   public static void beginWorldPass() {
      worldPass = true;
      discardBody();
      GlassHands module = active;
      bodyShadersOk = false;
      if (module != null && module.glassBody.getValue() && !ShaderPackCheck.inUse()) {
         GpuDevice device = RenderSystem.getDevice();
         bodyShadersOk = device != null && ready(device);
      }
   }

   public static void endWorldPass() {
      worldPass = false;
   }

   private static boolean bodyIsMine(Object state) {
      return worldPass && bodyShadersOk && state != null && state == localBodyState;
   }

   /** True while the normal body model must not be drawn because the glass version replaces it. */
   public static boolean hidesBody(LivingEntityRenderState state) {
      return bodyIsMine(state);
   }

   public static boolean wantsBody(PlayerEntityRenderState state) {
      return bodyIsMine(state);
   }

   public static boolean hasBody() {
      return bodyRecorded;
   }

   /** Called while your character is submitted for drawing: remember the posed body so it can be drawn glass later. */
   public static void recordBody(PlayerEntityRenderState state, PlayerEntityModel model, MatrixStack matrices, int light, Identifier skin) {
      try {
         if (skin == null) {
            bodyShadersOk = false;
            return;
         }
         if (bodyImmediate == null) {
            bodyAllocator = new BufferAllocator(1 << 17);
            bodyImmediate = VertexConsumerProvider.immediate(bodyAllocator);
         }
         model.setAngles(state);
         VertexConsumer consumer = bodyImmediate.getBuffer(RenderLayers.entityTranslucent(skin));
         model.render(matrices, consumer, light, OverlayTexture.DEFAULT_UV, -1);
         bodyRecorded = true;
      } catch (RuntimeException e) {
         LOGGER.warn("Glass body failed, using the normal body", e);
         bodyShadersOk = false;
         discardBody();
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

   /** After the world is drawn: draw the recorded body into its own buffer and run the glass shader over it. */
   public static void renderBody(Matrix4f positionMatrix) {
      if (!bodyRecorded || bodyImmediate == null) {
         return;
      }
      bodyRecorded = false;
      MinecraftClient mc = MinecraftClient.getInstance();
      Framebuffer main = mc.getFramebuffer();
      GlassHands module = active;
      GpuDevice device = RenderSystem.getDevice();
      boolean glass = module != null && bodyShadersOk && !capturing
         && RenderSystem.outputColorTextureOverride == null && RenderSystem.outputDepthTextureOverride == null
         && main.getColorAttachment() != null && main.getDepthAttachmentView() != null
         && main.textureWidth > 0 && main.textureHeight > 0;

      Matrix4fStack modelView = RenderSystem.getModelViewStack();
      modelView.pushMatrix();
      modelView.mul(positionMatrix);
      try {
         if (!glass) {
            bodyImmediate.draw(); // fall back to the normal-looking body so you never vanish
            return;
         }
         ensureShared(device);
         if (bodyFb == null) {
            bodyFb = new SimpleFramebuffer("Vamp glass body", main.textureWidth, main.textureHeight, true);
         } else if (bodyFb.textureWidth != main.textureWidth || bodyFb.textureHeight != main.textureHeight) {
            bodyFb.resize(main.textureWidth, main.textureHeight);
         }
         device.createCommandEncoder().clearColorAndDepthTextures(bodyFb.getColorAttachment(), 0, bodyFb.getDepthAttachment(), 1.0);
         RenderSystem.outputColorTextureOverride = bodyFb.getColorAttachmentView();
         RenderSystem.outputDepthTextureOverride = main.getDepthAttachmentView(); // so walls and mobs still hide the body
         try {
            bodyImmediate.draw();
         } finally {
            RenderSystem.outputColorTextureOverride = null;
            RenderSystem.outputDepthTextureOverride = null;
         }
      } finally {
         modelView.popMatrix();
      }
      if (glass) {
         module.compose(bodyFb.getColorAttachmentView());
      }
   }

   private static void ensureShared(GpuDevice device) {
      if (blur == null) {
         blur = new BlurChain("Vamp glass hands");
         configBuffer = device.createBuffer(BUFFER_LABEL, 136, 64L);
         configSlice = configBuffer.slice();
         configData = BufferUtils.createByteBuffer(64);
      }
   }

   // ------------------------------------------------------------------ capture (called by the mixin)

   public static boolean beginCapture() {
      GlassHands module = active;
      if (module == null || capturing) {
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
         hand = new SimpleFramebuffer("Vamp glass hands", main.textureWidth, main.textureHeight, true);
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
      GlassHands module = active;
      if (drawn && module != null) {
         module.compose(hand.getColorAttachmentView());
      }
   }

   private static boolean ready(GpuDevice device) {
      if (device.precompilePipeline(COMPOSITE).isValid() && BlurChain.compiled(device)) {
         warned = false;
         return true;
      }
      if (!warned) {
         warned = true;
         LOGGER.warn("Glass Hands shaders did not compile; the hand is drawn as usual");
      }
      return false;
   }

   private void compose(GpuTextureView overlay) {
      Framebuffer main = MinecraftClient.getInstance().getFramebuffer();
      CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();

      // the main buffer holds the world without hands right now: blur it for the "behind the glass" look
      GpuTextureView blurred = blur.blur(
         encoder, main.getColorAttachmentView(), main.textureWidth, main.textureHeight,
         this.strength.getFloatValue(), this.quality.getIntValue()
      );

      int tint = this.tintMode.getMode().equals("Theme") ? UiPalette.accent(1.0F) : this.tintColor.getArgb();
      int edge = this.edgeMode.getMode().equals("Theme") ? UiPalette.light(1.0F) : this.edgeColor.getArgb();
      float scale = Math.max(1.0F, (float)main.textureHeight / 1080.0F);
      float phase = 0.0F;
      float shimmerAmount = 0.0F;
      if (this.edgeGlow.getValue() && this.shimmer.getValue()) {
         long period = (long)(5.0E9 / Math.max(0.1F, this.shimmerSpeed.getFloatValue()));
         phase = (float)((double)(System.nanoTime() % period) / (double)period);
         shimmerAmount = 0.8F;
      }

      putColor(0, tint, this.tintIntensity.getFloatValue());
      putColor(16, edge, this.edgeGlow.getValue() ? this.edgeStrength.getFloatValue() : 0.0F);
      configData.putFloat(32, this.saturation.getFloatValue());
      configData.putFloat(36, this.detail.getFloatValue());
      configData.putFloat(40, this.edgeReach.getFloatValue() * scale);
      configData.putFloat(44, phase);
      configData.putFloat(48, shimmerAmount);
      configData.putFloat(52, 0.0F);
      configData.putFloat(56, 0.0F);
      configData.putFloat(60, 0.0F);
      encoder.writeToBuffer(configSlice, configData);

      try (RenderPass pass = encoder.createRenderPass(PASS_LABEL, main.getColorAttachmentView(), OptionalInt.empty())) {
         pass.setPipeline(COMPOSITE);
         pass.setUniform("GlassConfig", configSlice);
         pass.bindTexture("HandSampler", overlay, RenderSystem.getSamplerCache().get(FilterMode.LINEAR));
         pass.bindTexture("BlurSampler", blurred, RenderSystem.getSamplerCache().get(FilterMode.LINEAR));
         pass.draw(0, 3);
      }
   }

   private static void putColor(int offset, int argb, float w) {
      configData.putFloat(offset, (float)(argb >> 16 & 0xFF) / 255.0F);
      configData.putFloat(offset + 4, (float)(argb >> 8 & 0xFF) / 255.0F);
      configData.putFloat(offset + 8, (float)(argb & 0xFF) / 255.0F);
      configData.putFloat(offset + 12, w);
   }

   private static void release() {
      if (capturing) {
         capturing = false;
         RenderSystem.outputColorTextureOverride = null;
         RenderSystem.outputDepthTextureOverride = null;
      }
      discardBody();
      localBodyState = null;
      if (bodyFb != null) {
         bodyFb.delete();
         bodyFb = null;
      }
      if (hand != null) {
         hand.delete();
         hand = null;
      }
      if (blur != null) {
         blur.release();
         blur = null;
      }
      if (configBuffer != null) {
         configBuffer.close();
         configBuffer = null;
      }
      configSlice = null;
      configData = null;
   }
}
