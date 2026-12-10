package net.lyu323.chmlfrp;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONObject;

import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.ArrayList;
import java.util.List;

/**
 * v6.3.0 真实业务层：历史 v5.1.0 接口逐条接回，全部网络调用在后台线程。
 * 没有官方数据源的字段一律留空，绝不写死示例值。
 */
public final class BizApi {
    private BizApi() {}

    private static SharedPreferences biz(Context c) {
        return c.getSharedPreferences("launcher_biz", Context.MODE_PRIVATE);
    }

    public static String field(Context c, String k) { return biz(c).getString(k, ""); }
    public static void put(Context c, String k, String v) {
        biz(c).edit().putString(k, v == null ? "" : v).apply();
    }
    public static String noteText(Context c) {
        return biz(c).getString("pullMsg", "尚未刷新");
    }
    public static void note(Context c, String m) {
        biz(c).edit().putString("pullMsg", m)
                .putLong("pullAt", System.currentTimeMillis()).apply();
    }

    public static boolean loggedIn(Context c) { return Session.loggedIn(c); }
    public static String token(Context c) { return Session.token(c); }

    public static String loginStatus(Context c) {
        return "ChmlFrp：" + (Session.loggedIn(c) ? "已登录" : "未登录") + " · " + Session.expiryLabel(c) + "\n上次刷新：" + noteText(c);
    }

    /** v6.9：浏览器授权失败原因，回调 UI 用来给出可读提示。 */
    public static volatile String lastOAuthError = "";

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

    public static boolean onCallback(Context c, String code, String state) {         lastOAuthError = "";
        if (state == null || !state.equals(biz(c).getString("state", ""))) {
            lastOAuthError = "state 校验失败，请重新发起浏览器授权";
            return false;
        }
        try {
            String r = Net.exchangeCode(code, biz(c).getString("verifier", ""));
            JSONObject o = new JSONObject(r);
            JSONObject d = o.optJSONObject("data");
            String at = o.optString("access_token", "");
            if (at.length() == 0 && d != null)
                at = d.optString("access_token", d.optString("usertoken", ""));
            if (at.length() == 0) {
                lastOAuthError = "授权接口未返回令牌："
                        + (r.length() > 120 ? r.substring(0, 120) + "…" : r);
                return false;
            }
            if (!Session.save(c, o)) {
                lastOAuthError = "本机令牌保存失败，请改用「粘贴令牌」";
                return false;
            }
            biz(c).edit().putBoolean("loggedIn", true).apply();
            return true;
        } catch (Exception e) {
            lastOAuthError = e.getMessage() == null ? e.toString() : e.getMessage();
            return false;
        } }

    /** v6.8 修复：v6.7 起账号改存加密库，旧版读的 int 从未有人写，永远返回 0。 */
    public static int accountCount(Context c) {
        try {
            return new org.json.JSONArray(c.getSharedPreferences("launcher_vault",
                    Context.MODE_PRIVATE).getString("accounts", "[]")).length();
        } catch (Throwable t) { return 0; }
    }
    /** 设置页五个开关与真实 SharedPreferences 同源，避免 UI 写 A / 读 B。 */
    public static boolean sw(Context c, int i) {
        android.content.SharedPreferences r = c.getSharedPreferences("chmlfrp", Context.MODE_PRIVATE);
        switch (i) {
            case 0: return r.getBoolean("autoResume", false);
            case 1: return r.getBoolean("autostart", false);
            case 2: return r.getBoolean("wakeLock", false);
            case 3: return r.getBoolean("wifiLock", false);
            case 5: return r.getBoolean("autoUpdate", true);
            default: return false;
        }
    }

