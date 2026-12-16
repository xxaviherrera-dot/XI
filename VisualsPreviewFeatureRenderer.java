package vamp.module.modules.render;

import java.util.List;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.render.entity.feature.FeatureRenderer;
import net.minecraft.client.render.entity.feature.FeatureRendererContext;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import net.minecraft.client.util.math.MatrixStack;
import org.joml.Matrix4f;
import vamp.visuals.VisualBridgeModule;

/**
 * Draws the worn visuals (China Hat, Halo, Wings, Shield, Energy) on the player model beside the menu.
 * They are generated around a player at 0, 0, 0 in world axes and converted into this model's space, undoing what
 * the living entity renderer did before features: turn by 180 - body yaw, scale 0.9375, flip x / y, lift 1.501.
 */
public final class VisualsPreviewFeatureRenderer extends FeatureRenderer<PlayerEntityRenderState, PlayerEntityModel> {
   private static final float MODEL_SCALE = 0.9375F;

   public VisualsPreviewFeatureRenderer(FeatureRendererContext<PlayerEntityRenderState, PlayerEntityModel> context) {
      super(context);
   }

   @Override
   public void render(MatrixStack matrices, OrderedRenderCommandQueue queue, int light, PlayerEntityRenderState state, float headYaw, float pitch) {
      if (!PreviewMarks.has(state) || !QueueHelper.available()) {
         return;
      }
      float bodyYaw = state.bodyYaw;
      List<float[]> quads = VisualBridgeModule.capturePreview(bodyYaw);
      if (quads.isEmpty()) {
         return;
      }
      // world offset -> model space
      Matrix4f toModel = new Matrix4f()
         .translate(0.0F, 1.501F, 0.0F)
         .scale(-1.0F / MODEL_SCALE, -1.0F / MODEL_SCALE, 1.0F / MODEL_SCALE)
         .rotateY((float)Math.toRadians(-(180.0F - bodyYaw)));
      QueueHelper.submit(queue, matrices, vamp.visuals.Gfx.colorLayer(), (entry, vc) -> {
         Matrix4f m = new Matrix4f(entry.getPositionMatrix()).mul(toModel);
         for (float[] q : quads) {
            emit(vc, m, q, 0);
            emit(vc, m, q, 1);
            emit(vc, m, q, 2);
            emit(vc, m, q, 3);
            emit(vc, m, q, 3);
            emit(vc, m, q, 2);
            emit(vc, m, q, 1);
            emit(vc, m, q, 0);
         }
      });
   }

   private static void emit(VertexConsumer vc, Matrix4f m, float[] q, int k) {
      int c = Float.floatToRawIntBits(q[k * 4 + 3]);
      vc.vertex(m, q[k * 4], q[k * 4 + 1], q[k * 4 + 2]).color((c >> 16) & 255, (c >> 8) & 255, c & 255, c >>> 24);
   }
}
