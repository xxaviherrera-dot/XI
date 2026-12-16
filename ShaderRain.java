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
import java.nio.ByteBuffer;
import java.util.List;
import java.util.OptionalInt;
import java.util.function.Supplier;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.Framebuffer;
import net.minecraft.client.gl.SimpleFramebuffer;
import net.minecraft.client.gl.UniformType;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.fluid.FluidState;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.Heightmap;
import org.joml.Matrix4f;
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
 * Puddles (was Rain; the falling rain has been removed): realistic puddles made with a screen shader (assets/vamp/shaders/core/rain.fsh).
 * Falling streaks with depth, wet ground, puddles with real-time reflections of blocks and players,
 * ripples, splashes, haze and an overcast sky. Everything can be switched separately, so you can for
 * example keep the puddles and reflections without any falling rain.
 *
 * Which surfaces are open to the sky comes from an 80 x 80 height map around the camera that is sent
 * to the shader; that keeps rain and puddles out from under roofs and trees.
 */
public final class ShaderRain extends Module {
   private static final Logger LOGGER = LoggerFactory.getLogger("Vamp");
   private static final int GRID = 80;
   private static final int CONFIG_BYTES = 400;
   /** Far height grid: one sampled column every FAR_STEP blocks, out to about 115 blocks. */
   private static final int FAR_STEP = 3;
   private static final int HEIGHT_BYTES = GRID * GRID * 2;

   private static final RenderPipeline RAIN = RenderPipeline.builder(new RenderPipeline.Snippet[0])
      .withLocation(Identifier.of("vamp", "pipeline/rain"))
      .withVertexShader("core/screenquad")
      .withFragmentShader(Identifier.of("vamp", "core/rain"))
      .withSampler("SceneSampler")
      .withSampler("DepthSampler")
      .withUniform("RainConfig", UniformType.UNIFORM_BUFFER)
      .withUniform("RainHeights", UniformType.UNIFORM_BUFFER)
      .withUniform("RainFar", UniformType.UNIFORM_BUFFER)
      .withoutBlend()
      .withColorWrite(true, true)
      .withDepthWrite(false)
      .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
      .withVertexFormat(VertexFormats.EMPTY, DrawMode.TRIANGLES)
      .build();

   private static final RenderPipeline BLIT = RenderPipeline.builder(new RenderPipeline.Snippet[0])
      .withLocation(Identifier.of("vamp", "pipeline/rain_blit"))
      .withVertexShader("core/screenquad")
      .withFragmentShader(Identifier.of("vamp", "core/rain_blit"))
      .withSampler("RainSampler")
      .withBlend(BlendFunction.TRANSLUCENT_PREMULTIPLIED_ALPHA)
      .withColorWrite(true, false)
      .withDepthWrite(false)
      .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
      .withVertexFormat(VertexFormats.EMPTY, DrawMode.TRIANGLES)
      .build();

   private static final Supplier<String> PASS_LABEL = () -> "Vamp rain";
   private static final Supplier<String> BLIT_LABEL = () -> "Vamp rain composite";

   /** The enabled instance; used by WorldRenderMixin to hide Minecraft's own rain while the world is drawn. */
   public static volatile ShaderRain active;

   // when
   private final BooleanSetting onlyWhenRaining = new BooleanSetting(TextValue.of("Only When Raining"), false);
   // ground
   private final NumberSetting wetness = new NumberSetting(TextValue.of("Wet Ground"), 0.0, 1.0, 0.7, 0.05);
   private final NumberSetting puddleAmount = new NumberSetting(TextValue.of("Puddle Amount"), 0.05, 0.95, 0.62, 0.05);
   private final NumberSetting puddleSize = new NumberSetting(TextValue.of("Puddle Size"), 0.5, 6.0, 2.6, 0.1);
   private final BooleanSetting farPuddles = new BooleanSetting(TextValue.of("Far Puddles"), true);
   private final BooleanSetting reflections = new BooleanSetting(TextValue.of("Reflections"), true);
   private final NumberSetting reflectionStrength = new NumberSetting(TextValue.of("Reflection Strength"), 0.0, 1.0, 0.85, 0.05);
   private final NumberSetting reflectionQuality = new NumberSetting(TextValue.of("Reflection Quality"), 8.0, 64.0, 28.0, 1.0);
   private final BooleanSetting ripples = new BooleanSetting(TextValue.of("Ripples"), true);
   private final NumberSetting rippleStrength = new NumberSetting(TextValue.of("Ripple Strength"), 0.0, 1.0, 0.6, 0.05);
   // colour
   private final ModeSetting tintMode = new ModeSetting(TextValue.of("Color Mode"), "Theme", List.of("Theme", "Custom", "None"));
   private final ColorSetting tintColor = new ColorSetting(TextValue.of("Color"), 0xFF9FC3FF);
   private final NumberSetting tintAmount = new NumberSetting(TextValue.of("Tint Amount"), 0.0, 1.0, 0.25, 0.05);

