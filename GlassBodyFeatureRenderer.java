package vamp.module.modules.render;

import java.util.function.Function;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.render.entity.feature.FeatureRenderer;
import net.minecraft.client.render.entity.feature.FeatureRendererContext;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;

/** Runs while your character is being drawn in third person and hands the posed body over to Glass Hands. */
public final class GlassBodyFeatureRenderer extends FeatureRenderer<PlayerEntityRenderState, PlayerEntityModel> {
   private final Function<PlayerEntityRenderState, Identifier> skin;

   public GlassBodyFeatureRenderer(FeatureRendererContext<PlayerEntityRenderState, PlayerEntityModel> context,
                                   Function<PlayerEntityRenderState, Identifier> skin) {
      super(context);
      this.skin = skin;
   }

   @Override
   public void render(MatrixStack matrices, OrderedRenderCommandQueue queue, int light, PlayerEntityRenderState state, float headYaw, float pitch) {
      if (GlassHands.wantsBody(state) && !Chams.wantsBody(state)) {
         GlassHands.recordBody(state, this.getContextModel(), matrices, light, this.skin.apply(state));
      }
   }
}
