package net.lyu323.chmlfrp;

import android.content.Context;
import android.os.Build;

import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.FileInputStream;

/**
 * 第十九步：登录凭据保险箱。
 * 解决「更新版本 / 锁屏一会就掉登录」：凭据同时写三处
 *   CE SharedPreferences（常规） / DE SharedPreferences（锁屏 Direct Boot 可读） / 私有文件，
 * 启动时任意一处有值就恢复；接口失败绝不清本地登录态。
 */
public final class CredVault {
    private CredVault() {}
    private static final String SP = "cred_vault";
    private static final String FILE = "cred.vault";

    private static Context de(Context c) {
        if (Build.VERSION.SDK_INT < 24) return null;
        try { return c.createDeviceProtectedStorageContext(); } catch (Throwable t) { return null; }
    }
    private static String get(android.content.SharedPreferences p, String k) {
        try { return p.getString(k, ""); } catch (Throwable t) { return ""; }
    }
    private static JSONObject pack(String token, String refresh, String cpo, String src,
                                   long expiresAt) {
        JSONObject o = new JSONObject();
        try {
            o.put("token", token).put("refresh", refresh).put("cpo", cpo)
             .put("src", src).put("savedAt", System.currentTimeMillis())
             .put("expiresAt", expiresAt);
        } catch (Throwable ignored) {}
        return o;
    }
    private static void writeSp(Context c, JSONObject o) {
        if (c == null) return;
        try { c.getSharedPreferences(SP, Context.MODE_PRIVATE).edit()
                .putString("vault", o.toString()).commit(); } catch (Throwable ignored) {}
    }
    private static void writeFile(Context c, JSONObject o) {
        try {
            FileOutputStream os = new FileOutputStream(new File(c.getFilesDir(), FILE));
            os.write(o.toString().getBytes("UTF-8")); os.close();
        } catch (Throwable ignored) {}
    }
    private static JSONObject readFile(Context c) {
        try {
            File f = new File(c.getFilesDir(), FILE);
            if (!f.exists()) return null;
            FileInputStream is = new FileInputStream(f);
            java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
            byte[] b = new byte[2048]; int n;
            while ((n = is.read(b)) > 0) bos.write(b, 0, n);
            is.close();
            return new JSONObject(new String(bos.toByteArray(), "UTF-8"));
        } catch (Throwable t) { return null; }
    }
    private static JSONObject readSp(Context c) {
        if (c == null) return null;
        try {
            String s = c.getSharedPreferences(SP, Context.MODE_PRIVATE)
                    .getString("vault", "");
            return s.length() > 0 ? new JSONObject(s) : null;
        } catch (Throwable t) { return null; }
    }
    private static JSONObject pick(Context c) {
        JSONObject a = readSp(c), b = readSp(de(c)), d = readFile(c);
        // 取「token 非空且保存时间最新」的一份
        JSONObject best = null; long at = -1;
        JSONObject[] all = {a, b, d};
        for (int i = 0; i < all.length; i++) {
            JSONObject o = all[i];
            if (o == null) continue;
            String t = o.optString("token", "");
            String cp = o.optString("cpo", "");
            long ts = o.optLong("savedAt", 0);
            if ((t.length() > 0 || cp.length() > 0) && ts > at) { best = o; at = ts; }
        }
        return best;
    }

