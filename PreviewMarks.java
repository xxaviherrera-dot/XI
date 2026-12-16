package vamp.module.modules.render;

import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Marks the render state of the player model drawn beside the menu, so feature renderers can draw worn visuals
 * and Chams on it. MinecraftUiRenderer sets "marking" while it asks Minecraft for that model; the player renderer
 * mixin then marks (or, for any other update, unmarks) the state.
 */
public final class PreviewMarks {
   public static volatile boolean marking;
   private static final Map<Object, Boolean> MARKED = Collections.synchronizedMap(new WeakHashMap<>());

   private PreviewMarks() {
   }

   public static void update(Object state) {
      if (marking) {
         MARKED.put(state, Boolean.TRUE);
      } else {
         MARKED.remove(state);
      }
   }

   public static boolean has(Object state) {
      return state != null && MARKED.containsKey(state);
   }
}
