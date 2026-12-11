package net.lyu323.chmlfrp;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.net.wifi.WifiManager;
import android.os.PowerManager;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Date;
import java.util.Enumeration;
import java.util.Locale;

/**
 * 第十八步：内置网站
 * - 模板：默认页 / 文件下载站 / 公告页 / 名片页
 * - 文件下载站：机主在本机放文件，访客「只读下载」，服务端不接受任何写方法
 * - /__launcher_ping：给前台服务做本地/公网真实探活，避免「显示运行中但浏览器 404」
 */
public final class BuiltinWeb {
    private BuiltinWeb() {}

    private static final Object LOCK = new Object();
    private static volatile ServerSocket sock;
    private static volatile Thread acceptThread;
    private static volatile boolean running;
    private static volatile int port = 8080;
    private static volatile int hits = 0;
    private static volatile String lastPath = "", lastTime = "";
    private static volatile String title = "我的内置网站", bound = "未绑定";
    private static volatile PowerManager.WakeLock wake;
    private static volatile WifiManager.WifiLock wifi;
    private static volatile Context APP;

    public static final String PING_BODY = "UNIFIED_WEB_OK";
    public static final int TPL_DEFAULT = 0, TPL_DOWNLOAD = 1, TPL_NOTICE = 2, TPL_CARD = 3,
            TPL_COMMUNITY = 4;

    /** 前台服务绑定 Context：网站跑在服务进程里，读模板 / 文件 / 写日志都要用。 */
    public static void attach(Context c) { APP = c.getApplicationContext(); }

    public static boolean isRunning() { return running && sock != null; }
    public static int port() { return port; }
    public static int hits() { return hits; }
    public static String lastPath() { return lastPath; }
    public static String lastTime() { return lastTime; }
    public static String title() { return title; }
    public static String bound() { return bound; }

    private static SharedPreferences wp(Context c) {
        return c.getSharedPreferences("web", Context.MODE_PRIVATE);
    }
    public static File customFile(Context c) { return new File(c.getFilesDir(), "web_custom.html"); }
    private static File stateFile(Context c) { return new File(c.getFilesDir(), "web_state"); }

    // ------------------------------------------------------------ 模板
    public static String[] templateNames() {
        return new String[]{"默认信息页", "文件下载站（只读）", "公告 / 通知页",
                "个人名片页", "社区留言板"};
    }
    public static int template(Context c) {
        int t = wp(c).getInt("webTemplate", TPL_DEFAULT);
        return t < 0 || t > TPL_COMMUNITY ? TPL_DEFAULT : t;
    }
    public static void setTemplate(Context c, int t) {
        if (t < 0 || t > TPL_COMMUNITY) t = TPL_DEFAULT;
        wp(c).edit().putInt("webTemplate", t).commit();
        // 切模板即放弃自定义 HTML，避免用户以为没生效
        if (customFile(c).exists()) customFile(c).delete();
        appendLog(c, "网站模板已切换 · " + templateNames()[t]);
    }
    public static String templateLabel(Context c) { return templateNames()[template(c)]; }

