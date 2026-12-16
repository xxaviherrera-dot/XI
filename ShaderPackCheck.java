package vamp.module.modules.render;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.fabricmc.loader.api.FabricLoader;

/** True while an Iris shader pack is active; Vamp's screen effects stand down so the two never fight. */
final class ShaderPackCheck {
   private static final MethodHandle IS_IN_USE = resolve();

   private ShaderPackCheck() {
   }

   private static MethodHandle resolve() {
      if (!FabricLoader.getInstance().isModLoaded("iris")) {
         return null;
      }
      try {
         Class<?> api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
         Object instance = api.getMethod("getInstance").invoke(null);
         return MethodHandles.publicLookup()
            .findVirtual(api, "isShaderPackInUse", MethodType.methodType(boolean.class))
            .bindTo(instance);
      } catch (RuntimeException | LinkageError | ReflectiveOperationException e) {
         return null;
      }
   }

   static boolean inUse() {
      if (IS_IN_USE == null) {
         return false;
      }
      try {
         return (boolean)IS_IN_USE.invokeExact();
      } catch (Throwable t) {
         return false;
      }
   }
}
