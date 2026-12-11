package net.lyu323.chmlfrp;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;

/**
 * 第二十三步：社区云端 API 客户端。
 * 两种后端模式：
 *  - worker  : 访问自己部署的 Cloudflare Worker（推荐，token 在云端不下发）
 *  - github  : 直连 GitHub Issues API（公开读；写需自备 PAT，仅建议调试）
 * 后端源码 / OpenAPI / 部署文档见仓库 backend/ 目录。
 *
 * 设计原则：本地 CommunityStore 永远是主副本，云端只是同步层。
 * 断网、后端没配、写失败都不影响本地发帖；失败的帖子标 pending，可重试。
 */
public final class CommunityApi {
    private CommunityApi() {}

    public static final String MODE_WORKER = "worker", MODE_GITHUB = "github";
    private static final String GH = "https://api.github.com";
    private static final int TIMEOUT = 12000;

    public interface Callback {
        void done(boolean ok, String msg, int count, int pending);
    }

    private static SharedPreferences wp(Context c) {
        return c.getSharedPreferences("web", Context.MODE_PRIVATE);
    }
    private static String g(Context c, String k, String d) { return wp(c).getString(k, d); }
    private static void s(Context c, String k, String v) {
        wp(c).edit().putString(k, v).commit();
    }

    public static boolean enabled(Context c) { return wp(c).getBoolean("apiEnabled", false); }
    public static void setEnabled(Context c, boolean on) {
        wp(c).edit().putBoolean("apiEnabled", on).commit();
    }
    public static String mode(Context c) { return g(c, "apiMode", MODE_WORKER); }
    public static void setMode(Context c, String m) {
        s(c, "apiMode", MODE_GITHUB.equals(m) ? MODE_GITHUB : MODE_WORKER);
    }
    public static String base(Context c) {
        String b = g(c, "apiBase", "").trim();
        while (b.endsWith("/")) b = b.substring(0, b.length() - 1);
        return b;
    }
    public static void setBase(Context c, String b) { s(c, "apiBase", b == null ? "" : b.trim()); }
    public static String repo(Context c) {
        String r = g(c, "apiRepo", "lyu323/chmlfrp-launcher").trim();
        return r.length() == 0 ? "lyu323/chmlfrp-launcher" : r;
    }
    public static void setRepo(Context c, String r) { s(c, "apiRepo", r == null ? "" : r.trim()); }
    public static String token(Context c) { return g(c, "apiToken", "").trim(); }
    public static void setToken(Context c, String t) { s(c, "apiToken", t == null ? "" : t.trim()); }
    public static String key(Context c) { return g(c, "apiKey", "").trim(); }
    public static void setKey(Context c, String k) { s(c, "apiKey", k == null ? "" : k.trim()); }
    public static boolean autoSync(Context c) { return wp(c).getBoolean("apiAutoSync", false); }
    public static void setAutoSync(Context c, boolean on) {
        wp(c).edit().putBoolean("apiAutoSync", on).commit();
    }
    public static long lastSync(Context c) { return wp(c).getLong("apiLastSync", 0); }
    public static String lastError(Context c) { return g(c, "apiLastError", ""); }
    private static void err(Context c, String e) { s(c, "apiLastError", e == null ? "" : e); }

    /** 配置是否足以发起请求；返回空串表示可用。 */
    public static String ready(Context c) {
        if (!enabled(c)) return "云端社区未启用";
        if (MODE_WORKER.equals(mode(c))) {
            String b = base(c);
            if (b.length() == 0) return "请填写 Worker Base URL";
            if (!b.toLowerCase().startsWith("https://"))
                return "Base URL 必须是 https://（系统禁止明文 HTTP）";
            if (b.contains(" ")) return "Base URL 不能包含空格";
        } else {
            if (repo(c).indexOf('/') <= 0) return "仓库格式应为 owner/repo";
        }
        return "";
    }
    public static String docsUrl(Context c) {
        return "https://github.com/lyu323/chmlfrp-launcher/blob/main/backend/README.md";
    }
    public static String endpoint(Context c, String path) {
        if (MODE_GITHUB.equals(mode(c))) {
            if ("/api/health".equals(path)) return GH + "/repos/" + repo(c);
            if ("/api/posts".equals(path))
                return GH + "/repos/" + repo(c) + "/issues?labels=community&state=open&per_page=100&sort=created&direction=desc";
        }
        return base(c) + path;
    }
    public static String modeLabel(Context c) {
        return MODE_GITHUB.equals(mode(c)) ? "GitHub Issues 直连" : "Cloudflare Worker 代理";
    }
    public static String status(Context c) {
        String r = ready(c);
        if (r.length() > 0) return "○ " + r;
        long t = lastSync(c);
        String when = t > 0 ? new java.text.SimpleDateFormat("MM-dd HH:mm",
                java.util.Locale.getDefault()).format(new java.util.Date(t)) : "尚未同步";
        String e = lastError(c);
        return "✓ " + modeLabel(c) + " · 上次同步 " + when
                + (e.length() > 0 ? " · 上次错误：" + e : "");
    }

