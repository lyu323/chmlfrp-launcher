package net.lyu323.chmlfrp;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.os.Build;
import android.os.IBinder;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * 前台服务：执行 APK 内 lib/&lt;abi&gt;/libfrpc.so。
 *
 * v2.1 关键修复：
 * 1. 不再传 --strict-config —— 真机上的 ChmlFrp-0.51.2_240715 不认这个 flag，
 *    旧版每次启动都立刻 Error: unknown flag 退出，守护又疯狂重连。
 * 2. 守护改成「单个线程循环 + 代次 epoch」，不再递归发 Intent，
 *    修掉日志里第 5/6 次又跳回第 1 次、超上限还重连的计数混乱。
 * 3. 参数/配置错误判定为 fatal，立刻停止重连并给出诊断。
 */
public class FrpService extends Service {
    public static final String ACTION_START = "net.lyu323.chmlfrp.START";
    public static final String ACTION_STOP = "net.lyu323.chmlfrp.STOP";
    public static final String ACTION_NETWORK = "net.lyu323.chmlfrp.NETWORK";
    public static final String ACTION_REFRESH = "net.lyu323.chmlfrp.REFRESH_NOTIFY";
    public static final String ACTION_EVENT = "net.lyu323.chmlfrp.NOTIFY_EVENT";
    public static final String EXTRA_EVENT_TEXT = "eventText";
    public static final String EXTRA_EVENT_TITLE = "eventTitle";
    public static final String KERNEL_NAME = "libfrpc.so";
    public static final String EXTRA_MODE = "mode";          // config | official
    public static final String EXTRA_FORCE_RESTART = "forceRestart";
    public static final String EXTRA_UTOKEN = "utoken";
    public static final String EXTRA_PID = "pid";
    /** 第十五步：内置网站的常驻前台服务动作（复用已声明组件，不加 Manifest 组件）。 */
    public static final String ACTION_WEB_START = "WEB_START";
    public static final String ACTION_WEB_STOP = "WEB_STOP";
    public static final String ACTION_WEB_RELOAD = "WEB_RELOAD";

    /** 第十四步：不同节点的隧道各一份官方配置，服务内并行多个 frpc 进程。 */
    public static final String EXTRA_EXTRA_CONFIGS = "extraConfigs";
    private static final java.util.List<String> extraCfgPaths =
            java.util.Collections.synchronizedList(new java.util.ArrayList<String>());
    private static final java.util.List<Process> extraProcs =
            java.util.Collections.synchronizedList(new java.util.ArrayList<Process>());
    private static volatile long extraEpoch = 0;


    static final String PREFS = "chmlfrp";
    static final int DEFAULT_MAX_RESTART = 3;

    static volatile Process proc;
    static volatile boolean running = false;      // 进程正在跑
    static volatile boolean waiting = false;      // 守护等待重连中
    static volatile boolean userStopped = false;
    static volatile long startedAt = 0;
    static volatile long epoch = 0;
    static volatile boolean starting = false;      // v3.0：启动中，防网络广播重复拉起
    static volatile long lastNetReconnectAt = 0L;  // v3.0：网络恢复去抖
    static volatile Thread worker;
    static volatile String lastFatal = "";
    /** 第十七步：守护本次启动时刻 / 重连进度 / 最后一次失败原因（供 UI 与通知读）。 */
    static volatile long guardStartedAt = 0;
    static volatile int reconnectAttempt = 0;
    static volatile int reconnectMax = 3;
    static volatile String lastError = "";
    static volatile boolean officialFailed = false;

    private BroadcastReceiver netReceiver;

    @Override public void onCreate() {
        super.onCreate();
        netReceiver = new BroadcastReceiver() {
            @Override public void onReceive(Context c, Intent i) {
                if (!ConnectivityManager.CONNECTIVITY_ACTION.equals(i.getAction())) return;
                // v3.0：进程对象还在（正在收尾）或正在启动时，一律不重连。
                // 旧版这里只看 running/waiting，导致「网络恢复 → 拉起 → 已在运行中忽略
                // → 旧进程 SIGTERM(143) → 再拉起」的反复自杀循环。
                if (!prefs(c).getBoolean("watchdog", true) || !want(c)
                        || userStopped || running || waiting || starting
                        || proc != null) return;
                long now = System.currentTimeMillis();
                if (now - lastNetReconnectAt < 8000L) return;   // 8 秒去抖
                lastNetReconnectAt = now;
                try {
                    ConnectivityManager cm =
                            (ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
                    NetworkInfo n = cm.getActiveNetworkInfo();
                    if (n == null || !n.isConnected()) return;
                } catch (Exception ignored) { return; }
                append(c, "[守护] 网络已恢复，请求重新连接");
                postEvent("网络已恢复", "正在重新连接 frp 节点…");
                Intent s = new Intent(c, FrpService.class).setAction(ACTION_START);
                try {
                    if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(s);
                    else c.startService(s);
                } catch (Exception e) { append(c, "[守护] 重连失败：" + e); }
            }
        };
        try {
            registerReceiver(netReceiver,
                    new IntentFilter(ConnectivityManager.CONNECTIVITY_ACTION));
        } catch (Exception ignored) {}
    }

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? "" : intent.getAction();

        // 进程被回收后 START_STICKY 重启：按落盘状态恢复内置网站，不误拉隧道
        if (intent == null && net.lyu323.chmlfrp.BuiltinWeb.restore(this)) {
            try { startForeground(1, frontNotification()); } catch (Throwable ignored) {}
            return START_STICKY;
        }
        if (ACTION_WEB_START.equals(action)) {
            net.lyu323.chmlfrp.BuiltinWeb.attach(this);
            int p = intent.getIntExtra("webPort", 8080);
            String t = intent.getStringExtra("webTitle");
            String bd = intent.getStringExtra("webBound");
            boolean ok = net.lyu323.chmlfrp.BuiltinWeb.start(this, p, t, bd);
            try { startForeground(1, frontNotification()); } catch (Throwable ignored) {}
            append(this, "[网站] 前台服务 " + (ok ? "已拉起" : "启动失败") + " · 端口 " + p);
            return START_STICKY;
        }
        if (ACTION_WEB_STOP.equals(action)) {
            net.lyu323.chmlfrp.BuiltinWeb.stop(this);
            append(this, "[网站] 已停止内置网站");
            if (!(running || waiting)) {
                try { stopForeground(true); } catch (Throwable ignored) {}
                stopSelf();
            } else {
                try { startForeground(1, frontNotification()); } catch (Throwable ignored) {}
            }
            return START_NOT_STICKY;
        }
        if (ACTION_WEB_RELOAD.equals(action)) {
            try { startForeground(1, frontNotification()); } catch (Throwable ignored) {}
            return START_NOT_STICKY;
        }

        if (ACTION_STOP.equals(action)) {
            epoch++;
            userStopped = true;
            cancelTunnelNotifications();
            lastError = "";
            guardStartedAt = 0;
            reconnectAttempt = 0;
            want(this, false);
            prefs(this).edit().putBoolean("serviceKilled", false).commit();
            stopTunnel();
            Traffic.finish(this);
            if (net.lyu323.chmlfrp.BuiltinWeb.isRunning()) {
                try { startForeground(1, frontNotification()); } catch (Throwable ignored) {}
                append(this, "[网站] 隧道已停，内置网站保持运行");
                return START_NOT_STICKY;
            }
            stopForeground(true);
            // v2.7：保留一条可点的「待机通知」，不打开 App 也能再次运行
            showIdleNotification();
            stopSelf();
            return START_NOT_STICKY;
        }

        // 独立的事件通知（掉线 / 重连成功 / 流量阈值），不覆盖常驻通知
        if (ACTION_EVENT.equals(action)) {
            String t = intent == null ? "" : intent.getStringExtra(EXTRA_EVENT_TITLE);
            String x = intent == null ? "" : intent.getStringExtra(EXTRA_EVENT_TEXT);
            postEvent(t == null ? "ChmlFrp 事件" : t, x == null ? "" : x);
            return START_NOT_STICKY;
        }

        // 设置页改了通知字段/主题/地址后调这里：只重建通知，不碰隧道进程
        if (ACTION_REFRESH.equals(action)) {
            try {
                if (!(running || waiting)) {
                    // 满足 startForegroundService 的前台要求后立即收掉，避免残留通知
                    startForeground(1, frontNotification());
                    stopForeground(true);
                    stopSelf();
                    return START_NOT_STICKY;
                }
                NotificationManager nm = (NotificationManager)
                        getSystemService(Context.NOTIFICATION_SERVICE);
                refreshFront();
            } catch (Exception ignored) {}
            return START_NOT_STICKY;
        }

        // 每次显式启动都开启新代次，旧守护线程的等待/重连立即失效
        // 通知栏「重启」：先收掉当前进程再走正常启动流程
        if (intent != null && intent.getBooleanExtra(EXTRA_FORCE_RESTART, false)
                && (running || waiting)) {
            epoch++;   // 先让旧守护代次失效，destroy 打断 readLine 时不会被判成故障
            stopTunnel();
            running = false;
            try { sendBroadcast(new Intent("net.lyu323.unified.STATE").putExtra("engine", "chm").putExtra("running", false).setPackage("net.lyu323.unified")); } catch (Throwable ignored) {}
            proc = null;
            append(this, "[启动器] 通知栏请求重启，已先停止旧进程");
        }
        epoch++;
        userStopped = false;
        lastFatal = "";
        want(this, true);
        try {
            NotificationManager nmx = (NotificationManager)
                    getSystemService(Context.NOTIFICATION_SERVICE);
            nmx.cancel(ActionReceiver.IDLE_NOTIFY_ID);
        } catch (Exception ignored) {}
        if (intent != null && intent.hasExtra(EXTRA_MODE)) {
            prefs(this).edit()
                    .putString("startMode", intent.getStringExtra(EXTRA_MODE))
                    .putString("officialToken", intent.getStringExtra(EXTRA_UTOKEN))
                    .putString("officialId", intent.getStringExtra(EXTRA_PID))
                    .commit();
        }
        Traffic.begin(this);
        startForeground(1, frontNotification());

        // 进程正在跑 / 正在启动时忽略重复请求，避免把正常隧道杀掉重启
        if (running || starting) {
            append(this, "[启动器] " + (starting ? "正在启动中" : "已在运行中")
                    + "，忽略重复启动请求");
            return START_NOT_STICKY;
        }
        starting = true;
        guardStartedAt = System.currentTimeMillis();
        reconnectAttempt = 0;
        reconnectMax = maxRestart(this);
        lastError = "";
        officialFailed = false;
        // 第十四步：附加配置（不同节点各自一份官方 frpc.ini），一个服务带多个 frpc 进程
        synchronized (extraCfgPaths) { extraCfgPaths.clear(); }
        String extraRaw = intent == null ? "" : intent.getStringExtra(EXTRA_EXTRA_CONFIGS);
        if (extraRaw != null && extraRaw.trim().length() > 0) {
            String[] ps = extraRaw.split("\n");
            for (int q = 0; q < ps.length; q++) {
                String pp = ps[q].trim();
                if (pp.length() > 0 && new File(pp).exists()) {
                    synchronized (extraCfgPaths) { extraCfgPaths.add(pp); }
                }
            }
        }
        final long myExtraGen = ++extraEpoch;
        startExtraProcesses(myExtraGen);
        // 旧守护可能正卡在重连等待里：先让它退出，再开新代次
        final Thread prev = worker;
        if (prev != null && prev.isAlive()) prev.interrupt();
        final long my = epoch;
        worker = new Thread(new Runnable() {
            @Override public void run() { loop(my, prev); }
        }, "frp-guard");
        worker.start();
        return START_NOT_STICKY;
    }

