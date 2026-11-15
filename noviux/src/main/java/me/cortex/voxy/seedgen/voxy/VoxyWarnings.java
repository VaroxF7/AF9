package me.cortex.voxy.seedgen.voxy;

import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.LongAdder;

public final class VoxyWarnings {
   private static final long APART = 60000000000L;
   private static final VoxyWarnings.Held[] HELD = new VoxyWarnings.Held[]{new VoxyWarnings.Held("Not creating a leaf request with existence mask of 0 at pos"), new VoxyWarnings.Held("Request result with child existence of 0, for child pos"), new VoxyWarnings.Held("Inner node child existence is changing to 0, this is mild bad"), new VoxyWarnings.Held("section raced to save queue, we lost"), new VoxyWarnings.Held("section raced to into save queue, we lost"), new VoxyWarnings.Held("Tried processing a node that already has a request in flight:")};

   private VoxyWarnings() {
   }

   public static boolean held(Object[] message) {
      if (message.length != 0) {
         Object var2 = message[0];
         if (var2 instanceof String) {
            String text = (String)var2;

            for(VoxyWarnings.Held held : HELD) {
               if (text.startsWith(held.start)) {
                  String instead = held.instead(text, System.nanoTime());
                  if (instead == null) {
                     return true;
                  }

                  message[0] = instead;
                  return false;
               }
            }

            return false;
         }
      }

      return false;
   }

   private static final class Held {
      private static final long NEVER = Long.MIN_VALUE;
      private final String start;
      private final AtomicLong due = new AtomicLong(Long.MIN_VALUE);
      private final LongAdder since = new LongAdder();

      private Held(String start) {
         this.start = start;
      }

      private String instead(String text, long now) {
         long due = this.due.get();
         boolean ready = due == Long.MIN_VALUE || now - due >= 0L;
         if (ready && this.due.compareAndSet(due, now + 60000000000L)) {
            long behind = this.since.sumThenReset();
            return behind == 0L ? text : text + " (and " + behind + " more like it)";
         } else {
            this.since.increment();
            return null;
         }
      }
   }
}
