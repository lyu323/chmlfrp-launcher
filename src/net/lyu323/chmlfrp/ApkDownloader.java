package net.lyu323.chmlfrp;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.util.zip.ZipFile;

/**
 * v4.0.9：「本地下载」——从 GitHub Release 资产直下到 App 私有目录。
 *
 * 【本轮修的两个真问题】
 *  ① 以前只有一根进度条，没有实时网速 / 已下大小 / 百分比 / 剩余时间。
 *     现在每 400ms 采样一次瞬时速度，回调 {@link Callback#stats(long, long)}，
 *     同时用 {@link Callback#state(String)} 播报「连接中 / 下载中 / 校验中 / 完成」。
 *  ② 以前下载完只 dismiss 弹窗，安装能不能拉起全看 ROM 心情。
 *     现在由调用方走 {@link ApkInstaller}，用 ACTION_INSTALL_PACKAGE + 未知来源授权引导。
 *
 * 安全边界（没变）：只接受 https 且 host 在 GitHub 资产白名单；重定向后再校验一次；
 * 文件名白名单防穿越；校验长度、ZIP 魔数与 AndroidManifest.xml 条目；
 * 不静默安装，是否安装由用户在系统界面确认。
 */
public final class ApkDownloader {
    private ApkDownloader() {}

    public static final String[] HOSTS = {
        "github.com",
        "objects.githubusercontent.com",
        "release-assets.githubusercontent.com",
        "github-releases.githubusercontent.com",
        "githubusercontent.com",
    };

    public static boolean hostAllowed(String host) {
        if (host == null) return false;
        String h = host.toLowerCase();
        for (String a : HOSTS)
            if (h.equals(a) || h.endsWith("." + a)) return true;
        return false;
    }

    public static boolean allowed(String url) {
        try {
            URI u = new URI(url);
            if (!"https".equalsIgnoreCase(u.getScheme())) return false;
            if (!hostAllowed(u.getHost())) return false;
            String p = u.getPath();
            return p != null && (p.contains("/releases/download/") || p.endsWith(".apk"));
        } catch (Exception e) { return false; }
    }

    public static boolean safeName(String n) {
        return n != null && n.matches("[A-Za-z0-9._-]+\\.apk") && !n.contains("..");
    }

    public static String fileName(String url) {
        try {
            String p = new URI(url).getPath();
            if (p == null) return null;
            String n = p.substring(p.lastIndexOf('/') + 1);
            return safeName(n) ? n : null;
        } catch (Exception e) { return null; }
    }

    /** 人类可读大小：调用方展示用。 */
    public static String size(long n) {
        if (n <= 0L) return "—";
        if (n >= 1048576L) return String.format(java.util.Locale.CHINA, "%.1f MB", n / 1048576.0);
        if (n >= 1024L) return String.format(java.util.Locale.CHINA, "%.0f KB", n / 1024.0);
        return n + " B";
    }

    /** 实时速度文字。 */
    public static String speed(long bps) {
        if (bps <= 0L) return "—";
        if (bps >= 1048576L) return String.format(java.util.Locale.CHINA, "%.1f MB/s", bps / 1048576.0);
        if (bps >= 1024L) return String.format(java.util.Locale.CHINA, "%.0f KB/s", bps / 1024.0);
        return bps + " B/s";
    }

    public static String eta(long sec) {
        if (sec < 0L) return "计算中";
        if (sec < 60L) return "约剩 " + sec + " 秒";
        return "约剩 " + (sec / 60L) + " 分 " + (sec % 60L) + " 秒";
    }

    public interface Callback {
        void progress(long done, long total);
        /** 每 ~400ms 一次：瞬时网速（字节/秒）与预计剩余秒数（-1 表示未知）。 */
        void stats(long speedBps, long etaSec);
        /** 阶段播报：连接中 / 下载中 / 校验中 / 完成，正在拉起安装… */
        void state(String s);
        void done(File file);
        void error(String msg);
    }