   private SimpleFramebuffer layer;
   private GpuBuffer configBuffer;
   private GpuBufferSlice configSlice;
   private ByteBuffer configData;
   private GpuBuffer heightBuffer;
   private GpuBufferSlice heightSlice;
   private ByteBuffer heightData;
   private final int[] words = new int[GRID * GRID / 2];
   private GpuBuffer farBuffer;
   private GpuBufferSlice farSlice;
   private ByteBuffer farData;
   private final int[] farWords = new int[GRID * GRID / 2];
   private int farX = Integer.MIN_VALUE;
   private int farZ = Integer.MIN_VALUE;
   private int farRefresh;
   private boolean farDirty;
   private int gridX = Integer.MIN_VALUE;
   private int gridZ = Integer.MIN_VALUE;
   private int refresh;
   private boolean heightsDirty;
   private boolean warned;

   // the real rain strength, saved while Minecraft's own rain is hidden
   private static boolean hidingVanilla;
   private static float savedRain;

   public ShaderRain() {
      super(TextValue.of("Puddles"), TextValue.of("Realistic puddles with reflections"), -1, ModuleCategory.RENDER);
      // puddles only: the falling rain, splashes, rain haze and sky darkening are no longer part of it
      this.addSettings(new Setting[]{
         this.onlyWhenRaining, this.wetness, this.puddleAmount, this.puddleSize, this.farPuddles, this.reflections,
         this.reflectionStrength, this.reflectionQuality, this.ripples, this.rippleStrength,
         this.tintMode, this.tintColor, this.tintAmount
      });
      SettingVisibilityRules.set(this.reflectionStrength, this.reflections::getValue);
      SettingVisibilityRules.set(this.reflectionQuality, this.reflections::getValue);
      SettingVisibilityRules.set(this.rippleStrength, this.ripples::getValue);
      SettingVisibilityRules.set(this.tintColor, () -> this.tintMode.getMode().equals("Custom"));
      SettingVisibilityRules.set(this.tintAmount, () -> !this.tintMode.getMode().equals("None"));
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
      if (this.layer != null) {
         this.layer.delete();
         this.layer = null;
      }
      if (this.configBuffer != null) {
         this.configBuffer.close();
         this.configBuffer = null;
      }
      if (this.heightBuffer != null) {
         this.heightBuffer.close();
         this.heightBuffer = null;
      }
      if (this.farBuffer != null) {
         this.farBuffer.close();
         this.farBuffer = null;
      }
      this.farSlice = null;
      this.configSlice = null;
      this.heightSlice = null;
      this.configData = null;
      this.heightData = null;
      this.gridX = Integer.MIN_VALUE;
   }

   // ------------------------------------------------------------------ hiding Minecraft's own rain

   /** Start of the world pass: while it is drawn the world reports no rain, so the vanilla rain sheets are skipped. */
   public static void beginWorld() {
      ShaderRain rain = active;
      MinecraftClient mc = MinecraftClient.getInstance();
      boolean hide = false; // Puddles never hides Minecraft's own rain
      if (rain == null || !hide || mc.world == null || ShaderPackCheck.inUse()) {
         return;
      }
      float tick = mc.getRenderTickCounter().getTickProgress(false);
      savedRain = mc.world.getRainGradient(tick);
      if (savedRain > 0.0F) {
         mc.world.setRainGradient(0.0F);
         hidingVanilla = true;
      }
   }

