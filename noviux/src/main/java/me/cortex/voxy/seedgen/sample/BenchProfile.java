package me.cortex.voxy.seedgen.sample;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.Map.Entry;
import jdk.jfr.Recording;
import jdk.jfr.consumer.RecordedEvent;
import jdk.jfr.consumer.RecordedFrame;
import jdk.jfr.consumer.RecordedStackTrace;
import jdk.jfr.consumer.RecordedThread;
import jdk.jfr.consumer.RecordingFile;
import me.cortex.voxy.seedgen.VoxySeedGen;

public final class BenchProfile {
   private static final int SHOWN = 30;

   private BenchProfile() {
   }

   public static BenchProfile.Session forFill() {
      return Boolean.getBoolean("voxyseedgen.profileFill") ? start(Duration.ofMillis(5L)) : null;
   }

   public static void reportFill(BenchProfile.Session session) {
      if (session != null) {
         report(session, "VoxySeedGen ");
      }

   }

   static BenchProfile.Session start() {
      return start(Duration.ofMillis(1L));
   }

   static BenchProfile.Session start(Duration period) {
      Recording recording = new Recording();
      recording.enable("jdk.ExecutionSample").withPeriod(period);
      recording.start();
      return new BenchProfile.Session(recording);
   }

   static void report(BenchProfile.Session session, String threadName) {
      Recording recording = session.recording();
      recording.stop();
      Map<String, Integer> self = new HashMap();
      Map<String, Integer> inclusive = new HashMap();
      int samples = 0;
      int truncated = 0;

      label169: {
         try {
            Path file = Files.createTempFile("voxyseedgen-profile", ".jfr");
            recording.dump(file);
            RecordingFile events = new RecordingFile(file);

            try {
               while(events.hasMoreEvents()) {
                  RecordedEvent event = events.readEvent();
                  if ("jdk.ExecutionSample".equals(event.getEventType().getName())) {
                     RecordedThread thread = event.getThread("sampledThread");
                     RecordedStackTrace stack = event.getStackTrace();
                     if (thread != null && stack != null && thread.getJavaName() != null && thread.getJavaName().startsWith(threadName)) {
                        List<RecordedFrame> frames = stack.getFrames();
                        if (!frames.isEmpty()) {
                           ++samples;
                           if (stack.isTruncated()) {
                              ++truncated;
                           }

                           self.merge(name((RecordedFrame)frames.get(0)), 1, Integer::sum);
                           Set<String> seen = new HashSet();

                           for(RecordedFrame frame : frames) {
                              String name = name(frame);
                              if (seen.add(name)) {
                                 inclusive.merge(name, 1, Integer::sum);
                              }
                           }
                        }
                     }
                  }
               }
            } catch (Throwable var23) {
               try {
                  events.close();
               } catch (Throwable var22) {
                  var23.addSuppressed(var22);
               }

               throw var23;
            }

            events.close();
            Files.deleteIfExists(file);
            break label169;
         } catch (IOException var24) {
            VoxySeedGen.LOGGER.warn("[profile] could not read the recording", var24);
         } finally {
            recording.close();
         }

         return;
      }

      VoxySeedGen.LOGGER.info("[profile] {} samples of {}, {} with the stack cut short", new Object[]{samples, threadName, truncated});
      log("self", self, samples);
      log("with callees", inclusive, samples);
   }

   private static void log(String what, Map<String, Integer> counts, int samples) {
      counts.entrySet().stream().sorted(Entry.<String, Integer>comparingByValue().reversed()).limit(30L).forEach((entry) -> VoxySeedGen.LOGGER.info("[profile] {} {}% {}", new Object[]{what, String.format(Locale.ROOT, "%5.1f", 100.0D * (double)((Integer)entry.getValue()).intValue() / (double)Math.max(1, samples)), entry.getKey()}));
   }

   private static String name(RecordedFrame frame) {
      String type = frame.getMethod().getType().getName();
      return type.substring(type.lastIndexOf(46) + 1) + "." + frame.getMethod().getName();
   }

   public static record Session(Recording recording) {
   }
}