    /** 单循环守护：启动 → 等待退出 → 判断是否重连 → 再启动。 */
    private void loop(long my, Thread prev) {
        if (prev != null && prev != Thread.currentThread() && prev.isAlive()) {
            for (int i = 0; i < 10 && prev.isAlive(); i++) {
                try { Thread.sleep(100); } catch (Exception ignored) { break; }
            }
        }
        int attempt = 0;
        int max = maxRestart(this);

        // 通知栏每 3 秒刷新一次实时速度（开关可在设置页关掉）
        final Thread notifier = new Thread(new Runnable() {
            @Override public void run() {
                while (my == epoch && !userStopped) {
                    try { Thread.sleep(1000); } catch (Exception e) { break; }
                    if (my != epoch || userStopped) break;
                    try {
                        notifyTunnels();
                    } catch (Exception ignored) {}
                }
            }
        }, "frp-notify");
        notifier.setDaemon(true);
        notifier.start();

        try {
            while (alive(my)) {
                Exit e = runOnce(my);
                if (!alive(my)) break;

                // 第十七步：官方参数模式一旦失败，立刻回落到 -c 配置模式重试，
                // 不让「-u/-p 登录被拒」变成无限重连（截图里通知一直挂「重连中」的根因）。
                if ("official".equals(prefs(this).getString("startMode", "config"))
                        && !officialFailed) {
                    officialFailed = true;
                    prefs(this).edit().putBoolean("officialFailed", true).commit();
                    append(this, "[守护] 官方参数模式未连上服务端，已自动回落到 -c 配置模式重试");
                    e.fatal = false;
                    continue;
                }
                if (e.fatal) {
                    lastFatal = e.reason;
                    lastError = e.reason + " · " + firstErrorLine(e.output);
                    append(this, "[守护] 判定为不可重连错误，已停止：" + e.reason);
                    append(this, "[诊断] " + diagnose(e.output));
                    want(this, false);
                    break;
                }
                if (attempt >= max) {
                    lastError = "已达重连上限 " + max + " 次 · " + firstErrorLine(e.output);
                    append(this, "[守护] 已达重连上限 " + max + " 次，停止自动重试");
                    want(this, false);
                    break;
                }
                attempt++;
                reconnectAttempt = attempt;
                long delay = 2000L + Math.min(attempt, 5) * 1500L;
                append(this, "[守护] " + (delay / 1000) + " 秒后第 " + attempt
                        + " / " + max + " 次重连…");
                waiting = true;
                if (!sleepInterruptible(delay, my)) break;
                waiting = false;
            }
        } finally {
            notifier.interrupt();
            // 被新代次取代时只清等待态，别碰 running / proc，那是新线程的
            waiting = false;
            if (my == epoch) {
                starting = false;
                Traffic.finish(this);
                running = false;
                try { sendBroadcast(new Intent("net.lyu323.unified.STATE").putExtra("engine", "chm").putExtra("running", false).setPackage("net.lyu323.unified")); } catch (Throwable ignored) {}
                proc = null;
                startedAt = 0;
                if (lastError.length() > 0) {
                    try {
                        NotificationManager nmx = (NotificationManager)
                                getSystemService(Context.NOTIFICATION_SERVICE);
                        nmx.notify(1, frontNotification());
                        stopForeground(false);   // 保留失败通知，用户能看到原因
                    } catch (Throwable tx) { stopForeground(true); }
                } else {
                    stopForeground(true);
                }
                stopSelf();
            }
        }
    }

    private boolean alive(long my) {
        return my == epoch && !userStopped && want(this);
    }

    private boolean sleepInterruptible(long ms, long my) {
        long end = System.currentTimeMillis() + ms;
        while (System.currentTimeMillis() < end) {
            if (!alive(my)) return false;
            try { Thread.sleep(200); } catch (Exception ignored) { return false; }
        }
        return alive(my);
    }

    private static final class Exit {
        boolean fatal;
        String reason = "";
        String output = "";
        int code;
    }