   /** End of the world pass: give the world its rain back. */
   public static void endWorld() {
      if (!hidingVanilla) {
         return;
      }
      hidingVanilla = false;
      ClientWorld world = MinecraftClient.getInstance().world;
      if (world != null) {
         world.setRainGradient(savedRain);
      }
   }

   private float rainStrength(ClientWorld world, float tickDelta) {
      return hidingVanilla ? savedRain : world.getRainGradient(tickDelta);
   }

   // ------------------------------------------------------------------ drawing

   private boolean ready(GpuDevice device) {
      if (device.precompilePipeline(RAIN).isValid() && device.precompilePipeline(BLIT).isValid()) {
         this.warned = false;
         return true;
      }
      if (!this.warned) {
         this.warned = true;
         LOGGER.warn("Rain shaders did not compile; rain is not drawn");
      }
      return false;
   }

   @EventHandler
   public void onWorldRender(WorldRenderEvent e) {
      MinecraftClient mc = MinecraftClient.getInstance();
      ClientWorld world = mc.world;
      if (world == null || mc.player == null || mc.gameRenderer.isRenderingPanorama()) {
         return;
      }
      if (RenderSystem.outputColorTextureOverride != null || RenderSystem.outputDepthTextureOverride != null || ShaderPackCheck.inUse()) {
         return;
      }
      Framebuffer fb = mc.getFramebuffer();
      if (fb.getColorAttachment() == null || fb.getDepthAttachmentView() == null || fb.textureWidth <= 0 || fb.textureHeight <= 0) {
         return;
      }
      float intensity = this.onlyWhenRaining.getValue() ? this.rainStrength(world, e.tickDelta) : 1.0F;
      if (intensity < 0.01F) {
         return;
      }
      GpuDevice device = RenderSystem.getDevice();
      if (!this.ready(device)) {
         return;
      }
      this.ensureResources(device, fb);
      Vec3d cam = mc.gameRenderer.getCamera().getCameraPos();
      this.updateHeights(world, cam);
      if (this.farPuddles.getValue()) {
         this.updateFar(world, cam);
      }

      CommandEncoder encoder = device.createCommandEncoder();
      if (this.heightsDirty) {
         encoder.writeToBuffer(this.heightSlice, this.heightData);
         this.heightsDirty = false;
      }
      if (this.farDirty) {
         encoder.writeToBuffer(this.farSlice, this.farData);
         this.farDirty = false;
      }
      this.writeConfig(world, cam, e, intensity);
      encoder.writeToBuffer(this.configSlice, this.configData);

      try (RenderPass pass = encoder.createRenderPass(PASS_LABEL, this.layer.getColorAttachmentView(), OptionalInt.empty())) {
         pass.setPipeline(RAIN);
         pass.setUniform("RainConfig", this.configSlice);
         pass.setUniform("RainHeights", this.heightSlice);
         pass.setUniform("RainFar", this.farSlice);
         pass.bindTexture("SceneSampler", fb.getColorAttachmentView(), RenderSystem.getSamplerCache().get(FilterMode.LINEAR));
         pass.bindTexture("DepthSampler", fb.getDepthAttachmentView(), RenderSystem.getSamplerCache().get(FilterMode.NEAREST));
         pass.draw(0, 3);
      }
      try (RenderPass pass = encoder.createRenderPass(BLIT_LABEL, fb.getColorAttachmentView(), OptionalInt.empty())) {
         pass.setPipeline(BLIT);
         pass.bindTexture("RainSampler", this.layer.getColorAttachmentView(), RenderSystem.getSamplerCache().get(FilterMode.NEAREST));
         pass.draw(0, 3);
      }
   }

