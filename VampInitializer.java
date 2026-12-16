package vamp;

import net.fabricmc.api.ModInitializer;

public final class VampInitializer implements ModInitializer {
    public void onInitialize() {
        try {
            Class.forName("vamp.VampClient")
                .getDeclaredConstructor()
                .newInstance();
        } catch (Exception var2) {
            throw new IllegalStateException("Vamp Client could not initialize. " + var2.getMessage(), var2);
        }
    }
}
