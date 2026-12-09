package net.lyu323.chmlfrp;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * v6.2.0：历史版本真实业务封装。
 * 所有网络调用只在后台线程执行；结果写进本机缓存，UI 只读缓存。
 * 不编造接口：ChmlFrp 用官方 v2 /tunnel /userinfo /tunnel_config + OAuth PKCE，
 * Cpolar 用本机 4040 接口与官方面板；没有数据源的字段一律留空，不填假值。
 */
public final class BizApi {
    private BizApi() {}

    private static SharedPreferences biz(Context c) {
        return c.getSharedPreferences("launcher_biz", Context.MODE_PRIVATE);
    }

    public static String field(Context c, String key) {
        return biz(c).getString(key, "");
    }

    public static void note(Context c, String msg) {
        biz(c).edit().putString("pullMsg", msg)
                .putLong("pullAt", System.currentTimeMillis()).apply();
    }

    public static String noteText(Context c) {
        return biz(c).getString("pullMsg", "尚未刷新");
    }

    public static boolean loggedIn(Context c) { return Session.loggedIn(c); }

    public static String token(Context c) { return Session.token(c); }

    public static void startOAuth(Activity a) { 
        try {
            String[] pk = Net.pkce();
            String state = java.util.UUID.randomUUID().toString().replace("-", "");
            biz(a).edit().putString("verifier", pk[0]).putString("state", state).commit();
            a.startActivity(new Intent(Intent.ACTION_VIEW,
                    Uri.parse(Net.authorizeUrl(pk[1], state))));
        } catch (Exception e) {
            android.widget.Toast.makeText(a, "无法打开授权页：" + e.getMessage(),
                    android.widget.Toast.LENGTH_SHORT).show();
        } }

    public static boolean onCallback(Context c, String code, String state) { 
        String saved = biz(c).getString("state", "");
        if (state == null || !state.equals(saved)) return false;
        String verifier = biz(c).getString("verifier", "");
        try {
            String r = Net.exchangeCode(code, verifier);
            JSONObject o = new JSONObject(r);
            String at = o.optString("access_token", "");
            if (at.length() == 0) return false;
            Session.save(c, o);
            biz(c).edit().putBoolean("loggedIn", true).apply();
            return true;
        } catch (Exception e) { return false; } }

    /** 一次刷新：登录续期 + 隧道列表 + 用户信息 + 签到状态 + 流量采样。返回一句人话。 */
    public static String pullAll(Context c) throws Exception { 
        Session.ensure(c);
        String t = Session.token(c);
        if (t.length() == 0) {
            clearUser(c);
            return "未登录：点用户卡登录后再刷新";
        }
        StringBuilder msg = new StringBuilder();
        biz(c).edit().putBoolean("loggedIn", true).apply();
        // 1) 官方 v2 隧道列表
        int n = 0;
        try {
            String r = Net.request(Net.API + "tunnel", t, null);
            TunnelStore.save(c, r);
            n = TunnelStore.load(c).size();
            msg.append("隧道 ").append(n).append(" 条");
        } catch (Exception e) {
            msg.append("隧道拉取失败：").append(e.getMessage());
        }
        // 2) 官方 v2 用户信息（真实字段，缺的不编）
        try {
            Sign.User u = Sign.userInfo(t);
            put(c, "uname", u.name);
            put(c, "uid", u.id);
            put(c, "ugroup", u.group);
            put(c, "upoints", String.valueOf(u.integral));
            put(c, "utunnel", u.tunnels + " / " + u.tunnelMax);
            put(c, "uconns", String.valueOf(u.conns));
            put(c, "uup", DailyUsage.fmt(u.up));
            put(c, "udown", DailyUsage.fmt(u.down));
            put(c, "uterm", u.term);
            put(c, "umail", "");
            Sign.recordPoints(c, u.integral);
            msg.append(" · 用户 ").append(u.name.length() > 0 ? u.name : u.id);
        } catch (Exception e) {
            msg.append(" · 用户信息未取得");
        }
        // 3) 签到状态：v1 域名未公开，按历史实现探测；取不到就明确标注
        try {
            String uid = field(c, "uid");
            String base = Sign.probeBase(t, uid, field(c, "signV1Base"));
            if (base.length() > 0) {
                put(c, "signV1Base", base);
                Sign.Status s = Sign.signInfo(c, t, uid);
                biz(c).edit().putBoolean("signToday", s.ok && s.today)
                        .putString("signPoints", String.valueOf(s.points))
                        .putString("signLast", s.last).apply();
                msg.append(s.ok ? (s.today ? " · 今日已签到" : " · 今日未签到") : " · 签到状态未取得");
            } else {
                biz(c).edit().putBoolean("signToday", false).apply();
                msg.append(" · 签到接口未探测到（面板需验证码）");
            }
        } catch (Exception e) {
            msg.append(" · 签到状态未取得");
        }
        biz(c).edit().putInt("accounts", AccountStore.list(c).size()).apply();
        put(c, "pullMsg", msg.toString());
        return msg.toString(); }

