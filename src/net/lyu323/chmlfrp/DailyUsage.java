package net.lyu323.chmlfrp;

import android.content.Context;
import android.content.SharedPreferences;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * 真实「每日用量」：每次刷新记录累计总量的增量，按自然日累加，保留 14 天。
 * 之前把 Traffic.history()（速度采样 B/s）当成每天字节数，是数据口径错误，这里纠正。
 */
public final class DailyUsage {
    private DailyUsage() {}

    private static SharedPreferences p(Context c) {
        return c.getSharedPreferences("daily_usage", Context.MODE_PRIVATE);
    }

    private static String day(long ms) {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.CHINA).format(new Date(ms));
    }

    /** 用当前累计总量做一次采样；重启后累计归零时不会记负数。 */
    public static synchronized void sample(Context c, long totalRx, long totalTx) {
        SharedPreferences sp = p(c);
        long lastRx = sp.getLong("lastRx", -1L);
        long lastTx = sp.getLong("lastTx", -1L);
        if (lastRx >= 0 && lastTx >= 0) {
            long inc = Math.max(0L, totalRx - lastRx) + Math.max(0L, totalTx - lastTx);
            if (inc > 0) {
                String k = day(System.currentTimeMillis());
                LinkedHashMap<String, Long> m = parse(sp.getString("hist", ""));
                Long old = m.get(k);
                m.put(k, (old == null ? 0L : old) + inc);
                while (m.size() > 14) m.remove(m.keySet().iterator().next());
                sp.edit().putString("hist", encode(m)).apply();
            }
        }
        sp.edit().putLong("lastRx", totalRx).putLong("lastTx", totalTx).apply();
    }

    /** 最近 7 天（含今天）的日期。 */
    public static String[] last7Dates() {
        String[] out = new String[7];
        long one = 86400000L;
        for (int i = 0; i < 7; i++)
            out[i] = day(System.currentTimeMillis() - (6 - i) * one);
        return out;
    }

    /** 最近 7 天每天的真实增量字节；没有数据的日子为 0，不编数字。 */
    public static long[] last7(Context c) {
        String[] dates = last7Dates();
        long[] out = new long[7];
        LinkedHashMap<String, Long> m = parse(p(c).getString("hist", ""));
        for (int i = 0; i < 7; i++) {
            Long v = m.get(dates[i]);
            out[i] = v == null ? 0L : v;
        }
        return out;
    }

    private static LinkedHashMap<String, Long> parse(String raw) {
        LinkedHashMap<String, Long> m = new LinkedHashMap<String, Long>();
        if (raw == null || raw.length() == 0) return m;
        for (String seg : raw.split(";")) {
            if (seg.length() == 0) continue;
            int k = seg.lastIndexOf(':');
            if (k <= 0) continue;
            try { m.put(seg.substring(0, k), Long.parseLong(seg.substring(k + 1))); }
            catch (Exception ignored) {}
        }
        return m;
    }

    private static String encode(Map<String, Long> m) {
        StringBuilder b = new StringBuilder();
        for (Map.Entry<String, Long> e : m.entrySet())
            b.append(e.getKey()).append(':').append(e.getValue()).append(';');
        return b.toString();
    }

    public static String fmt(long b) {
        if (b <= 0) return "0 B";
        if (b < 1024) return b + " B";
        if (b < 1048576) return String.format(Locale.CHINA, "%.2f KB", b / 1024.0);
        if (b < 1073741824L) return String.format(Locale.CHINA, "%.2f MB", b / 1048576.0);
        return String.format(Locale.CHINA, "%.2f GB", b / 1073741824.0);
    }
}
