package me.cortex.voxy.seedgen.voxy;

import java.util.concurrent.atomic.LongAccumulator;
import java.util.concurrent.atomic.LongAdder;

final class FillStats {
   final LongAdder tiles = new LongAdder();
   final LongAdder columns = new LongAdder();
   final LongAdder voidTiles = new LongAdder();
   final LongAdder chunksWritten = new LongAdder();
   final LongAdder chunksSkipped = new LongAdder();
   final LongAdder chunksKept = new LongAdder();
   final LongAdder sectionsWritten = new LongAdder();
   final LongAdder crowdedOut = new LongAdder();
   final LongAdder[] lodSections = new LongAdder[16];
   final LongAdder tileNanos = new LongAdder();
   final LongAdder writeNanos = new LongAdder();
   final LongAdder fillNanos = new LongAdder();
   final LongAdder waitNanos = new LongAdder();
   final LongAdder cpuNanos = new LongAdder();
   final LongAdder[] passLevels = new LongAdder[16];
   final LongAdder passNothingOwed = new LongAdder();
   final LongAdder passNothingBuilt = new LongAdder();
   final LongAdder askedHeld = new LongAdder();
   final LongAdder askedQueued = new LongAdder();
   final LongAdder askedOutside = new LongAdder();
   final LongAdder passNear = new LongAdder();
   final LongAccumulator[] passFurthestAt = new LongAccumulator[16];
   final LongAdder passFromRequest = new LongAdder();

   FillStats() {
      for(int level = 0; level < this.lodSections.length; ++level) {
         this.lodSections[level] = new LongAdder();
      }

      for(int level = 0; level < this.passLevels.length; ++level) {
         this.passLevels[level] = new LongAdder();
         this.passFurthestAt[level] = new LongAccumulator(Math::max, 0L);
      }

   }

   void beginPass() {
      for(LongAdder level : this.passLevels) {
         level.reset();
      }

      this.passNothingOwed.reset();
      this.passNothingBuilt.reset();
      this.askedHeld.reset();
      this.askedQueued.reset();
      this.askedOutside.reset();
      this.passNear.reset();
      this.passFromRequest.reset();

      for(LongAccumulator furthest : this.passFurthestAt) {
         furthest.reset();
      }

   }

   String passReport() {
      StringBuilder out = new StringBuilder();

      for(int level = 0; level <= 15; ++level) {
         long written = this.passLevels[level].sum();
         if (written > 0L) {
            out.append(out.isEmpty() ? "" : " ").append("L").append(level).append(':').append(written).append("@<=").append((long)Math.sqrt((double)this.passFurthestAt[level].get())).append("ch");
         }
      }

      if (out.isEmpty()) {
         out.append("wrote nothing");
      }

      append(out, "owed-nothing", this.passNothingOwed.sum());
      append(out, "nothing-built", this.passNothingBuilt.sum());
      append(out, "asked-held", this.askedHeld.sum());
      append(out, "asked-queued", this.askedQueued.sum());
      append(out, "asked-outside", this.askedOutside.sum());
      append(out, "near", this.passNear.sum());
      append(out, "from-request", this.passFromRequest.sum());
      return out.toString();
   }

   private static void append(StringBuilder out, String name, long value) {
      if (value > 0L) {
         out.append(' ').append(name).append(':').append(value);
      }

   }
}
