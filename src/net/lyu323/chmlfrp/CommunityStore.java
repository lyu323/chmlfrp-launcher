package net.lyu323.chmlfrp;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * 第二十二步：社区帖子系统（本地持久化）。
 * 帖子 / 回复 / 点赞 / 分类 / 搜索 / 置顶 / 导出导入全部落在本机 JSON 文件；
 * 访客经内置网站 /community 提交的留言也写进同一份数据，机主在 App 里能直接看到。
 * 没有账号体系、没有云端后端，所有内容只属于这台设备。
 */
public final class CommunityStore {
    private CommunityStore() {}

    private static final Object LOCK = new Object();
    private static final String FILE = "community.json";
    private static final int MAX_POSTS = 800, MAX_GUEST_POSTS = 300;
    private static final long GUEST_COOLDOWN = 8000L;

    public static final String[] CATS = {"\u5168\u90e8", "\u6559\u7a0b", "\u95ee\u7b54", "\u53cd\u9988", "\u95f2\u804a", "\u516c\u544a"};
    private static final String[] SEED = {
        "\u6b22\u8fce\u6765\u5230\u542f\u52a8\u5668\u793e\u533a|\u516c\u544a|\u8fd9\u91cc\u662f\u672c\u673a\u793e\u533a\uff0c\u53ef\u4ee5\u53d1\u5e16\u3001\u56de\u590d\u3001\u70b9\u8d5e\u3001\u6309\u5206\u7c7b\u67e5\u627e\u3002\n\u5e16\u5b50\u4fdd\u5b58\u5728\u672c\u673a\uff0c\u91cd\u88c5 App \u4e0d\u4f1a\u4e22\uff1b\u82e5\u5f00\u542f\u300c\u5141\u8bb8\u8bbf\u5ba2\u7559\u8a00\u300d\uff0c\u522b\u4eba\u901a\u8fc7\u516c\u7f51\u57df\u540d\u8bbf\u95ee\u5185\u7f6e\u7f51\u7ad9\u4e5f\u80fd\u53d1\u5e16\u4e0e\u56de\u590d\u3002",
        "\u516c\u7f51\u8bbf\u95ee\u56de\u300c\u9875\u9762\u4e0d\u5b58\u5728\u300d\u600e\u4e48\u529e|\u6559\u7a0b|\u5148\u522b\u6025\u7740\u91cd\u542f\u96a7\u9053\u3002\u5b98\u7f51\u5728\u7ebf\u4e14\u6709\u5b9e\u65f6\u6d41\u91cf\u65f6\uff0c\u901a\u5e38\u662f HTTP \u8bf7\u6c42\u7684 Host \u6ca1\u547d\u4e2d\u8282\u70b9\u4e0a\u7684 vhost\u3002\n\u68c0\u67e5\u9762\u677f\u91cc\u96a7\u9053\u7c7b\u578b\u662f\u5426\u4e3a http\u3001custom_domains / subdomain \u662f\u5426\u4e0e\u8fde\u63a5\u5730\u5740\u4e00\u81f4\u3001\u672c\u5730\u7aef\u53e3\u662f\u5426\u4e0e\u5185\u7f6e\u7f51\u7ad9\u7aef\u53e3\u76f8\u540c\u3002\n\u529f\u80fd\u9875\u300c\u94fe\u8def\u771f\u76f8\u300d\u4f1a\u628a\u914d\u7f6e\u91cc\u6240\u6709 HTTP \u57df\u540d\u9010\u4e2a\u8bd5 Host \u5934\uff0c\u53ef\u4ee5\u62ff\u65e5\u5fd7\u91cc\u7684\u57df\u540d\u6bd4\u5bf9\u7ed3\u679c\u53bb\u9762\u677f\u6838\u5bf9\u3002",
        "\u53cd\u9988\u4e0e\u5efa\u8bae\u600e\u4e48\u63d0|\u95ee\u7b54|\u53ef\u4ee5\u76f4\u63a5\u5728\u8fd9\u91cc\u53d1\u5e16\uff0c\u6216\u70b9\u793e\u533a\u9875\u300cQQ \u4ea4\u6d41\u7fa4\u300d\u3002\n\u53cd\u9988\u65f6\u5efa\u8bae\u9644\u4e0a\u300c\u5b9e\u7528\u5de5\u5177 \u2192 \u590d\u5236\u8bca\u65ad\u4fe1\u606f\u300d\u7684\u5185\u5bb9\uff0c\u5305\u542b\u7248\u672c / ROM / \u5185\u6838 / \u94fe\u8def\u771f\u76f8 / \u767b\u5f55\u6001\uff0c\u6392\u67e5\u66f4\u5feb\u3002"
    };