    // ------------------------------------------------------------ 只读文件库
    public static File filesDir(Context c) {
        File d = new File(c.getFilesDir(), "web_files");
        if (!d.exists()) d.mkdirs();
        return d;
    }
    public static File[] files(Context c) {
        File[] fs = filesDir(c).listFiles();
        if (fs == null) return new File[0];
        Arrays.sort(fs, new Comparator<File>() {
            @Override public int compare(File a, File b) { return a.getName().compareToIgnoreCase(b.getName()); }
        });
        return fs;
    }
    /** 机主放文件：文件名安全化，拒绝路径穿越。 */
    public static String addFile(Context c, String rawName, byte[] data) {
        if (rawName == null || data == null) return "";
        String n = new File(rawName).getName().replace("/", "_").replace("\\", "_")
                .replace("\n", "_").replace("\r", "_").trim();
        if (n.length() == 0 || n.equals(".") || n.equals("..")) n = "未命名文件";
        if (n.length() > 90) n = n.substring(0, 90);
        try {
            FileOutputStream os = new FileOutputStream(new File(filesDir(c), n));
            os.write(data); os.close();
            appendLog(c, "已放入可下载文件 · " + n + " · " + data.length + " 字节");
            return n;
        } catch (Throwable t) { return ""; }
    }
    public static boolean removeFile(Context c, String name) {
        try {
            File f = new File(filesDir(c), new File(name).getName());
            if (!f.getCanonicalPath().startsWith(filesDir(c).getCanonicalPath())) return false;
            boolean ok = !f.exists() || f.delete();
            if (ok) appendLog(c, "已移除可下载文件 · " + name);
            return ok;
        } catch (Throwable t) { return false; }
    }
    public static int clearFiles(Context c) {
        int n = 0;
        File[] fs = files(c);
        for (int i = 0; i < fs.length; i++) if (fs[i].delete()) n++;
        appendLog(c, "已清空可下载文件 · " + n + " 个");
        return n;
    }
    public static String fileSize(long n) {
        if (n < 1024) return n + " B";
        if (n < 1024 * 1024) return String.format(Locale.getDefault(), "%.1f KB", n / 1024.0);
        return String.format(Locale.getDefault(), "%.1f MB", n / 1048576.0);
    }

    // ------------------------------------------------------------ 生命周期
    public static synchronized boolean start(Context c, int p, String t, String b) {
        attach(c);
        stop(c);
        if (p < 1 || p > 65535) return false;
        try {
            sock = new ServerSocket(p, 50);
            port = p; hits = 0; lastPath = ""; lastTime = "";
            title = (t == null || t.trim().length() == 0) ? "我的内置网站" : t.trim();
            bound = (b == null || b.trim().length() == 0) ? "未绑定" : b.trim();
            running = true;
            acquire(c);
            saveState(c, true);
            acceptThread = new Thread(new Runnable() {
                @Override public void run() { loop(); }
            }, "builtin-web");
            acceptThread.setDaemon(true);
            acceptThread.start();
            appendLog(c, "已启动内置网站（前台服务） · 端口 " + p + " · 标题 " + title
                    + " · 模板 " + templateLabel(c) + " · 可下载文件 " + files(c).length + " 个"
                    + " · 本机 http://127.0.0.1:" + p + " · 局域网 " + lanLine(c)
                    + " · 绑定 " + bound);
            return true;
        } catch (Throwable e) {
            running = false;
            appendLog(c, "启动失败 · 端口 " + p + " · " + e);
            return false;
        }
    }

    public static synchronized void stop(Context c) {
        running = false;
        try { if (sock != null) sock.close(); } catch (Throwable ignored) {}
        sock = null;
        try { if (acceptThread != null) acceptThread.interrupt(); } catch (Throwable ignored) {}
        acceptThread = null;
        release();
        saveState(c, false);
    }

    /** 第十九步：落盘状态里「本应运行」但进程里已不在跑 → 前台服务自动拉回。 */
    public static boolean shouldRun(Context c) {
        String[] st = readState(c);
        return st != null && "1".equals(st[0]);
    }
    public static synchronized boolean restart(Context c) {
        String[] st = readState(c);
        if (st == null) return false;
        int p = 8080;
        try { p = Integer.parseInt(st[1]); } catch (Throwable ignored) {}
        appendLog(c, "检测到网站端口无响应，自动按上次状态重启 · 端口 " + p);
        return start(c, p, st[2], st[3]);
    }
    public static boolean wakeHeld() { return wake != null && wake.isHeld(); }
    public static boolean wifiHeld() { return wifi != null && wifi.isHeld(); }
    public static String lockLine() {
        return "唤醒锁 " + (wakeHeld() ? "已持有" : "未持有（靠电池白名单）")
                + "  ·  Wi-Fi 锁 " + (wifiHeld() ? "已持有" : "未持有");
    }

