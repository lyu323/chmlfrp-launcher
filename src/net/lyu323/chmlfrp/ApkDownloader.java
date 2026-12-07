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
 * v4.1.0：GitHub Release 资产下载器（任务单例 + 多连接分块 + 断点续传）。
 *
 * 安全边界不变：https + GitHub 资产白名单（重定向后再校验）、文件名白名单、
 * ZIP 魔数 + AndroidManifest.xml 条目校验、不静默安装。
 */
public final class ApkDownloader {
    private ApkDownloader() {}

    public static final String[] HOSTS = {
        "github.com", "objects.githubusercontent.com",
        "release-assets.githubusercontent.com",
        "github-releases.githubusercontent.com", "githubusercontent.com",
    };
    private static final int SEGMENTS = 4;
    private static final long MIN_PARALLEL = 1024L * 1024L;
    private static final Object LOCK = new Object();
    private static final java.util.HashMap<String, Task> TASKS =
            new java.util.HashMap<String, Task>();

    public static boolean hostAllowed(String host) {
        if (host == null) return false;
        String h = host.toLowerCase();
        for (String a : HOSTS) if (h.equals(a) || h.endsWith("." + a)) return true;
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

    // ---------------------------------------------------------------- 单例任务
    private static final class Task {
        final Context app; final String url, name;
        final File dir, out; final Handler h;
        volatile Callback cb;
        volatile boolean running = false, cancelled = false, finished = false;
        volatile long total = -1L, done = 0L;
        volatile long speed = 0L, eta = -1L;
        volatile String state = "准备下载…";
        volatile long sampleAt = 0L, sampleBytes = 0L;
        File[] parts; long[] partDone; long[] starts, ends;
        Task(Context c, String u, String n, File o, Handler hh) {
            app = c.getApplicationContext(); url = u; name = n;
            dir = ApkProvider.dir(app); out = o; h = hh;
        }
    }

    /** 是否有正在跑的任务（弹窗重开时用来提示「已恢复进度」）。 */
    public static boolean isActive(String url) {
        synchronized (LOCK) {
            Task t = TASKS.get(url);
            return t != null && t.running && !t.finished;
        }
    }

    /** 已下载完成的文件是否存在且有效。 */
    public static File completedFile(Context c, String url) {
        String n = fileName(url);
        if (n == null) return null;
        File f = new File(ApkProvider.dir(c.getApplicationContext()), n);
        return (f.isFile() && valid(f)) ? f : null;
    }

    /**
     * v4.3.7：给通知栏读当前进度快照，不打断下载线程。
     * 返回 {done, total, speed, eta}；没有任务时 total/eta 为 -1。
     */
    public static long[] snapshot(String url) {
        synchronized (LOCK) {
            Task t = url == null ? null : TASKS.get(url);
            if (t == null) return new long[]{0L, -1L, 0L, -1L};
            return new long[]{t.done, t.total, t.speed, t.eta};
        }
    }

    /** 显式取消（保留分段，下次从断点续）。「关闭弹窗」不要调这个。 */
    public static void cancel(String url) {
        synchronized (LOCK) {
            Task t = TASKS.get(url);
            if (t != null) { t.cancelled = true; t.state = "已暂停 · 进度已保留"; }
        }
    }

    /** 清掉断点分段（用户主动要求「重新下载」时用）。 */
    public static void clearParts(Context c, String url) {
        String n = fileName(url);
        if (n == null) return;
        File d = ApkProvider.dir(c.getApplicationContext());
        new File(d, n + ".part").delete();
        for (int i = 0; i < SEGMENTS; i++) new File(d, n + ".p" + i).delete();
        synchronized (LOCK) { TASKS.remove(url); }
    }

    /**
     * 唯一入口。同一个 URL 只会有一个后台任务；重复调用只是换观察者并回放进度，
     * 所以「关掉弹窗再打开」不会重新下载。
     */
    public static void start(final Context c, final String url, final Callback cb) {
        if (!allowed(url)) { cb.error("下载地址不在 GitHub 资产白名单内"); return; }
        final String name = fileName(url);
        if (name == null) { cb.error("资产文件名不合法"); return; }
        final Handler h = new Handler(Looper.getMainLooper());
        Task t;
        synchronized (LOCK) {
            t = TASKS.get(url);
            if (t == null) {
                File out = new File(ApkProvider.dir(c.getApplicationContext()), name);
                if (out.isFile() && valid(out)) {
                    final File f = out;
                    h.post(new Runnable() { @Override public void run() {
                        cb.state("已是已下载文件，无需重新下载");
                        cb.progress(f.length(), f.length());
                        cb.stats(0L, 0L);
                        cb.done(f);
                    }});
                    return;
                }
                t = new Task(c, url, name, out, h);
                TASKS.put(url, t);
            }
            t.cb = cb;                       // 换观察者：新弹窗接管，旧弹窗不再更新
        }
        // 回放当前状态
        final Task ft = t;
        h.post(new Runnable() { @Override public void run() {
            cb.state(ft.state);
            cb.progress(ft.done, ft.total);
            cb.stats(ft.speed, ft.eta);
            if (ft.finished) cb.done(ft.out);
        }});
        if (t.finished) return;
        if (!t.running) {
            t.running = true; t.cancelled = false;
            new Thread(new Runnable() {
                @Override public void run() { runTask(ft); }
            }, "apk-download").start();
        }
    }

    private static void emit(final Task t, final int kind, final long a,
                             final long b, final String s, final File f) {
        t.h.post(new Runnable() {
            @Override public void run() {
                Callback cb = t.cb;
                if (cb == null) return;
                try {
                    if (kind == 0) cb.progress(a, b);
                    else if (kind == 1) cb.stats(a, b);
                    else if (kind == 2) cb.state(s);
                    else if (kind == 3) cb.done(f);
                    else if (kind == 4) cb.error(s);
                } catch (Throwable ignored) {}
            }
        });
    }

    private static void state(Task t, String s) { t.state = s; emit(t, 2, 0L, 0L, s, null); }

    private static void stats(Task t, long now) {
        if (now - t.sampleAt < 400L) return;
        long sp = (t.done - t.sampleBytes) * 1000L / Math.max(1L, now - t.sampleAt);
        long et = (sp > 0L && t.total > t.done) ? (t.total - t.done) / sp : -1L;
        t.speed = sp; t.eta = et;
        t.sampleAt = now; t.sampleBytes = t.done;
        emit(t, 1, sp, et, null, null);
        emit(t, 0, t.done, t.total, null, null);
    }

    // ---------------------------------------------------------------- 探测 / 调度
    private static void runTask(Task t) {
        try {
            state(t, "正在连接 GitHub Release 资产…");
            RangeInfo ri = probe(t);
            if (ri == null) throw new Exception("无法获取文件大小，请检查网络");
            t.total = ri.total;
            state(t, ri.supported && ri.total > MIN_PARALLEL
                    ? "⚡ 4 连接并发下载 · 总大小 " + size(ri.total)
                    : "开始下载 · 总大小 " + size(ri.total));

            File result;
            if (ri.supported && ri.total > MIN_PARALLEL) result = parallel(t, ri.total);
            else result = single(t, ri.total);

            if (t.cancelled) { state(t, "已暂停 · 进度已保留，回来点同一条即可续传"); return; }
            if (!valid(result)) {
                deleteParts(t);
                throw new Exception("下载内容校验失败（不是完整 APK），已清除坏断点");
            }
            state(t, "校验通过 · 正在拉起系统安装界面");
            t.done = result.length(); t.total = result.length();
            t.finished = true; t.running = false;
            emit(t, 0, t.done, t.total, null, null);
            emit(t, 3, 0L, 0L, null, result);
        } catch (final Exception e) {
            t.running = false;
            emit(t, 4, 0L, 0L, friendly(e), null);
        }
    }

    private static final class RangeInfo { long total; boolean supported; }

    private static RangeInfo probe(Task t) throws Exception {
        HttpURLConnection c = connect(t.url, "bytes=0-0");
        try {
            if (!hostAllowed(c.getURL().getHost())) throw new Exception("重定向到了非 GitHub 地址");
            int code = c.getResponseCode();
            if (code != 200 && code != 206) throw new Exception("HTTP " + code);
            String cr = c.getHeaderField("Content-Range");   // bytes 0-0/123456
            long len = c.getHeaderFieldLong("Content-Length", -1L);
            RangeInfo r = new RangeInfo();
            if (code == 206 && cr != null && cr.contains("/")) {
                try { r.total = Long.parseLong(cr.substring(cr.lastIndexOf('/') + 1).trim()); }
                catch (Exception ignored) { r.total = -1L; }
                r.supported = r.total > 0L;
            } else {
                r.total = len; r.supported = false;
            }
            if (r.total <= 0L) r.supported = false;
            return r.total > 0L ? r : null;
        } finally { try { c.disconnect(); } catch (Exception ignored) {} }
    }

    private static HttpURLConnection connect(String url, String range) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(12000); c.setReadTimeout(20000);
        c.setInstanceFollowRedirects(true);
        c.setRequestProperty("Accept", "application/octet-stream");
        c.setRequestProperty("User-Agent", "UnifiedLauncher/4.1.0");
        c.setRequestProperty("Accept-Encoding", "identity");
        if (range != null) c.setRequestProperty("Range", range);
        c.connect();
        return c;
    }