    public static final class Reply {
        public String id = "", body = "", author = "";
        public long at;
        public boolean guest;
    }
    public static final class Post {
        public String id = "", title = "", body = "", author = "", cat = "\u95f2\u804a";
        public long at, up;
        public int likes, views;
        public boolean pinned, official, mine, guest, liked;
        public boolean remote, pending;
        public String remoteId = "";
        public final List<Reply> replies = new ArrayList<Reply>();
    }

    private static SharedPreferences wp(Context c) {
        return c.getSharedPreferences("web", Context.MODE_PRIVATE);
    }
    private static File file(Context c) { return new File(c.getFilesDir(), FILE); }
    private static String nowId() {
        return "p" + System.currentTimeMillis() + "_" + (int) (Math.random() * 10000);
    }
    private static String time(long ms) {
        return new SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(new Date(ms));
    }
    public static String ago(long ms) {
        long d = System.currentTimeMillis() - ms;
        if (d < 60000) return "\u521a\u521a";
        if (d < 3600000) return (d / 60000) + " \u5206\u949f\u524d";
        if (d < 86400000) return (d / 3600000) + " \u5c0f\u65f6\u524d";
        if (d < 604800000) return (d / 86400000) + " \u5929\u524d";
        return time(ms);
    }
    public static String shortText(String s, int n) {
        if (s == null) return "";
        String x = s.replace('\n', ' ').replace('\r', ' ').trim();
        return x.length() > n ? x.substring(0, n) + "\u2026" : x;
    }

    // ---------------------------------------------------------------- 读写
    private static JSONObject load(Context c) {
        try {
            File f = file(c);
            if (!f.exists()) return seed(c);
            String s = readAll(f);
            if (s.trim().length() == 0) return seed(c);
            JSONObject o = new JSONObject(s);
            if (!o.has("posts")) return seed(c);
            return o;
        } catch (Throwable t) {
            try { JSONObject o = new JSONObject(); o.put("version", 1).put("posts", new JSONArray()); return o; }
            catch (Throwable e) { return new JSONObject(); }
        }
    }
    private static JSONObject seed(Context c) {
        JSONObject o = new JSONObject();
        JSONArray a = new JSONArray();
        try {
            o.put("version", 1);
            long base = System.currentTimeMillis() - 86400000L * 3;
            for (int i = 0; i < SEED.length; i++) {
                String[] parts = SEED[i].split("\\|", 3);
                JSONObject p = new JSONObject();
                p.put("id", "official_" + i).put("title", parts[0]).put("cat", parts[1])
                 .put("body", parts[2]).put("author", "\u5b98\u65b9").put("at", base + i * 3600000L)
                 .put("up", base + i * 3600000L).put("likes", 6 - i).put("views", 30 - i * 7)
                 .put("pinned", i == 0).put("official", true).put("mine", false)
                 .put("guest", false).put("liked", false).put("replies", new JSONArray());
                a.put(p);
            }
            o.put("posts", a);
            save(c, o);
        } catch (Throwable ignored) {}
        return o;
    }
    private static void save(Context c, JSONObject o) {
        try {
            File f = file(c);
            File tmp = new File(c.getFilesDir(), FILE + ".tmp");
            FileOutputStream os = new FileOutputStream(tmp);
            os.write(o.toString().getBytes("UTF-8")); os.close();
            if (f.exists() && !f.delete()) { /* ignore */ }
            tmp.renameTo(f);
        } catch (Throwable ignored) {}
    }
    private static String readAll(File f) {
        try {
            FileInputStream is = new FileInputStream(f);
            java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
            byte[] b = new byte[4096]; int n;
            while ((n = is.read(b)) > 0) bos.write(b, 0, n);
            is.close();
            return new String(bos.toByteArray(), "UTF-8");
        } catch (Throwable t) { return ""; }
    }