    // ---------------------------------------------------------------- HTTP
    private static String req(Context c, String url, String method, String body) throws Exception {
        HttpURLConnection cn = (HttpURLConnection) new URL(url).openConnection();
        cn.setRequestMethod(method);
        cn.setConnectTimeout(TIMEOUT); cn.setReadTimeout(TIMEOUT);
        cn.setRequestProperty("Accept", "application/json");
        cn.setRequestProperty("User-Agent", "LauncherCommunity/1.0");
        if (MODE_GITHUB.equals(mode(c))) {
            cn.setRequestProperty("Accept", "application/vnd.github+json");
            cn.setRequestProperty("X-GitHub-Api-Version", "2022-11-28");
            if (token(c).length() > 0)
                cn.setRequestProperty("Authorization", "Bearer " + token(c));
        } else if (key(c).length() > 0) {
            cn.setRequestProperty("X-Community-Key", key(c));
        }
        if (body != null) {
            cn.setDoOutput(true);
            cn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            OutputStream os = cn.getOutputStream();
            os.write(body.getBytes("UTF-8")); os.close();
        }
        int code = cn.getResponseCode();
        InputStream is = code >= 400 ? cn.getErrorStream() : cn.getInputStream();
        String out = "";
        if (is != null) {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[4096]; int n;
            while ((n = is.read(buf)) > 0) bos.write(buf, 0, n);
            is.close();
            out = new String(bos.toByteArray(), "UTF-8");
        }
        cn.disconnect();
        if (code < 200 || code >= 300) {
            String m = out;
            try { JSONObject o = new JSONObject(out); m = o.optString("message", o.optString("error", out)); }
            catch (Throwable ignored) {}
            throw new Exception("HTTP " + code + " · " + (m.length() > 140 ? m.substring(0, 140) : m));
        }
        return out;
    }
    private static String jstr(Object v) {
        return v == null ? "" : String.valueOf(v);
    }
    private static String jsonBody(String[] kv) {
        try {
            JSONObject o = new JSONObject();
            for (int i = 0; i + 1 < kv.length; i += 2) o.put(kv[i], kv[i + 1]);
            return o.toString();
        } catch (Throwable t) { return "{}"; }
    }