    /** 一次刷新：续期 + 隧道 + 用户信息 + 签到 + 本机状态 + 流量采样。 */
    public static String pullAll(Context c) throws Exception {
        try { Official.refresh(c); } catch (Throwable ignored) {} 
        Session.ensure(c);
        String t = Session.token(c);
        if (t.length() == 0) { clearUser(c); return "未登录：点用户卡登录后再刷新"; }
        biz(c).edit().putBoolean("loggedIn", true).apply();
        StringBuilder m = new StringBuilder();
        int n = 0;
        try {
            String r = Net.request(Net.API + "tunnel", t, null);
            // v6.11：接口空响应不覆盖缓存，避免刷新后「0 条 / 暂无隧道」
            n = TunnelStore.saveIfNonEmpty(c, r);
            m.append("隧道 ").append(n).append(" 条");
            if (n == 0) m.append("（接口未返回，已保留上次列表）");
        } catch (Exception e) { m.append("隧道拉取失败：").append(e.getMessage()); }
        try {
            Sign.User u = Sign.userInfo(t);
            put(c, "uname", u.name); put(c, "uid", u.id); put(c, "ugroup", u.group);
            put(c, "upoints", String.valueOf(u.integral));
            put(c, "utunnel", u.tunnels + " / " + u.tunnelMax);
            put(c, "uconns", String.valueOf(u.conns));
            put(c, "uup", DailyUsage.fmt(u.up)); put(c, "udown", DailyUsage.fmt(u.down));
            Sign.recordPoints(c, u.integral);
            m.append(" · 用户 ").append(u.name.length() > 0 ? u.name : u.id);
        } catch (Exception e) { m.append(" · 用户信息未取得"); }
        try {
            String base = Sign.probeBase(t, field(c, "uid"), field(c, "signV1Base"));
            if (base.length() > 0) {
                put(c, "signV1Base", base);
                Sign.Status s = Sign.signInfo(c, t, field(c, "uid"));
                biz(c).edit().putBoolean("signToday", s.ok && s.today)
                        .putString("signPoints", String.valueOf(s.points))
                        .putString("signLast", s.last).apply();
                m.append(s.ok ? (s.today ? " · 今日已签到" : " · 今日未签到")
                              : " · 签到状态未取得");
            } else {
                biz(c).edit().putBoolean("signToday", false).apply();
                m.append(" · 签到接口未探测到");
            }
        } catch (Exception e) { m.append(" · 签到状态未取得"); }
        biz(c).edit().putInt("accounts", AccountStore.list(c).size()).apply();
        note(c, m.toString());
        return m.toString(); }

