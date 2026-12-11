package net.lyu323.chmlfrp;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * 第二十步：链路真相（唯一状态源）。
 * 以前通知、隧道卡、功能页、设置页各读各的 sp 字段，互相打架：
 * 官网在线 + 有流量，卡片却写「公网未连通」、通知写「公网无响应」。
 * 现在由前台服务综合「守护 / 官方 / 本地探活 / 公网探活 / 实时流量 / 上次成功」
 * 算一次，落盘给所有 UI 读，保证同一个时刻只有一个说法。
 */
public final class LinkTruth {
    private LinkTruth() {}

    public static final String OK = "ok", VHOST = "vhost", NOREPLY = "noreply",
            LOCAL = "local", IDLE = "idle", UNKNOWN = "unknown";

    private static final String K_STATE = "linkState", K_TITLE = "linkTitle",
            K_MSG = "linkMsg", K_HINT = "linkHint", K_NOTE = "linkNote",
            K_AT = "linkAt", K_OK_AT = "lastPublicOkAt";

    /** 服务侧：把综合判定写进该引擎的 SharedPreferences。 */
    public static void commit(SharedPreferences p, String state, String title,
                              String msg, String hint, String note) {
        try {
            long now = System.currentTimeMillis();
            SharedPreferences.Editor e = p.edit()
                    .putString(K_STATE, state).putString(K_TITLE, title)
                    .putString(K_MSG, msg).putString(K_HINT, hint)
                    .putString(K_NOTE, note).putLong(K_AT, now);
            if (OK.equals(state)) e.putLong(K_OK_AT, now);
            e.commit();
        } catch (Throwable ignored) {}
    }
    public static void clear(SharedPreferences p) {
        try { p.edit().putString(K_STATE, IDLE).putString(K_TITLE, "隧道未运行")
                .putString(K_MSG, "").putString(K_HINT, "").putString(K_NOTE, "").commit(); }
        catch (Throwable ignored) {}
    }

    /** UI 侧：读统一结果 {state,title,msg,hint,note,at,lastOkAt}。 */
    public static String[] read(Context c, String spName) {
        String[] out = {IDLE, "隧道未运行", "", "", "", "0", "0"};
        try {
            SharedPreferences p = c.getSharedPreferences(spName, Context.MODE_PRIVATE);
            out[0] = p.getString(K_STATE, IDLE);
            out[1] = p.getString(K_TITLE, "隧道未运行");
            out[2] = p.getString(K_MSG, "");
            out[3] = p.getString(K_HINT, "");
            out[4] = p.getString(K_NOTE, "");
            out[5] = String.valueOf(p.getLong(K_AT, 0));
            out[6] = String.valueOf(p.getLong(K_OK_AT, 0));
        } catch (Throwable ignored) {}
        return out;
    }
    /** 统一壳两个引擎：优先取「非 idle」的那一份。 */
    public static String[] readAny(Context c, String a, String b) {
        String[] x = read(c, a), y = read(c, b);
        if (IDLE.equals(x[0]) && !IDLE.equals(y[0])) return y;
        return x;
    }
    public static String state(Context c, String sp) { return read(c, sp)[0]; }
    public static String title(Context c, String sp) { return read(c, sp)[1]; }
    public static String msg(Context c, String sp) { return read(c, sp)[2]; }
    public static String hint(Context c, String sp) { return read(c, sp)[3]; }

    /** 带符号的短状态，给通知标题行 / 卡片 badge 用。 */
    public static String badge(Context c, String a, String b) {
        String[] v = readAny(c, a, b);
        String s = v[0];
        if (OK.equals(s)) return "✓ 公网可访问";
        if (VHOST.equals(s)) return "⚠ 隧道在线 · HTTP 未命中";
        if (NOREPLY.equals(s)) return "⚠ 公网探测无响应";
        if (LOCAL.equals(s)) return "⚠ 本机服务未响应";
        if (UNKNOWN.equals(s)) return "◌ 正在确认链路";
        return "";
    }
    /** 功能页状态行：比 badge 更完整。 */
    public static String full(Context c, String a, String b) {
        String[] v = readAny(c, a, b);
        String t = v[1];
        if (t.length() > 0) return t;
        return badge(c, a, b);
    }
    /** 设置页诊断：一行说清「上次成功 / 判定时刻 / 实时流量备注」。 */
    public static String diag(Context c, String a, String b) {
        String[] v = readAny(c, a, b);
        java.text.SimpleDateFormat f = new java.text.SimpleDateFormat(
                "HH:mm:ss", java.util.Locale.getDefault());
        String at = "", ok = "从未成功";
        try {
            long x = Long.parseLong(v[5]);
            if (x > 0) at = f.format(new java.util.Date(x));
            long y = Long.parseLong(v[6]);
            if (y > 0) ok = f.format(new java.util.Date(y));
        } catch (Throwable ignored) {}
        StringBuilder s = new StringBuilder();
        s.append("判定 ").append(v[0]);
        if (at.length() > 0) s.append("  ·  ").append(at);
        s.append("  ·  上次公网成功 ").append(ok);
        if (v[4].length() > 0) s.append("  ·  ").append(v[4]);
        return s.toString();
    }
    public static boolean isWarning(Context c, String a, String b) {
        String s = readAny(c, a, b)[0];
        return VHOST.equals(s) || NOREPLY.equals(s) || LOCAL.equals(s);
    }
}
