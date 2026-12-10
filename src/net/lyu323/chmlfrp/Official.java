package net.lyu323.chmlfrp;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.Locale;

/**
 * v6.6.0：严格按 ChmlFrp / cpolar 官方文档补齐登录与详情。
 *
 * ChmlFrp 官方文档（docs.chmlfrp.net/API/v2）：
 *   /login      username + password  -> data.usertoken 与完整用户资料
 *   /userinfo   token               -> 同一份用户资料（17 个有效字段）
 *   /tunnel     token               -> 隧道数组（19 个字段/条）
 *   /node       无需 token          -> 节点数组（9 个字段/条）
 *   /nodeinfo   token + node        -> 节点详情（非会员 token 看不了 VIP 节点）
 *   /qdxx.php   userid（v1）        -> 今日签到 / 累计积分 / 累计签到
 * 官方标注为「无用参数」的 password / login_attempts / realname_count /
 * scgm / t_token 一律不取、不展示。
 *
 * cpolar 官方文档（www.cpolar.com/docs）：
 *   cpolar authtoken <token> 把令牌写进 cpolar.yml；YAML 缩进敏感、不能有 TAB；
 *   tunnels 下每条 proto/addr/region；Web UI 默认 9200，终端状态 UI 4040；
 *   在线隧道以官网后台「状态 - 在线隧道列表」为准；免费随机域名 24h 变化。
 *
 * 全部结果只写入 App 私有 SharedPreferences，不写文件、不打印令牌。
 */
public final class Official {
    private Official() {}

    /** 官方 docs 域名为 docs.chmlfrp.net；v2 接口实际服务地址沿用历史版本。 */
    public static final String V2 = "https://cf-v2.uapis.cn/";
    public static final String V1 = "https://cf-v1.uapis.cn/";
    public static final String DOCS_CHM = "https://docs.chmlfrp.net/";
    public static final String DOCS_CPO = "https://www.cpolar.com/docs";

    private static SharedPreferences biz(Context c) {
        return c.getSharedPreferences("launcher_biz", Context.MODE_PRIVATE);
    }
    private static void put(Context c, String k, String v) {
        biz(c).edit().putString(k, v == null ? "" : v).apply();
    }
    public static String get(Context c, String k) { return biz(c).getString(k, ""); }

