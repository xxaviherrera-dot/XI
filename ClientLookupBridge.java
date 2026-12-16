package vamp.module.modules.client;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodHandles.Lookup;

public final class ClientLookupBridge {
   public static Lookup lookup() {
      return MethodHandles.lookup();
   }
}
