package net.lyu323.chmlfrp;

import android.content.Context;
import android.net.wifi.WifiManager;
import android.os.PowerManager;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Enumeration;
import java.util.Locale;

/**
 * 第十五步：内置网站放到前台服务进程里跑。
 * Activity 退到后台后 ServerSocket 仍由前台服务持有，配合 WakeLock / WifiLock
 * 避免 Doze 冻结 CPU 与 Wi-Fi 休眠；进程被系统回收后 START_STICKY 重启可恢复。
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

    public static boolean isRunning() { return running && sock != null; }
    public static int port() { return port; }
    public static int hits() { return hits; }
    public static String lastPath() { return lastPath; }
    public static String lastTime() { return lastTime; }
    public static String title() { return title; }
    public static String bound() { return bound; }

    public static File customFile(Context c) {
        return new File(c.getFilesDir(), "web_custom.html");
    }
    private static File stateFile(Context c) {
        return new File(c.getFilesDir(), "web_state");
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
            appendLog(c, "已启动内置网站（前台服务） · 端口 " + p
                    + " · 标题 " + title + " · 本机 http://127.0.0.1:" + p
                    + " · 局域网 " + lanLine(c) + " · 绑定 " + bound
                    + " · 内容 " + (customFile(c).exists() ? "自定义" : "内置默认"));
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

    /** START_STICKY 重启（intent == null）时按落盘状态恢复。 */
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
            String s = readAll(stateFile(c));
            String[] a = s.split("\n");
            if (a.length < 4) return null;
            return a;
        } catch (Throwable t) { return null; }
    }

    private static void acquire(Context c) {
        // Manifest 未声明 WAKE_LOCK 时 newWakeLock 会抛 SecurityException，
        // 前台服务本身已能豁免 Doze，这里拿得到就拿、拿不到不影响主流程。
        try {
            PowerManager pm = (PowerManager) c.getSystemService(Context.POWER_SERVICE);
            wake = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "BuiltinWeb:server");
            wake.setReferenceCounted(false);
            wake.acquire();
        } catch (Throwable ignored) {}
        try {
            WifiManager wm = (WifiManager) c.getApplicationContext()
                    .getSystemService(Context.WIFI_SERVICE);
            wifi = wm.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "BuiltinWeb:wifi");
            wifi.setReferenceCounted(false);
            wifi.acquire();
        } catch (Throwable ignored) {}
    }
    private static void release() {
        try { if (wake != null && wake.isHeld()) wake.release(); } catch (Throwable ignored) {}
        try { if (wifi != null && wifi.isHeld()) wifi.release(); } catch (Throwable ignored) {}
        wake = null; wifi = null;
    }

    // ------------------------------------------------------------ HTTP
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
        try {
            so.setSoTimeout(4000);
            BufferedReader r = new BufferedReader(
                    new InputStreamReader(so.getInputStream(), "UTF-8"));
            String line = r.readLine();
            String path = "/";
            if (line != null && line.length() > 0) {
                String[] parts = line.split(" ");
                if (parts.length > 1) path = parts[1];
            }
            String hh;
            while ((hh = r.readLine()) != null && hh.length() > 0) {}
            hits++;
            lastPath = path;
            lastTime = new SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(new Date());
            String from = so.getInetAddress() == null ? "?" : so.getInetAddress().getHostAddress();

            String ctype, body;
            if (path.startsWith("/__api/info")) {
                ctype = "application/json; charset=utf-8";
                body = "{\"port\":" + port + ",\"hits\":" + hits
                     + ",\"title\":\"" + escJson(title) + "\",\"bound\":\""
                     + escJson(bound) + "\",\"custom\":" + (APP != null && customFile(APP).exists())
                     + ",\"foreground\":true}";
            } else if (path.endsWith(".ico") || path.endsWith(".png")) {
                ctype = "image/x-icon";
                body = "";
            } else {
                ctype = "text/html; charset=utf-8";
                body = render(cForLog, path);
            }
            byte[] data = body.getBytes("UTF-8");
            OutputStream os = so.getOutputStream();
            os.write(("HTTP/1.1 200 OK\r\nContent-Type: " + ctype
                    + "\r\nContent-Length: " + data.length
                    + "\r\nConnection: close\r\nCache-Control: no-store\r\n\r\n").getBytes("UTF-8"));
            os.write(data); os.flush();
            appendLog(cForLog, "访问 " + path + " · 第 " + hits + " 次 · 来自 " + from
                    + " · 端口 " + port);
        } catch (Throwable ignored) {
        } finally { try { so.close(); } catch (Throwable ignored) {} }
    }

    // handle() 需要一个 Context 才能读自定义 HTML / 写日志；用启动时的弱引用保存。
    private static volatile Context APP;
    private static volatile Context cForLog;
    public static void attach(Context c) { APP = c.getApplicationContext(); cForLog = APP; }

    // ------------------------------------------------------------ 内容：可编辑 / 可上传
    public static String loadHtml(Context c) {
        File f = customFile(c);
        if (f.exists() && f.length() > 0) {
            String s = readAll(f);
            if (s.trim().length() > 0) return s;
        }
        return defaultHtml();
    }
    public static boolean saveHtml(Context c, String html) {
        if (html == null || html.trim().length() == 0) return false;
        try {
            FileOutputStream os = new FileOutputStream(customFile(c));
            os.write(html.getBytes("UTF-8")); os.close();
            appendLog(c, "网站内容已保存 · " + html.length() + " 字符");
            return true;
        } catch (Throwable t) { return false; }
    }
    public static void resetHtml(Context c) {
        if (customFile(c).exists()) customFile(c).delete();
        appendLog(c, "网站内容已恢复为内置默认页");
    }
    public static boolean hasCustom(Context c) {
        return customFile(c).exists() && customFile(c).length() > 0;
    }

    /** 内置默认页；{{占位符}} 在每次请求时替换成真值，用户上传的页面也能用这些占位符。 */
    public static String defaultHtml() {
        return "<!DOCTYPE html><html lang=\"zh-CN\"><head><meta charset=\"utf-8\">"
            + "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">"
            + "<title>{{TITLE}}</title><style>"
            + "body{margin:0;background:#FDF3F5;color:#2E2429;font-family:system-ui,sans-serif;padding:26px;}"
            + ".card{background:#fff;border:1px solid #F0E1E6;border-radius:18px;padding:22px;max-width:600px;margin:0 auto;box-shadow:0 6px 20px rgba(184,101,124,.08);}"
            + "h1{color:#B8657C;font-size:22px;margin:0 0 12px;}p{font-size:14px;line-height:1.85;margin:8px 0;}"
            + ".k{color:#8E7D84;} .v{font-weight:600;} a{color:#B8657C;}"
            + ".row{display:flex;justify-content:space-between;border-bottom:1px solid #F7E6EB;padding:8px 0;}"
            + ".row:last-child{border-bottom:0;}"
            + "</style></head><body><div class=\"card\">"
            + "<h1>{{TITLE}}</h1>"
            + "<p>这是启动器内置的本地网站，由前台服务提供，退到后台也能访问。</p>"
            + "<div class=\"row\"><span class=\"k\">监听端口</span><span class=\"v\">{{PORT}}</span></div>"
            + "<div class=\"row\"><span class=\"k\">访问次数</span><span class=\"v\">{{HITS}}</span></div>"
            + "<div class=\"row\"><span class=\"k\">最近访问</span><span class=\"v\">{{LASTPATH}} {{TIME}}</span></div>"
            + "<div class=\"row\"><span class=\"k\">本机地址</span><span class=\"v\">http://127.0.0.1:{{PORT}}</span></div>"
            + "<div class=\"row\"><span class=\"k\">局域网地址</span><span class=\"v\">{{LAN}}</span></div>"
            + "<div class=\"row\"><span class=\"k\">绑定隧道</span><span class=\"v\">{{BOUND}}</span></div>"
            + "<p style=\"margin-top:16px;\"><a href=\"/__api/info\">/__api/info（JSON 状态）</a></p>"
            + "</div></body></html>";
    }

    private static String render(Context c, String path) {
        String h = loadHtml(c == null ? APP : c);
        String lan = lanIp();
        return h.replace("{{TITLE}}", escHtml(title))
                .replace("{{PORT}}", String.valueOf(port))
                .replace("{{HITS}}", String.valueOf(hits))
                .replace("{{LASTPATH}}", escHtml(lastPath.length() > 0 ? lastPath : path))
                .replace("{{TIME}}", lastTime)
                .replace("{{LAN}}", escHtml(lan.length() > 0 ? "http://" + lan + ":" + port : "未连接局域网"))
                .replace("{{BOUND}}", escHtml(bound));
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
