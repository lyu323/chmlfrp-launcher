package net.lyu323.chmlfrp;

/*
 * DownloadNotify · v4.3.7 通知栏下载控制器
 * ============================================================================
 * 给新手的一句话：以前下载进度只在弹窗里，关掉 App 就啥也看不见；现在下载
 * 会在**通知栏**常驻一条，显示百分比 / 已下大小 / 总大小 / 实时网速 / 预计剩余，
 * 下面还有三个按钮：暂停、继续、取消。哪怕把 App 退到后台，进度照样更新。
 *
 * 为什么要有这个类（而不是直接在 Activity 里发通知）：
 *   Activity 随时可能被销毁，通知上的「继续」按钮却必须还能把下载线程拉起来。
 *   所以这里持有一个**进程内唯一的观察者** INTERNAL，它既更新通知，也把事件
 *   转发给当前打开的弹窗（mirror）。弹窗关闭只是摘掉 mirror，下载与通知不受影响。
 *
 * 配套：
 *   · ApkDownloader.snapshot(url) —— 不打断任务读当前进度
 *   · AndroidManifest 里注册 DownloadNotify$Receiver —— 接通知按钮
 *   · POST_NOTIFICATIONS 权限原先就有，Android 13+ 首次下载会引导授权
 *
 * 5 个 APK 各一份同款文件，只有 package 与 net.lyu323.chmlfrp.ApkDownloader / net.lyu323.chmlfrp.ApkProvider 不同。
 */

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import java.io.File;

public final class DownloadNotify {
    private DownloadNotify() {}

    private static final String CH = "apk_download";
    private static final int ID = 9101;
    private static final String PFX = "net.lyu323.chmlfrp.DLN.";
    public static final String ACT_PAUSE  = PFX + "PAUSE";
    public static final String ACT_RESUME = PFX + "RESUME";
    public static final String ACT_CANCEL = PFX + "CANCEL";
    private static final String EX_URL   = "dln_url";
    private static final String EX_TITLE = "dln_title";

    /** 当前打开的下载弹窗（可空）。关闭弹窗只是摘掉它，下载与通知继续。 */
    private static volatile net.lyu323.chmlfrp.ApkDownloader.Callback mirror = null;
    private static volatile String curUrl = null;
    private static volatile String curTitle = "下载更新包";

    public static void attach(net.lyu323.chmlfrp.ApkDownloader.Callback cb, String url, String title) {
        mirror = cb; curUrl = url; curTitle = title == null ? "下载更新包" : title;
    }
    public static void detach(net.lyu323.chmlfrp.ApkDownloader.Callback cb) {
        if (mirror == cb) mirror = null;
    }

    /** 唯一观察者：更新通知 + 转发给弹窗。Receiver 点「继续」时也复用它。 */
    private static final net.lyu323.chmlfrp.ApkDownloader.Callback INTERNAL = new net.lyu323.chmlfrp.ApkDownloader.Callback() {
        @Override public void progress(long d, long t) {
            net.lyu323.chmlfrp.ApkDownloader.Callback m = mirror;
            if (m != null) try { m.progress(d, t); } catch (Throwable ignored) {}
            long[] s = net.lyu323.chmlfrp.ApkDownloader.snapshot(curUrl);
            DownloadNotify.progress(ctxOrNull(), curUrl, curTitle, d, t, s[2], s[3], false);
        }
        @Override public void stats(long sp, long et) {
            net.lyu323.chmlfrp.ApkDownloader.Callback m = mirror;
            if (m != null) try { m.stats(sp, et); } catch (Throwable ignored) {}
            long[] s = net.lyu323.chmlfrp.ApkDownloader.snapshot(curUrl);
            DownloadNotify.progress(ctxOrNull(), curUrl, curTitle, s[0], s[1], sp, et, false);
        }
        @Override public void state(String st) {
            net.lyu323.chmlfrp.ApkDownloader.Callback m = mirror;
            if (m != null) try { m.state(st); } catch (Throwable ignored) {}
        }
        @Override public void done(File f) {
            net.lyu323.chmlfrp.ApkDownloader.Callback m = mirror;
            if (m != null) try { m.done(f); } catch (Throwable ignored) {}
            DownloadNotify.done(ctxOrNull(), curUrl, curTitle, f);
        }
        @Override public void error(String msg) {
            net.lyu323.chmlfrp.ApkDownloader.Callback m = mirror;
            if (m != null) try { m.error(msg); } catch (Throwable ignored) {}
            DownloadNotify.error(ctxOrNull(), curUrl, curTitle, msg);
        }
    };

    /** Application Context：Activity 销毁后通知仍能续传。 */
    private static Context APP;
    public static void init(Context c) { if (c != null && APP == null) APP = c.getApplicationContext(); }
    private static Context ctxOrNull() { return APP; }
    private static Context ctx(Context c) {
        if (c != null) { init(c); return APP; }
        return APP;
    }