    /** 跑一次 frpc，收集输出并判断错误类型。 */
    private Exit runOnce(long my) {
        Exit e = new Exit();
        StringBuilder all = new StringBuilder();
        Process mine = null;   // v3.0：只清理属于本代次的进程引用
        long t0 = System.currentTimeMillis();
        try {
            File bin = kernel(this);
            if (!bin.exists() || !bin.canExecute()) {
                e.fatal = true;
                e.reason = "内核不可执行或缺失";
                e.output = bin.getAbsolutePath();
                append(this, "[异常] 内核不可执行：" + bin.getAbsolutePath());
                return e;
            }

            Kernel.Info ki = Kernel.probe(this);
            append(this, "[内核] " + ki.version + " · " + ki.typeLabel()
                    + " · INI=" + (ki.ini ? "支持" : "否")
                    + " TOML=" + (ki.toml ? "支持" : "不支持")
                    + " --strict-config=" + (ki.strictConfig ? "支持" : "不支持"));

            String mode = prefs(this).getString("startMode", "config");
            if ("official".equals(mode) && (officialFailed
                    || prefs(this).getBoolean("officialFailed", false))) {
                mode = "config";
                append(this, "[启动器] 官方参数模式已禁用，使用配置文件 -c 启动");
            }
            List<String> cmd = new ArrayList<String>();
            cmd.add(bin.getAbsolutePath());
            if ("official".equals(mode) && ki.idToken) {
                String ut = prefs(this).getString("officialToken", "").trim();
                String pid = prefs(this).getString("officialId", "").trim();
                if (ut.length() == 0 || pid.length() == 0) {
                    e.fatal = true;
                    e.reason = "官方参数启动缺少用户令牌或隧道 ID";
                    append(this, "[异常] " + e.reason);
                    return e;
                }
                cmd.add("-u"); cmd.add(ut);
                cmd.add("-p"); cmd.add(pid);
                append(this, "[启动器] 官方参数模式：-u <令牌> -p " + pid);
            } else {
                File cfg = Config.current(this);
                if (!cfg.exists() || cfg.length() == 0) {
                    e.fatal = true;
                    e.reason = "配置为空";
                    append(this, "[错误] 配置为空，请先拉取或填写配置");
                    return e;
                }
                cmd.addAll(Arrays.asList(Kernel.command(cfg.getAbsolutePath())));
                append(this, "[启动器] 配置: " + cfg.getAbsolutePath()
                        + " · " + Config.format(readFile(cfg)));
                if (!ki.configCompatible(readFile(cfg))) {
                    e.fatal = true;
                    e.reason = "当前内核不支持 TOML 格式配置";
                    e.output = "TOML";
                    append(this, "[错误] 当前内核（" + ki.version
                            + "）只支持 INI，请把配置换回面板生成的 INI");
                    append(this, "[诊断] 配置页「INI/TOML」提示会标红；不要点格式转换");
                    return e;
                }
            }

            ProcessBuilder pb = new ProcessBuilder(cmd);
            pb.directory(getFilesDir());
            pb.redirectErrorStream(true);
            pb.environment().put("TMPDIR", getCacheDir().getAbsolutePath());
            proc = pb.start();
            mine = proc;
            running = true;
            try { sendBroadcast(new Intent("net.lyu323.unified.STATE")
                    .putExtra("engine", "chm")
                    .putExtra("running", true)
                    .putExtra("from", "chmlfrp-launcher")
                    .setPackage("net.lyu323.unified")); } catch (Throwable ignored) {}
            starting = false;   // 真正拉起后才放开去重
            startedAt = System.currentTimeMillis();
            append(this, "[启动器] 进程已拉起 · 参数 " + safeCmd(cmd));

            BufferedReader br = new BufferedReader(
                    new InputStreamReader(proc.getInputStream(), "UTF-8"));
            String line;
            while ((line = br.readLine()) != null) {
                String s = stripAnsi(line);
                all.append(s).append('\n');
                append(this, s);
                if (!alive(my)) { proc.destroy(); break; }
            }
            e.code = proc.waitFor();
            if (e.code == 143 && !userStopped) {
                append(this, "[启动器] 进程收到停止信号（code=143 SIGTERM），"
                        + "交由守护判断是否重连");
            } else {
                append(this, "[启动器] 进程退出，code=" + e.code);
            }
        } catch (Exception ex) {
            // 主动停止时 readLine() 被 close 打断是正常收尾，不是故障；
            // 旧版每次停止都打一条红色 [异常]，把用户吓一跳。
            boolean normalClose = (ex instanceof java.io.InterruptedIOException
                    || (ex.getMessage() != null
                        && (ex.getMessage().contains("read interrupted")
                            || ex.getMessage().contains("InterruptedIOException"))))
                    && (userStopped || my != epoch || !want(this) || proc == null);
            if (normalClose) {
                e.fatal = false;
                e.reason = "用户主动停止";
                append(this, "[启动器] 进程已正常关闭（读取线程中断，非故障）");
            } else {
                e.fatal = true;
                e.reason = ex.toString();
                append(this, "[异常] " + ex);
            }
        } finally {
            // v3.0 关键修复：旧代次收尾时，新代次可能已经把 proc 指向自己的新进程。
            // 这里绝不能无条件清掉，否则会「拉起 → 忽略重复启动 → code=143」循环。
            if (mine == null || proc == mine) {
                running = false;
                try { sendBroadcast(new Intent("net.lyu323.unified.STATE").putExtra("engine", "chm").putExtra("running", false).setPackage("net.lyu323.unified")); } catch (Throwable ignored) {}
                proc = null;
                startedAt = 0;
            }
            if (my == epoch) starting = false;
        }
        e.output = all.toString();
        long dur = System.currentTimeMillis() - t0;
        String o = e.output;
        // 只有参数/命令不兼容这类"永远不可能成功"的错误才不重连
        if (!e.fatal && (o.contains("unknown flag") || o.contains("unknown command")
                || o.contains("unknown shorthand flag")
                || o.contains("flag provided but not defined")) && dur < 8000) {
            e.fatal = true;
            e.reason = "内核不支持传入的启动参数";
        }
        // 第十七步：服务端明确拒绝（登录/认证/违规封禁/隧道不存在）属于「再试也没用」，
        // 直接判 fatal 并把原因交给通知栏与客户端，不再挂 5 次重连。
        String lo = o.toLowerCase();
        if (!e.fatal && dur < 20000) {
            String[] deny = {
                "login to the server failed", "authorization failed", "auth failed",
                "invalid token", "token is invalid", "token error", "authentication failed",
                "access denied", "forbidden", "banned", "violation", "illegal",
                "tunnel not found", "tunnel disabled", "proxy not found",
                "user not found", "incorrect token", "invalid user", "not allowed",
                "已被禁用", "违规", "封禁", "认证失败", "令牌无效", "登录失败"
            };
            for (int q = 0; q < deny.length; q++) {
                if (lo.contains(deny[q])) {
                    e.fatal = true;
                    e.reason = "服务端拒绝连接（" + deny[q] + "）";
                    break;
                }
            }
        }
        return e;
    }

    private String safeCmd(List<String> cmd) {
        StringBuilder sb = new StringBuilder();
        for (int i = 1; i < cmd.size(); i++) {
            String s = cmd.get(i);
            if (i > 1 && ("-u".equals(cmd.get(i - 1)) || "--token".equals(cmd.get(i - 1)))) {
                s = "***";
            }
            sb.append(s).append(' ');
        }
        return sb.toString().trim();
    }

    private String diagnose(String o) {
        if (o.contains("unknown flag")) {
            int i = o.indexOf("unknown flag");
            String flag = o.substring(i, Math.min(o.length(), i + 60)).split("\n")[0];
            return "启动参数不兼容（" + flag.trim()
                    + "）。v2.1 已改为只传 -c，不再附加任何可选 flag。";
        }
        if (o.contains("TOML") || o.contains("[[proxies]]")) {
            return "当前是 ChmlFrp 魔改内核，只认 INI；请在配置页换回面板生成的 INI 配置。";
        }
        if (o.contains("login to the server failed") || o.contains("EOF")) {
            return "能连到节点但登录被拒：确认配置里的 user / token 与面板一致，或改用官方参数启动。";
        }
        if (o.contains("dial tcp") || o.contains("connect: ")) {
            return "节点连不上：用「测试节点连通」确认手机网络，或换节点。";
        }
        return "请看上方内核/配置日志，或复制日志反馈。";
    }

    // ---------------------------------------------------------------- 第十四步：多节点多隧道
    /** 附加进程：每个不同节点一份官方 frpc.ini，由独立 frpc 进程加载。 */
    private void startExtraProcesses(final long gen) {
        final java.util.ArrayList<String> paths = new java.util.ArrayList<String>();
        synchronized (extraCfgPaths) { paths.addAll(extraCfgPaths); }
        for (int i = 0; i < paths.size(); i++) {
            final String path = paths.get(i);
            Thread t = new Thread(new Runnable() {
                @Override public void run() { extraLoop(gen, path); }
            }, "frp-extra-" + i);
            t.setDaemon(true);
            t.start();
        }
    }

    private void extraLoop(long gen, String path) {
        while (gen == extraEpoch && !userStopped && want(this)) {
            Process p = null;
            try {
                File bin = kernel(this);
                java.util.List<String> cmd = new java.util.ArrayList<String>();
                cmd.add(bin.getAbsolutePath());
                cmd.addAll(java.util.Arrays.asList(Kernel.command(path)));
                ProcessBuilder pb = new ProcessBuilder(cmd);
                pb.directory(getFilesDir());
                pb.redirectErrorStream(true);
                pb.environment().put("TMPDIR", getCacheDir().getAbsolutePath());
                p = pb.start();
                synchronized (extraProcs) { extraProcs.add(p); }
                String nm = new File(path).getName();
                append(this, "[多隧道] 附加进程已拉起 · " + nm
                        + " · " + Config.format(readFile(new File(path))));
                BufferedReader br = new BufferedReader(
                        new InputStreamReader(p.getInputStream(), "UTF-8"));
                String line;
                while ((line = br.readLine()) != null) {
                    if (gen != extraEpoch || userStopped || !want(this)) { p.destroy(); break; }
                    String s = stripAnsi(line);
                    if (s.trim().length() > 0) append(this, "[多隧道·" + nm + "] " + s);
                }
                p.waitFor();
                append(this, "[多隧道] 附加进程退出 · " + nm);
            } catch (Throwable ex) {
                append(this, "[多隧道] 附加进程异常：" + ex);
            } finally {
                if (p != null) { synchronized (extraProcs) { extraProcs.remove(p); } }
            }
            if (gen != extraEpoch || userStopped || !want(this)) break;
            for (int k = 0; k < 20 && gen == extraEpoch && !userStopped && want(this); k++) {
                try { Thread.sleep(300); } catch (Exception ignored) { break; }
            }
        }
    }

    private void stopExtraProcesses() {
        extraEpoch++;
        synchronized (extraProcs) {
            for (int i = 0; i < extraProcs.size(); i++) {
                try { extraProcs.get(i).destroy(); } catch (Throwable ignored) {}
            }
            extraProcs.clear();
        }
    }

