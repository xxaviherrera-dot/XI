package vamp.module.modules.render;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.entity.Entity;

/** Remembers which entities you hit and when (client side), so effects can tell your kills apart. */
public final class AttackTracker {
   private static final Map<Integer, Long> HITS = new HashMap<>();

   private AttackTracker() {
   }

   public static synchronized void attacked(Entity target) {
      if (target == null) {
         return;
      }
      HITS.put(target.getId(), System.currentTimeMillis());
      if (HITS.size() > 256) {
         long cut = System.currentTimeMillis() - 15000L;
         HITS.values().removeIf(t -> t < cut);
      }
   }

   /** True if you hit this entity within the last ms milliseconds. */
   public static synchronized boolean hitWithin(int id, long ms) {
      Long t = HITS.get(id);
      return t != null && System.currentTimeMillis() - t <= ms;
   }
}
