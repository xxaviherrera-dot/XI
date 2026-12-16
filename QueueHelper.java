package vamp.module.modules.render;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.util.function.BiConsumer;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.util.math.MatrixStack;

/**
 * Submits custom geometry to Minecraft's render command queue. The queue method and its callback interface are found
 * by their parameter types (MatrixStack, RenderLayer, callback(MatrixStack.Entry, VertexConsumer)), so this keeps
 * working whatever the method is called in the current mappings. If it can't be found, nothing is drawn.
 */
public final class QueueHelper {
   private static boolean searched;
   private static Method submit;
   private static Class<?> callbackType;
   private static Method callbackMethod;

   private QueueHelper() {
   }

   public static boolean available() {
      find();
      return submit != null;
   }

   private static void find() {
      if (searched) {
         return;
      }
      searched = true;
      try {
         for (Method m : OrderedRenderCommandQueue.class.getMethods()) {
            Class<?>[] p = m.getParameterTypes();
            if (p.length != 3 || p[0] != MatrixStack.class || !RenderLayer.class.isAssignableFrom(p[1]) || !p[2].isInterface()) {
               continue;
            }
            Method single = null;
            int abstracts = 0;
            for (Method im : p[2].getMethods()) {
               if (Modifier.isAbstract(im.getModifiers())) {
                  abstracts++;
                  single = im;
               }
            }
            if (abstracts == 1 && single.getParameterCount() == 2
               && single.getParameterTypes()[0] == MatrixStack.Entry.class
               && single.getParameterTypes()[1] == VertexConsumer.class) {
               submit = m;
               callbackType = p[2];
               callbackMethod = single;
               return;
            }
         }
      } catch (Throwable t) {
         submit = null;
      }
   }

   /** Queues body(entry, vertexConsumer) with the current matrices and the given layer. */
   public static boolean submit(OrderedRenderCommandQueue queue, MatrixStack matrices, RenderLayer layer, BiConsumer<MatrixStack.Entry, VertexConsumer> body) {
      find();
      if (submit == null) {
         return false;
      }
      InvocationHandler handler = (proxy, method, args) -> {
         if (method.equals(callbackMethod) || (method.getName().equals(callbackMethod.getName()) && args != null && args.length == 2)) {
            body.accept((MatrixStack.Entry)args[0], (VertexConsumer)args[1]);
            return null;
         }
         return switch (method.getName()) {
            case "hashCode" -> System.identityHashCode(proxy);
            case "equals" -> proxy == args[0];
            case "toString" -> "VampQueueCallback";
            default -> null;
         };
      };
      try {
         Object callback = Proxy.newProxyInstance(callbackType.getClassLoader(), new Class<?>[]{callbackType}, handler);
         submit.invoke(queue, matrices, layer, callback);
         return true;
      } catch (Throwable t) {
         return false;
      }
   }
}
