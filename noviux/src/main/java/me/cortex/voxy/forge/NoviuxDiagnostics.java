package me.cortex.voxy.forge;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * In-memory diagnostics of Noviux: a de-duplicated ring buffer of its warnings/errors (they no longer go to the chat), the
 * unknown/removed blocks found in the LOD database, and the latest live stats lines. Shown by {@link NoviuxDiagnosticsScreen}.
 */
public final class NoviuxDiagnostics {
    private NoviuxDiagnostics() {}

    public static final int MAX_ENTRIES = 500;

    public static final class Entry {
        public final String level;
        public final String message;
        public int count;
        public long firstMs;
        public long lastMs;

        Entry(String level, String message, long now) {
            this.level = level;
            this.message = message;
            this.firstMs = now;
            this.lastMs = now;
        }
    }

    /** true while the diagnostics screen is open (the stats are then refreshed every 5 s instead of 60 s) */
    public static volatile boolean screenOpen = false;

    private static final Object LOCK = new Object();
    private static final LinkedHashMap<String, Entry> ENTRIES = new LinkedHashMap<>(256, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, NoviuxDiagnostics.Entry> eldest) {
            return size() > MAX_ENTRIES;
        }
    };
    private static final TreeMap<String, Integer> REMOVED_BLOCKS = new TreeMap<>();
    private static final LinkedHashMap<String, String> LIVE = new LinkedHashMap<>();
    private static final LinkedHashMap<String, Long> LIVE_TIME = new LinkedHashMap<>();

    /** warning/error from a Noviux class (called by Logger), identical messages are merged into one entry with a count */
    public static void record(String level, String message) {
        if (message == null) return;
        String msg = message.length() > 1500 ? message.substring(0, 1500) + "..." : message;
        long now = System.currentTimeMillis();
        synchronized (LOCK) {
            String key = level + "|" + msg;
            Entry e = ENTRIES.get(key);
            if (e == null) {
                e = new Entry(level, msg, now);
                ENTRIES.put(key, e);
            }
            e.count++;
            e.lastMs = now;
        }
    }

    /** blocks stored in the LOD database that no longer exist (mod removed): block id and how many mapping entries */
    public static void removedBlocks(Map<String, Integer> names) {
        synchronized (LOCK) {
            REMOVED_BLOCKS.clear();
            REMOVED_BLOCKS.putAll(names);
        }
    }

    /** the latest line of a periodic stats message ("voxy stats", "voxy gpu ms ...") */
    public static void live(String key, String text) {
        synchronized (LOCK) {
            LIVE.put(key, text);
            LIVE_TIME.put(key, System.currentTimeMillis());
        }
    }

    public static List<Entry> entries() {
        synchronized (LOCK) {
            var list = new ArrayList<Entry>(ENTRIES.values());
            list.sort((a, b) -> Long.compare(b.lastMs, a.lastMs));
            return list;
        }
    }

    public static Map<String, Integer> removed() {
        synchronized (LOCK) {
            return new TreeMap<>(REMOVED_BLOCKS);
        }
    }

    public static List<String> liveLines() {
        synchronized (LOCK) {
            var out = new ArrayList<String>();
            long now = System.currentTimeMillis();
            for (var e : LIVE.entrySet()) {
                long age = (now - LIVE_TIME.getOrDefault(e.getKey(), now)) / 1000;
                out.add(e.getValue() + "   [" + age + " s ago]");
            }
            return out;
        }
    }

    public static void clear() {
        synchronized (LOCK) {
            ENTRIES.clear();
        }
    }

    /** the whole report as text (copy button) */
    public static String report() {
        var sb = new StringBuilder("Noviux diagnostics\n\nRecording loaded chunks: " + (me.cortex.voxy.client.config.VoxyConfig.CONFIG.ingestEnabled ? "ON" : "OFF") + "\n\n== Live stats ==\n");
        for (var l : liveLines()) sb.append(l).append('\n');
        sb.append("\n== Removed blocks in the LOD database (block id x mapping entries) ==\n");
        var removed = removed();
        if (removed.isEmpty()) sb.append("none\n");
        removed.forEach((k, v) -> sb.append(k).append(" x").append(v).append('\n'));
        sb.append("\n== Messages (newest first) ==\n");
        var fmt = new java.text.SimpleDateFormat("HH:mm:ss");
        for (var e : entries()) {
            sb.append('[').append(fmt.format(new java.util.Date(e.lastMs))).append("] ").append(e.level);
            if (e.count > 1) sb.append(" x").append(e.count);
            sb.append(": ").append(e.message).append('\n');
        }
        return sb.toString();
    }
}
