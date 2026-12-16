package vamp.module.modules.render;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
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
import java.util.OptionalInt;
import java.util.function.Supplier;
import net.minecraft.client.gl.SimpleFramebuffer;
import net.minecraft.client.gl.UniformType;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.util.Identifier;
import org.lwjgl.BufferUtils;

/**
 * Separable gaussian blur at half resolution. Each iteration is one horizontal and one vertical pass,
 * so more iterations means a wider, smoother blur. Built on the same GPU calls Minecraft itself uses.
 */
final class BlurChain {
   static final int MAX_ITERATIONS = 6;

   private static final RenderPipeline PIPELINE = RenderPipeline.builder(new RenderPipeline.Snippet[0])
      .withLocation(Identifier.of("vamp", "pipeline/blur_pass"))
      .withVertexShader("core/screenquad")
      .withFragmentShader(Identifier.of("vamp", "core/blur_pass"))
      .withSampler("InSampler")
      .withUniform("BlurStep", UniformType.UNIFORM_BUFFER)
      .withoutBlend()
      .withDepthWrite(false)
      .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
      .withVertexFormat(VertexFormats.EMPTY, DrawMode.TRIANGLES)
      .build();

   private final String name;
   private final Supplier<String> label;
   private SimpleFramebuffer across;
   private SimpleFramebuffer down;
   private GpuBuffer[] buffers;
   private GpuBufferSlice[] slices;
   private ByteBuffer data;

   BlurChain(String name) {
      this.name = name;
      this.label = () -> name + " blur";
   }

   static boolean compiled(GpuDevice device) {
      return device.precompilePipeline(PIPELINE).isValid();
   }

   /** Blurs the source texture and returns the blurred result (half resolution, valid until the next call). */
   GpuTextureView blur(CommandEncoder encoder, GpuTextureView source, int width, int height, float radius, int iterations) {
      int w = Math.max(1, (width + 1) / 2);
      int h = Math.max(1, (height + 1) / 2);
      if (this.across == null) {
         this.create(w, h);
      } else if (this.across.textureWidth != w || this.across.textureHeight != h) {
         this.across.resize(w, h);
         this.down.resize(w, h);
      }

      int passes = Math.max(1, Math.min(MAX_ITERATIONS, iterations));
      float scale = Math.max(0.75F, radius / 6.0F);
      GpuTextureView input = source;
      for (int i = 0; i < passes; i++) {
         this.pass(encoder, input, this.across, i * 2, scale / (float)width, 0.0F);
         this.pass(encoder, this.across.getColorAttachmentView(), this.down, i * 2 + 1, 0.0F, scale / (float)height);
         input = this.down.getColorAttachmentView();
      }
      return this.down.getColorAttachmentView();
   }

   private void pass(CommandEncoder encoder, GpuTextureView in, SimpleFramebuffer target, int slot, float stepX, float stepY) {
      this.data.putFloat(0, stepX);
      this.data.putFloat(4, stepY);
      encoder.writeToBuffer(this.slices[slot], this.data);
      try (RenderPass pass = encoder.createRenderPass(this.label, target.getColorAttachmentView(), OptionalInt.empty())) {
         pass.setPipeline(PIPELINE);
         pass.setUniform("BlurStep", this.slices[slot]);
         pass.bindTexture("InSampler", in, RenderSystem.getSamplerCache().get(FilterMode.LINEAR));
         pass.draw(0, 3);
      }
   }

   private void create(int w, int h) {
      GpuDevice device = RenderSystem.getDevice();
      this.across = new SimpleFramebuffer(this.name + " across", w, h, false);
      this.down = new SimpleFramebuffer(this.name + " down", w, h, false);
      this.buffers = new GpuBuffer[MAX_ITERATIONS * 2];
      this.slices = new GpuBufferSlice[MAX_ITERATIONS * 2];
      for (int i = 0; i < this.buffers.length; i++) {
         final int index = i;
         this.buffers[i] = device.createBuffer(() -> this.name + " blur step " + index, 136, 16L);
         this.slices[i] = this.buffers[i].slice();
      }
      this.data = BufferUtils.createByteBuffer(16);
   }

   void release() {
      if (this.across != null) {
         this.across.delete();
         this.across = null;
      }
      if (this.down != null) {
         this.down.delete();
         this.down = null;
      }
      if (this.buffers != null) {
         for (GpuBuffer buffer : this.buffers) {
            if (buffer != null) {
               buffer.close();
            }
         }
         this.buffers = null;
      }
      this.slices = null;
      this.data = null;
   }
}