    // ---------------------------------------------------------------- HTTP
    private static String http(String url, String form) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(12000);
        c.setReadTimeout(20000);
        c.setRequestProperty("Accept", "application/json");
        c.setRequestProperty("User-Agent", "Launcher/6.9.0");
        if (form != null) {
            c.setRequestMethod("POST");
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
            OutputStream os = c.getOutputStream();
            os.write(form.getBytes("UTF-8"));
            os.close();
        } else {
            c.setRequestMethod("GET");
        }
        int code = c.getResponseCode();
        InputStream is = code >= 400 ? c.getErrorStream() : c.getInputStream();
        String body = read(is);
        c.disconnect();
        if (code >= 400) throw new IllegalStateException("HTTP " + code + " " + brief(body));
        return body;
    }
    /** v6.9：接口失败时把返回体带出来，不再只给一句「登录失败」。 */
    private static String brief(String s) {
        if (s == null) return "";
        String x = s.replaceAll("[\r\n]+", " ").trim();
        return x.length() > 120 ? x.substring(0, 120) + "…" : x;
    }
    private static String read(InputStream is) throws Exception {
        if (is == null) return "";
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = is.read(buf)) > 0) b.write(buf, 0, n);
        is.close();
        return new String(b.toByteArray(), "UTF-8");
    }
    private static String enc(String s) throws Exception {
        return URLEncoder.encode(s == null ? "" : s, "UTF-8");
    }
    private static String s(JSONObject o, String k) {
        if (o == null) return "";
        Object v = o.opt(k);
        if (v == null || JSONObject.NULL.equals(v)) return "";
        return String.valueOf(v).trim();
    }
    private static long l(JSONObject o, String k) {
        try { return Long.parseLong(s(o, k)); } catch (Exception e) { return 0L; }
    }
    private static String fmt(long b) {
        if (b <= 0) return "0 B";
        if (b < 1024) return b + " B";
        if (b < 1048576) return String.format(Locale.CHINA, "%.2f KB", b / 1024.0);
        if (b < 1073741824L) return String.format(Locale.CHINA, "%.2f MB", b / 1048576.0);
        return String.format(Locale.CHINA, "%.2f GB", b / 1073741824.0);
    }

    // ---------------------------------------------------------------- 登录
    /**
     * 官方 /login：用户名或邮箱 + 密码 -> usertoken。
     * 拿到令牌后写入本机会话，之后每次启动由 ensure() + /userinfo 静默校验，
     * 不需要再点授权页，也不保存密码。这就是官方登录页「保持登录」的做法。
     */
    public static String login(Context c, String user, String pass) throws Exception {
        
        if (user == null || user.trim().length() == 0) throw new IllegalStateException("用户名不能为空");
        if (pass == null || pass.length() == 0) throw new IllegalStateException("密码不能为空");
        String form = "username=" + enc(user.trim()) + "&password=" + enc(pass);
        String r = http(V2 + "login", form);
        JSONObject o;
        try { o = new JSONObject(r); }
        catch (Exception e) {
            throw new IllegalStateException("登录接口未返回 JSON：" + brief(r));
        }
        if (!"success".equalsIgnoreCase(s(o, "state")) && o.optInt("code", 0) != 200) {
            String m = s(o, "msg");
            throw new IllegalStateException(m.length() > 0 ? m : ("登录失败 " + brief(r)));
        }
        JSONObject d = o.optJSONObject("data");
        String tok = s(d, "usertoken");
        if (tok.length() == 0)
            throw new IllegalStateException("接口未返回 usertoken：" + brief(r));
        Session.saveManual(c, tok);
        // v6.9：写完立刻回读。存不进去就明确报错，不再「提示成功但仍未登录」
        if (Session.token(c).length() == 0)
            throw new IllegalStateException("本机令牌保存失败，请重试或改用「粘贴令牌」");
        saveUser(c, d);
        return "登录成功 · 已在本机保持登录（不保存密码）";
    }

    /** /userinfo 全字段落盘。bandwidth 按官方说明：国内 ×1、国外 ×4 Mbps。 */
    private static void saveUser(Context c, JSONObject d) {
        if (d == null) return;
        put(c, "u_id", s(d, "id"));
        put(c, "u_username", s(d, "username"));
        put(c, "u_usertoken", s(d, "usertoken"));
        put(c, "u_email", s(d, "email"));
        put(c, "u_qq", s(d, "qq"));
        put(c, "u_usergroup", s(d, "usergroup"));
        put(c, "u_term", s(d, "term"));
        put(c, "u_realname", s(d, "realname"));
        put(c, "u_tunnel", s(d, "tunnel"));
        put(c, "u_tunnelCount", s(d, "tunnnelCount"));   // 官方字段名本身双 n
        put(c, "u_totalCurConns", s(d, "totalCurConns"));
        put(c, "u_total_upload", s(d, "total_upload"));
        put(c, "u_total_download", s(d, "total_download"));
        put(c, "u_bandwidth", s(d, "bandwidth"));
        put(c, "u_integral", s(d, "integral"));
        put(c, "u_userimg", s(d, "userimg"));
        put(c, "u_regtime", s(d, "regtime"));
        // 官方标注的无用参数 password / login_attempts / realname_count / scgm / t_token 不取
    }

    private static String dash(String v) {
        return (v == null || v.trim().length() == 0) ? "—" : v.trim();
    }
    private static String line(String k, String v) { return k + "：" + dash(v) + "\n"; }
    private static String mask(String t) {
        if (t == null || t.length() == 0) return "—";
        return t.length() > 10 ? t.substring(0, 6) + "…" + t.substring(t.length() - 4) : "••••";
    }

    /** 官方账号详情全文（/userinfo 17 个有效字段，一个不少）。 */
    public static String accountText(Context c) {
        SharedPreferences p = biz(c);
        // v6.9：没拉到任何用户资料时返回空串，UI 就不会摆一屏「—」
        String probe = p.getString("u_id", "") + p.getString("u_username", "")
                + p.getString("u_email", "") + p.getString("u_usertoken", "");
        if (probe.trim().length() == 0) return "";
        StringBuilder b = new StringBuilder();
        b.append(line("用户 ID", p.getString("u_id", "")));
        b.append(line("用户名", p.getString("u_username", "")));
        b.append(line("邮箱", p.getString("u_email", "")));
        b.append(line("QQ", p.getString("u_qq", "")));
        b.append(line("用户组", p.getString("u_usergroup", "")));
        b.append(line("用户组到期", p.getString("u_term", "")));
        b.append(line("实名状态", p.getString("u_realname", "")));
        b.append(line("用户令牌", mask(p.getString("u_usertoken", ""))));
        b.append(line("隧道数 / 上限",
                dash(p.getString("u_tunnel", "")) + " / " + dash(p.getString("u_tunnelCount", ""))));
        b.append(line("所有隧道连接数", p.getString("u_totalCurConns", "")));
        b.append(line("累计上传", fmt(num(p.getString("u_total_upload", "")))));
        b.append(line("累计下载", fmt(num(p.getString("u_total_download", "")))));
        String bw = p.getString("u_bandwidth", "");
        String bwText = "—";
        try {
            int n = Integer.parseInt(bw.trim());
            bwText = n + "（国内约 " + n + " Mbps · 非大陆约 " + (n * 4) + " Mbps）";
        } catch (Exception ignored) { bwText = dash(bw); }
        b.append(line("带宽限制", bwText));
        b.append(line("积分", p.getString("u_integral", "")));
        b.append(line("头像地址", p.getString("u_userimg", "")));
        b.append(line("注册时间", p.getString("u_regtime", "")));
        b.append("\n来源：官方 /userinfo；官方标注为无用的参数不展示。");
        return b.toString();
    }

    private static long num(String v) {
        try { return Long.parseLong(v == null ? "" : v.trim()); }
        catch (Exception e) { return 0L; }
    }

    /** 把字符串塞进 JSONObject 以复用 l() 的容错解析。 */
    private static JSONObject pseudo(String v, String k) {
        try { return new JSONObject().put(k, v); } catch (Exception e) { return new JSONObject(); }
    }

    /** 官方 /tunnel 全字段，逐条落盘 + 生成可读详情。 */
    public static String tunnelText(Context c, String token) throws Exception {
        if (token == null || token.trim().length() == 0) return "未登录，无法读取官方隧道列表";
        String r = http(V2 + "tunnel?token=" + enc(token.trim()), null);
        JSONObject o = new JSONObject(r);
        JSONArray a = o.optJSONArray("data");
        if (a == null) {
            String m = s(o, "msg");
            return "接口未返回隧道列表" + (m.length() > 0 ? "：" + m : "");
        }
        put(c, "t_count", String.valueOf(a.length()));
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < a.length(); i++) {
            JSONObject t = a.optJSONObject(i);
            if (t == null) continue;
            String[] keys = {"id", "name", "node", "nodestate", "type", "localip", "nport",
                    "dorp", "ip", "encryption", "compression", "ap", "state", "uptime",
                    "client_version", "userid", "today_traffic_in", "today_traffic_out", "cur_conns"};
            for (String k : keys) put(c, "t_" + i + "_" + k, s(t, k));
            b.append("── 隧道 ").append(i + 1).append(" ──\n");
            b.append(line("ID / 名称", s(t, "id") + " / " + s(t, "name")));
            b.append(line("节点 / 节点状态", s(t, "node") + " / " + s(t, "nodestate")));
            b.append(line("节点 IP / 域名", s(t, "ip") + " / " + s(t, "dorp")));
            b.append(line("协议 / 连接地址", s(t, "type") + " / " + s(t, "dorp")));
            b.append(line("本地 IP / 端口", s(t, "localip") + " / " + s(t, "nport")));
            b.append(line("加密 / 压缩", s(t, "encryption") + " / " + s(t, "compression")));
            b.append(line("额外参数 ap", s(t, "ap")));
            b.append(line("隧道状态", s(t, "state")));
            b.append(line("上次启动", s(t, "uptime")));
            b.append(line("上次 frpc 版本", s(t, "client_version")));
            b.append(line("今日入 / 出流量",
                    fmt(l(t, "today_traffic_in")) + " / " + fmt(l(t, "today_traffic_out"))));
            b.append(line("当前连接数", s(t, "cur_conns")));
            b.append("\n");
        }
        b.append("来源：官方 /tunnel（共 ").append(a.length()).append(" 条）");
        return b.toString();
    }

    /** 官方 /node（无需 token）+ /nodeinfo（token，非会员看不了 VIP 节点）。 */
    public static String nodeText(Context c, String token) throws Exception {
        String r = http(V2 + "node", null);
        JSONObject o = new JSONObject(r);
        JSONArray a = o.optJSONArray("data");
        StringBuilder b = new StringBuilder();
        if (a == null) {
            Object d = o.opt("data");
            if (d instanceof JSONObject) {
                a = new JSONArray();
                java.util.Iterator<String> it = ((JSONObject) d).keys();
                while (it.hasNext()) {
                    JSONObject x = ((JSONObject) d).optJSONObject(it.next());
                    if (x != null) a.put(x);
                }
            }
        }
        if (a == null || a.length() == 0) return "官方 /node 未返回节点数据";
        put(c, "n_count", String.valueOf(a.length()));
        for (int i = 0; i < a.length(); i++) {
            JSONObject n = a.optJSONObject(i);
            if (n == null) continue;
            String name = s(n, "name");
            put(c, "n_" + i + "_name", name);
            b.append("── ").append(dash(name)).append(" ──\n");
            b.append(line("ID / 地区", s(n, "id") + " / " + s(n, "area")));
            b.append(line("权限组", s(n, "nodegroup")));
            b.append(line("大陆带宽", s(n, "china")));
            b.append(line("建站 / UDP / 防御",
                    s(n, "web") + " / " + s(n, "udp") + " / " + s(n, "fangyu")));
            b.append(line("介绍", s(n, "notes")));
            if (token != null && token.trim().length() > 0 && i < 6) {
                try {
                    String ri = http(V2 + "nodeinfo?token=" + enc(token.trim())
                            + "&node=" + enc(name), null);
                    JSONObject no = new JSONObject(ri);
                    JSONObject nd = no.optJSONObject("data");
                    if (nd != null) {
                        b.append(line("在线 / 运行时长", s(nd, "state") + " / " + s(nd, "uptime_seconds") + " s"));
                        b.append(line("CPU / 核心数", s(nd, "cpu_info") + " / " + s(nd, "num_cores")));
                        b.append(line("内存 / 存储", fmt(l(nd, "memory_total")) + " / " + fmt(l(nd, "storage_total"))));
                        b.append(line("1/5/15 分钟负载",
                                s(nd, "load1") + " / " + s(nd, "load5") + " / " + s(nd, "load15")));
                        b.append(line("带宽使用率", s(nd, "bandwidth_usage_percent") + "%"));
                        b.append(line("总入 / 出流量",
                                fmt(l(nd, "total_traffic_in")) + " / " + fmt(l(nd, "total_traffic_out"))));
                        b.append(line("端口范围 / frps 端口", s(nd, "rport") + " / " + s(nd, "port")));
                        b.append(line("IPv6 / frpc 版本", s(nd, "ipv6") + " / " + s(nd, "version")));
                    } else {
                        b.append(line("节点详情", "未返回（非会员 token 无法查看 VIP 节点）"));
                    }
                } catch (Exception e) {
                    b.append(line("节点详情", "读取失败：" + e.getClass().getSimpleName()));
                }
            } else if (token != null && token.trim().length() > 0) {
                b.append(line("节点详情", "为控制刷新耗时，仅展示前 6 个节点的 /nodeinfo"));
            }
            b.append("\n");
        }
        b.append("来源：官方 /node + /nodeinfo（前 6 个节点取详情）");
        return b.toString();
    }

    /** 官方 v1 /qdxx.php 签到信息。 */
    public static String signText(Context c) throws Exception {
        String uid = get(c, "u_id");
        if (uid.length() == 0) return "未取得用户 ID，先登录刷新";
        String r = http(V1 + "qdxx.php?userid=" + enc(uid), null);
        JSONObject o = new JSONObject(r);
        StringBuilder b = new StringBuilder();
        b.append(line("今日已签到", s(o, "is_signed_in_today")));
        b.append(line("最后签到时间", s(o, "last_sign_in_time")));
        b.append(line("累计积分", s(o, "total_points")));
        b.append(line("今日签到人数", s(o, "count_of_matching_records")));
        b.append(line("累计签到次数", s(o, "total_sign_ins")));
        put(c, "sign_detail", b.toString());
        return b.toString();
    }

    /** 一次刷新：账号 + 隧道 + 节点 + 签到，全部落盘。 */
    public static String refresh(Context c) {
        StringBuilder r = new StringBuilder();
        try {
            String tk = Session.token(c);
            if (tk.length() > 0) {
                String ui = http(V2 + "userinfo?token=" + enc(tk), null);
                JSONObject uo = new JSONObject(ui);
                saveUser(c, uo.optJSONObject("data"));
                r.append("账号：").append(s(uo, "state")).append("\n");
                String tt = tunnelText(c, tk);
                put(c, "officialTunnel", tt);
                r.append("隧道：已拉取官方 /tunnel\n");
            } else r.append("账号：未登录（用「账号密码登录」可永久保持）\n");
            put(c, "officialNode", nodeText(c, tk));
            try { put(c, "officialSign", signText(c)); }
            catch (Exception e) { put(c, "officialSign", "签到接口未取得：" + e.getClass().getSimpleName()); }
        } catch (Exception e) {
            r.append("账号刷新失败：").append(e.getClass().getSimpleName()).append("\n");
        }
        put(c, "officialAccount", accountText(c));

        return r.toString();
    }

    // ---------------------------------------------------------------- cpolar
    /** cpolar.yml 解析出的隧道定义（官方文档：顶层 authtoken + tunnels 段）。 */
    public static String cpoText(Context c) {
        StringBuilder b = new StringBuilder();
        b.append("本启动器不含 cpolar 引擎\n");
        return b.toString();
    }
}