    public static void save(Context c, String token, String refresh, String cpo,
                            String src, long expiresAt) {
        JSONObject o = pack(token, refresh, cpo, src, expiresAt);
        writeSp(c, o); writeSp(de(c), o); writeFile(c, o);
        try { c.getSharedPreferences(SP, Context.MODE_PRIVATE).edit()
                .putLong("lastSaveAt", System.currentTimeMillis()).commit(); } catch (Throwable ignored) {}
    }
    /** 合并保存：未传的字段沿用旧值，避免分别保存时互相清空。 */
    public static void merge(Context c, String token, String refresh, String cpo,
                             String src, long expiresAt) {
        JSONObject old = pick(c);
        String t = token, r = refresh, p = cpo, s = src;
        long e = expiresAt;
        if (old != null) {
            if (t == null || t.length() == 0) t = old.optString("token", "");
            if (r == null || r.length() == 0) r = old.optString("refresh", "");
            if (p == null || p.length() == 0) p = old.optString("cpo", "");
            if (s == null || s.length() == 0) s = old.optString("src", "");
            if (e <= 0) e = old.optLong("expiresAt", 0);
        }
        save(c, t == null ? "" : t, r == null ? "" : r, p == null ? "" : p,
                s == null ? "" : s, e);
    }
    /** 返回 {token, refresh, cpo, src, savedAt, expiresAt}；没有则全空。 */
    public static String[] restore(Context c) {
        JSONObject o = pick(c);
        String[] out = {"", "", "", "", "0", "0"};
        if (o == null) return out;
        out[0] = o.optString("token", "");
        out[1] = o.optString("refresh", "");
        out[2] = o.optString("cpo", "");
        out[3] = o.optString("src", "");
        out[4] = String.valueOf(o.optLong("savedAt", 0));
        out[5] = String.valueOf(o.optLong("expiresAt", 0));
        return out;
    }
    public static void clear(Context c) {
        try { c.getSharedPreferences(SP, Context.MODE_PRIVATE).edit().clear().commit(); }
        catch (Throwable ignored) {}
        Context d = de(c);
        if (d != null) try { d.getSharedPreferences(SP, Context.MODE_PRIVATE).edit().clear().commit(); }
        catch (Throwable ignored) {}
        try { new File(c.getFilesDir(), FILE).delete(); } catch (Throwable ignored) {}
    }
    public static boolean deAvailable(Context c) { return de(c) != null; }

    /** 诊断用：不显示令牌原文。 */
    public static String diag(Context c) {
        String[] v = restore(c);
        long saved = 0, exp = 0;
        try { saved = Long.parseLong(v[4]); exp = Long.parseLong(v[5]); } catch (Throwable ignored) {}
        java.text.SimpleDateFormat f = new java.text.SimpleDateFormat(
                "MM-dd HH:mm:ss", java.util.Locale.getDefault());
        String src = v[3].length() > 0 ? v[3] : "未记录";
        String savedS = saved > 0 ? f.format(new java.util.Date(saved)) : "—";
        String expS = exp > 0 ? f.format(new java.util.Date(exp)) : "长期令牌 / 未标注";
        return "来源 " + src + "  ·  保存 " + savedS + "  ·  过期 " + expS
                + "  ·  DE 备份 " + (deAvailable(c) ? "可用" : "不可用");
    }

    public static void note(Context c, String msg) {
        try { c.getSharedPreferences(SP, Context.MODE_PRIVATE).edit()
                .putString("lastNote", msg).putLong("lastNoteAt", System.currentTimeMillis()).commit(); }
        catch (Throwable ignored) {}
    }
    public static String lastNote(Context c) {
        try {
            android.content.SharedPreferences p = c.getSharedPreferences(SP, Context.MODE_PRIVATE);
            String s = p.getString("lastNote", "无");
            long at = p.getLong("lastNoteAt", 0);
            if (at <= 0) return s;
            return s + "  ·  " + new java.text.SimpleDateFormat("HH:mm:ss",
                    java.util.Locale.getDefault()).format(new java.util.Date(at));
        } catch (Throwable t) { return "无"; }
    }
    public static void bump(Context c, String key) {
        try {
            android.content.SharedPreferences p = c.getSharedPreferences(SP, Context.MODE_PRIVATE);
            p.edit().putInt(key, p.getInt(key, 0) + 1).commit();
        } catch (Throwable ignored) {}
    }
    public static int count(Context c, String key) {
        try { return c.getSharedPreferences(SP, Context.MODE_PRIVATE).getInt(key, 0); }
        catch (Throwable t) { return 0; }
    }
}