    public static synchronized boolean restore(Context c) {
        String[] st = readState(c);
        if (st == null || !"1".equals(st[0]) || running) return false;
        int p = 8080;
        try { p = Integer.parseInt(st[1]); } catch (Throwable ignored) {}
        return start(c, p, st[2], st[3]);
    }

    private static void saveState(Context c, boolean on) {
        try {
            FileOutputStream os = new FileOutputStream(stateFile(c));
            os.write(((on ? "1" : "0") + "\n" + port + "\n" + title + "\n" + bound + "\n")
                    .getBytes("UTF-8"));
            os.close();
        } catch (Throwable ignored) {}
    }
    private static String[] readState(Context c) {
        try {
            String[] a = readAll(stateFile(c)).split("\n");
            return a.length < 4 ? null : a;
        } catch (Throwable t) { return null; }
    }

    private static void acquire(Context c) {
        try {
            PowerManager pm = (PowerManager) c.getSystemService(Context.POWER_SERVICE);
            wake = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "BuiltinWeb:server");
            wake.setReferenceCounted(false); wake.acquire();
        } catch (Throwable ignored) {}
        try {
            WifiManager wm = (WifiManager) c.getApplicationContext()
                    .getSystemService(Context.WIFI_SERVICE);
            wifi = wm.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "BuiltinWeb:wifi");
            wifi.setReferenceCounted(false); wifi.acquire();
        } catch (Throwable ignored) {}
    }
    private static void release() {
        try { if (wake != null && wake.isHeld()) wake.release(); } catch (Throwable ignored) {}
        try { if (wifi != null && wifi.isHeld()) wifi.release(); } catch (Throwable ignored) {}
        wake = null; wifi = null;
    }

    // ------------------------------------------------------------ HTTP（只读）
    private static void loop() {
        while (running && sock != null) {
            try {
                final Socket so = sock.accept();
                Thread t = new Thread(new Runnable() {
                    @Override public void run() { handle(so); }
                }, "web-req");
                t.setDaemon(true); t.start();
            } catch (Throwable t) {
                if (!running) break;
                try { Thread.sleep(200); } catch (Exception ignored) {}
            }
        }
    }

    private static void handle(Socket so) {
        OutputStream os = null;
        try {
            so.setSoTimeout(5000);
            BufferedReader r = new BufferedReader(
                    new InputStreamReader(so.getInputStream(), "UTF-8"));
            String line = r.readLine();
            String method = "GET", path = "/", query = "";
            int contentLen = 0;
            if (line != null && line.length() > 0) {
                String[] parts = line.split(" ");
                if (parts.length > 0) method = parts[0].toUpperCase(Locale.US);
                if (parts.length > 1) path = parts[1];
            }
            String hh;
            while ((hh = r.readLine()) != null && hh.length() > 0) {
                if (hh.toLowerCase(Locale.US).startsWith("content-length:")) {
                    try { contentLen = Integer.parseInt(hh.substring(15).trim()); }
                    catch (Throwable ignored) {}
                }
            }
            int q0 = path.indexOf('?');
            if (q0 >= 0) { query = path.substring(q0 + 1); path = path.substring(0, q0); }
            Context c = APP;
            hits++; lastPath = path;
            lastTime = new SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(new Date());
            String from = so.getInetAddress() == null ? "?" : so.getInetAddress().getHostAddress();
            os = so.getOutputStream();

            // 访客只读：除「社区留言」受控 POST 外，任何写方法一律 405；
            // 文件下载站依旧没有任何上传接口。
            if (!"GET".equals(method) && !"HEAD".equals(method)) {
                if ("POST".equals(method) && ("/community/post".equals(path) || "/community/reply".equals(path))
                        && c != null && net.lyu323.chmlfrp.CommunityStore.guestWrite(c)) {
                    handleCommunityPost(c, r, contentLen, path, query, os, from);
                    return;
                }
                byte[] e = "405 Method Not Allowed · 本站只提供下载".getBytes("UTF-8");
                os.write(("HTTP/1.1 405 Method Not Allowed\r\nAllow: GET, HEAD\r\n"
                        + "Content-Type: text/plain; charset=utf-8\r\nContent-Length: "
                        + e.length + "\r\nConnection: close\r\n\r\n").getBytes("UTF-8"));
                if ("GET".equals(method)) os.write(e);
                os.flush();
                appendLog(c, "拒绝写方法 " + method + " " + path + " · 来自 " + from);
                return;
            }
            if ("/__launcher_ping".equals(path)) {
                byte[] data = PING_BODY.getBytes("UTF-8");
                os.write(("HTTP/1.1 200 OK\r\nContent-Type: text/plain; charset=utf-8\r\n"
                        + "Content-Length: " + data.length
                        + "\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n").getBytes("UTF-8"));
                if ("GET".equals(method)) os.write(data);
                os.flush(); return;
            }
            if ("/__api/info".equals(path)) {
                String body = "{\"port\":" + port + ",\"hits\":" + hits
                        + ",\"title\":\"" + escJson(title) + "\",\"bound\":\"" + escJson(bound)
                        + "\",\"custom\":" + (c != null && hasCustom(c))
                        + ",\"template\":" + (c == null ? 0 : template(c))
                        + ",\"templateName\":\"" + (c == null ? "" : escJson(templateLabel(c))) + "\""
                        + ",\"files\":" + (c == null ? 0 : files(c).length)
                        + ",\"community\":" + (c == null ? 0 : net.lyu323.chmlfrp.CommunityStore.stats(c)[0])
                        + ",\"guestWrite\":" + (c != null && net.lyu323.chmlfrp.CommunityStore.guestWrite(c))
                        + ",\"readonly\":true,\"foreground\":true}";
                byte[] data = body.getBytes("UTF-8");
                os.write(("HTTP/1.1 200 OK\r\nContent-Type: application/json; charset=utf-8\r\n"
                        + "Content-Length: " + data.length
                        + "\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n").getBytes("UTF-8"));
                if ("GET".equals(method)) os.write(data);
                os.flush(); return;
            }
            if ("/community".equals(path)) {
                String pid = "";
                try {
                    for (String kv : query.split("&")) {
                        int eq = kv.indexOf('=');
                        if (eq > 0 && "id".equals(kv.substring(0, eq)))
                            pid = URLDecoder.decode(kv.substring(eq + 1), "UTF-8");
                    }
                } catch (Throwable ignored) {}
                byte[] data = net.lyu323.chmlfrp.CommunityStore.webPage(c, pid).getBytes("UTF-8");
                os.write(("HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\n"
                        + "Content-Length: " + data.length
                        + "\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n").getBytes("UTF-8"));
                if ("GET".equals(method)) os.write(data);
                os.flush();
                appendLog(c, "社区页 " + (pid.length() > 0 ? "详情 " + pid : "广场") + " · 来自 " + from);
                return;
            }
            if (path.startsWith("/file/")) {
                serveFile(c, os, path.substring(6), "GET".equals(method));
                return;
            }
            if (path.endsWith(".ico") || path.endsWith(".png")) {
                os.write("HTTP/1.1 204 No Content\r\nConnection: close\r\n\r\n".getBytes("UTF-8"));
                os.flush(); return;
            }
            String body = render(c, path);
            byte[] data = body.getBytes("UTF-8");
            os.write(("HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\n"
                    + "Content-Length: " + data.length
                    + "\r\nConnection: close\r\nCache-Control: no-store\r\n\r\n").getBytes("UTF-8"));
            if ("GET".equals(method)) os.write(data);
            os.flush();
            appendLog(c, "访问 " + path + " · 第 " + hits + " 次 · 来自 " + from
                    + " · 模板 " + (c == null ? "?" : templateLabel(c)));
        } catch (Throwable ignored) {
        } finally {
            if (os != null) try { os.flush(); } catch (Throwable ignored) {}
            try { so.close(); } catch (Throwable ignored) {}
        }
    }

    /** 第二十二步：受控访客留言。只有开关开启 + 指定路径 + POST 才走到这里。 */
    private static void handleCommunityPost(Context c, BufferedReader r, int len,
                                            String path, String query,
                                            OutputStream os, String from) {
        String title = "", body = "", author = "", cat = "", pid = "";
        try {
            if (len > 0 && len <= 16384) {
                char[] buf = new char[len];
                int got = 0;
                while (got < len) {
                    int n = r.read(buf, got, len - got);
                    if (n <= 0) break;
                    got += n;
                }
                String raw = new String(buf, 0, got);
                for (String kv : raw.split("&")) {
                    int eq = kv.indexOf('=');
                    if (eq <= 0) continue;
                    String k = URLDecoder.decode(kv.substring(0, eq), "UTF-8");
                    String v = URLDecoder.decode(kv.substring(eq + 1), "UTF-8");
                    if ("title".equals(k)) title = v;
                    else if ("body".equals(k)) body = v;
                    else if ("author".equals(k)) author = v;
                    else if ("cat".equals(k)) cat = v;
                    else if ("pid".equals(k)) pid = v;
                }
            }
            String err = net.lyu323.chmlfrp.CommunityStore.submitGuest(c, "/community/reply".equals(path) ? "reply" : "post",
                    title, body, author, cat, pid);
            String loc = "/community" + ("/community/reply".equals(path) && pid.length() > 0
                    ? "?id=" + URLEncoder.encode(pid, "UTF-8").replace("+", "%20") : "");
            if (err.length() == 0) {
                os.write(("HTTP/1.1 303 See Other\r\nLocation: " + loc
                        + "\r\nContent-Length: 0\r\nCache-Control: no-store\r\n"
                        + "Connection: close\r\n\r\n").getBytes("UTF-8"));
                appendLog(c, "访客留言成功 · " + path + " · 来自 " + from);
            } else {
                String h = "<!DOCTYPE html><meta charset=\"utf-8\"><body style=\"font-family:system-ui;padding:24px\">"
                        + "<h2 style=\"color:#B8657C\">提交未成功</h2><p>" + net.lyu323.chmlfrp.CommunityStore.esc(err)
                        + "</p><a href=\"" + loc + "\">返回社区</a></body>";
                byte[] d = h.getBytes("UTF-8");
                os.write(("HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\n"
                        + "Content-Length: " + d.length + "\r\nConnection: close\r\n\r\n").getBytes("UTF-8"));
                os.write(d);
                appendLog(c, "访客留言被拒 · " + err + " · 来自 " + from);
            }
            os.flush();
        } catch (Throwable ignored) {}
    }

    private static void serveFile(Context c, OutputStream os, String enc, boolean withBody) {
        try {
            String name = URLDecoder.decode(enc, "UTF-8");
            File dir = filesDir(c);
            File f = new File(dir, new File(name).getName());
            if (!name.equals(f.getName()) || !f.getCanonicalPath().startsWith(dir.getCanonicalPath())
                    || !f.exists() || !f.isFile()) {
                byte[] e = "文件不存在".getBytes("UTF-8");
                os.write(("HTTP/1.1 404 Not Found\r\nContent-Type: text/plain; charset=utf-8\r\n"
                        + "Content-Length: " + e.length + "\r\nConnection: close\r\n\r\n").getBytes("UTF-8"));
                if (withBody) os.write(e);
                os.flush(); return;
            }
            String dl = URLEncoder.encode(f.getName(), "UTF-8").replace("+", "%20");
            String head = "HTTP/1.1 200 OK\r\nContent-Type: " + mime(f.getName()) + "\r\n"
                    + "Content-Length: " + f.length() + "\r\n"
                    + "Content-Disposition: attachment; filename*=UTF-8''" + dl + "\r\n"
                    + "Cache-Control: no-store\r\nConnection: close\r\n\r\n";
            os.write(head.getBytes("UTF-8"));
            if (withBody) {
                FileInputStream is = new FileInputStream(f);
                byte[] buf = new byte[8192]; int n;
                while ((n = is.read(buf)) > 0) os.write(buf, 0, n);
                is.close();
                appendLog(c, "下载 " + f.getName() + " · " + f.length() + " 字节");
            }
            os.flush();
        } catch (Throwable ignored) {}
    }
    private static String mime(String n) {
        String x = n.toLowerCase(Locale.US);
        if (x.endsWith(".png") || x.endsWith(".jpg") || x.endsWith(".jpeg")
                || x.endsWith(".gif") || x.endsWith(".webp")) return "image/" + (x.endsWith(".jpg") ? "jpeg" : x.substring(x.lastIndexOf('.') + 1));
        if (x.endsWith(".pdf")) return "application/pdf";
        if (x.endsWith(".txt") || x.endsWith(".log") || x.endsWith(".md")) return "text/plain; charset=utf-8";
        if (x.endsWith(".html") || x.endsWith(".htm")) return "text/html; charset=utf-8";
        if (x.endsWith(".zip") || x.endsWith(".apk") || x.endsWith(".rar") || x.endsWith(".7z"))
            return "application/octet-stream";
        return "application/octet-stream";
    }

    // ------------------------------------------------------------ 内容
    public static String loadHtml(Context c) {
        File f = customFile(c);
        if (f.exists() && f.length() > 0) {
            String s = readAll(f);
            if (s.trim().length() > 0) return s;
        }
        return templateHtml(c, template(c));
    }
    public static boolean saveHtml(Context c, String html) {
        if (html == null || html.trim().length() == 0) return false;
        try {
            FileOutputStream os = new FileOutputStream(customFile(c));
            os.write(html.getBytes("UTF-8")); os.close();
            appendLog(c, "网站内容已保存 · " + html.length() + " 字符（自定义优先于模板）");
            return true;
        } catch (Throwable t) { return false; }
    }
    public static void resetHtml(Context c) {
        if (customFile(c).exists()) customFile(c).delete();
        appendLog(c, "网站内容已恢复为当前模板 · " + templateLabel(c));
    }
    public static boolean hasCustom(Context c) {
        return customFile(c).exists() && customFile(c).length() > 0;
    }

    private static String shell(String css, String inner) {
        return "<!DOCTYPE html><html lang=\"zh-CN\"><head><meta charset=\"utf-8\">"
            + "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">"
            + "<title>{{TITLE}}</title><style>" + css + "</style></head><body>" + inner + "</body></html>";
    }
    private static String baseCss() {
        return "body{margin:0;background:#FDF3F5;color:#2E2429;font-family:system-ui,-apple-system,sans-serif;padding:22px;}"
            + ".card{background:#fff;border:1px solid #F0E1E6;border-radius:18px;padding:22px;max-width:660px;margin:0 auto;box-shadow:0 6px 20px rgba(184,101,124,.08);}"
            + "h1{color:#B8657C;font-size:21px;margin:0 0 12px;}p{font-size:14px;line-height:1.85;margin:8px 0;}"
            + ".k{color:#8E7D84;} .v{font-weight:600;} a{color:#B8657C;text-decoration:none;}"
            + ".row{display:flex;justify-content:space-between;border-bottom:1px solid #F7E6EB;padding:8px 0;gap:12px;}"
            + ".row:last-child{border-bottom:0;} .tag{display:inline-block;background:#FBE4EC;color:#B8657C;border-radius:999px;padding:3px 10px;font-size:12px;}"
            + ".foot{text-align:center;color:#B9A8AF;font-size:12px;margin-top:16px;}"
            + ".f{display:flex;align-items:center;gap:10px;border-bottom:1px solid #F7E6EB;padding:11px 0;}"
            + ".f:last-child{border-bottom:0;} .fn{flex:1;word-break:break-all;font-size:14px;}"
            + ".fs{color:#8E7D84;font-size:12px;} .dl{background:#B8657C;color:#fff;border-radius:999px;padding:7px 15px;font-size:13px;white-space:nowrap;}"
            + ".empty{color:#8E7D84;font-size:14px;padding:18px 0;text-align:center;}";
    }
    /** {{FILES}} 是下载模板专用占位：真实文件列表，访客只有下载链接。 */
    public static String fileRows(Context c) {
        File[] fs = files(c);
        if (fs.length == 0) return "<div class=\"empty\">机主还没有放入文件</div>";
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < fs.length; i++) {
            File f = fs[i];
            String enc;
            try { enc = URLEncoder.encode(f.getName(), "UTF-8").replace("+", "%20"); }
            catch (Throwable t) { enc = f.getName(); }
            b.append("<div class=\"f\"><span class=\"fn\">").append(escHtml(f.getName()))
             .append("</span><span class=\"fs\">").append(fileSize(f.length()))
             .append("</span><a class=\"dl\" href=\"/file/").append(enc)
             .append("\" download>下载</a></div>");
        }
        return b.toString();
    }

    public static String templateHtml(Context c, int t) {
        if (t == TPL_DOWNLOAD) {
            return shell(baseCss(),
                "<div class=\"card\"><h1>{{TITLE}}</h1>"
                + "<p><span class=\"tag\">只读下载</span> 文件由机主在本机放入，访客可以下载，不能上传或修改。</p>"
                + "{{FILES}}"
                + "<div class=\"row\"><span class=\"k\">访问次数</span><span class=\"v\">{{HITS}}</span></div>"
                + "<div class=\"row\"><span class=\"k\">绑定隧道</span><span class=\"v\">{{BOUND}}</span></div>"
                + "<div class=\"foot\">Powered by 启动器内置网站 · {{PORT}}</div></div>");
        }
        if (t == TPL_NOTICE) {
            return shell(baseCss(),
                "<div class=\"card\"><h1>{{TITLE}}</h1>"
                + "<p class=\"k\">发布于 {{TIME}} · 端口 {{PORT}}</p>"
                + "<p>这里是公告页模板。站点的文字由机主在「功能 → 编辑内容」里自行修改，"
                + "也可以上传自己的 HTML 页面。</p>"
                + "<div class=\"row\"><span class=\"k\">局域网</span><span class=\"v\">{{LAN}}</span></div>"
                + "<div class=\"row\"><span class=\"k\">绑定隧道</span><span class=\"v\">{{BOUND}}</span></div>"
                + "<div class=\"row\"><span class=\"k\">累计访问</span><span class=\"v\">{{HITS}}</span></div>"
                + "<div class=\"foot\">Powered by 启动器内置网站</div></div>");
        }
        if (t == TPL_COMMUNITY) {
            return shell(baseCss() + net.lyu323.chmlfrp.CommunityStore.css(),
                "<div class=\"card\"><h1>{{TITLE}} · 社区</h1>"
                + "<p><span class=\"tag\">社区留言板</span> 帖子由机主与访客共同书写，内容只保存在本机。</p>"
                + "<p><a href=\"/community\">进入完整社区（发帖 / 回复）</a></p>"
                + "{{POSTS}}"
                + "<div class=\"row\"><span class=\"k\">访问次数</span><span class=\"v\">{{HITS}}</span></div>"
                + "<div class=\"foot\">Powered by 启动器内置社区 · {{PORT}}</div></div>");
        }
        if (t == TPL_CARD) {
            return shell(baseCss(),
                "<div class=\"card\" style=\"text-align:center\"><h1>{{TITLE}}</h1>"
                + "<p class=\"k\">一张极简名片页</p>"
                + "<p>本机 http://127.0.0.1:{{PORT}}</p>"
                + "<p>{{LAN}}</p>"
                + "<p><a href=\"/__api/info\">查看站点状态 JSON</a></p>"
                + "<div class=\"row\"><span class=\"k\">绑定隧道</span><span class=\"v\">{{BOUND}}</span></div>"
                + "<div class=\"row\"><span class=\"k\">访问次数</span><span class=\"v\">{{HITS}}</span></div>"
                + "<div class=\"foot\">Powered by 启动器内置网站</div></div>");
        }
        return shell(baseCss(),
            "<div class=\"card\"><h1>{{TITLE}}</h1>"
            + "<p>这是启动器内置的本地网站，由前台服务提供，退到后台也能访问。</p>"
            + "<div class=\"row\"><span class=\"k\">监听端口</span><span class=\"v\">{{PORT}}</span></div>"
            + "<div class=\"row\"><span class=\"k\">访问次数</span><span class=\"v\">{{HITS}}</span></div>"
            + "<div class=\"row\"><span class=\"k\">最近访问</span><span class=\"v\">{{LASTPATH}} {{TIME}}</span></div>"
            + "<div class=\"row\"><span class=\"k\">本机地址</span><span class=\"v\">http://127.0.0.1:{{PORT}}</span></div>"
            + "<div class=\"row\"><span class=\"k\">局域网地址</span><span class=\"v\">{{LAN}}</span></div>"
            + "<div class=\"row\"><span class=\"k\">绑定隧道</span><span class=\"v\">{{BOUND}}</span></div>"
            + "<p style=\"margin-top:16px;\"><a href=\"/__api/info\">/__api/info（JSON 状态）</a></p>"
            + "</div>");
    }

    private static String render(Context c, String path) {
        Context x = c == null ? APP : c;
        String h = loadHtml(x);
        String lan = lanIp();
        return h.replace("{{TITLE}}", escHtml(title))
                .replace("{{PORT}}", String.valueOf(port))
                .replace("{{HITS}}", String.valueOf(hits))
                .replace("{{LASTPATH}}", escHtml(lastPath.length() > 0 ? lastPath : path))
                .replace("{{TIME}}", lastTime)
                .replace("{{LAN}}", escHtml(lan.length() > 0 ? "http://" + lan + ":" + port : "未连接局域网"))
                .replace("{{BOUND}}", escHtml(bound))
                .replace("{{FILES}}", x == null ? "" : fileRows(x))
                .replace("{{POSTS}}", x == null ? "" : net.lyu323.chmlfrp.CommunityStore.webRows(x))
                .replace("</body>", (x == null ? "" : net.lyu323.chmlfrp.CommunityStore.linkHtml(x)) + "</body>");
    }
    private static String lanLine(Context c) {
        String ip = lanIp();
        return ip.length() > 0 ? "http://" + ip + ":" + port : "未连接局域网";
    }
    public static String lanIp() {
        try {
            Enumeration<NetworkInterface> ns = NetworkInterface.getNetworkInterfaces();
            while (ns.hasMoreElements()) {
                NetworkInterface ni = ns.nextElement();
                Enumeration<InetAddress> as = ni.getInetAddresses();
                while (as.hasMoreElements()) {
                    InetAddress a = as.nextElement();
                    if (!a.isLoopbackAddress() && a instanceof Inet4Address)
                        return a.getHostAddress();
                }
            }
        } catch (Throwable ignored) {}
        return "";
    }

    private static String readAll(File f) {
        try {
            FileInputStream is = new FileInputStream(f);
            java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[4096]; int n;
            while ((n = is.read(buf)) > 0) bos.write(buf, 0, n);
            is.close();
            return new String(bos.toByteArray(), "UTF-8");
        } catch (Throwable t) { return ""; }
    }
    private static String escJson(String s) {
        return s == null ? "" : s.replace("\\", "\\\\").replace("\"", "\\\"")
                .replace("\n", " ").replace("\r", " ");
    }
    private static String escHtml(String s) {
        return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;")
                .replace(">", "&gt;").replace("\"", "&quot;");
    }
    private static void appendLog(Context c, String msg) {
        if (c == null) return;
        try {
            String ts = new SimpleDateFormat("yyyy/MM/dd HH:mm:ss", Locale.getDefault())
                    .format(new Date());
            FileOutputStream os = new FileOutputStream(
                    new File(c.getFilesDir(), "runtime.log"), true);
            os.write((ts + "  I  网站  " + msg + "\n").getBytes("UTF-8"));
            os.close();
        } catch (Throwable ignored) {}
    }
}