    // ---------------------------------------------------------------- 解析
    private static CommunityStore.Post parseGithub(JSONObject o) {
        CommunityStore.Post p = new CommunityStore.Post();
        p.id = "gh_" + o.optInt("number", 0);
        p.title = jstr(o.opt("title"));
        String b = jstr(o.opt("body"));
        String a = "匿名";
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("^\\[author\\]([^\\n]{1,40})\\n").matcher(b);
        if (m.find()) { a = m.group(1); b = b.substring(m.end()); }
        p.author = a;
        p.body = b.replaceAll("\\n---\\n\\*由启动器社区发布\\*\\s*$", "").trim();
        p.cat = "闲聊";
        JSONArray lb = o.optJSONArray("labels");
        boolean pinned = false, official = false;
        if (lb != null) for (int i = 0; i < lb.length(); i++) {
            Object x = lb.opt(i);
            String n = x instanceof JSONObject ? ((JSONObject) x).optString("name", "") : jstr(x);
            if (n.startsWith("community:")) p.cat = n.substring(10);
            if ("pinned".equals(n)) pinned = true;
            if ("official".equals(n)) official = true;
        }
        p.pinned = pinned; p.official = official; p.remote = true; p.guest = false;
        p.mine = false; p.liked = false; p.pending = false;
        p.likes = o.optJSONObject("reactions") == null ? 0 : o.optJSONObject("reactions").optInt("+1", 0);
        p.views = o.optInt("comments", 0) + 1;
        p.at = iso(o.optString("created_at", ""));
        p.up = iso(o.optString("updated_at", ""));
        if (p.up == 0) p.up = p.at;
        JSONObject u = o.optJSONObject("user");
        if (a.equals("匿名") && u != null) p.author = u.optString("login", "匿名");
        return p;
    }
    private static CommunityStore.Post parseApi(JSONObject o) {
        CommunityStore.Post p = new CommunityStore.Post();
        p.id = o.optString("id", "");
        p.title = o.optString("title", ""); p.body = o.optString("body", "");
        p.author = o.optString("author", "匿名"); p.cat = o.optString("cat", "闲聊");
        p.at = o.optLong("at", 0); p.up = o.optLong("up", p.at);
        p.likes = o.optInt("likes", 0); p.views = o.optInt("views", 0);
        p.pinned = o.optBoolean("pinned", false); p.official = o.optBoolean("official", false);
        p.remote = true; p.mine = false; p.guest = false; p.liked = false; p.pending = false;
        JSONArray rs = o.optJSONArray("replies");
        if (rs != null) for (int i = 0; i < rs.length(); i++) {
            JSONObject r = rs.optJSONObject(i);
            if (r == null) continue;
            CommunityStore.Reply x = new CommunityStore.Reply();
            x.id = r.optString("id", ""); x.body = r.optString("body", "");
            x.author = r.optString("author", "匿名"); x.at = r.optLong("at", 0);
            x.guest = true;
            p.replies.add(x);
        }
        return p;
    }
    private static long iso(String s) {
        try {
            return new java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'",
                    java.util.Locale.US).parse(s).getTime();
        } catch (Throwable t) { return System.currentTimeMillis(); }
    }

    // ---------------------------------------------------------------- 对外动作
    public static void test(final Context c, final Callback cb) {
        final String r = ready(c);
        if (r.length() > 0) { cb.done(false, r, 0, 0); return; }
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    String url = MODE_GITHUB.equals(mode(c))
                            ? GH + "/repos/" + repo(c)
                            : endpoint(c, "/api/health");
                    String s = req(c, url, "GET", null);
                    JSONObject o = new JSONObject(s);
                    String name = o.optString("full_name", o.optString("repo", modeLabel(c)));
                    cb.done(true, "连接正常 · " + name, 0, 0);
                    err(c, "");
                } catch (final Throwable t) {
                    err(c, String.valueOf(t.getMessage()));
                    cb.done(false, shortMsg(t), 0, 0);
                }
            }
        }, "community-test").start();
    }

    /** 拉取远端帖子，按 id 合并进本地（不覆盖本机帖子）。 */
    public static void sync(final Context c, final Callback cb) {
        final String r = ready(c);
        if (r.length() > 0) { cb.done(false, r, 0, CommunityStore.pendingCount(c)); return; }
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    String s = req(c, endpoint(c, "/api/posts"), "GET", null);
                    List<CommunityStore.Post> list = new ArrayList<CommunityStore.Post>();
                    if (MODE_GITHUB.equals(mode(c))) {
                        JSONArray a = new JSONArray(s);
                        for (int i = 0; i < a.length(); i++) {
                            JSONObject o = a.optJSONObject(i);
                            if (o == null || o.has("pull_request")) continue;
                            list.add(parseGithub(o));
                        }
                    } else {
                        JSONObject root = new JSONObject(s);
                        JSONArray a = root.optJSONArray("posts");
                        if (a != null) for (int i = 0; i < a.length(); i++) {
                            JSONObject o = a.optJSONObject(i);
                            if (o != null) list.add(parseApi(o));
                        }
                    }
                    int n = CommunityStore.mergeRemote(c, list);
                    wp(c).edit().putLong("apiLastSync", System.currentTimeMillis()).commit();
                    err(c, "");
                    cb.done(true, "同步完成 · 拉取 " + list.size() + " 篇，更新 " + n + " 篇",
                            list.size(), CommunityStore.pendingCount(c));
                } catch (final Throwable t) {
                    err(c, String.valueOf(t.getMessage()));
                    cb.done(false, shortMsg(t), 0, CommunityStore.pendingCount(c));
                }
            }
        }, "community-sync").start();
    }

    /** 把本地新帖推到云端；失败标 pending 保留本地。 */
    public static void pushPost(final Context c, final CommunityStore.Post p, final Callback cb) {
        final String r = ready(c);
        if (r.length() > 0) { CommunityStore.markPending(c, p.id); cb.done(false, r, 0, 1); return; }
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    String body = jsonBody(new String[]{
                            "title", p.title, "body", p.body, "author", p.author, "cat", p.cat});
                    String url;
                    if (MODE_GITHUB.equals(mode(c))) {
                        if (token(c).length() == 0) throw new Exception("直连模式发帖需要 PAT，请改用 Worker 模式");
                        JSONObject b = new JSONObject(body);
                        JSONArray lb = new JSONArray();
                        lb.put("community"); lb.put("community:" + p.cat);
                        b.put("labels", lb);
                        b.put("body", "[author]" + p.author + "\n\n" + p.body
                                + "\n\n---\n*由启动器社区发布*");
                        url = GH + "/repos/" + repo(c) + "/issues";
                        body = b.toString();
                    } else {
                        url = endpoint(c, "/api/posts");
                    }
                    String s = req(c, url, "POST", body);
                    String rid = "";
                    try {
                        JSONObject o = new JSONObject(s);
                        rid = "gh_" + o.optInt("number", 0);
                        JSONObject po = o.optJSONObject("post");
                        if (po != null) rid = po.optString("id", rid);
                    } catch (Throwable ignored) {}
                    CommunityStore.markSynced(c, p.id, rid);
                    err(c, "");
                    cb.done(true, "已发布到云端", 1, CommunityStore.pendingCount(c));
                } catch (final Throwable t) {
                    CommunityStore.markPending(c, p.id);
                    err(c, String.valueOf(t.getMessage()));
                    cb.done(false, "已存本机 · " + shortMsg(t), 0, CommunityStore.pendingCount(c));
                }
            }
        }, "community-push").start();
    }
    /** 重试所有待同步帖子。 */
    public static void retryPending(final Context c, final Callback cb) {
        final List<CommunityStore.Post> ps = CommunityStore.pendingPosts(c);
        if (ps.isEmpty()) { cb.done(true, "没有待同步帖子", 0, 0); return; }
        final int[] ok = {0};
        final int[] left = {ps.size()};
        for (int i = 0; i < ps.size(); i++) {
            final CommunityStore.Post p = ps.get(i);
            pushPost(c, p, new Callback() {
                @Override public void done(boolean good, String msg, int count, int pending) {
                    if (good) ok[0]++;
                    left[0]--;
                    if (left[0] <= 0)
                        cb.done(ok[0] > 0, "重试完成 · 成功 " + ok[0] + " / " + ps.size(),
                                ok[0], CommunityStore.pendingCount(c));
                }
            });
        }
    }

    public static void reply(final Context c, final String pid, final String body,
                            final String author, final Callback cb) {
        final String r = ready(c);
        if (r.length() > 0) { cb.done(false, r, 0, 0); return; }
        if (MODE_GITHUB.equals(mode(c)) && token(c).length() == 0) {
            cb.done(false, "直连模式回复需要 PAT，请改用 Worker 模式", 0, 0); return;
        }
        final String num = pid.replaceAll("^gh_", "");
        if (!num.matches("\\d+")) { cb.done(false, "该帖子不是云端帖，回复只保存在本机", 0, 0); return; }
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    String url, payload;
                    if (MODE_GITHUB.equals(mode(c))) {
                        url = GH + "/repos/" + repo(c) + "/issues/" + num + "/comments";
                        JSONObject o = new JSONObject();
                        o.put("body", "[author]" + author + "\n\n" + body);
                        payload = o.toString();
                    } else {
                        url = endpoint(c, "/api/posts/" + num + "/replies");
                        payload = jsonBody(new String[]{"body", body, "author", author});
                    }
                    req(c, url, "POST", payload);
                    cb.done(true, "回复已同步到云端", 1, 0);
                } catch (final Throwable t) {
                    cb.done(false, "回复已存本机 · " + shortMsg(t), 0, 0);
                }
            }
        }, "community-reply").start();
    }

    public static void like(final Context c, final String pid, final Callback cb) {
        final String r = ready(c);
        if (r.length() > 0) { cb.done(false, r, 0, 0); return; }
        if (MODE_GITHUB.equals(mode(c)) && token(c).length() == 0) {
            cb.done(false, "直连模式点赞需要 PAT", 0, 0); return;
        }
        final String num = pid.replaceAll("^gh_", "");
        if (!num.matches("\\d+")) { cb.done(false, "本地帖点赞只保存在本机", 0, 0); return; }
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    String url, payload;
                    if (MODE_GITHUB.equals(mode(c))) {
                        url = GH + "/repos/" + repo(c) + "/issues/" + num + "/reactions";
                        JSONObject o = new JSONObject(); o.put("content", "+1");
                        payload = o.toString();
                    } else {
                        url = endpoint(c, "/api/posts/" + num + "/like");
                        payload = "{}";
                    }
                    req(c, url, "POST", payload);
                    cb.done(true, "点赞已同步", 1, 0);
                } catch (final Throwable t) {
                    cb.done(false, "点赞已存本机 · " + shortMsg(t), 0, 0);
                }
            }
        }, "community-like").start();
    }

    private static String shortMsg(Throwable t) {
        String m = t.getMessage();
        if (m == null) m = t.getClass().getSimpleName();
        return m.length() > 90 ? m.substring(0, 90) : m;
    }
}