    public static String pullConfig(Context c, String node, String names) throws Exception { 
        String t = Session.token(c);
        if (t.length() == 0) return "请先登录";
        if (node == null || node.length() == 0) return "请先选节点";
        String body = Net.request(Net.configUrl(node, names), t, null);
        JSONObject o = new JSONObject(body);
        JSONObject d = o.optJSONObject("data");
        String cfg = o.optString("data", "");
        if (cfg.length() == 0 && d != null) {
            cfg = d.optString("config", d.optString("data", d.optString("text", "")));
            if (cfg.length() == 0) {
                JSONObject d2 = d.optJSONObject("data");
                if (d2 != null) cfg = d2.optString("config", d2.optString("data", ""));
            }
        }
        boolean ok = "success".equalsIgnoreCase(o.optString("state", ""))
                || o.optInt("code", -1) == 200 || cfg.length() > 0;
        if (!ok) return "API：" + o.optString("msg", body);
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
    public static void logout(Context c) { Session.clear(c); clearUser(c); }

    public static boolean signToday(Context c) { return biz(c).getBoolean("signToday", false); }
    public static String signSummary(Context c) { 
        if (!loggedIn(c)) return "未登录";
        boolean today = signToday(c);
        String pts = field(c, "signPoints"), last = field(c, "signLast");
        return (today ? "今日已签到" : "今日未签到")
                + (pts.length() > 0 ? " · 积分 " + pts : "")
                + (last.length() > 0 ? " · 上次 " + last : ""); }
    public static void openSign(Activity a) { 
        try { a.startActivity(new Intent(Intent.ACTION_VIEW, Sign.panelUri())); }
        catch (Exception ignored) {} }

    public static long[] last7(Context c) {
        try {
            long[] g = Traffic.grandTotal();
            DailyUsage.sample(c, g[0], g[1]);
        } catch (Throwable ignored) {}
        return DailyUsage.last7(c);
    }
    public static String[] last7Dates() { return DailyUsage.last7Dates(); }
    public static String fmt(long b) { return DailyUsage.fmt(b); }

    // ------------------------------------------------------------------
    // v6.3.0 新增：真预检 / 真测速 / 自动更新 / 双引擎账号
    // ------------------------------------------------------------------

    /** 完整启动前预检（对齐历史 preflight）：内核、格式、节点连通、守护策略。 */
    public static String preflight(Context c) {
        StringBuilder b = new StringBuilder();
        try {
            String text = Config.readCurrent(c);
            String[] sv = Config.server(Config.readCurrent(c));
            b.append("配置非空：").append(text.trim().length() > 0 ? "✓" : "✗ 请先拉取配置").append('\n');
            b.append("节点地址：").append(sv[0].length() > 0 ? sv[0] + ":" + sv[1] : "未解析到").append('\n');
            b.append("内核：").append(Kernel.cached() == null ? "内置核心" : Kernel.cached().typeLabel()).append('\n');
            b.append("格式兼容：").append(Kernel.cached() == null || Kernel.cached().configCompatible(Config.readCurrent(c)) ? "✓" : "✗").append('\n');
            b.append("守护重连：").append(c.getSharedPreferences("chmlfrp", 0).getBoolean("watchdog", true) ? "开启" : "关闭").append('\n');
            if (sv[0].length() > 0) {
                String[] r = probe(sv[0], sv[1]);
                b.append("节点连通：").append("true".equals(r[0]) ? "✓ " : "✗ ").append(r[1]).append('\n');
            } else {
                b.append("节点连通：✗ 配置里没有 server_addr\n");
            }
            b.append("\n说明：以上为本机真实探测，不代表官方服务端状态。");
        } catch (Throwable e) {
            b.append("预检失败：").append(e.getMessage());
        }
        return b.toString();
    }

    private static String[] probe(String host, String port) {
        Socket s = new Socket();
        try {
            int p = Integer.parseInt(port);
            long t = System.currentTimeMillis();
            s.connect(new InetSocketAddress(host, p), 3000);
            return new String[]{"true", host + ":" + p + " 可达 · "
                    + (System.currentTimeMillis() - t) + " ms"};
        } catch (Exception e) {
            return new String[]{"false", host + ":" + port + " 不可达 · "
                    + e.getClass().getSimpleName()};
        } finally { try { s.close(); } catch (Exception ignored) {} }
    }

    /** 真 TCP 测速：从当前配置解析节点地址，不再请求 API 根路径假装测速。 */
    public static String probeNode(Context c) {
        try {
            String[] sv = Config.server(Config.readCurrent(c));
            if (sv[0].length() == 0)
                return "未解析到节点地址，请先拉取配置";
            String[] r = probe(sv[0], sv[1]);
            return ("true".equals(r[0]) ? "✓ " : "✗ ") + r[1];
        } catch (Throwable e) { return "测速失败：" + e.getMessage(); }
    }

    public interface UpdateUi { void showUpdate(String title, String msg, String url); }

    /** 6 小时节流；有新版才回调，无新版完全静默。对齐历史 autoCheckUpdate。 */
    public static void autoCheckUpdate(final Activity a) {
        SharedPreferences r = a.getSharedPreferences("chmlfrp", Context.MODE_PRIVATE);
        if (!r.getBoolean("autoUpdate", true)) return;
        long last = r.getLong("autoUpdateAt", 0L);
        if (System.currentTimeMillis() - last < 6L * 3600 * 1000) return;
        r.edit().putLong("autoUpdateAt", System.currentTimeMillis()).apply();
        new Thread(new Runnable() {
            public void run() {
                try {
                    final UpdateChecker.Info in = UpdateChecker.parse(
                            UpdateChecker.fetch(), UpdateChecker.APP_VERSION);
                    if (in == null || !in.ok || !in.newer) return;
                    if (in.tag.equals(biz(a).getString("updatePromptedTag", ""))) return;
                    biz(a).edit().putString("updatePromptedTag", in.tag).apply();
                    a.runOnUiThread(new Runnable() {
                        public void run() {
                            UpdateUi u = (a instanceof UpdateUi) ? (UpdateUi) a : null;
                            String msg = "发现新版本 " + in.tag + "（当前 "
                                    + UpdateChecker.APP_VERSION + "）\n\n"
                                    + UpdateChecker.plain(in.body);
                            if (u != null) u.showUpdate("检查更新", msg, in.htmlUrl);
                        }
                    });
                } catch (Throwable ignored) {}
            }
        }).start();
    }

    static void clearUser(Context c) {
        biz(c).edit().putBoolean("loggedIn", false)
                .putString("uname", "").putString("uid", "").putString("ugroup", "")
                .putString("upoints", "").putString("utunnel", "")
                .putString("uconns", "").putString("uup", "").putString("udown", "")
                .putBoolean("signToday", false).apply();
    }


}