   private void ensureResources(GpuDevice device, Framebuffer fb) {
      if (this.layer == null) {
         this.layer = new SimpleFramebuffer("Vamp rain", fb.textureWidth, fb.textureHeight, false);
      } else if (this.layer.textureWidth != fb.textureWidth || this.layer.textureHeight != fb.textureHeight) {
         this.layer.resize(fb.textureWidth, fb.textureHeight);
      }
      if (this.configBuffer == null) {
         this.configBuffer = device.createBuffer(() -> "Vamp rain config", 136, (long)CONFIG_BYTES);
         this.configSlice = this.configBuffer.slice();
         this.configData = BufferUtils.createByteBuffer(CONFIG_BYTES);
      }
      if (this.heightBuffer == null) {
         this.heightBuffer = device.createBuffer(() -> "Vamp rain heights", 136, (long)HEIGHT_BYTES);
         this.heightSlice = this.heightBuffer.slice();
         this.heightData = BufferUtils.createByteBuffer(HEIGHT_BYTES);
         this.gridX = Integer.MIN_VALUE;
      }
      if (this.farBuffer == null) {
         this.farBuffer = device.createBuffer(() -> "Vamp rain far heights", 136, (long)HEIGHT_BYTES);
         this.farSlice = this.farBuffer.slice();
         this.farData = BufferUtils.createByteBuffer(HEIGHT_BYTES);
         this.farX = Integer.MIN_VALUE;
      }
   }

   /** Surface height of every column around the camera (refreshed when you move a block, or every 20 frames). */
   private void updateHeights(ClientWorld world, Vec3d cam) {
      int ox = MathHelper.floor(cam.x) - GRID / 2;
      int oz = MathHelper.floor(cam.z) - GRID / 2;
      if (ox == this.gridX && oz == this.gridZ && --this.refresh > 0) {
         return;
      }
      this.refresh = 20;
      this.gridX = ox;
      this.gridZ = oz;
      fillGrid(world, ox, oz, 1, this.words, this.heightData);
      this.heightsDirty = true;
   }

   /** The far grid: same packing, one column every FAR_STEP blocks (refreshed when you cross a cell, or every 60 frames). */
   private void updateFar(ClientWorld world, Vec3d cam) {
      int ox = Math.floorDiv(MathHelper.floor(cam.x), FAR_STEP) * FAR_STEP - GRID / 2 * FAR_STEP;
      int oz = Math.floorDiv(MathHelper.floor(cam.z), FAR_STEP) * FAR_STEP - GRID / 2 * FAR_STEP;
      if (ox == this.farX && oz == this.farZ && --this.farRefresh > 0) {
         return;
      }
      this.farRefresh = 60;
      this.farX = ox;
      this.farZ = oz;
      fillGrid(world, ox, oz, FAR_STEP, this.farWords, this.farData);
      this.farDirty = true;
   }

   private static void fillGrid(ClientWorld world, int ox, int oz, int step, int[] words, ByteBuffer out) {
      java.util.Arrays.fill(words, 0);
      BlockPos.Mutable pos = new BlockPos.Mutable();
      int bottom = world.getBottomY();
      for (int z = 0; z < GRID; z++) {
         for (int x = 0; x < GRID; x++) {
            int wx = ox + x * step + step / 2;
            int wz = oz + z * step + step / 2;
            int top = world.getTopY(Heightmap.Type.MOTION_BLOCKING, wx, wz);
            if (top <= bottom) {
               continue; // unloaded or empty column
            }
            pos.set(wx, top - 1, wz);
            BlockState state = world.getBlockState(pos);
            FluidState fluid = state.getFluidState();
            double surface;
            boolean water = false;
            if (!fluid.isEmpty()) {
               surface = top - 1 + fluid.getHeight(world, pos);
               water = true;
            } else {
               VoxelShape shape = state.getCollisionShape(world, pos);
               surface = top - 1 + (shape.isEmpty() ? 1.0 : shape.getMax(Direction.Axis.Y));
            }
            int value = (int)Math.round((surface + 64.0) * 16.0);
            value = Math.max(1, Math.min(0x7FFF, value)) | (water ? 0x8000 : 0);
            int i = z * GRID + x;
            words[i >> 1] |= value << ((i & 1) * 16);
         }
      }
      for (int i = 0; i < words.length; i++) {
         out.putInt(i * 4, words[i]);
      }
   }