    private static Post parse(JSONObject o) {
        Post p = new Post();
        if (o == null) return p;
        p.id = o.optString("id", ""); p.title = o.optString("title", "");
        p.body = o.optString("body", ""); p.author = o.optString("author", "\u533f\u540d");
        p.cat = o.optString("cat", "\u95f2\u804a");
        p.at = o.optLong("at", 0); p.up = o.optLong("up", p.at);
        p.likes = o.optInt("likes", 0); p.views = o.optInt("views", 0);
        p.pinned = o.optBoolean("pinned", false); p.official = o.optBoolean("official", false);
        p.mine = o.optBoolean("mine", false); p.guest = o.optBoolean("guest", false);
        p.liked = o.optBoolean("liked", false);
        p.remote = o.optBoolean("remote", false);
        p.pending = o.optBoolean("pending", false);
        p.remoteId = o.optString("remoteId", "");
        JSONArray rs = o.optJSONArray("replies");
        if (rs != null) for (int i = 0; i < rs.length(); i++) {
            JSONObject r = rs.optJSONObject(i);
            if (r == null) continue;
            Reply x = new Reply();
            x.id = r.optString("id", ""); x.body = r.optString("body", "");
            x.author = r.optString("author", "\u533f\u540d"); x.at = r.optLong("at", 0);
            x.guest = r.optBoolean("guest", false);
            p.replies.add(x);
        }
        return p;
    }
    private static JSONObject toJson(Post p) {
        JSONObject o = new JSONObject();
        JSONArray rs = new JSONArray();
        try {
            for (int i = 0; i < p.replies.size(); i++) {
                Reply x = p.replies.get(i);
                JSONObject r = new JSONObject();
                r.put("id", x.id).put("body", x.body).put("author", x.author)
                 .put("at", x.at).put("guest", x.guest);
                rs.put(r);
            }
            o.put("id", p.id).put("title", p.title).put("body", p.body).put("author", p.author)
             .put("cat", p.cat).put("at", p.at).put("up", p.up).put("likes", p.likes)
             .put("views", p.views).put("pinned", p.pinned).put("official", p.official)
             .put("mine", p.mine).put("guest", p.guest).put("liked", p.liked)
             .put("remote", p.remote).put("pending", p.pending)
             .put("remoteId", p.remoteId).put("replies", rs);
        } catch (Throwable ignored) {}
        return o;
    }
    private static JSONArray arr(Context c) {
        JSONObject o = load(c);
        JSONArray a = o.optJSONArray("posts");
        return a == null ? new JSONArray() : a;
    }
    private static void writeArr(Context c, JSONArray a) {
        try { JSONObject o = new JSONObject(); o.put("version", 1).put("posts", a); save(c, o); }
        catch (Throwable ignored) {}
    }

