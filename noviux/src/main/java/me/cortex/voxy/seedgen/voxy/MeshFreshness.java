package me.cortex.voxy.seedgen.voxy;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.LongAdder;

public final class MeshFreshness {
   private final ConcurrentHashMap<Long, MeshFreshness.Section> building = new ConcurrentHashMap();
   private final LongAdder dropped = new LongAdder();

   public MeshFreshness.Build began(long position) {
      MeshFreshness.Build[] build = new MeshFreshness.Build[1];
      this.building.compute(position, (key, section) -> {
         MeshFreshness.Section held = section == null ? new MeshFreshness.Section() : section;
         synchronized(held) {
            ++held.inFlight;
            build[0] = new MeshFreshness.Build(position, held, ++held.started);
            return held;
         }
      });
      return build[0];
   }

   public void publish(MeshFreshness.Build build, Runnable draw, Runnable drop) {
      synchronized(build.section) {
         if (build.sequence < build.section.published) {
            this.dropped.increment();
            drop.run();
         } else {
            draw.run();
            build.section.published = build.sequence;
         }
      }
   }

   public void finished(MeshFreshness.Build build) {
      this.building.compute(build.position, (key, section) -> {
         if (section != build.section) {
            throw new IllegalStateException("Mesh build state changed under a build in flight");
         } else {
            synchronized(section) {
               return --section.inFlight == 0 ? null : section;
            }
         }
      });
   }

   public long dropped() {
      return this.dropped.sum();
   }

   public static final class Build {
      private final long position;
      private final MeshFreshness.Section section;
      private final long sequence;

      private Build(long position, MeshFreshness.Section section, long sequence) {
         this.position = position;
         this.section = section;
         this.sequence = sequence;
      }
   }

   private static final class Section {
      long started;
      long published;
      int inFlight;
   }
}