    public static void start(final Context c, final String url, final Callback cb) {
        if (!allowed(url)) { cb.error("下载地址不在 GitHub 资产白名单内"); return; }
        final String name = fileName(url);
        if (name == null) { cb.error("资产文件名不合法"); return; }
        final Handler h = new Handler(Looper.getMainLooper());
        state(h, cb, "正在连接 GitHub Release 资产…");
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    final File f = fetch(c, url, name, h, cb);
                    state(h, cb, "校验通过 · 正在拉起系统安装界面");
                    h.post(new Runnable() {
                        @Override public void run() { cb.done(f); }
                    });
                } catch (final Exception e) {
                    h.post(new Runnable() {
                        @Override public void run() { cb.error(friendly(e)); }
                    });
                }
            }
        }, "apk-download").start();
    }

    private static void state(Handler h, final Callback cb, final String s) {
        h.post(new Runnable() { @Override public void run() { cb.state(s); } });
    }

    private static File fetch(Context c, String url, String name, Handler h,
                              final Callback cb) throws Exception {
        HttpURLConnection conn = null;
        File dir = ApkProvider.dir(c);
        File part = new File(dir, name + ".part");
        File out = new File(dir, name);
        try {
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setConnectTimeout(12000);
            conn.setReadTimeout(20000);
            conn.setInstanceFollowRedirects(true);
            conn.setRequestProperty("Accept", "application/octet-stream");
            conn.setRequestProperty("User-Agent", "UnifiedLauncher/4.0.9");
            conn.connect();
            if (!hostAllowed(conn.getURL().getHost()))
                throw new Exception("重定向到了非 GitHub 地址");
            int code = conn.getResponseCode();
            if (code != 200) throw new Exception("HTTP " + code);
            long total = conn.getHeaderFieldLong("Content-Length", -1L);
            state(h, cb, "开始下载 · 总大小 " + (total > 0 ? size(total) : "未知（分块传输）"));
            InputStream in = conn.getInputStream();
            FileOutputStream fo = new FileOutputStream(part);
            byte[] buf = new byte[32768];
            long done = 0L, lastPost = 0L;
            long sampleAt = System.currentTimeMillis(), sampleBytes = 0L;
            int n;
            while ((n = in.read(buf)) > 0) {
                fo.write(buf, 0, n);
                done += n;
                long now = System.currentTimeMillis();
                // 每 400ms 采样一次真实瞬时速度，主线程回调节流刷新
                if (now - sampleAt >= 400L) {
                    long sp = (done - sampleBytes) * 1000L / Math.max(1L, now - sampleAt);
                    long et = (sp > 0L && total > done) ? (total - done) / sp : -1L;
                    final long fs = sp, fe = et;
                    h.post(new Runnable() {
                        @Override public void run() { cb.stats(fs, fe); }
                    });
                    sampleAt = now; sampleBytes = done;
                }
                if (done - lastPost > 262144L || done == total) {
                    lastPost = done;
                    final long d = done, tt = total;
                    h.post(new Runnable() {
                        @Override public void run() { cb.progress(d, tt); }
                    });
                }
            }
            fo.flush(); fo.close(); in.close();
            state(h, cb, "下载完成 · 正在校验 APK 完整性");
            if (done < 1024L * 1024L) throw new Exception("文件过小，可能不是 APK");
            java.io.RandomAccessFile raf = new java.io.RandomAccessFile(part, "r");
            byte[] head = new byte[2];
            int got = raf.read(head); raf.close();
            if (got != 2 || head[0] != 'P' || head[1] != 'K')
                throw new Exception("下载内容不是 APK（ZIP）");
            ZipFile zf = null;
            try {
                zf = new ZipFile(part);
                if (zf.getEntry("AndroidManifest.xml") == null)
                    throw new Exception("APK 缺少 AndroidManifest.xml，可能下载不完整");
            } finally { if (zf != null) try { zf.close(); } catch (Exception ignored) {} }
            if (out.exists() && !out.delete()) throw new Exception("无法覆盖旧文件");
            if (!part.renameTo(out)) throw new Exception("写入失败");
            return out;
        } finally {
            if (conn != null) try { conn.disconnect(); } catch (Exception ignored) {}
        }
    }

    private static String friendly(Exception e) {
        String m = String.valueOf(e);
        if (m.contains("UnknownHost") || m.contains("ENETUNREACH") || m.contains("Unable to resolve"))
            return "网络不可用，无法下载";
        if (m.contains("timed out") || m.contains("SocketTimeout"))
            return "下载超时，请重试或换网络";
        if (m.contains("非 GitHub") || m.contains("白名单") || m.contains("不合法"))
            return m;
        return "下载失败：" + m;
    }
}