    // ---------------------------------------------------------------- 4 段并发
    private static File parallel(final Task t, long total) throws Exception {
        final long seg = (total + SEGMENTS - 1) / SEGMENTS;
        t.parts = new File[SEGMENTS];
        t.partDone = new long[SEGMENTS];
        t.starts = new long[SEGMENTS];
        t.ends = new long[SEGMENTS];
        long resumed = 0L;
        for (int i = 0; i < SEGMENTS; i++) {
            long st = i * seg, en = Math.min(total - 1, (i + 1) * seg - 1);
            t.starts[i] = st; t.ends[i] = en;
            t.parts[i] = new File(t.dir, t.name + ".p" + i);
            long have = t.parts[i].isFile() ? t.parts[i].length() : 0L;
            long want = en - st + 1L;
            if (have > want) { t.parts[i].delete(); have = 0L; }
            t.partDone[i] = have; resumed += have;
        }
        t.done = resumed; t.sampleBytes = resumed; t.sampleAt = System.currentTimeMillis();
        if (resumed > 0L) state(t, "↻ 从 " + size(resumed) + " 断点续传（4 连接）");

        final Thread[] ts = new Thread[SEGMENTS];
        final Throwable[] err = new Throwable[1];
        for (int i = 0; i < SEGMENTS; i++) {
            final int idx = i;
            ts[i] = new Thread(new Runnable() {
                @Override public void run() {
                    try { segment(t, idx); }
                    catch (Throwable e) { synchronized (err) { if (err[0] == null) err[0] = e; } }
                }
            }, "apk-seg-" + i);
            ts[i].start();
        }
        // 汇总进度 / 网速（后台线程，不阻塞 UI）
        boolean alive = true;
        while (alive) {
            alive = false;
            for (Thread x : ts) if (x.isAlive()) { alive = true; break; }
            stats(t, System.currentTimeMillis());
            if (alive) try { Thread.sleep(180); } catch (Throwable ignored) {}
            if (t.cancelled) break;
        }
        for (Thread x : ts) try { x.join(1500); } catch (Throwable ignored) {}
        if (t.cancelled) return t.out;
        if (err[0] != null) throw new Exception("分块下载失败：" + err[0]);
        for (int i = 0; i < SEGMENTS; i++) {
            long want = t.ends[i] - t.starts[i] + 1L;
            if (t.partDone[i] != want) throw new Exception("第 " + (i + 1) + " 段不完整，已保留断点");
        }
        state(t, "4 段全部完成 · 正在合并并校验");
        FileOutputStream fo = new FileOutputStream(t.out, false);
        for (int i = 0; i < SEGMENTS; i++) {
            java.io.FileInputStream in = new java.io.FileInputStream(t.parts[i]);
            byte[] b = new byte[65536]; int n;
            while ((n = in.read(b)) > 0) fo.write(b, 0, n);
            in.close();
        }
        fo.flush(); fo.close();
        deleteParts(t);
        return t.out;
    }

