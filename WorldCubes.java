package vamp.module.modules.render;

import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.DepthTestFunction;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.List;
import java.util.function.Function;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.RenderSetup;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.client.util.BufferAllocator;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.Util;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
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
import vamp.utils.TextValue;

import static net.minecraft.client.gl.RenderPipelines.TRANSFORMS_AND_PROJECTION_SNIPPET;

/**
 * World Cubes: a faint glowing grid of lines and corner lights around you.
 * The grid snaps to a 12-block lattice and cross-fades smoothly as you move between cells.
 */
public final class WorldCubes extends Module {
   private static final int CELL = 12;

   private final ModeSetting colorMode = new ModeSetting(TextValue.of("Color Mode"), "Theme", List.of("Theme", "Custom"));
   private final ColorSetting customColor = new ColorSetting(TextValue.of("Color"), 0xFFA020F0);
   private final NumberSetting range = new NumberSetting(TextValue.of("Radius (cells)"), 1.0, 30.0, 4.0, 1.0);
   private final NumberSetting vRange = new NumberSetting(TextValue.of("Height (cells)"), 1.0, 20.0, 2.0, 1.0);
   private final NumberSetting lineAlpha = new NumberSetting(TextValue.of("Line Opacity"), 0.04, 1.0, 0.22, 0.02);
   private final NumberSetting fadeTime = new NumberSetting(TextValue.of("Fade Time (s)"), 0.05, 1.0, 0.25, 0.05);
   private final BooleanSetting showGlow = new BooleanSetting(TextValue.of("Corner Glow"), true);
   private final NumberSetting glowSize = new NumberSetting(TextValue.of("Glow Size"), 0.02, 1.0, 0.08, 0.02);
   private final NumberSetting glowBright = new NumberSetting(TextValue.of("Glow Brightness"), 0.5, 4.0, 1.8, 0.1);

   private final BufferAllocator allocator = new BufferAllocator(1 << 18);
   private int currOx;
   private int currOy;
   private int currOz;
   private int prevOx;
   private int prevOy;
   private int prevOz;
   private long shiftStartMs;
   private boolean firstFrame = true;

   public WorldCubes() {
      super(TextValue.of("World Cubes"), TextValue.of("Glowing grid"), -1, ModuleCategory.RENDER);
      this.addSettings(new Setting[]{
         this.colorMode, this.customColor, this.range, this.vRange, this.lineAlpha, this.fadeTime,
         this.showGlow, this.glowSize, this.glowBright
      });
      SettingVisibilityRules.set(this.customColor, () -> this.colorMode.getMode().equals("Custom"));
      SettingVisibilityRules.set(this.glowSize, this.showGlow::getValue);
      SettingVisibilityRules.set(this.glowBright, this.showGlow::getValue);
   }

   @Override
   public void onEnable() {
      this.firstFrame = true;
      super.onEnable();
   }

   private int color() {
      return this.colorMode.getMode().equals("Theme") ? UiPalette.accent(1.0F) : this.customColor.getArgb();
   }

   @EventHandler
   public void onWorldRender(WorldRenderEvent e) {
      MinecraftClient mc = MinecraftClient.getInstance();
      if (mc.player == null || mc.world == null) {
         return;
      }
      ensureTextures();

      int ox = snapDown(mc.player.getX());
      int oy = snapDown(mc.player.getY());
      int oz = snapDown(mc.player.getZ());
      long now = System.currentTimeMillis();

      if (this.firstFrame) {
         this.currOx = ox;
         this.currOy = oy;
         this.currOz = oz;
         this.prevOx = ox;
         this.prevOy = oy;
         this.prevOz = oz;
         this.shiftStartMs = now - 100000L;
         this.firstFrame = false;
      } else if (ox != this.currOx || oy != this.currOy || oz != this.currOz) {
         this.prevOx = this.currOx;
         this.prevOy = this.currOy;
         this.prevOz = this.currOz;
         this.currOx = ox;
         this.currOy = oy;
         this.currOz = oz;
         this.shiftStartMs = now;
      }

      float u = Math.min(1.0F, (float)(now - this.shiftStartMs) / (this.fadeTime.getFloatValue() * 1000.0F));
      float t = 1.0F - (1.0F - u) * (1.0F - u);

      int col = this.color();
      int cr = (col >> 16) & 0xFF;
      int cg = (col >> 8) & 0xFF;
      int cb = col & 0xFF;

      float baseAlpha = this.lineAlpha.getFloatValue() * 255.0F;
      int rI = this.range.getIntValue();
      int vI = this.vRange.getIntValue();

      Vec3d cam = mc.gameRenderer.getCamera().getCameraPos();
      MatrixStack stack = e.matrixStack;
      Matrix4f mat = stack.peek().getPositionMatrix();

      VertexConsumerProvider.Immediate immediate = VertexConsumerProvider.immediate(this.allocator);
      VertexConsumer lb = immediate.getBuffer(LINE_LAYER);

      if (t < 0.999F) {
         int oldA = (int)(baseAlpha * (1.0F - t));
         this.drawLines(lb, mat, cam, this.prevOx, this.prevOy, this.prevOz, cr, cg, cb, oldA, rI, vI);
      }
      int newA = (int)(baseAlpha * t);
      this.drawLines(lb, mat, cam, this.currOx, this.currOy, this.currOz, cr, cg, cb, newA, rI, vI);

      if (this.showGlow.getValue()) {
         float gs = this.glowSize.getFloatValue();
         float brite = this.glowBright.getFloatValue();

         int bloomA = Math.min(255, (int)(15.0F * t * brite));
         this.drawGlows(immediate, GLOW_LAYER.apply(BLOOM_ID), mat, cam, cr, cg, cb, bloomA, gs * 2.0F, rI, vI);

         int coreA = Math.min(255, (int)(255.0F * t * brite));
         this.drawGlows(immediate, GLOW_LAYER.apply(CORE_ID), mat, cam, cr, cg, cb, coreA, gs, rI, vI);
      }

      immediate.draw();
   }

