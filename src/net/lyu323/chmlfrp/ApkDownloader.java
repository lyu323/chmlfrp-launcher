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
 * v4.0.10：「本地下载」——GitHub Release 资产直下到 App 私有目录。
 *
 * v4.0.9 已修：实时网速 / 阶段播报 / ZipFile 完整性校验 / 交给 ApkInstaller 拉起安装。
 * v4.0.10 新增：**断点续传**。网络断了、切 Wi-Fi、手动关掉再回来，
 * 已下载的 .part 不会丢，重试时带 Range 头从断点继续，不用重头下 40MB。
 *
 * 安全边界不变：https + GitHub 资产白名单（重定向后再校验）、文件名白名单、
 * PK 魔数 + AndroidManifest.xml 条目校验、不静默安装。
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

    public static String size(long n) {
        if (n <= 0L) return "—";
        if (n >= 1048576L) return String.format(java.util.Locale.CHINA, "%.1f MB", n / 1048576.0);
        if (n >= 1024L) return String.format(java.util.Locale.CHINA, "%.0f KB", n / 1024.0);
        return n + " B";
    }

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
        void stats(long speedBps, long etaSec);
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
            // ---- v4.0.10 断点续传：有 .part 就带 Range 从断点继续 ----
            long resume = part.isFile() ? part.length() : 0L;
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setConnectTimeout(12000);
            conn.setReadTimeout(20000);
            conn.setInstanceFollowRedirects(true);
            conn.setRequestProperty("Accept", "application/octet-stream");
            conn.setRequestProperty("User-Agent", "UnifiedLauncher/4.0.10");
            if (resume > 0L) conn.setRequestProperty("Range", "bytes=" + resume + "-");
            conn.connect();
            if (!hostAllowed(conn.getURL().getHost()))
                throw new Exception("重定向到了非 GitHub 地址");
            int code = conn.getResponseCode();
            if (code != 200 && code != 206) throw new Exception("HTTP " + code);
            // 206 = 服务端接受续传；返回 200 说明不支持 Range，老老实实重头下
            boolean appending = (code == 206 && resume > 0L);
            if (!appending) resume = 0L;
            long left = conn.getHeaderFieldLong("Content-Length", -1L);
            final long total = appending ? (left > 0 ? resume + left : -1L) : left;
            if (appending)
                state(h, cb, "↻ 从 " + size(resume) + " 断点续传（不用重头下）");
            else
                state(h, cb, "开始下载 · 总大小 " + (total > 0 ? size(total) : "未知（分块传输）"));

            InputStream in = conn.getInputStream();
            FileOutputStream fo = new FileOutputStream(part, appending);
            byte[] buf = new byte[32768];
            long done = resume, lastPost = 0L;
            long sampleAt = System.currentTimeMillis(), sampleBytes = done;
            int n;
            while ((n = in.read(buf)) > 0) {
                fo.write(buf, 0, n);
                done += n;
                long now = System.currentTimeMillis();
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
            if (done < 1024L * 1024L) {
                part.delete();   // 坏文件不能留着，否则下次会一直从坏断点续传
                throw new Exception("文件过小，可能不是 APK");
            }
            java.io.RandomAccessFile raf = new java.io.RandomAccessFile(part, "r");
            byte[] head = new byte[2];
            int got = raf.read(head); raf.close();
            if (got != 2 || head[0] != 'P' || head[1] != 'K') {
                part.delete();
                throw new Exception("下载内容不是 APK（ZIP）");
            }
            ZipFile zf = null;
            try {
                zf = new ZipFile(part);
                if (zf.getEntry("AndroidManifest.xml") == null) {
                    part.delete();
                    throw new Exception("APK 缺少 AndroidManifest.xml，可能下载不完整");
                }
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
            return "网络不可用，无法下载（已保留进度，连上网可续传）";
        if (m.contains("timed out") || m.contains("SocketTimeout"))
            return "下载超时（已保留进度，重试会从断点继续）";
        if (m.contains("非 GitHub") || m.contains("白名单") || m.contains("不合法"))
            return m;
        return "下载失败：" + m;
    }
}