    private static void segment(final Task t, int idx) throws Exception {
        long have = t.partDone[idx];
        long want = t.ends[idx] - t.starts[idx] + 1L;
        if (have >= want) return;
        long from = t.starts[idx] + have;
        HttpURLConnection c = connect(t.url, "bytes=" + from + "-" + t.ends[idx]);
        InputStream in = null; FileOutputStream fo = null;
        try {
            if (!hostAllowed(c.getURL().getHost())) throw new Exception("重定向到了非 GitHub 地址");
            if (c.getResponseCode() != 206) throw new Exception("服务端不支持分块（HTTP " + c.getResponseCode() + "）");
            in = c.getInputStream();
            fo = new FileOutputStream(t.parts[idx], have > 0L);
            byte[] b = new byte[65536]; int n;
            while ((n = in.read(b)) > 0) {
                if (t.cancelled) break;
                fo.write(b, 0, n);
                synchronized (t) { t.partDone[idx] += n; t.done += n; }
            }
            fo.flush();
        } finally {
            if (fo != null) try { fo.close(); } catch (Exception ignored) {}
            if (in != null) try { in.close(); } catch (Exception ignored) {}
            try { c.disconnect(); } catch (Exception ignored) {}
        }
    }

    // ---------------------------------------------------------------- 单连接兜底 + 断点
    private static File single(final Task t, long total) throws Exception {
        File part = new File(t.dir, t.name + ".part");
        long resume = part.isFile() ? part.length() : 0L;
        if (resume > total) { part.delete(); resume = 0L; }
        HttpURLConnection c = connect(t.url, resume > 0L ? "bytes=" + resume + "-" : null);
        InputStream in = null; FileOutputStream fo = null;
        try {
            if (!hostAllowed(c.getURL().getHost())) throw new Exception("重定向到了非 GitHub 地址");
            int code = c.getResponseCode();
            if (code != 200 && code != 206) throw new Exception("HTTP " + code);
            boolean appending = (code == 206 && resume > 0L);
            if (!appending) resume = 0L;
            t.done = resume; t.sampleBytes = resume; t.sampleAt = System.currentTimeMillis();
            if (appending) state(t, "↻ 从 " + size(resume) + " 断点续传");
            in = c.getInputStream();
            fo = new FileOutputStream(part, appending);
            byte[] b = new byte[65536]; int n;
            while ((n = in.read(b)) > 0) {
                if (t.cancelled) break;
                fo.write(b, 0, n);
                t.done += n;
                stats(t, System.currentTimeMillis());
            }
            fo.flush();
        } finally {
            if (fo != null) try { fo.close(); } catch (Exception ignored) {}
            if (in != null) try { in.close(); } catch (Exception ignored) {}
            try { c.disconnect(); } catch (Exception ignored) {}
        }
        if (t.cancelled) return part;
        if (t.out.exists() && !t.out.delete()) throw new Exception("无法覆盖旧文件");
        if (!part.renameTo(t.out)) throw new Exception("写入失败");
        return t.out;
    }