   private void writeConfig(ClientWorld world, Vec3d cam, WorldRenderEvent e, float intensity) {
      Matrix4f proj = new Matrix4f(ProjectionInfo.projection);
      Matrix4f view = new Matrix4f(e.matrix4f);
      proj.get(0, this.configData);
      new Matrix4f(proj).invert().get(64, this.configData);
      view.get(128, this.configData);
      new Matrix4f(view).invert().get(192, this.configData);

      double wrapX = cam.x - Math.floor(cam.x / 2048.0) * 2048.0;
      double wrapZ = cam.z - Math.floor(cam.z / 2048.0) * 2048.0;
      float time = (float)((System.nanoTime() / 1.0E9) % 100000.0);
      this.vec(256, (float)wrapX, (float)cam.y, (float)wrapZ, time);
      this.vec(272, (float)(cam.x - this.gridX), (float)(cam.z - this.gridZ), GRID, intensity);

      String mode = this.tintMode.getMode();
      int tint = mode.equals("Theme") ? UiPalette.accent(1.0F) : this.tintColor.getArgb();
      float tintAmt = mode.equals("None") ? 0.0F : this.tintAmount.getFloatValue();
      this.color(288, tint, tintAmt);
      int sky = skyColor(world, e.tickDelta, intensity);
      this.color(304, sky, 0.0F);

      // puddles only: no falling drops, splashes or haze (the shader skips them when these are 0)
      this.vec(320, 0.0F, 1.0F, 1.0F, 0.15F);
      this.vec(336, this.wetness.getFloatValue(), this.puddleAmount.getFloatValue(),
         this.puddleSize.getFloatValue(), this.reflectionStrength.getFloatValue());
      this.vec(352, this.ripples.getValue() ? this.rippleStrength.getFloatValue() : 0.0F, 0.0F,
         0.0F, (float)this.reflectionQuality.getIntValue());
      this.vec(368, 0.6F, ProjectionInfo.near, ProjectionInfo.far, this.reflections.getValue() ? 1.0F : 0.0F);
      this.vec(384, (float)(cam.x - this.farX), (float)(cam.z - this.farZ), FAR_STEP, this.farPuddles.getValue() ? 1.0F : 0.0F);
   }

   private void vec(int offset, float x, float y, float z, float w) {
      this.configData.putFloat(offset, x);
      this.configData.putFloat(offset + 4, y);
      this.configData.putFloat(offset + 8, z);
      this.configData.putFloat(offset + 12, w);
   }

   private void color(int offset, int argb, float w) {
      this.vec(offset, (argb >> 16 & 0xFF) / 255.0F, (argb >> 8 & 0xFF) / 255.0F, (argb & 0xFF) / 255.0F, w);
   }

   /** Rough rainy sky colour for the time of day (what puddles reflect where the screen has nothing). */
   private static int skyColor(ClientWorld world, float tickDelta, float rain) {
      double tod = (((world.getTimeOfDay() % 24000L) + 24000L) % 24000L) / 24000.0;
      double sun = Math.cos((tod - 0.25) * Math.PI * 2.0); // 1 at noon, -1 at midnight
      double day = MathHelper.clamp(sun * 2.0 + 0.4, 0.0, 1.0);
      double r = lerp(0.03, 0.52, day), g = lerp(0.04, 0.62, day), b = lerp(0.08, 0.78, day);
      double dusk = Math.max(0.0, 1.0 - Math.abs(sun) * 4.0) * 0.6;
      r = lerp(r, 0.75, dusk * 0.5);
      g = lerp(g, 0.45, dusk * 0.3);
      double grey = (r + g + b) / 3.0;
      double k = 0.55 * rain;
      r = lerp(r, grey * 0.85, k);
      g = lerp(g, grey * 0.88, k);
      b = lerp(b, grey * 0.95, k);
      return 0xFF000000 | ((int)(r * 255) << 16) | ((int)(g * 255) << 8) | (int)(b * 255);
   }

   private static double lerp(double a, double b, double t) {
      return a + (b - a) * t;
   }
}