   private void drawLines(VertexConsumer lb, Matrix4f mat, Vec3d cam, int ox, int oy, int oz,
                          int cr, int cg, int cb, int alpha, int rI, int vI) {
      if (alpha <= 0) {
         return;
      }
      int xMin = ox - rI * CELL;
      int xMax = ox + rI * CELL;
      int zMin = oz - rI * CELL;
      int zMax = oz + rI * CELL;
      int yMin = oy - (vI - 1) * CELL;
      int yMax = oy + vI * CELL;

      for (int x = xMin; x <= xMax; x += CELL) {
         for (int z = zMin; z <= zMax; z += CELL) {
            float rx = (float)(x - cam.x);
            float rz = (float)(z - cam.z);
            lb.vertex(mat, rx, (float)(yMin - cam.y), rz).color(cr, cg, cb, alpha);
            lb.vertex(mat, rx, (float)(yMax - cam.y), rz).color(cr, cg, cb, alpha);
         }
      }
      for (int y = yMin; y <= yMax; y += CELL) {
         float ry = (float)(y - cam.y);
         for (int z = zMin; z <= zMax; z += CELL) {
            float rz = (float)(z - cam.z);
            lb.vertex(mat, (float)(xMin - cam.x), ry, rz).color(cr, cg, cb, alpha);
            lb.vertex(mat, (float)(xMax - cam.x), ry, rz).color(cr, cg, cb, alpha);
         }
      }
      for (int y = yMin; y <= yMax; y += CELL) {
         float ry = (float)(y - cam.y);
         for (int x = xMin; x <= xMax; x += CELL) {
            float rx = (float)(x - cam.x);
            lb.vertex(mat, rx, ry, (float)(zMin - cam.z)).color(cr, cg, cb, alpha);
            lb.vertex(mat, rx, ry, (float)(zMax - cam.z)).color(cr, cg, cb, alpha);
         }
      }
   }

   private void drawGlows(VertexConsumerProvider.Immediate immediate, RenderLayer glowLayer, Matrix4f mat, Vec3d cam,
                          int cr, int cg, int cb, int alpha, float gs, int rI, int vI) {
      if (alpha <= 0) {
         return;
      }
      int xMin = this.currOx - rI * CELL;
      int xMax = this.currOx + rI * CELL;
      int zMin = this.currOz - rI * CELL;
      int zMax = this.currOz + rI * CELL;
      int yMin = this.currOy - (vI - 1) * CELL;
      int yMax = this.currOy + vI * CELL;

      Camera camera = MinecraftClient.getInstance().gameRenderer.getCamera();
      Quaternionf q = camera.getRotation();
      Vector3f c0 = new Vector3f(-gs, -gs, 0).rotate(q);
      Vector3f c1 = new Vector3f(gs, -gs, 0).rotate(q);
      Vector3f c2 = new Vector3f(gs, gs, 0).rotate(q);
      Vector3f c3 = new Vector3f(-gs, gs, 0).rotate(q);

      float yawRad = (float)Math.toRadians(camera.getYaw());
      float pitchRad = (float)Math.toRadians(camera.getPitch());
      float cosPitch = (float)Math.cos(pitchRad);
      float lx = (float)(-Math.sin(yawRad) * cosPitch);
      float ly = (float)-Math.sin(pitchRad);
      float lz = (float)(Math.cos(yawRad) * cosPitch);

      VertexConsumer gb = immediate.getBuffer(glowLayer);
      for (int x = xMin; x <= xMax; x += CELL) {
         for (int y = yMin; y <= yMax; y += CELL) {
            for (int z = zMin; z <= zMax; z += CELL) {
               float rx = (float)(x - cam.x);
               float ry = (float)(y - cam.y);
               float rz = (float)(z - cam.z);
               if (rx * lx + ry * ly + rz * lz < -gs * 2.0F) {
                  continue; // behind the camera
               }
               gb.vertex(mat, rx + c0.x, ry + c0.y, rz + c0.z).color(cr, cg, cb, alpha).texture(0, 1);
               gb.vertex(mat, rx + c1.x, ry + c1.y, rz + c1.z).color(cr, cg, cb, alpha).texture(1, 1);
               gb.vertex(mat, rx + c2.x, ry + c2.y, rz + c2.z).color(cr, cg, cb, alpha).texture(1, 0);
               gb.vertex(mat, rx + c3.x, ry + c3.y, rz + c3.z).color(cr, cg, cb, alpha).texture(0, 0);
            }
         }
      }
   }

