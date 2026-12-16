package vamp.module.modules.render;

import net.minecraft.util.Hand;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.network.packet.c2s.play.PlayerInteractEntityC2SPacket;
import net.minecraft.client.MinecraftClient;

public class TargetHUDHelper {
    public static final MinecraftClient MC = MinecraftClient.getInstance();
    final TargetHUDModule module;

    TargetHUDHelper(TargetHUDModule module) {
        this.module = module;
    }

    public boolean isAttackPacket(PlayerInteractEntityC2SPacket var1) {
        String var2;
        try {
            var2 = var1.toString();
            if (var2.contains("ATTACK")) {
                return true;
            }
        } catch (Exception var5) {
            return MC.player != null && MC.player.getAttacking() != null
                && MC.player.getAttacking() instanceof PlayerEntity;
        }

        try {
            if (MC.player == null || MC.player.getAttacking() == null
                || !(MC.player.getAttacking() instanceof PlayerEntity)) {
                return false;
            }
            boolean var3 = var2.contains(Hand.MAIN_HAND.toString());
            boolean var4 = var2.contains("INTERACT_AT");
            if (var3 && var4) {
                return true;
            }
        } catch (Exception var7) {
            return MC.player != null && MC.player.getAttacking() != null
                && MC.player.getAttacking() instanceof PlayerEntity;
        }

        try {
            return MC.player.handSwinging && MC.player.getAttacking() != null;
        } catch (Exception var6) {
            return MC.player != null && MC.player.getAttacking() != null
                && MC.player.getAttacking() instanceof PlayerEntity;
        }
    }
}