    /**
     * Android 13+ 需要运行时授权 POST_NOTIFICATIONS。有 Activity 时顺手申请一次，
     * 不阻断下载；没授权 notificationManager.notify 会被系统忽略但不会崩。
     */
    public static void ensurePermission(android.app.Activity a) {
        if (a == null || Build.VERSION.SDK_INT < 33) return;
        try {
            if (a.checkSelfPermission("android.permission.POST_NOTIFICATIONS")
                    != PackageManager.PERMISSION_GRANTED) {
                a.requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 9101);
            }
        } catch (Throwable ignored) {}
    }

    /** 开始（或接管）下载。同一个 URL 幂等，关弹窗再开不会重新下。 */
    public static void start(Context c, String url, String title, net.lyu323.chmlfrp.ApkDownloader.Callback cb) {
        init(c); attach(cb, url, title); ensurePermission(
                c instanceof android.app.Activity ? (android.app.Activity) c : null);
        channel(ctx(c));
        net.lyu323.chmlfrp.ApkDownloader.start(ctx(c), url, INTERNAL);
        long[] s = net.lyu323.chmlfrp.ApkDownloader.snapshot(url);
        progress(ctx(c), url, curTitle, s[0], s[1], s[2], s[3], false);
    }

    /** 暂停：保留 .part 分段，通知变成「已暂停」。 */
    public static void pause(Context c, String url, String title) {
        if (c == null) c = ctxOrNull();
        if (c == null) return;
        init(c);
        net.lyu323.chmlfrp.ApkDownloader.cancel(url);
        long[] s = net.lyu323.chmlfrp.ApkDownloader.snapshot(url);
        progress(ctx(c), url, title, s[0], s[1], 0L, -1L, true);
        net.lyu323.chmlfrp.ApkDownloader.Callback m = mirror;
        if (m != null) try { m.state("已暂停 · 进度已保留"); } catch (Throwable ignored) {}
    }

    /** 继续：从断点续，不重新下载。通知按钮与弹窗按钮都走这里。 */
    public static void resume(Context c, String url, String title) {
        if (c == null) c = ctxOrNull();
        if (c == null) return;
        init(c); curUrl = url; curTitle = title == null ? curTitle : title;
        channel(ctx(c));
        net.lyu323.chmlfrp.ApkDownloader.start(ctx(c), url, INTERNAL);
        long[] s = net.lyu323.chmlfrp.ApkDownloader.snapshot(url);
        progress(ctx(c), url, curTitle, s[0], s[1], s[2], s[3], false);
    }

    /** 取消：暂停并清掉这条通知（分段保留，下次仍可续）。 */
    public static void cancel(Context c, String url) {
        if (c == null) c = ctxOrNull();
        if (c == null) return;
        init(c); net.lyu323.chmlfrp.ApkDownloader.cancel(url); dismiss(ctx(c));
    }

    public static void dismiss(Context c) {
        try { nm(ctx(c)).cancel(ID); } catch (Throwable ignored) {}
    }

    /** 通知栏主体：百分比 + 大小 + 实时网速 + 预计剩余 + 进度条。 */
    public static void progress(Context c, String url, String title,
                                long done, long total, long speed, long eta,
                                boolean paused) {
        if (c == null) c = ctxOrNull();
        if (c == null) return;
        init(c);
        int pct = total > 0 ? (int) (done * 100L / total) : 0;
        if (pct > 100) pct = 100;
        StringBuilder line = new StringBuilder();
        line.append(pct).append("%  ·  ").append(net.lyu323.chmlfrp.ApkDownloader.size(done));
        if (total > 0) line.append(" / ").append(net.lyu323.chmlfrp.ApkDownloader.size(total));
        if (!paused && speed > 0) line.append("  ·  ⚡ ").append(net.lyu323.chmlfrp.ApkDownloader.speed(speed));
        if (!paused && eta >= 0 && total > 0) line.append("  ·  ").append(net.lyu323.chmlfrp.ApkDownloader.eta(eta));
        if (paused) line.append("  ·  ⏸ 已暂停（点继续从断点续）");

        Notification.Builder b = builder(c, title == null ? "下载更新包" : title);
        b.setContentText(line.toString());
        b.setProgress(100, pct, total <= 0);
        b.setOngoing(!paused);
        b.setOnlyAlertOnce(true);
        b.setStyle(new Notification.BigTextStyle().bigText(
                line + "\n文件：" + safeName(url)));
        b.addAction(action(c, url, title, ACT_PAUSE,
                android.R.drawable.ic_media_pause, "暂停"));
        b.addAction(action(c, url, title, ACT_RESUME,
                android.R.drawable.ic_media_play, "继续"));
        b.addAction(action(c, url, title, ACT_CANCEL,
                android.R.drawable.ic_menu_close_clear_cancel, "取消"));
        try { nm(ctx(c)).notify(ID, b.build()); } catch (Throwable ignored) {}
    }

    /** 下载完成：通知变成「点此安装」，直接拉起系统安装界面。 */
    public static void done(Context c, String url, String title, File f) {
        if (c == null) c = ctxOrNull();
        if (c == null) return;
        init(c);
        Notification.Builder b = builder(c, title == null ? "下载完成" : title);
        b.setContentText("✅ 下载完成 " + net.lyu323.chmlfrp.ApkDownloader.size(f.length()) + " · 点此安装");
        b.setOngoing(false);
        b.setAutoCancel(true);
        b.setProgress(0, 0, false);
        try {
            Intent i = new Intent(Intent.ACTION_INSTALL_PACKAGE);
            i.setData(net.lyu323.chmlfrp.ApkProvider.uri(ctx(c), f.getName()));
            i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION);
            i.putExtra(Intent.EXTRA_NOT_UNKNOWN_SOURCE, true);
            int fl = PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= 23) fl |= PendingIntent.FLAG_IMMUTABLE;
            b.setContentIntent(PendingIntent.getActivity(ctx(c), 4, i, fl));
        } catch (Throwable ignored) {}
        try { nm(ctx(c)).notify(ID, b.build()); } catch (Throwable ignored) {}
    }

    public static void error(Context c, String url, String title, String msg) {
        if (c == null) c = ctxOrNull();
        if (c == null) return;
        init(c);
        Notification.Builder b = builder(c, (title == null ? "下载" : title) + " · 未完成");
        b.setContentText("❌ " + msg + "（进度已保留，点继续可续传）");
        b.setOngoing(false);
        b.setProgress(0, 0, false);
        b.addAction(action(c, url, title, ACT_RESUME,
                android.R.drawable.ic_media_play, "继续"));
        b.addAction(action(c, url, title, ACT_CANCEL,
                android.R.drawable.ic_menu_close_clear_cancel, "取消"));
        try { nm(ctx(c)).notify(ID, b.build()); } catch (Throwable ignored) {}
    }

    // ---------------------------------------------------------------- 内部
    private static NotificationManager nm(Context c) {
        return (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
    }
    private static void channel(Context c) {
        if (Build.VERSION.SDK_INT < 26) return;
        try {
            NotificationManager m = nm(c);
            if (m.getNotificationChannel(CH) != null) return;
            NotificationChannel ch = new NotificationChannel(CH, "APK 下载进度",
                    NotificationManager.IMPORTANCE_LOW);
            ch.setDescription("显示下载百分比、实时网速、预计剩余，可暂停 / 继续 / 取消");
            ch.setSound(null, null);
            ch.enableVibration(false);
            m.createNotificationChannel(ch);
        } catch (Throwable ignored) {}
    }
    private static Notification.Builder builder(Context c, String title) {
        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(ctx(c), CH)
                : new Notification.Builder(ctx(c));
        b.setSmallIcon(android.R.drawable.stat_sys_download);
        b.setContentTitle(title);
        b.setWhen(System.currentTimeMillis());
        b.setOnlyAlertOnce(true);
        return b;
    }
    private static Notification.Action action(Context c, String url, String title,
                                              String act, int icon, String label) {
        Intent i = new Intent(act).setPackage(ctx(c).getPackageName());
        i.putExtra(EX_URL, url); i.putExtra(EX_TITLE, title);
        int fl = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) fl |= PendingIntent.FLAG_IMMUTABLE;
        int req = act.hashCode() & 0x7fffffff;
        PendingIntent pi = PendingIntent.getBroadcast(ctx(c), req, i, fl);
        return new Notification.Action.Builder(icon, label, pi).build();
    }
    private static String safeName(String url) {
        if (url == null) return "update.apk";
        int p = url.lastIndexOf('/');
        return p >= 0 ? url.substring(p + 1) : url;
    }

    /** 通知按钮的接收器：在 AndroidManifest 注册，exported=false。 */
    public static final class Receiver extends BroadcastReceiver {
        @Override public void onReceive(Context c, Intent in) {
            if (in == null || in.getAction() == null) return;
            init(c);
            String a = in.getAction();
            String url = in.getStringExtra(EX_URL);
            String title = in.getStringExtra(EX_TITLE);
            if (url == null) return;
            if (ACT_PAUSE.equals(a)) pause(c, url, title);
            else if (ACT_RESUME.equals(a)) resume(c, url, title);
            else if (ACT_CANCEL.equals(a)) cancel(c, url);
        }
    }
}