   private static int snapDown(double v) {
      return (int)Math.floor(v / CELL) * CELL;
   }

   // ------------------------------------------------------------------ generated glow textures

   private static final Identifier BLOOM_ID = Identifier.of("vamp", "world_cubes_bloom");
   private static final Identifier CORE_ID = Identifier.of("vamp", "world_cubes_core");
   private static boolean texturesReady;

   private static void ensureTextures() {
      if (texturesReady) {
         return;
      }
      MinecraftClient client = MinecraftClient.getInstance();
      client.getTextureManager().registerTexture(BLOOM_ID, makeGlow(64, false, "Vamp world cubes bloom"));
      client.getTextureManager().registerTexture(CORE_ID, makeGlow(64, true, "Vamp world cubes core"));
      texturesReady = true;
   }

   /** White radial light: soft halo (bloom) or a bright disc with a soft edge (core). Tinted by vertex colour. */
   private static NativeImageBackedTexture makeGlow(int size, boolean core, String label) {
      NativeImage img = new NativeImage(size, size, false);
      float c = (size - 1) / 2.0F;
      for (int y = 0; y < size; y++) {
         for (int x = 0; x < size; x++) {
            float d = (float)Math.sqrt((x - c) * (x - c) + (y - c) * (y - c)) / c;
            float a;
            if (core) {
               float s = Math.max(0.0F, Math.min(1.0F, (1.0F - d) / 0.30F));
               a = s * s * (3.0F - 2.0F * s);
            } else {
               a = (float)Math.pow(Math.max(0.0F, 1.0F - d), 2.2);
            }
            int alpha = Math.round(255.0F * Math.max(0.0F, Math.min(1.0F, a)));
            img.setColorArgb(x, y, (alpha << 24) | 0xFFFFFF);
         }
      }
      return new NativeImageBackedTexture(() -> label, img);
   }

   // ------------------------------------------------------------------ render pipelines

   private static final RenderPipeline GLOW_PIPELINE = RenderPipelines.register(
      RenderPipeline.builder(TRANSFORMS_AND_PROJECTION_SNIPPET)
         .withLocation(Identifier.of("vamp", "world_cubes_glow"))
         .withVertexShader("core/position_tex_color")
         .withFragmentShader("core/position_tex_color")
         .withSampler("Sampler0")
         .withBlend(BlendFunction.LIGHTNING)
         .withDepthTestFunction(DepthTestFunction.LEQUAL_DEPTH_TEST)
         .withCull(false)
         .withVertexFormat(VertexFormats.POSITION_TEXTURE_COLOR, VertexFormat.DrawMode.QUADS)
         .build()
   );

   private static final Function<Identifier, RenderLayer> GLOW_LAYER = Util.memoize(texture -> {
      RenderSetup setup = RenderSetup.builder(GLOW_PIPELINE)
         .texture("Sampler0", texture)
         .translucent()
         .expectedBufferSize(1536)
         .build();
      return RenderLayer.of("vamp_world_cubes_glow", setup);
   });

   private static final RenderPipeline LINE_PIPELINE = RenderPipelines.register(
      RenderPipeline.builder(RenderPipelines.POSITION_COLOR_SNIPPET)
         .withLocation(Identifier.of("vamp", "world_cubes_grid"))
         .withVertexFormat(VertexFormats.POSITION_COLOR, VertexFormat.DrawMode.DEBUG_LINES)
         .withCull(false)
         .withDepthTestFunction(DepthTestFunction.LEQUAL_DEPTH_TEST)
         .withDepthWrite(false)
         .withBlend(BlendFunction.LIGHTNING)
         .build()
   );

   private static final RenderLayer LINE_LAYER = RenderLayer.of(
      "vamp_world_cubes_lines",
      RenderSetup.builder(LINE_PIPELINE).expectedBufferSize(1 << 14).build()
   );
}