    public static synchronized List<Post> all(Context c) {
        JSONArray a = arr(c);
        List<Post> out = new ArrayList<Post>();
        for (int i = 0; i < a.length(); i++) {
            Post p = parse(a.optJSONObject(i));
            if (p.id.length() > 0) out.add(p);
        }
        return out;
    }
    public static synchronized Post get(Context c, String id) {
        List<Post> l = all(c);
        for (int i = 0; i < l.size(); i++) if (l.get(i).id.equals(id)) return l.get(i);
        return null;
    }
    /** 按 分类 / 关键词 / 排序 / 只看我的 过滤。sort: 0 最新, 1 最热, 2 最多回复 */
    public static synchronized List<Post> query(Context c, String cat, String q,
                                                int sort, boolean mineOnly) {
        List<Post> out = new ArrayList<Post>();
        String k = (q == null ? "" : q.trim().toLowerCase(Locale.getDefault()));
        for (Post p : all(c)) {
            if (mineOnly && !p.mine) continue;
            if (cat != null && !"\u5168\u90e8".equals(cat) && !cat.equals(p.cat)) continue;
            if (k.length() > 0 && !(p.title + " " + p.body + " " + p.author)
                    .toLowerCase(Locale.getDefault()).contains(k)) continue;
            out.add(p);
        }
        final int s = sort;
        Collections.sort(out, new Comparator<Post>() {
            @Override public int compare(Post a, Post b) {
                if (a.pinned != b.pinned) return a.pinned ? -1 : 1;
                if (s == 1 && a.likes != b.likes) return b.likes - a.likes;
                if (s == 2 && a.replies.size() != b.replies.size())
                    return b.replies.size() - a.replies.size();
                long x = s == 0 ? a.up : a.up;
                long y = s == 0 ? b.up : b.up;
                return x > y ? -1 : (x < y ? 1 : 0);
            }
        });
        return out;
    }
    private static int indexOf(JSONArray a, String id) {
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null && id.equals(o.optString("id", ""))) return i;
        }
        return -1;
    }

    public static synchronized Post create(Context c, String title, String body,
                                           String author, String cat) {
        return create(c, title, body, author, cat, true, false);
    }
    private static synchronized Post create(Context c, String title, String body,
                                            String author, String cat,
                                            boolean mine, boolean guest) {
        String t = clean(title, 80), b = clean(body, 4000);
        if (t.length() == 0 || b.length() == 0) return null;
        JSONArray a = arr(c);
        if (a.length() >= MAX_POSTS) return null;
        Post p = new Post();
        p.id = nowId(); p.title = t; p.body = b;
        p.author = clean(author, 24); if (p.author.length() == 0) p.author = mine ? "\u672c\u673a\u673a\u4e3b" : "\u8bbf\u5ba2";
        p.cat = validCat(cat); p.at = System.currentTimeMillis(); p.up = p.at;
        p.mine = mine; p.guest = guest; p.official = false;
        a.put(toJson(p)); writeArr(c, a);
        return p;
    }
    public static synchronized boolean edit(Context c, String id, String title,
                                            String body, String cat) {
        JSONArray a = arr(c); int i = indexOf(a, id);
        if (i < 0) return false;
        Post p = parse(a.optJSONObject(i));
        if (p.official || p.guest) return false;
        String t = clean(title, 80), b = clean(body, 4000);
        if (t.length() == 0 || b.length() == 0) return false;
        p.title = t; p.body = b; p.cat = validCat(cat);
        p.up = System.currentTimeMillis();
        try { a.put(i, toJson(p)); writeArr(c, a); return true; } catch (Throwable t2) { return false; }
    }
    public static synchronized boolean remove(Context c, String id) {
        JSONArray a = arr(c); int i = indexOf(a, id);
        if (i < 0) return false;
        Post p = parse(a.optJSONObject(i));
        if (p.official) return false;
        a.remove(i); writeArr(c, a); return true;
    }
    public static synchronized boolean reply(Context c, String pid, String body,
                                             String author, boolean guest) {
        String b = clean(body, 1500);
        if (b.length() == 0) return false;
        JSONArray a = arr(c); int i = indexOf(a, pid);
        if (i < 0) return false;
        Post p = parse(a.optJSONObject(i));
        Reply r = new Reply();
        r.id = "r" + System.currentTimeMillis() + "_" + (int) (Math.random() * 10000);
        r.body = b; r.author = clean(author, 24);
        if (r.author.length() == 0) r.author = guest ? "\u8bbf\u5ba2" : "\u672c\u673a\u673a\u4e3b";
        r.at = System.currentTimeMillis(); r.guest = guest;
        p.replies.add(r); p.up = r.at;
        try { a.put(i, toJson(p)); writeArr(c, a); return true; } catch (Throwable t) { return false; }
    }
    public static synchronized boolean like(Context c, String id) {
        JSONArray a = arr(c); int i = indexOf(a, id);
        if (i < 0) return false;
        Post p = parse(a.optJSONObject(i));
        if (p.liked) { p.liked = false; p.likes = Math.max(0, p.likes - 1); }
        else { p.liked = true; p.likes++; }
        try { a.put(i, toJson(p)); writeArr(c, a); return true; } catch (Throwable t) { return false; }
    }
    public static synchronized boolean pin(Context c, String id) {
        JSONArray a = arr(c); int i = indexOf(a, id);
        if (i < 0) return false;
        Post p = parse(a.optJSONObject(i));
        if (p.official) return false;
        p.pinned = !p.pinned;
        try { a.put(i, toJson(p)); writeArr(c, a); return true; } catch (Throwable t) { return false; }
    }
    public static synchronized void view(Context c, String id) {
        JSONArray a = arr(c); int i = indexOf(a, id);
        if (i < 0) return;
        Post p = parse(a.optJSONObject(i)); p.views++;
        try { a.put(i, toJson(p)); writeArr(c, a); } catch (Throwable ignored) {}
    }
    // ---------------------------------------------------------------- 云端同步
    /** 合并远端帖子：同 id 更新（保留本机点赞态），新 id 追加；绝不覆盖本机 mine 帖。 */
    public static synchronized int mergeRemote(Context c, List<Post> incoming) {
        if (incoming == null || incoming.isEmpty()) return 0;
        JSONArray a = arr(c);
        int changed = 0;
        for (int k = 0; k < incoming.size(); k++) {
            Post in = incoming.get(k);
            if (in == null || in.id.length() == 0) continue;
            int i = indexOf(a, in.id);
            if (i >= 0) {
                Post old = parse(a.optJSONObject(i));
                if (old.mine) continue;                 // 本机帖不覆盖
                in.liked = old.liked;                    // 保留本机点赞态
                in.pending = false;
                if (in.replies.isEmpty() && !old.replies.isEmpty()) in.replies.addAll(old.replies);
                try { a.put(i, toJson(in)); changed++; } catch (Throwable ignored) {}
            } else {
                in.liked = false; in.pending = false;
                a.put(toJson(in)); changed++;
            }
        }
        writeArr(c, a);
        return changed;
    }
    public static synchronized void markPending(Context c, String id) {
        JSONArray a = arr(c); int i = indexOf(a, id);
        if (i < 0) return;
        Post p = parse(a.optJSONObject(i)); p.pending = true;
        try { a.put(i, toJson(p)); writeArr(c, a); } catch (Throwable ignored) {}
    }
    public static synchronized void markSynced(Context c, String id, String remoteId) {
        JSONArray a = arr(c); int i = indexOf(a, id);
        if (i < 0) return;
        Post p = parse(a.optJSONObject(i));
        p.pending = false; p.remote = true; p.remoteId = remoteId == null ? "" : remoteId;
        try { a.put(i, toJson(p)); writeArr(c, a); } catch (Throwable ignored) {}
    }
    public static synchronized List<Post> pendingPosts(Context c) {
        List<Post> out = new ArrayList<Post>();
        for (Post p : all(c)) if (p.pending) out.add(p);
        return out;
    }
    public static synchronized int pendingCount(Context c) { return pendingPosts(c).size(); }
    public static synchronized int remoteCount(Context c) {
        int n = 0; for (Post p : all(c)) if (p.remote) n++; return n;
    }
    /** 云端帖的 GitHub Issue number，供回复 / 点赞接口用。 */
    public static synchronized String remoteNumber(Context c, String id) {
        Post p = get(c, id);
        if (p == null) return "";
        String n = p.remoteId.length() > 0 ? p.remoteId : id;
        return n.replaceAll("^gh_", "");
    }

    /** {帖子, 回复, 点赞, 今日新增, 访客留言} */
    public static synchronized int[] stats(Context c) {
        int[] s = {0, 0, 0, 0, 0};
        long day = System.currentTimeMillis() - 86400000L;
        for (Post p : all(c)) {
            s[0]++; s[2] += p.likes; s[1] += p.replies.size();
            if (p.at > day) s[3]++;
            if (p.guest) s[4]++;
            for (int i = 0; i < p.replies.size(); i++) if (p.replies.get(i).guest) s[4]++;
        }
        return s;
    }
    public static synchronized int myCount(Context c) {
        int n = 0; for (Post p : all(c)) if (p.mine) n++; return n;
    }

    public static synchronized String exportJson(Context c) {
        try { return load(c).toString(2); } catch (Throwable t) { return load(c).toString(); }
    }
    /** 合并导入：按 id 去重，返回新增条数；官方预置帖不可覆盖。 */
    public static synchronized int importJson(Context c, String s) {
        if (s == null || s.trim().length() == 0) return 0;
        try {
            JSONObject o = new JSONObject(s);
            JSONArray in = o.optJSONArray("posts");
            if (in == null) return -1;
            JSONArray a = arr(c); int n = 0;
            for (int i = 0; i < in.length() && a.length() < MAX_POSTS; i++) {
                JSONObject x = in.optJSONObject(i);
                if (x == null) continue;
                Post p = parse(x);
                if (p.id.length() == 0 || indexOf(a, p.id) >= 0) continue;
                p.id = p.id + "_imp" + i;   // 避免与本机 id 冲突
                a.put(toJson(p)); n++;
            }
            writeArr(c, a); return n;
        } catch (Throwable t) { return -1; }
    }
    public static synchronized int clearMine(Context c) {
        JSONArray a = arr(c), out = new JSONArray(); int n = 0;
        for (int i = 0; i < a.length(); i++) {
            JSONObject x = a.optJSONObject(i);
            if (x == null) continue;
            Post p = parse(x);
            if (p.mine && !p.official) { n++; continue; }
            out.put(x);
        }
        writeArr(c, out); return n;
    }
    /** 只清访客帖子与访客回复，保留机主与官方内容。 */
    public static synchronized int clearGuest(Context c) {
        JSONArray a = arr(c), out = new JSONArray(); int n = 0;
        for (int i = 0; i < a.length(); i++) {
            JSONObject x = a.optJSONObject(i);
            if (x == null) continue;
            Post p = parse(x);
            if (p.guest) { n++; continue; }
            List<Reply> keep = new ArrayList<Reply>();
            for (int j = 0; j < p.replies.size(); j++)
                if (p.replies.get(j).guest) n++; else keep.add(p.replies.get(j));
            p.replies.clear(); p.replies.addAll(keep);
            out.put(toJson(p));
        }
        writeArr(c, out); return n;
    }

    // ---------------------------------------------------------------- 访客写入（受控）
    public static boolean guestWrite(Context c) {
        return wp(c).getBoolean("webCommunityWrite", false);
    }
    public static void setGuestWrite(Context c, boolean on) {
        wp(c).edit().putBoolean("webCommunityWrite", on).commit();
    }
    private static int guestPosts(Context c) {
        int n = 0; for (Post p : all(c)) if (p.guest) n++; return n;
    }
    /** 返回空串表示成功，否则是给访客看的错误说明。 */
    public static synchronized String submitGuest(Context c, String action, String title,
                                                   String body, String author,
                                                   String cat, String pid) {
        if (!guestWrite(c)) return "\u673a\u4e3b\u672a\u5f00\u542f\u8bbf\u5ba2\u7559\u8a00";
        long last = wp(c).getLong("webGuestAt", 0);
        long now = System.currentTimeMillis();
        if (now - last < GUEST_COOLDOWN) return "\u53d1\u5e16\u592a\u5feb\uff0c\u8bf7\u7a0d\u540e\u518d\u8bd5";
        if ("post".equals(action)) {
            if (guestPosts(c) >= MAX_GUEST_POSTS) return "\u8bbf\u5ba2\u5e16\u5b50\u5df2\u8fbe\u4e0a\u9650";
            if (create(c, title, body, author.length() > 0 ? author : "\u8bbf\u5ba2", cat, false, true) == null)
                return "\u6807\u9898\u6216\u5185\u5bb9\u4e0d\u80fd\u4e3a\u7a7a";
        } else if ("reply".equals(action)) {
            if (!reply(c, pid, body, author.length() > 0 ? author : "\u8bbf\u5ba2", true))
                return "\u56de\u590d\u5931\u8d25\uff0c\u8bf7\u68c0\u67e5\u5e16\u5b50\u662f\u5426\u5b58\u5728";
        } else return "\u672a\u77e5\u64cd\u4f5c";
        wp(c).edit().putLong("webGuestAt", now).commit();
        return "";
    }

    private static String clean(String s, int max) {
        if (s == null) return "";
        String x = s.replace("\r", "").trim();
        while (x.contains("\n\n\n")) x = x.replace("\n\n\n", "\n\n");
        return x.length() > max ? x.substring(0, max) : x;
    }
    private static String validCat(String c) {
        if (c == null) return "\u95f2\u804a";
        for (int i = 1; i < CATS.length; i++) if (CATS[i].equals(c)) return c;
        return "\u95f2\u804a";
    }
    public static String esc(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;").replace("'", "&#39;");
    }
    public static String br(String s) { return esc(s).replace("\n", "<br>"); }

    // ---------------------------------------------------------------- 内置网站渲染
    public static String css() {
        return "body{margin:0;background:#FDF3F5;color:#2E2429;font-family:system-ui,-apple-system,sans-serif;padding:20px;}"
            + ".wrap{max-width:720px;margin:0 auto;} .card{background:#fff;border:1px solid #F0E1E6;border-radius:18px;padding:20px;margin-bottom:14px;box-shadow:0 6px 20px rgba(184,101,124,.07);}"
            + "h1{color:#B8657C;font-size:22px;margin:0 0 8px;} h2{font-size:17px;margin:0 0 8px;}"
            + "p{font-size:14px;line-height:1.8;margin:8px 0;} .k{color:#8E7D84;font-size:12px;}"
            + ".tag{display:inline-block;background:#FBE4EC;color:#B8657C;border-radius:999px;padding:3px 10px;font-size:12px;}"
            + ".tag2{display:inline-block;background:#EAF3FF;color:#5B8DEF;border-radius:999px;padding:3px 10px;font-size:12px;}"
            + ".tag3{display:inline-block;background:#E9F7EF;color:#3E9B6C;border-radius:999px;padding:3px 10px;font-size:12px;}"
            + "a{color:#B8657C;text-decoration:none;} .post{border-bottom:1px solid #F7E6EB;padding:13px 0;}"
            + ".post:last-child{border-bottom:0;} .pt{font-size:16px;font-weight:600;} .pb{color:#6E5F65;font-size:13px;line-height:1.7;margin-top:4px;}"
            + ".meta{color:#B9A8AF;font-size:12px;margin-top:6px;} .r{background:#FFF8FA;border-radius:12px;padding:10px 12px;margin:8px 0;font-size:13px;line-height:1.7;}"
            + "input,textarea,select{width:100%;box-sizing:border-box;border:1px solid #F0E1E6;border-radius:12px;padding:10px 12px;font-size:14px;font-family:inherit;background:#fff;color:#2E2429;margin:6px 0;}"
            + "textarea{min-height:96px;resize:vertical;} .btn{display:inline-block;background:#B8657C;color:#fff;border:0;border-radius:999px;padding:10px 22px;font-size:14px;cursor:pointer;}"
            + ".foot{text-align:center;color:#B9A8AF;font-size:12px;margin:18px 0 8px;} .empty{color:#8E7D84;text-align:center;padding:22px 0;font-size:14px;}"
            + ".nav{margin-bottom:14px;} .nav a{margin-right:14px;font-size:14px;}";
    }
    private static String head(String t) {
        return "<!DOCTYPE html><html lang=\"zh-CN\"><head><meta charset=\"utf-8\">"
            + "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">"
            + "<title>" + esc(t) + "</title><style>" + css() + "</style></head><body><div class=\"wrap\">";
    }
    private static String tail() {
        return "<div class=\"foot\">Powered by \u542f\u52a8\u5668\u5185\u7f6e\u793e\u533a \u00b7 \u5185\u5bb9\u4ec5\u5b58\u4e8e\u672c\u673a</div></div></body></html>";
    }
    /** 给模板用的帖子列表片段（{{POSTS}}）。 */
    public static String webRows(Context c) {
        List<Post> l = query(c, "\u5168\u90e8", "", 0, false);
        if (l.isEmpty()) return "<div class=\"empty\">\u8fd8\u6ca1\u6709\u5e16\u5b50</div>";
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < l.size() && i < 30; i++) {
            Post p = l.get(i);
            b.append("<div class=\"post\"><div class=\"pt\">")
             .append(p.pinned ? "<span class=\"tag\">\u7f6e\u9876</span> " : "")
             .append(p.official ? "<span class=\"tag2\">\u5b98\u65b9</span> " : "")
             .append(p.guest ? "<span class=\"tag3\">\u8bbf\u5ba2</span> " : "")
             .append(p.remote ? "<span class=\"tag2\">\u4e91\u7aef</span> " : "")
             .append(p.pending ? "<span class=\"tag\">\u5f85\u540c\u6b65</span> " : "")
             .append("<a href=\"/community?id=").append(esc(p.id)).append("\">")
             .append(esc(p.title)).append("</a></div>")
             .append("<div class=\"pb\">").append(br(shortText(p.body, 120))).append("</div>")
             .append("<div class=\"meta\"><span class=\"tag\">").append(esc(p.cat)).append("</span> ")
             .append(esc(p.author)).append(" \u00b7 ").append(ago(p.at))
             .append(" \u00b7 \u56de\u590d ").append(p.replies.size())
             .append(" \u00b7 \u8d5e ").append(p.likes)
             .append(" \u00b7 \u6d4f\u89c8 ").append(p.views).append("</div></div>");
        }
        return b.toString();
    }
    /** /community 独立页面：列表 + 详情 + 发帖/回复表单。 */
    public static String webPage(Context c, String id) {
        boolean write = guestWrite(c);
        int[] s = stats(c);
        StringBuilder b = new StringBuilder(head("\u793e\u533a \u00b7 \u542f\u52a8\u5668"));
        b.append("<div class=\"nav\"><a href=\"/\">\u9996\u9875</a><a href=\"/community\">\u793e\u533a\u5e7f\u573a</a></div>");
        b.append("<div class=\"card\"><h1>\u542f\u52a8\u5668\u793e\u533a</h1>")
         .append("<p class=\"k\">").append(s[0]).append(" \u7bc7\u5e16\u5b50 \u00b7 ")
         .append(s[1]).append(" \u6761\u56de\u590d \u00b7 ").append(s[2]).append(" \u4e2a\u8d5e \u00b7 ")
         .append(write ? "\u8bbf\u5ba2\u53ef\u53d1\u5e16\u4e0e\u56de\u590d" : "\u5f53\u524d\u4ec5\u6d4f\u89c8\uff08\u673a\u4e3b\u672a\u5f00\u542f\u7559\u8a00\uff09")
         .append("</p></div>");

        if (id != null && id.length() > 0) {
            Post p = get(c, id);
            if (p == null) {
                b.append("<div class=\"card\"><div class=\"empty\">\u5e16\u5b50\u4e0d\u5b58\u5728</div></div>");
            } else {
                view(c, id);
                b.append("<div class=\"card\"><h2>")
                 .append(p.pinned ? "<span class=\"tag\">\u7f6e\u9876</span> " : "")
                 .append(p.official ? "<span class=\"tag2\">\u5b98\u65b9</span> " : "")
                 .append(esc(p.title)).append("</h2>")
                 .append("<p class=\"k\"><span class=\"tag\">").append(esc(p.cat)).append("</span> ")
                 .append(esc(p.author)).append(" \u00b7 ").append(time(p.at))
                 .append(" \u00b7 \u56de\u590d ").append(p.replies.size())
                 .append(" \u00b7 \u8d5e ").append(p.likes).append("</p>")
                 .append("<p>").append(br(p.body)).append("</p></div>");
                b.append("<div class=\"card\"><h2>\u56de\u590d (").append(p.replies.size()).append(")</h2>");
                if (p.replies.isEmpty()) b.append("<div class=\"empty\">\u8fd8\u6ca1\u6709\u56de\u590d</div>");
                for (int i = 0; i < p.replies.size(); i++) {
                    Reply r = p.replies.get(i);
                    b.append("<div class=\"r\"><b>").append(esc(r.author)).append("</b>")
                     .append(r.guest ? " <span class=\"tag3\">\u8bbf\u5ba2</span>" : "")
                     .append(" <span class=\"k\">").append(time(r.at)).append("</span><br>")
                     .append(br(r.body)).append("</div>");
                }
                if (write) {
                    b.append("<form method=\"post\" action=\"/community/reply\">")
                     .append("<input type=\"hidden\" name=\"pid\" value=\"").append(esc(p.id)).append("\">")
                     .append("<input name=\"author\" placeholder=\"\u6635\u79f0\uff08\u53ef\u7559\u7a7a\uff09\" maxlength=\"24\">")
                     .append("<textarea name=\"body\" placeholder=\"\u5199\u4e0b\u56de\u590d\u2026\" maxlength=\"1500\" required></textarea>")
                     .append("<button class=\"btn\" type=\"submit\">\u53d1\u8868\u56de\u590d</button></form>");
                }
                b.append("</div>");
            }
        } else {
            b.append("<div class=\"card\"><h2>\u5e16\u5b50\u5e7f\u573a</h2>").append(webRows(c)).append("</div>");
            if (write) {
                b.append("<div class=\"card\"><h2>\u53d1\u65b0\u5e16\u5b50</h2>")
                 .append("<form method=\"post\" action=\"/community/post\">")
                 .append("<input name=\"title\" placeholder=\"\u6807\u9898\" maxlength=\"80\" required>")
                 .append("<select name=\"cat\">");
                for (int i = 1; i < CATS.length; i++)
                    b.append("<option value=\"").append(CATS[i]).append("\">").append(CATS[i]).append("</option>");
                b.append("</select>")
                 .append("<input name=\"author\" placeholder=\"\u6635\u79f0\uff08\u53ef\u7559\u7a7a\uff09\" maxlength=\"24\">")
                 .append("<textarea name=\"body\" placeholder=\"\u6b63\u6587\u2026\" maxlength=\"4000\" required></textarea>")
                 .append("<button class=\"btn\" type=\"submit\">\u53d1\u5e16</button></form>")
                 .append("<p class=\"k\">\u8bbf\u5ba2\u53d1\u5e16\u4f1a\u5199\u5165\u673a\u4e3b\u672c\u673a\uff0c\u6709\u957f\u5ea6\u9650\u5236\u4e0e 8 \u79d2\u51b7\u5374\uff0c\u673a\u4e3b\u53ef\u968f\u65f6\u5173\u95ed\u6216\u6e05\u7a7a\u3002</p></div>");
            }
        }
        return b.append(tail()).toString();
    }
    /** 所有页面底部统一挂一个社区入口，不依赖当前模板。 */
    public static String linkHtml(Context c) {
        int n = stats(c)[0];
        return "<div class=\"foot\"><a href=\"/community\">\u8fdb\u5165\u793e\u533a \u00b7 " + n
                + " \u7bc7\u5e16\u5b50</a></div>";
    }
}
