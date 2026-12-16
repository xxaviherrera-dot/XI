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
import net.minecraft.client.gl.UniformType;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.util.Identifier;
import org.lwjgl.BufferUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import vamp.event.EventHandler;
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
 * Fog Blur: everything beyond a chosen distance is blurred, like looking through frosted air.
 * The blurred picture is blended over the world using the depth buffer to decide how far each pixel is.
 */
public final class FogBlur extends Module {
   private static final Logger LOGGER = LoggerFactory.getLogger("Vamp");

   private static final RenderPipeline COMPOSITE = RenderPipeline.builder(new RenderPipeline.Snippet[0])
      .withLocation(Identifier.of("vamp", "pipeline/fog_blur"))
      .withVertexShader("core/screenquad")
      .withFragmentShader(Identifier.of("vamp", "core/fog_blur"))
      .withSampler("BlurSampler")
      .withSampler("DepthSampler")
      .withUniform("FogBlurConfig", UniformType.UNIFORM_BUFFER)
      .withBlend(BlendFunction.TRANSLUCENT_PREMULTIPLIED_ALPHA)
      .withColorWrite(true, false)
      .withDepthWrite(false)
      .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
      .withVertexFormat(VertexFormats.EMPTY, DrawMode.TRIANGLES)
      .build();
   private static final Supplier<String> PASS_LABEL = () -> "Vamp fog blur";
   private static final Supplier<String> BUFFER_LABEL = () -> "Vamp fog blur config";

   private final NumberSetting distance = new NumberSetting(TextValue.of("Blur Distance"), 4.0, 256.0, 40.0, 1.0);
   private final NumberSetting transition = new NumberSetting(TextValue.of("Transition"), 2.0, 128.0, 24.0, 1.0);
   private final NumberSetting strength = new NumberSetting(TextValue.of("Blur Strength"), 2.0, 40.0, 14.0, 1.0);
   private final NumberSetting quality = new NumberSetting(TextValue.of("Quality"), 1.0, 5.0, 2.0, 1.0);
   private final NumberSetting opacity = new NumberSetting(TextValue.of("Max Opacity"), 0.1, 1.0, 1.0, 0.05);
   private final BooleanSetting blurSky = new BooleanSetting(TextValue.of("Blur Sky"), true);
   private final ModeSetting tintMode = new ModeSetting(TextValue.of("Fog Tint"), "None", List.of("None", "Theme", "Custom"));
   private final ColorSetting tintColor = new ColorSetting(TextValue.of("Tint Color"), 0xFFB0A0D8);
   private final NumberSetting tintAmount = new NumberSetting(TextValue.of("Tint Amount"), 0.0, 1.0, 0.25, 0.05);

   private final BlurChain chain = new BlurChain("Vamp fog blur");
   private GpuBuffer configBuffer;
   private GpuBufferSlice configSlice;
   private ByteBuffer configData;
   private boolean warned;

   public FogBlur() {
      super(TextValue.of("Fog Blur"), TextValue.of("Distance blur"), -1, ModuleCategory.RENDER);
      this.addSettings(new Setting[]{
         this.distance, this.transition, this.strength, this.quality, this.opacity, this.blurSky,
         this.tintMode, this.tintColor, this.tintAmount
      });
      SettingVisibilityRules.set(this.tintColor, () -> this.tintMode.getMode().equals("Custom"));
      SettingVisibilityRules.set(this.tintAmount, () -> !this.tintMode.getMode().equals("None"));
   }

   @Override
   public void onDisable() {
      if (RenderSystem.isOnRenderThread()) {
         this.release();
      } else {
         MinecraftClient.getInstance().execute(this::releaseIfOff);
      }
      super.onDisable();
   }

   private void releaseIfOff() {
      if (!this.isEnabled()) {
         this.release();
      }
   }

   private void release() {
      this.chain.release();
      if (this.configBuffer != null) {
         this.configBuffer.close();
         this.configBuffer = null;
      }
      this.configSlice = null;
      this.configData = null;
   }

   private boolean ready(GpuDevice device) {
      if (device.precompilePipeline(COMPOSITE).isValid() && BlurChain.compiled(device)) {
         this.warned = false;
         return true;
      }
      if (!this.warned) {
         this.warned = true;
         LOGGER.warn("Fog Blur shaders did not compile; the world is drawn as usual");
      }
      return false;
   }

   @EventHandler
   public void onWorldRender(WorldRenderEvent e) {
      MinecraftClient mc = MinecraftClient.getInstance();
      if (mc.world == null || mc.player == null || mc.gameRenderer.isRenderingPanorama()) {
         return;
      }
      if (RenderSystem.outputColorTextureOverride != null || RenderSystem.outputDepthTextureOverride != null) {
         return;
      }
      if (ShaderPackCheck.inUse()) {
         return;
      }
      Framebuffer fb = mc.getFramebuffer();
      if (fb.getColorAttachment() == null || fb.getDepthAttachmentView() == null || fb.textureWidth <= 0 || fb.textureHeight <= 0) {
         return;
      }
      GpuDevice device = RenderSystem.getDevice();
      if (!this.ready(device)) {
         return;
      }

      CommandEncoder encoder = device.createCommandEncoder();
      GpuTextureView blurred = this.chain.blur(
         encoder, fb.getColorAttachmentView(), fb.textureWidth, fb.textureHeight,
         this.strength.getFloatValue(), this.quality.getIntValue()
      );

      if (this.configBuffer == null) {
         this.configBuffer = device.createBuffer(BUFFER_LABEL, 136, 48L);
         this.configSlice = this.configBuffer.slice();
         this.configData = BufferUtils.createByteBuffer(48);
      }

      int tint = this.tintMode.getMode().equals("Theme") ? UiPalette.accent(1.0F) : this.tintColor.getArgb();
      float tintAmt = this.tintMode.getMode().equals("None") ? 0.0F : this.tintAmount.getFloatValue();
      this.configData.putFloat(0, (float)(tint >> 16 & 0xFF) / 255.0F);
      this.configData.putFloat(4, (float)(tint >> 8 & 0xFF) / 255.0F);
      this.configData.putFloat(8, (float)(tint & 0xFF) / 255.0F);
      this.configData.putFloat(12, tintAmt);
      this.configData.putFloat(16, this.distance.getFloatValue());
      this.configData.putFloat(20, this.transition.getFloatValue());
      this.configData.putFloat(24, ProjectionInfo.near);
      this.configData.putFloat(28, ProjectionInfo.far);
      this.configData.putFloat(32, this.blurSky.getValue() ? 1.0F : 0.0F);
      this.configData.putFloat(36, this.opacity.getFloatValue());
      this.configData.putFloat(40, 0.0F);
      this.configData.putFloat(44, 0.0F);
      encoder.writeToBuffer(this.configSlice, this.configData);

      try (RenderPass pass = encoder.createRenderPass(PASS_LABEL, fb.getColorAttachmentView(), OptionalInt.empty())) {
         pass.setPipeline(COMPOSITE);
         pass.setUniform("FogBlurConfig", this.configSlice);
         pass.bindTexture("BlurSampler", blurred, RenderSystem.getSamplerCache().get(FilterMode.LINEAR));
         pass.bindTexture("DepthSampler", fb.getDepthAttachmentView(), RenderSystem.getSamplerCache().get(FilterMode.NEAREST));
         pass.draw(0, 3);
      }
   }
}