    /** 主配置 + 全部附加配置的文本，供通知统计「几条隧道同时运行」。 */
    private java.util.List<String> allConfigTexts() {
        java.util.ArrayList<String> out = new java.util.ArrayList<String>();
        out.add(Config.readCurrent(this));
        synchronized (extraCfgPaths) {
            for (int i = 0; i < extraCfgPaths.size(); i++) {
                try { out.add(readFile(new File(extraCfgPaths.get(i)))); }
                catch (Exception ignored) {}
            }
        }
        return out;
    }
    private int totalProxyCount() {
        int n = 0;
        java.util.List<String> all = allConfigTexts();
        for (int i = 0; i < all.size(); i++) n += Config.proxyCount(all.get(i));
        return n;
    }
    private String allProxyNamesLine() {
        java.util.ArrayList<String> names = new java.util.ArrayList<String>();
        java.util.List<String> all = allConfigTexts();
        for (int i = 0; i < all.size(); i++) {
            String[] pn = Config.proxyNames(all.get(i));
            for (int q = 0; q < pn.length; q++)
                if (!names.contains(pn[q])) names.add(pn[q]);
        }
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < names.size(); i++) {
            if (i > 0) b.append(" / ");
            b.append(names.get(i));
        }
        return b.toString();
    }
    private void stopTunnel() {
        stopExtraProcesses();

        Process p = proc;
        if (p != null) {
            p.destroy();
            append(this, "[启动器] 已发送停止信号");
        }
        running = false;
        waiting = false;
        starting = false;
        proc = null;
        startedAt = 0;
        Thread w = worker;
        if (w != null && w.isAlive()) w.interrupt();
    }

    @Override public void onDestroy() {
        // 用户想让它常驻、又不是主动停止 → 大概率被系统回收，写标记给适配度/权限页用
        if (want(this) && !userStopped) {
            prefs(this).edit().putBoolean("serviceKilled", true).commit();
        }
        if (netReceiver != null) {
            try { unregisterReceiver(netReceiver); } catch (Exception ignored) {}
        }
        super.onDestroy();
    }

    // ------------------------------------------------------------ 公共工具

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static boolean want(Context c) { return prefs(c).getBoolean("wantRunning", false); }

    static void want(Context c, boolean v) {
        prefs(c).edit().putBoolean("wantRunning", v).commit();
    }

    static int maxRestart(Context c) {
        int n = prefs(c).getInt("maxRestart", DEFAULT_MAX_RESTART);
        return n < 0 ? 0 : n;
    }

    /** 取内核输出里第一行有意义的错误，别把几百行日志塞进通知。 */
    public static String firstErrorLine(String out) {
        if (out == null) return "无输出";
        String[] ls = out.split("\n");
        for (int i = 0; i < ls.length; i++) {
            String t = ls[i].trim();
            if (t.length() < 4 || t.startsWith("[启动器]") || t.startsWith("[内核]")) continue;
            return t.length() > 90 ? t.substring(0, 90) + "…" : t;
        }
        return "内核无输出";
    }

    /** 给人看的阶段：运行中 / 连接中 / 重连 N/M / 启动失败 / 未运行。 */
    public static String phase() {
        if (running) return "● 运行中";
        if (waiting) return "◌ 重连中 " + reconnectAttempt + "/" + reconnectMax;
        if (starting) return "◌ 连接中";
        if (lastError.length() > 0) return "✕ 启动失败";
        return "○ 未运行";
    }
    public static boolean isBusy() { return running || waiting || starting; }
    public static boolean isFailed() { return lastError.length() > 0 && !isBusy(); }
    public static String lastError() { return lastError; }
    public static int reconnectInfo() { return reconnectAttempt; }
    /** 守护本次已运行多久：重连期间也真实走字，不再显示「—」。 */
    public static String guardUptime() {
        if (guardStartedAt <= 0) return "";
        long sec = (System.currentTimeMillis() - guardStartedAt) / 1000;
        long hh = sec / 3600, mm = (sec % 3600) / 60, ss = sec % 60;
        return hh > 0 ? String.format("%d:%02d:%02d", hh, mm, ss)
                : String.format("%02d:%02d", mm, ss);
    }
    public static String guardStartText() {
        if (guardStartedAt <= 0) return "—";
        return new java.text.SimpleDateFormat("yyyy/MM/dd HH:mm:ss",
                java.util.Locale.getDefault()).format(new java.util.Date(guardStartedAt));
    }
    public static String guardStartShort() {
        if (guardStartedAt <= 0) return "—";
        return new java.text.SimpleDateFormat("HH:mm:ss",
                java.util.Locale.getDefault()).format(new java.util.Date(guardStartedAt));
    }

    public static String stateLabel() {
        return phase();
    }
    /** 兼容旧调用方（部分历史代码仍直接拼状态串）。 */
    public static String stateLabelLegacy() {
        if (running) return "● 运行中";
        if (waiting) return "◌ 重连等待中";
        return "○ 未运行";
    }

    public static String uptime() {
        if (!running || startedAt <= 0) return "";
        long s = (System.currentTimeMillis() - startedAt) / 1000;
        long hh = s / 3600, mm = (s % 3600) / 60, ss = s % 60;
        return hh > 0 ? String.format("%d:%02d:%02d", hh, mm, ss)
                : String.format("%02d:%02d", mm, ss);
    }

    /** 第十六步：本次运行的绝对开始时刻，给通知栏「什么时候开始运行」用。 */
    public static String startedAtText() {
        if (startedAt <= 0) return "—";
        return new java.text.SimpleDateFormat("yyyy/MM/dd HH:mm:ss",
                java.util.Locale.getDefault()).format(new java.util.Date(startedAt));
    }
    public static String startedAtShort() {
        if (startedAt <= 0) return "—";
        return new java.text.SimpleDateFormat("HH:mm:ss",
                java.util.Locale.getDefault()).format(new java.util.Date(startedAt));
    }

    /** 通知展开区：把每行开头的短标签（开始 / 隧道 / 节点 …）加粗并染主题色，层次更清楚。 */
    public static CharSequence styledBig(String text) {
        android.text.SpannableStringBuilder sb = new android.text.SpannableStringBuilder(text);
        int p = 0;
        while (p < text.length()) {
            int e = text.indexOf('\n', p);
            if (e < 0) e = text.length();
            int k = 0;
            while (k < e - p) {
                char ch = text.charAt(p + k);
                if (ch == ' ' || ch == '\u3000' || ch == '\u00b7') break;
                k++;
            }
            if (k > 0 && k <= 4 && p + k < e) {
                sb.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD),
                        p, p + k, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                sb.setSpan(new android.text.style.ForegroundColorSpan(0xFFB8657C),
                        p, p + k, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            p = e + 1;
        }
        return sb;
    }

    static File kernel(Context c) {
        ApplicationInfo ai = c.getApplicationInfo();
        return new File(ai.nativeLibraryDir, KERNEL_NAME);
    }

    static String abi() {
        String[] a = Build.SUPPORTED_ABIS;
        return a == null || a.length == 0 ? "unknown" : a[0];
    }

    /** 执行内核短命令（-v / --help / verify），返回合并输出。 */
    static String exec(Context c, String... args) throws Exception {
        File bin = kernel(c);
        List<String> cmd = new ArrayList<String>();
        cmd.add(bin.getAbsolutePath());
        cmd.addAll(Arrays.asList(args));
        ProcessBuilder pb = new ProcessBuilder(cmd);
        pb.directory(c.getFilesDir());
        pb.redirectErrorStream(true);
        pb.environment().put("TMPDIR", c.getCacheDir().getAbsolutePath());
        Process p = pb.start();
        BufferedReader br = new BufferedReader(
                new InputStreamReader(p.getInputStream(), "UTF-8"));
        StringBuilder sb = new StringBuilder();
        String line;
        while ((line = br.readLine()) != null) sb.append(stripAnsi(line)).append('\n');
        p.waitFor();
        return sb.toString();
    }

    static String version(Context c) {
        try {
            String s = exec(c, "-v").trim();
            int i = s.indexOf('\n');
            return i > 0 ? s.substring(0, i) : s;
        } catch (Exception e) { return "未知"; }
    }

    static String verify(Context c) throws Exception {
        return exec(c, "verify", "-c", Config.current(c).getAbsolutePath());
    }

    static String[] probe(String addr, String port) {
        if (addr == null || addr.length() == 0) {
            return new String[]{"false", "未从配置中解析到 server_addr / serverAddr"};
        }
        Socket s = new Socket();
        try {
            int p = Integer.parseInt(port);
            long t = System.currentTimeMillis();
            s.connect(new InetSocketAddress(addr, p), 3000);
            long ms = System.currentTimeMillis() - t;
            return new String[]{"true", addr + ":" + p + " 可达 · " + ms + " ms"};
        } catch (Exception e) {
            return new String[]{"false", addr + ":" + port + " 不可达 · "
                    + e.getClass().getSimpleName()};
        } finally {
            try { s.close(); } catch (Exception ignored) {}
        }
    }

    private static String readFile(File f) throws Exception {
        java.io.FileInputStream is = new java.io.FileInputStream(f);
        java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = is.read(buf)) > 0) bos.write(buf, 0, n);
        is.close();
        return new String(bos.toByteArray(), "UTF-8");
    }

    private static String stripAnsi(String s) {
        return s.replaceAll("\u001B\\[[;\\d]*[A-Za-z]", "");
    }

    static void append(Context c, String s) {
        try {
            String ts = new java.text.SimpleDateFormat("yyyy/MM/dd HH:mm:ss",
                    java.util.Locale.getDefault()).format(new java.util.Date());
            FileOutputStream fos = new FileOutputStream(
                    new File(c.getFilesDir(), "runtime_chm.log"), true);
            fos.write((ts + "  I  内核  " + s + "\n").getBytes("UTF-8"));
            fos.close();
        } catch (Exception ignored) {}
    }

    /** 当前活跃网络类型，供通知栏「网络」字段使用。 */
    private String netType() {
        try {
            ConnectivityManager cm = (ConnectivityManager)
                    getSystemService(Context.CONNECTIVITY_SERVICE);
            NetworkInfo n = cm.getActiveNetworkInfo();
            if (n == null || !n.isConnected()) return "未连接";
            if (n.getType() == ConnectivityManager.TYPE_WIFI) return "WiFi";
            if (n.getType() == ConnectivityManager.TYPE_MOBILE) return "蜂窝数据";
            return "其他（" + n.getTypeName() + "）";
        } catch (Exception e) { return "未知"; }
    }


    // ============================================================ 第十八步：一条隧道一条通知 + 真实探活
    private static final int NOTIFY_TUNNEL_BASE = 3001;
    private static volatile long lastLocalProbeAt = 0L, lastPublicProbeAt = 0L;

    private static org.json.JSONArray tunnelMeta(Context c) {
        try { return new org.json.JSONArray(prefs(c).getString("activeTunnelMeta", "[]")); }
        catch (Throwable t) { return new org.json.JSONArray(); }
    }
    private static String metaStr(org.json.JSONObject o, String k) {
        if (o == null) return "";
        String v = o.optString(k, "");
        return v == null ? "" : v.trim();
    }
    private static String firstDomain(Context c) {
        org.json.JSONArray a = tunnelMeta(c);
        for (int i = 0; i < a.length(); i++) {
            String d = metaStr(a.optJSONObject(i), "domain");
            if (d.length() > 0 && d.contains(".")) return d;
        }
        return prefs(c).getString("tunnelDomain", "").trim();
    }

    /** 前台通知只放第一条隧道；其余隧道各自一条，避免把所有信息堆在一张卡里。 */
    private Notification frontNotification() {
        org.json.JSONArray a = tunnelMeta(this);
        if (a.length() > 0) {
            try { return buildTunnelNotification(a.optJSONObject(0), 0); }
            catch (Throwable ignored) {}
        }
        return buildNotification();
    }
    private void refreshFront() {
        try {
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            nm.notify(1, frontNotification());
        } catch (Throwable ignored) {}
    }
    private void notifyTunnels() {
        try { probeWeb(this); } catch (Throwable ignored) {}
        try {
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            org.json.JSONArray a = tunnelMeta(this);
            if (a.length() == 0) { refreshFront(); }
            else {
                for (int i = 0; i < a.length(); i++) {
                    try {
                        nm.notify(i == 0 ? 1 : NOTIFY_TUNNEL_BASE + i,
                                buildTunnelNotification(a.optJSONObject(i), i));
                    } catch (Throwable ignored) {}
                }
                for (int j = a.length(); j < a.length() + 8; j++) nm.cancel(NOTIFY_TUNNEL_BASE + j);
            }
        } catch (Throwable ignored) {}
    }
    private void cancelTunnelNotifications() {
        try {
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            for (int j = 0; j < 16; j++) nm.cancel(NOTIFY_TUNNEL_BASE + j);
        } catch (Throwable ignored) {}
    }

    /** 单条隧道通知：标题只写这一条，展开最多 7 行，不再出现「多隧道 / 全部地址」聚合块。 */
    private Notification buildTunnelNotification(org.json.JSONObject t, int idx) {
        SharedPreferences p = prefs(this);
        String id = metaStr(t, "id"), name = metaStr(t, "name");
        String node = metaStr(t, "node"), type = metaStr(t, "type");
        String local = metaStr(t, "local"), dom = metaStr(t, "domain");
        String src = metaStr(t, "src");
        if (src.length() == 0) src = "CHM";
        if (name.length() == 0) name = "隧道 " + (idx + 1);

        String[] tv = net.lyu323.chmlfrp.LinkTruth.read(this, "chmlfrp");
        String ph = phase();
        String badge = tv[1].length() > 0 ? tv[1] : ph;
        String diag = tv[2];
        if (tv[3].length() > 0) diag = diag + (diag.length() > 0 ? "  ·  " : "") + tv[3];

        String ttl = name + "  ·  " + src;
        String line = (badge.length() > 0 ? badge : ph)
                + (isBusy() ? "  ·  已运行 " + guardUptime() : "");
        if (diag.length() == 0 && dom.length() > 0) line = line + "  ·  " + dom;

        final boolean binaryUnit = p.getBoolean("binaryUnits", true);
        String up = Units.speed(Traffic.txSpeed, binaryUnit);
        String down = Units.speed(Traffic.rxSpeed, binaryUnit);
        String watchdog = p.getBoolean("watchdog", true)
                ? "开启 · 上限 " + maxRestart(this) + " 次" : "关闭";
        StringBuilder big = new StringBuilder();
        if (id.length() > 0) big.append("编号  #").append(id).append('\n');
        big.append("状态  ").append(badge.length() > 0 ? badge : ph);
        if (isBusy()) big.append("  ·  已运行 ").append(guardUptime());
        big.append('\n');
        big.append("节点  ").append(node.length() > 0 ? node : "—")
           .append("  ·  ").append(type.length() > 0 ? type : "—").append('\n');
        big.append("本地  ").append(local.length() > 0 ? local : "—").append('\n');
        big.append("公网  ").append(dom.length() > 0 ? dom : "—").append('\n');
        big.append("实时  ↑ ").append(up).append("   ↓ ").append(down).append('\n');
        big.append("守护  ").append(watchdog).append('\n');
        if (guardStartedAt > 0) big.append("开始  ").append(guardStartText()).append('\n');
        if (diag.length() > 0) big.append("诊断  ").append(diag).append('\n');

        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) b = new Notification.Builder(this, "frp");
        else b = new Notification.Builder(this);
        android.graphics.drawable.Icon ic = NotifyIcon.create(this);
        if (ic != null) b.setSmallIcon(ic);
        else b.setSmallIcon(android.R.drawable.stat_sys_upload);
        b.setColor(Ui.BLUE);
        if (Build.VERSION.SDK_INT >= 26 && !Ui.DARK && !Ui.GLASS && !Privacy.silent(this))
            b.setColorized(true);
        Intent back = new Intent(this, MainActivity.class);
        PendingIntent pi = PendingIntent.getActivity(this, 100 + idx, back,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        b.setContentTitle(ttl).setContentText(line).setContentIntent(pi)
                .setOngoing(!isFailed()).setOnlyAlertOnce(true)
                .setVisibility(Notification.VISIBILITY_PUBLIC);
        if (guardStartedAt > 0) {
            b.setWhen(guardStartedAt).setShowWhen(true);
            b.setSubText("开始 " + guardStartShort() + "  ·  已运行 " + guardUptime());
        }
        b.setStyle(new Notification.BigTextStyle()
                .setBigContentTitle(ttl)
                .setSummaryText(dom.length() > 0 ? dom : name)
                .bigText(styledBig(big.toString().trim())));
        // 每条通知只给三个动作：打开这条的地址 / 停止 / 复制全部
        if (dom.length() > 0) {
            try {
                Intent v = new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(
                        dom.contains(".") ? "http://" + dom : dom));
                v.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                b.addAction(android.R.drawable.ic_menu_view, "打开地址",
                        PendingIntent.getActivity(this, 200 + idx, v,
                                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
            } catch (Throwable ignored) {}
        }
        b.addAction(android.R.drawable.ic_media_pause, "停止",
                PendingIntent.getService(this, 300 + idx,
                        new Intent(this, FrpService.class).setAction(ACTION_STOP),
                        PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
        b.addAction(android.R.drawable.ic_menu_share, "复制全部",
                PendingIntent.getBroadcast(this, 400 + idx,
                        new Intent(this, ActionReceiver.class).setAction(ActionReceiver.ACTION_COPY_ALL),
                        PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
        return b.build();
    }

    /** 真实探活：本地 3 秒一次、公网 8 秒一次，结果落盘给客户端与通知读。 */
    private static void probeWeb(Context c) {
        long now = System.currentTimeMillis();
        SharedPreferences p = prefs(c);
        if (now - lastLocalProbeAt > 3000) {
            lastLocalProbeAt = now;
            boolean webOn = net.lyu323.chmlfrp.BuiltinWeb.isRunning();
            String v = webOn
                    ? rawPing("127.0.0.1", net.lyu323.chmlfrp.BuiltinWeb.port(), false, "/__launcher_ping", 1500)
                    : "STOPPED";
            String pl = v.contains(net.lyu323.chmlfrp.BuiltinWeb.PING_BODY) ? "ok" : (webOn ? "fail" : "stopped");
            p.edit().putString("probeLocal", pl).putLong("probeAt", now).commit();
            maybeRestartWeb(c, p, pl);
        }
        if (now - lastPublicProbeAt > 8000) {
            lastPublicProbeAt = now;
            String dom = cleanDom(firstDomain(c));
            String rawSt = "skip", rawMsg = "";
            if (!isBusy()) { rawMsg = "隧道未运行，跳过公网探活"; }
            else if (dom.length() == 0 || !dom.contains(".")) {
                rawMsg = "该隧道没有公网域名（端口型或未返回 dorp）";
            } else if (!net.lyu323.chmlfrp.BuiltinWeb.isRunning()) {
                rawMsg = "内置网站未启动，跳过公网探活";
            } else {
                // 候选 Host：连接地址 + 官方配置里所有 custom_domains / subdomain。
                // 节点靠 Host 头选 HTTP vhost，只试连接地址容易误判成「页面不存在」。
                java.util.ArrayList<String> hosts = new java.util.ArrayList<String>();
                hosts.add(dom);
                                try {
                    String cfgText = Config.readCurrent(c);
                    String[] eps = Config.endpoints(cfgText);
                    for (int q = 0; q < eps.length && hosts.size() < 4; q++) {
                        String h = cleanDom(eps[q]);
                        if (h.contains(".") && !hosts.contains(h)) hosts.add(h);
                    }
                } catch (Throwable ignored) {}
                String hit = "", anyReply = "", err = "";
                for (int q = 0; q < hosts.size(); q++) {
                    String h = hosts.get(q);
                    String[] hp = splitHostPort(h, 80);
                    String hh = hp[0];
                    int pt = 80;
                    try { pt = Integer.parseInt(hp[1]); } catch (Throwable ignored) {}
                    String v = rawPing(hh, pt, false, "/__launcher_ping", 2500, h);
                    if (v.contains(net.lyu323.chmlfrp.BuiltinWeb.PING_BODY)) { hit = h; break; }
                    if (!v.startsWith("ERR:") && v.length() > 0 && anyReply.length() == 0) anyReply = v;
                    if (v.startsWith("ERR:") && err.length() == 0) err = v;
                    // 80 连不上才试 443，避免每轮多一次 TLS 握手
                    if (v.startsWith("ERR:")) {
                        String v2 = rawPing(hh, 443, true, "/__launcher_ping", 2500, h);
                        if (v2.contains(net.lyu323.chmlfrp.BuiltinWeb.PING_BODY)) { hit = h; break; }
                        if (!v2.startsWith("ERR:") && v2.length() > 0 && anyReply.length() == 0) anyReply = v2;
                    }
                }
                if (hit.length() > 0) {
                    rawSt = "ok"; rawMsg = "公网可访问 · " + hit;
                } else if (anyReply.contains("页面不存在") || anyReply.contains("Powered by ChmlFrp")) {
                    rawSt = "404"; rawMsg = "节点返回「页面不存在」· HTTP Host 未匹配到隧道 vhost";
                } else if (anyReply.length() > 0) {
                    rawSt = "404"; rawMsg = "节点返回了其它页面 · 请求未转发到内置网站";
                } else {
                    rawSt = "fail"; rawMsg = "探测超时或被拒 · " + shortPingErr(err);
                }
            }
            // 去抖：连续 2 次一致才切换，避免 404 / fail 来回横跳
            String committed = p.getString("probePublic", "");
            String pending = p.getString("probePending", "");
            int pc = rawSt.equals(pending) ? p.getInt("probePendingCnt", 0) + 1 : 1;
            p.edit().putString("probePending", rawSt).putInt("probePendingCnt", pc).commit();
            String useSt = committed, useMsg = p.getString("probeMsg", "");
            if (pc >= 2 || "ok".equals(rawSt) || committed.length() == 0 || "skip".equals(committed)) {
                useSt = rawSt; useMsg = rawMsg;
                p.edit().putString("probePublic", rawSt).putString("probeMsg", rawMsg).commit();
            }
            String pl = p.getString("probeLocal", "");
            double flow = Traffic.rxSpeed + Traffic.txSpeed;
            commitTruth(p, isBusy(), isFailed(), useSt, pl, dom, net.lyu323.chmlfrp.BuiltinWeb.port(), flow, p.getString("tunnelState", ""));
        }
    }

    /** 把守护/官方/本地/公网/流量合成一句话，所有 UI 只认这一份。 */
    private static void commitTruth(SharedPreferences p, boolean busy, boolean failed,
                                    String st, String pl, String dom, int webPort,
                                    double flow, String official) {
        boolean hasTraffic = flow > 2048;
        boolean officialUp = official.contains("在线") || official.contains("online")
                || official.equalsIgnoreCase("true") || official.trim().equals("1");
        String state, title, msg, hint, note;
        if (failed) {
            state = net.lyu323.chmlfrp.LinkTruth.NOREPLY; title = "✕ 启动失败";
            msg = "frpc 启动失败"; hint = "查看日志页错误详情"; note = "";
        } else if (!busy) {
            state = net.lyu323.chmlfrp.LinkTruth.IDLE; title = "隧道未运行";
            msg = ""; hint = ""; note = "";
        } else if ("ok".equals(st)) {
            state = net.lyu323.chmlfrp.LinkTruth.OK; title = "✓ 本地与公网均可访问";
            msg = "公网 /__launcher_ping 已拿到内置网站响应 · " + dom;
            hint = ""; note = "";
        } else if ("stopped".equals(pl) || "fail".equals(pl)) {
            state = net.lyu323.chmlfrp.LinkTruth.LOCAL; title = "⚠ 本机服务未响应";
            msg = "内置网站端口 " + webPort + " 未响应 /__launcher_ping";
            hint = "去功能页点「重新拉起网站」，或确认端口与隧道本地地址一致";
            note = "";
        } else if (hasTraffic || officialUp || "404".equals(st)) {
            // 官网在线 / 有实时流量 → 隧道是通的，只是 HTTP 请求没转发到本机。
            // 不再武断写「隧道未注册」「公网未连通」。
            state = net.lyu323.chmlfrp.LinkTruth.VHOST;
            title = "⚠ 隧道已连通 · HTTP 请求未命中本机";
            msg = "节点返回「页面不存在」或探活未拿到内置网站响应；"
                    + (hasTraffic ? "但链路有实时流量，隧道并非未注册。" : "官方显示在线，链路并非不通。");
            hint = "检查隧道类型是否为 http、custom_domains / subdomain 是否与 "
                    + dom + " 一致、本地端口是否 " + webPort + "；也可试 https 访问";
            note = hasTraffic ? "实时 " + flowText(flow) + "/s，链路在传数据"
                              : "官网状态可能延迟 1-2 分钟，以实时流量为准";
        } else {
            state = net.lyu323.chmlfrp.LinkTruth.NOREPLY; title = "⚠ 公网探测无响应";
            msg = "公网 " + dom + " 连接超时或被拒，且当前无实时流量";
            hint = "确认节点可用、域名 DNS 已生效，或点「重新校准」重拉官方配置";
            note = "";
        }
        net.lyu323.chmlfrp.LinkTruth.commit(p, state, title, msg, hint, note);
    }
    private static String flowText(double b) {
        if (b < 1024) return String.format(java.util.Locale.getDefault(), "%.0f B", b);
        if (b < 1048576) return String.format(java.util.Locale.getDefault(), "%.1f KB", b / 1024);
        return String.format(java.util.Locale.getDefault(), "%.1f MB", b / 1048576);
    }

    /** 本地连续 2 次探不到、但落盘状态是「应运行」→ 自动把网站拉回来。 */
        private static void maybeRestartWeb(Context c, SharedPreferences p, String pl) {
        if ("fail".equals(pl) && net.lyu323.chmlfrp.BuiltinWeb.shouldRun(c)) {
            int n = p.getInt("probeLocalFail", 0) + 1;
            p.edit().putInt("probeLocalFail", n).commit();
            if (n >= 2) {
                boolean ok = net.lyu323.chmlfrp.BuiltinWeb.restart(c);
                p.edit().putInt("probeLocalFail", 0)
                        .putInt("autoRecover", p.getInt("autoRecover", 0) + 1)
                        .putString("autoRecoverAt", new java.text.SimpleDateFormat("HH:mm:ss",
                                java.util.Locale.getDefault()).format(new java.util.Date()))
                        .commit();
                append(c, "[网站] 本地探活连续 2 次无响应，已自动重启内置网站 · "
                        + (ok ? "成功" : "失败"));
            }
        } else {
            p.edit().putInt("probeLocalFail", 0).commit();
        }
    }

    /** 去掉 http(s):// 与路径，只留 host[:port]。 */
    private static String cleanDom(String d) {
        if (d == null) return "";
        d = d.trim();
        int i = d.indexOf("://");
        if (i >= 0) d = d.substring(i + 3);
        i = d.indexOf('/');
        if (i >= 0) d = d.substring(0, i);
        return d.trim();
    }
    private static String[] splitHostPort(String d, int defPort) {
        String h = d;
        int p = defPort;
        int c = d.lastIndexOf(':');
        if (c > 0) {
            try { p = Integer.parseInt(d.substring(c + 1)); h = d.substring(0, c); }
            catch (Throwable ignored) {}
        }
        return new String[]{h, String.valueOf(p)};
    }
    /** 简短错误原因，不把几十行堆栈塞进通知。 */
    private static String shortPingErr(String v) {
        if (v == null) return "无响应";
        String x = v.replace('\n', ' ').replace('\r', ' ').trim();
        if (x.startsWith("ERR:")) x = x.substring(4);
        if (x.contains("Cleartext")) return "系统明文限制（已改用裸 Socket 重试）";
        if (x.contains("timeout") || x.contains("timed out")) return "连接超时";
        return x.length() > 62 ? x.substring(0, 62) + "…" : (x.length() > 0 ? x : "无响应");
    }

    /**
     * 第十九步：裸 Socket 发 HTTP/1.1，不经过 HttpURLConnection。
     * targetSdk 35 默认禁止明文 HTTP，HttpURLConnection 会抛
     * "Cleartext HTTP traffic to xxx not permitted"，把「能连上」误报成「公网无响应」。
     * 原生 Socket 不受 NetworkSecurityPolicy 的明文检查，能真实探到节点返回的页面。
     */
    private static String rawPing(String host, int port, boolean tls,
                                  String path, int timeout) {
        return rawPing(host, port, tls, path, timeout, host);
    }
    /** hostHeader 与连的 host 可以不同：HTTP 隧道靠 Host 头选 vhost。 */
    private static String rawPing(String host, int port, boolean tls,
                                  String path, int timeout, String hostHeader) {
        java.net.Socket sk = null;
        try {
            if (tls) {
                javax.net.ssl.SSLSocket s = (javax.net.ssl.SSLSocket)
                        javax.net.ssl.SSLSocketFactory.getDefault().createSocket();
                s.connect(new java.net.InetSocketAddress(host, port), timeout);
                s.setSoTimeout(timeout);
                s.startHandshake();
                sk = s;
            } else {
                sk = new java.net.Socket();
                sk.connect(new java.net.InetSocketAddress(host, port), timeout);
                sk.setSoTimeout(timeout);
            }
            String req = "GET " + path + " HTTP/1.1\r\n"
                    + "Host: " + hostHeader + "\r\n"
                    + "User-Agent: LauncherProbe/1.0\r\n"
                    + "Accept: */*\r\nConnection: close\r\n\r\n";
            sk.getOutputStream().write(req.getBytes("UTF-8"));
            sk.getOutputStream().flush();
            java.io.InputStream is = sk.getInputStream();
            java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[1024];
            int n, total = 0;
            while (total < 4096 && (n = is.read(buf)) > 0) {
                bos.write(buf, 0, n); total += n;
            }
            return new String(bos.toByteArray(), "UTF-8");
        } catch (Throwable t) {
            String m = t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage();
            return "ERR:" + m;
        } finally {
            if (sk != null) try { sk.close(); } catch (Throwable ignored) {}
        }
    }
    // ============================================================ 第十八步结束

    private Notification buildNotification() {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationManager nm =
                    (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            NotificationChannel ch = new NotificationChannel(
                    "frp", "隧道服务", NotificationManager.IMPORTANCE_LOW);
            ch.setDescription("隧道状态、连接地址与实时流量");
            nm.createNotificationChannel(ch);
        }

        SharedPreferences sp = prefs(this);
        // 服务可能由开机广播单独拉起，此时 Activity 没运行，静态色板需自行初始化
        Ui.apply(Theme.resolve(this, sp.getInt("themeId", 0)));
        final boolean themeColor = sp.getBoolean("notifyThemeColor", true);
        final boolean binary = sp.getBoolean("binaryUnits", true);
        final boolean full = sp.getBoolean("notifyFull", true);
        // 全量/紧凑开关只作为预设，具体行由字段掩码决定
        final long fields = full ? NotifyFields.read(sp) : NotifyFields.compact();
        final String collapsed = sp.getString("notifyCollapsed", "speed");
        Kernel.Info ki = Kernel.cached();
        String netType = netType();
        String themeName = Theme.of(sp.getInt("themeId", 0)).name;

        String cfg = Config.readCurrent(this);
        String ep = Config.resolveEndpoint(this);
        String host = ep.length() > 0 ? Config.displayHost(ep) : "未设置";
        String name = Config.summary(this);
        // 隐私模式：通知里不露出真实域名与隧道名
        host = Privacy.endpoint(this, host);
        name = Privacy.tunnelName(this, name);
        String id = sp.getString("tunnelId", "").trim();
        String node = sp.getString("tunnelNode", "").trim();
        String type = Config.proxyType(cfg);
        if (type.length() == 0) type = sp.getString("tunnelType", "").trim();
        String[] la = Config.localAddr(cfg);
        String local = la[0] + (la[1].length() > 0 ? ":" + la[1] : "");
        String conn = sp.getString("tunnelConn", "").trim();
        String pstate = sp.getString("tunnelState", "").trim();
        String kernel = "未知".equals(ki.version) ? "检测中" : ki.version;
        String state = userStopped ? "■ 停止中" : phase();
        String up = Units.speed(Traffic.txSpeed, binary);
        String down = Units.speed(Traffic.rxSpeed, binary);
        long[] tot = Traffic.grandTotal();
        String uptime = guardUptime().length() > 0 ? guardUptime() : "00:00";
        String watchdog = sp.getBoolean("watchdog", true)
                ? "开启 · 上限 " + maxRestart(this) + " 次" : "关闭";
        final String detailLine = isFailed() ? lastError
                : (waiting ? "第 " + reconnectAttempt + " / " + reconnectMax + " 次重连 · "
                        + firstErrorLine(lastFatal.length() > 0 ? lastFatal : "等待节点响应")
                        : (starting ? "正在连接节点…" : ""));
        int proxyCount = totalProxyCount();
        final int density = sp.getInt("notifyDensity", 0);  // 0紧凑 1标准 2全量
        final boolean silentMode = Privacy.silent(this);

        // PendingIntent：返回 App / 停止 / 打开地址 / 复制地址
        Intent it = new Intent(this, MainActivity.class);
        PendingIntent pi = PendingIntent.getActivity(this, 0, it,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Intent stop = new Intent(this, FrpService.class).setAction(ACTION_STOP);
        PendingIntent stopPi = PendingIntent.getService(this, 1, stop,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Intent startTunnel = new Intent(this, ActionReceiver.class)
                .setAction(ActionReceiver.ACTION_START_TUNNEL);
        PendingIntent startPi = PendingIntent.getBroadcast(this, 4, startTunnel,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Intent restartTunnel = new Intent(this, ActionReceiver.class)
                .setAction(ActionReceiver.ACTION_RESTART_TUNNEL);
        PendingIntent restartPi = PendingIntent.getBroadcast(this, 5, restartTunnel,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Intent openLog = new Intent(this, ActionReceiver.class)
                .setAction(ActionReceiver.ACTION_OPEN_LOG);
        PendingIntent logPi = PendingIntent.getBroadcast(this, 6, openLog,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Intent copyAll = new Intent(this, ActionReceiver.class)
                .setAction(ActionReceiver.ACTION_COPY_ALL);
        PendingIntent copyAllPi = PendingIntent.getBroadcast(this, 7, copyAll,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Intent tunnels = new Intent(this, ActionReceiver.class)
                .setAction(ActionReceiver.ACTION_TUNNELS);
        PendingIntent tunnelsPi = PendingIntent.getBroadcast(this, 8, tunnels,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Intent silentToggle = new Intent(this, ActionReceiver.class)
                .setAction(ActionReceiver.ACTION_TOGGLE_SILENT);
        PendingIntent silentPi = PendingIntent.getBroadcast(this, 9, silentToggle,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Intent copy = new Intent(this, ActionReceiver.class)
                .setAction(ActionReceiver.ACTION_COPY_ADDR);
        PendingIntent copyPi = PendingIntent.getBroadcast(this, 2, copy,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Intent view;
        if (ep.length() > 0) {
            view = new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(Config.urlOf(ep)));
            view.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        } else {
            view = new Intent(this, MainActivity.class);
        }
        PendingIntent openPi = PendingIntent.getActivity(this, 3, view,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);

        String title = "ChmlFrp · " + state
                + (proxyCount > 1 ? " · " + proxyCount + " 条隧道" : "");
        final boolean onlyWeb = !(running || waiting) && net.lyu323.chmlfrp.BuiltinWeb.isRunning();
        if (onlyWeb) title = "内置网站 · ● 运行中 · 端口 " + net.lyu323.chmlfrp.BuiltinWeb.port();
        String line;
        if ("addr".equals(collapsed)) {
            line = host.length() > 0 ? host : "↑ " + up + "  ↓ " + down;
        } else if ("tunnel".equals(collapsed)) {
            line = (name.length() > 0 ? name : "隧道") + " · " + up + " / " + down;
        } else if ("node".equals(collapsed)) {
            line = (node.length() > 0 ? node : "—") + " · " + up + " / " + down;
        } else {
            line = (name.length() > 0 ? name + " · " : "")
                    + "↑ " + up + "  ↓ " + down;
        }

        if (onlyWeb) line = "http://127.0.0.1:" + net.lyu323.chmlfrp.BuiltinWeb.port()
                + " · 访问 " + net.lyu323.chmlfrp.BuiltinWeb.hits() + " 次";

        if (isBusy())
            line = line + "  \u00b7  \u5df2\u8fd0\u884c " + uptime
                    + (waiting ? "  \u00b7  \u91cd\u8fde " + reconnectAttempt + "/" + reconnectMax : "");
        else if (isFailed())
            line = "\u542f\u52a8\u5931\u8d25  \u00b7  " + lastError;

        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) b = new Notification.Builder(this, "frp");
        else b = new Notification.Builder(this);
        android.graphics.drawable.Icon icon = NotifyIcon.create(this);
        if (icon != null) b.setSmallIcon(icon);
        else b.setSmallIcon(android.R.drawable.stat_sys_upload);
        if (themeColor) {
            b.setColor(Ui.BLUE);
            // 深色 / 玻璃主题下 colorized 会把整条通知染成蓝紫，
            // 系统据此给 Action 文字配了低对比色（截图里几乎看不清）。
            // 只在浅色主题启用；暗色一律交给系统保证对比度。
            if (Build.VERSION.SDK_INT >= 26 && !Ui.DARK && !Ui.GLASS
                    && !Privacy.silent(this)) b.setColorized(true);
        }
        if (Build.VERSION.SDK_INT < 26 && Privacy.silent(this))
            b.setPriority(Notification.PRIORITY_MIN);
        b.setVisibility(Privacy.lockPrivate(this)
                ? Notification.VISIBILITY_PRIVATE : Notification.VISIBILITY_PUBLIC);
        b.setContentTitle(title)
                .setContentText(line)
                .setContentIntent(pi)
                .setOngoing(!isFailed())
                .setOnlyAlertOnce(true)
                .setVisibility(Notification.VISIBILITY_PUBLIC);
        if (guardStartedAt > 0) {
            b.setWhen(guardStartedAt);
            b.setShowWhen(true);
            b.setSubText("\u5f00\u59cb " + guardStartShort()
                    + "  \u00b7  \u5df2\u8fd0\u884c " + uptime
                    + (waiting ? "  \u00b7  \u91cd\u8fde " + reconnectAttempt + "/" + reconnectMax : "")
                    + (isFailed() ? "  \u00b7  \u542f\u52a8\u5931\u8d25" : ""));
        } else if (node.length() > 0) b.setSubText(node);

        // 展开内容按「密度」生成：OriginOS 等 ROM 对 BigTextStyle 行数有硬上限
        // （截图里只显示到「守护 关闭」就被截断了），默认紧凑只给 5 行关键信息。
        StringBuilder big = new StringBuilder();
        if (guardStartedAt > 0) {
            big.append("\u5f00\u59cb  ").append(guardStartText()).append('\n');
            big.append("\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500").append('\n');
        }
        if (detailLine.length() > 0)
            big.append("\u9636\u6bb5  ").append(detailLine).append('\n');
        if (density == 0 || silentMode) {
            big.append(state).append("  \u00b7  \u5df2\u8fd0\u884c ").append(uptime);
            if (proxyCount > 1) big.append(" · ").append(proxyCount).append(" 条隧道");
            big.append('\n');
            big.append("隧道  ").append(name.length() > 0 ? name : "—").append('\n');
            big.append("节点  ").append(node.length() > 0 ? node : "—")
               .append(" · ").append(type.length() > 0 ? type : "—").append('\n');
            big.append("地址  ").append(host.length() > 0 ? host : "—").append('\n');
            big.append("实时  ↑ ").append(up).append("   ↓ ").append(down);
            if (proxyCount > 1) {
                String apn = allProxyNamesLine();
                if (apn.length() > 0) big.append('\n').append("多隧道  ").append(apn);
            }
        } else {
            boolean f = density == 2;
            if (NotifyFields.has(fields, "state"))
                big.append(state).append(" · 已运行 ").append(uptime).append('\n');
            if (proxyCount > 1) {
                big.append("条数  ").append(proxyCount).append(" 条隧道同时运行\n");
                String apn2 = allProxyNamesLine();
                if (apn2.length() > 0) big.append("全部隧道  ").append(apn2).append('\n');
            }
            if (NotifyFields.has(fields, "tunnel"))
                big.append("隧道  ").append(name.length() > 0 ? name : "—").append('\n');
            if (NotifyFields.has(fields, "node"))
                big.append("节点  ").append(node.length() > 0 ? node : "—")
                   .append(" · ").append(type.length() > 0 ? type : "—").append('\n');
            if (NotifyFields.has(fields, "local"))
                big.append("本地  ").append(local).append('\n');
            if (NotifyFields.has(fields, "addr"))
                big.append("地址  ").append(host.length() > 0 ? host : "—").append('\n');
            if (f && NotifyFields.has(fields, "kernel"))
                big.append("内核  ").append(kernel).append('\n');
            if (f && NotifyFields.has(fields, "guard"))
                big.append("守护  ").append(watchdog).append('\n');
            if (f && NotifyFields.has(fields, "net"))
                big.append("网络  ").append(netType).append('\n');
            if (NotifyFields.has(fields, "realtime"))
                big.append("实时  ↑ ").append(up).append("   ↓ ").append(down).append('\n');
            if (f && NotifyFields.has(fields, "session"))
                big.append("本次  ↑ ").append(Units.bytes(Traffic.sessionTx, binary))
                   .append("   ↓ ").append(Units.bytes(Traffic.sessionRx, binary)).append('\n');
            if (f && NotifyFields.has(fields, "total"))
                big.append("累计  ↑ ").append(Units.bytes(tot[1], binary))
                   .append("   ↓ ").append(Units.bytes(tot[0], binary)).append('\n');
        }
        if (net.lyu323.chmlfrp.BuiltinWeb.isRunning()) {
            big.append("\n\n内置网站  ● 运行中 · 端口 ").append(net.lyu323.chmlfrp.BuiltinWeb.port())
               .append(" · 访问 ").append(net.lyu323.chmlfrp.BuiltinWeb.hits()).append(" 次")
               .append("\n地址  http://127.0.0.1:").append(net.lyu323.chmlfrp.BuiltinWeb.port());
        }
        if (!Traffic.available) big.append("\n设备不支持 UID 流量统计");
        big.append("\n\n\u25b8 \u70b9\u6b64\u8fd4\u56de\u542f\u52a8\u5668  \u00b7  \u4e0b\u65b9\u6309\u94ae\u53ef\u76f4\u63a5\u542f\u505c / \u590d\u5236 / \u770b\u65e5\u5fd7");

        b.setStyle(new Notification.BigTextStyle()
                .setBigContentTitle(title)
                .setSummaryText(host)
                .bigText(styledBig(big.toString().trim())));

        if (Build.VERSION.SDK_INT >= 20) {
            boolean on = running || waiting;
            int set = sp.getInt("notifyActionSet", 0);
            // 第一颗固定是启停
            b.addAction(new Notification.Action.Builder(
                    on ? android.R.drawable.ic_media_pause
                       : android.R.drawable.ic_media_play,
                    on ? "停止" : "▶ 启动隧道",
                    on ? stopPi : startPi).build());
            if (set == 1) {          // 地址向
                b.addAction(new Notification.Action.Builder(
                        android.R.drawable.ic_menu_view, "打开地址", openPi).build());
                b.addAction(new Notification.Action.Builder(
                        android.R.drawable.ic_menu_save, "复制地址", copyPi).build());
            } else if (set == 2) {  // 排障向
                b.addAction(new Notification.Action.Builder(
                        android.R.drawable.ic_menu_agenda, "看日志", logPi).build());
                b.addAction(new Notification.Action.Builder(
                        android.R.drawable.ic_menu_sort_alphabetically,
                        "隧道列表", tunnelsPi).build());
            } else if (set == 3) {  // 隐私向
                b.addAction(new Notification.Action.Builder(
                        android.R.drawable.ic_menu_save, "复制全部", copyAllPi).build());
                b.addAction(new Notification.Action.Builder(
                        android.R.drawable.ic_lock_silent_mode, "静默",
                        silentPi).build());
            } else if (set == 4) {  // 多隧道
                b.addAction(new Notification.Action.Builder(
                        android.R.drawable.ic_menu_sort_alphabetically,
                        "隧道列表", tunnelsPi).build());
                b.addAction(new Notification.Action.Builder(
                        android.R.drawable.ic_menu_save, "复制全部", copyAllPi).build());
            } else {                // 默认：重启（未运行时给隧道列表）+ 复制全部
                b.addAction(new Notification.Action.Builder(
                        android.R.drawable.ic_media_ff,
                        on ? "⟳ 重启" : "隧道列表",
                        on ? restartPi : tunnelsPi).build());
                b.addAction(new Notification.Action.Builder(
                        android.R.drawable.ic_menu_save, "复制全部", copyAllPi).build());
            }
        }
        return b.build();
    }

    /** 独立事件通知：掉线 / 重连 / 流量阈值，不覆盖常驻前台服务通知。 */
    private void postEvent(String title, String text) {
        if (!prefs(this).getBoolean("notifyEvents", true)) return;
        try {
            Ui.apply(Theme.resolve(this, prefs(this).getInt("themeId", 0)));
            Notification.Builder b;
            if (Build.VERSION.SDK_INT >= 26) {
                NotificationManager nm = (NotificationManager)
                        getSystemService(Context.NOTIFICATION_SERVICE);
                NotificationChannel ch = new NotificationChannel(
                        "frp_event", "隧道事件", NotificationManager.IMPORTANCE_DEFAULT);
                ch.setDescription("掉线重连、流量阈值等可清除提醒");
                nm.createNotificationChannel(ch);
                b = new Notification.Builder(this, "frp_event");
            } else b = new Notification.Builder(this);
            android.graphics.drawable.Icon icon = NotifyIcon.create(this);
            b.setSmallIcon(icon != null ? icon
                    : android.graphics.drawable.Icon.createWithResource(this,
                        android.R.drawable.stat_sys_upload));
            Intent back = new Intent(this, MainActivity.class)
                    .putExtra("fromNotify", true).putExtra("page", 2);
            PendingIntent pi = PendingIntent.getActivity(this, 10, back,
                    PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            b.setContentTitle(title).setContentText(text)
                    .setContentIntent(pi).setAutoCancel(true)
                    .setOnlyAlertOnce(true)
                    .setVisibility(Notification.VISIBILITY_PRIVATE);
            NotificationManager nm = (NotificationManager)
                    getSystemService(Context.NOTIFICATION_SERVICE);
            nm.notify(ActionReceiver.EVENT_NOTIFY_ID, b.build());
        } catch (Exception ignored) {}
    }

    /** 停止后保留的待机通知：不需要打开 App，点一下就重新运行。 */
    private void showIdleNotification() {
        if (!prefs(this).getBoolean("notifyIdle", true)) return;
        try {
            Ui.apply(Theme.resolve(this, prefs(this).getInt("themeId", 0)));
            Intent startTunnel = new Intent(this, ActionReceiver.class)
                    .setAction(ActionReceiver.ACTION_START_TUNNEL);
            PendingIntent startPi = PendingIntent.getBroadcast(this, 4, startTunnel,
                    PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            Intent back = new Intent(this, MainActivity.class);
            PendingIntent backPi = PendingIntent.getActivity(this, 0, back,
                    PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);

            Notification.Builder b;
            if (Build.VERSION.SDK_INT >= 26) b = new Notification.Builder(this, "frp");
            else b = new Notification.Builder(this);
            android.graphics.drawable.Icon icon = NotifyIcon.create(this);
            b.setSmallIcon(icon != null ? icon
                    : android.graphics.drawable.Icon.createWithResource(this,
                        android.R.drawable.stat_sys_upload));
            b.setContentTitle("ChmlFrp · ○ 未运行")
                    .setContentText("点「启动隧道」即可连上（不用打开 App）")
                    .setContentIntent(backPi)
                    .setOngoing(false)
                    .setAutoCancel(false)
                    .setOnlyAlertOnce(true)
                    .setVisibility(Privacy.lockPrivate(this)
                            ? Notification.VISIBILITY_PRIVATE
                            : Notification.VISIBILITY_PUBLIC);
            if (prefs(this).getBoolean("notifyThemeColor", true)) b.setColor(Ui.BLUE);
            if (Build.VERSION.SDK_INT >= 20) {
                b.addAction(new Notification.Action.Builder(
                        android.R.drawable.ic_media_play, "▶ 启动隧道", startPi).build());
            }
            NotificationManager nm = (NotificationManager)
                    getSystemService(Context.NOTIFICATION_SERVICE);
            nm.notify(ActionReceiver.IDLE_NOTIFY_ID, b.build());
        } catch (Exception ignored) {}
    }
}
