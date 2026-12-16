package vamp.module.modules.render;

import java.util.ArrayList;
import java.util.List;
import vamp.VampClient;
import vamp.gui.kui.HudDataProvider;
import vamp.module.Module;
import vamp.module.modules.client.VampPlusModule;
import net.minecraft.world.World;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.client.MinecraftClient;

final class HUDHelper implements HudDataProvider {
    private final HUDModule module;
    private final MinecraftClient mc = MinecraftClient.getInstance();

    HUDHelper(HUDModule module) {
        this.module = module;
    }

    @Override
    public int fps() {
        return mc.getCurrentFps();
    }

    @Override
    public String ping() {
        if (module.spoofPingField.getValue()) {
            return String.valueOf(module.spoofedPingField.getIntValue());
        } else if (mc.player != null && mc.getNetworkHandler() != null) {
            PlayerListEntry entry = mc.getNetworkHandler()
                .getPlayerListEntry(mc.player.getUuid());
            return entry == null ? "0" : String.valueOf(entry.getLatency());
        } else {
            return "0";
        }
    }

    @Override
    public String server() {
        String custom = module.customIpField.getValue();
        if (custom != null && !custom.isBlank()) {
            return custom.trim();
        } else if (mc.getCurrentServerEntry() != null) {
            return mc.getCurrentServerEntry().address;
        } else {
            return mc.isInSingleplayer() ? "Singleplayer" : "";
        }
    }

    @Override
    public boolean inWorld() {
        return mc.player != null && mc.world != null;
    }

    @Override
    public double x() {
        return mc.player.getX();
    }

    @Override
    public double y() {
        return mc.player.getY();
    }

    @Override
    public double z() {
        return mc.player.getZ();
    }

    @Override
    public float yaw() {
        return mc.player.getYaw();
    }

    @Override
    public boolean nether() {
        return mc.world != null && mc.world.getRegistryKey() == World.NETHER;
    }

    @Override
    public String playerName() {
        return mc.player == null ? "" : mc.player.getName().getString();
    }

    @Override
    public float health() {
        return mc.player == null ? 0.0F : mc.player.getHealth();
    }

    @Override
    public List<String> modules() {
        ArrayList<String> list = new ArrayList<>();
        for (Module m : VampClient.INSTANCE.getModuleManager().getAllModules()) {
            if (m.isEnabled() && m != this.module && !(m instanceof VampPlusModule) && !(m instanceof vamp.module.ButtonModule)) {
                list.add(m.getName().toString());
            }
        }
        return list;
    }
}