    private static void deleteParts(Task t) {
        if (t.parts != null) for (File f : t.parts) if (f != null) f.delete();
        new File(t.dir, t.name + ".part").delete();
    }

    // ---------------------------------------------------------------- 校验
    private static boolean valid(File f) {
        if (f == null || !f.isFile() || f.length() < 1024L * 1024L) return false;
        java.io.RandomAccessFile raf = null; ZipFile z = null;
        try {
            raf = new java.io.RandomAccessFile(f, "r");
            byte[] head = new byte[2];
            if (raf.read(head) != 2 || head[0] != 'P' || head[1] != 'K') return false;
            raf.close(); raf = null;
            z = new ZipFile(f);
            return z.getEntry("AndroidManifest.xml") != null;
        } catch (Throwable e) { return false; }
        finally {
            if (raf != null) try { raf.close(); } catch (Exception ignored) {}
            if (z != null) try { z.close(); } catch (Exception ignored) {}
        }
    }

    private static String friendly(Exception e) {
        String m = String.valueOf(e);
        if (m.contains("UnknownHost") || m.contains("ENETUNREACH") || m.contains("Unable to resolve"))
            return "网络不可用（进度已保留，连上网点同一条即可续传）";
        if (m.contains("timed out") || m.contains("SocketTimeout"))
            return "下载超时（进度已保留，回来自动从断点续传）";
        if (m.contains("分块下载失败") || m.contains("段不完整"))
            return "分段未下完（已保留进度，重试会接着下，不用重头）";
        return "下载失败：" + m;
    }
}