    /** 拉取指定节点/隧道的合并配置，写回当前配置。 */
    public static String pullConfig(Context c, String node, String names) throws Exception { 
        String t = Session.token(c);
        if (t.length() == 0) return "请先登录";
        if (node == null || node.length() == 0) return "请先在节点页选一个节点";
        String body = Net.request(Net.configUrl(node, names), t, null);
        JSONObject o = new JSONObject(body);
        if (o.optInt("code", -1) != 200)
            return "API：" + o.optString("msg", body);
        String cfg = o.optString("data", "");
        if (cfg.length() == 0) return "接口返回配置为空";
        Config.write(c, Config.DEFAULT, cfg);
        return "已拉取并保存 " + Config.proxyCount(cfg) + " 条隧道配置"; }

    public static void saveCurrentAccount(Context c) { AccountStore.saveCurrent(c, ""); }

    public static String[] accountLabels(Context c) { 
        List<AccountStore.A> l = AccountStore.list(c);
        String[] out = new String[l.size() + 1];
        for (int i = 0; i < l.size(); i++) {
            AccountStore.A a = l.get(i);
            out[i] = (a.userName.length() > 0 ? a.userName : "账号 " + (i + 1))
                    + "  " + a.shortToken();
        }
        out[l.size()] = "退出登录";
        biz(c).edit().putInt("accounts", l.size()).apply();
        return out; }

    public static void switchAccount(Context c, int i) { AccountStore.switchTo(c, i); }

    public static void logout(Context c) { 
        Session.clear(c);
        clearUser(c); }

    public static boolean signToday(Context c) {
        return biz(c).getBoolean("signToday", false);
    }

    public static String signSummary(Context c) { 
        if (!loggedIn(c)) return "未登录";
        boolean today = signToday(c);
        String pts = field(c, "signPoints");
        String last = field(c, "signLast");
        return (today ? "今日已签到" : "今日未签到")
                + (pts.length() > 0 ? " · 积分 " + pts : "")
                + (last.length() > 0 ? " · 上次 " + last : ""); }

    public static void openSign(Activity a) { 
        try { a.startActivity(new Intent(Intent.ACTION_VIEW, Sign.panelUri())); }
        catch (Exception e) {
            android.widget.Toast.makeText(a, "无法打开签到面板",
                    android.widget.Toast.LENGTH_SHORT).show();
        } }

    public static int accountCount(Context c) {
        return biz(c).getInt("accounts", 0);
    }

    /** 采样真实累计流量并返回最近 7 天增量。 */
    public static long[] last7(Context c) {
        try {
            long[] g = Traffic.grandTotal();
            DailyUsage.sample(c, g[0], g[1]);
        } catch (Throwable ignored) {}
        return DailyUsage.last7(c);
    }

    public static String[] last7Dates() { return DailyUsage.last7Dates(); }

    public static String fmt(long b) { return DailyUsage.fmt(b); }

    // ---- 内部小工具 ----
    static void put(Context c, String k, String v) {
        biz(c).edit().putString(k, v == null ? "" : v).apply();
    }
    static void clearUser(Context c) {
        biz(c).edit().putBoolean("loggedIn", false)
                .putString("uname", "").putString("uid", "").putString("ugroup", "")
                .putString("upoints", "").putString("utunnel", "")
                .putString("uconns", "").putString("uup", "").putString("udown", "")
                .putBoolean("signToday", false).apply();
    }
}
