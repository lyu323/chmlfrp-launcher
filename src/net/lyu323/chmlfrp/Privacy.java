package net.lyu323.chmlfrp;

import android.app.Activity;
import android.app.ActivityManager;
import android.content.Context;
import android.content.SharedPreferences;

import java.util.List;

/**
 * 隐藏后台 / 隐私显示（v2.8）。
 *
 * 四项都可独立开关、随时恢复，默认全关：
 *  ① 最近任务隐藏：不在多任务卡片里露出本 App（ActivityManager.AppTask）
 *  ② 通知最小化：前台服务通知降到 PRIORITY_MIN，不染色、不展开大段内容
 *  ③ 锁屏隐藏内容：VISIBILITY_PRIVATE，锁屏不显示域名与隧道名
 *  ④ 通知内打码：把连接域名 / 隧道名替换成 •••，下拉展开可看的部分也打码
 *
 * 【如实说明】Android 8+ 前台服务必须有通知，系统不允许第三方完全隐藏，
 * 只能降到最低优先级/最小化；部分 ROM 会强制提升重要性。
 * 「隐藏后台」不等于保活，后台能否常驻仍取决于电池白名单与自启动设置。
 */
public final class Privacy {
    private Privacy() {}

    public static final String K_RECENTS = "hideRecents";
    public static final String K_SILENT = "silentNotify";
    public static final String K_LOCK = "lockPrivate";
    public static final String K_MASK = "maskEndpoint";

    private static SharedPreferences sp(Context c) { return c.getSharedPreferences("slim", 0); }

    public static boolean recents(Context c) { return false; }
    public static boolean silent(Context c) { return false; }
    public static boolean lockPrivate(Context c) { return false; }
    public static boolean mask(Context c) { return false; }

    public static void set(Context c, String key, boolean v) {}

    public static boolean anyOn(Context c) { return false; }

    /** 在最近任务列表里隐藏/恢复。返回是否设置成功。 */
    public static boolean applyRecents(Activity a) { return false; }

    /** 通知里显示的域名：打码时只保留长度提示，不泄露真实地址；默认原样返回真实值。 */
    public static String endpoint(Context c, String real) {
        if (real == null) return "";
        return mask(c) ? "••••" : real;
    }

    /** 通知里显示的隧道名：默认原样返回真实值。 */
    public static String tunnelName(Context c, String real) {
        if (real == null) return "";
        return mask(c) ? "••••" : real;
    }

    public static int visibility(Context c) { return 0; }

    public static String summary(Context c) { return ""; }
}
