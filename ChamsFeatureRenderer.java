package vamp.module.modules.render;

import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.render.entity.feature.FeatureRenderer;
import net.minecraft.client.render.entity.feature.FeatureRendererContext;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import net.minecraft.client.util.math.MatrixStack;

/** Runs while a player is drawn and hands the posed body to Chams when that player should be chams. */
public final class ChamsFeatureRenderer extends FeatureRenderer<PlayerEntityRenderState, PlayerEntityModel> {
   public ChamsFeatureRenderer(FeatureRendererContext<PlayerEntityRenderState, PlayerEntityModel> context) {
      super(context);
   }

   @Override
   public void render(MatrixStack matrices, OrderedRenderCommandQueue queue, int light, PlayerEntityRenderState state, float headYaw, float pitch) {
      if (Chams.wantsBody(state)) {
         Chams.recordBody(state, this.getContextModel(), matrices, light);
      } else if (Chams.hidesPreview(state)) {
         Chams.drawPreview(state, this.getContextModel(), matrices, queue, light);
      }
   }
}
