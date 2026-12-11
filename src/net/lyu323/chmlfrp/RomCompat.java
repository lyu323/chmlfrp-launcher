package net.lyu323.chmlfrp;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.PowerManager;
import android.provider.Settings;

/**
 * 第十九步：ROM / 后台策略自动适配。
 * 只做检测与引导，不改 Manifest、不加权限；电池白名单权限原先已声明，
 * 因此可直接弹系统对话框，不必只跳设置列表。
 */
public final class RomCompat {
    private RomCompat() {}

    private static String prop(String k) {
        try {
            Class<?> c = Class.forName("android.os.SystemProperties");
            return (String) c.getMethod("get", String.class).invoke(null, k);
        } catch (Throwable t) { return ""; }
    }
    public static String rom() {
        String m = (Build.MANUFACTURER == null ? "" : Build.MANUFACTURER).toLowerCase();
        String b = (Build.BRAND == null ? "" : Build.BRAND).toLowerCase();
        String miui = prop("ro.miui.ui.version.name");
        String hy = prop("ro.build.version.hyperos");
        String oppo = prop("ro.build.version.opporom");
        String vivo = prop("ro.vivo.os.version");
        String emui = prop("ro.build.version.emui");
        String hw = prop("hw_sc.build.platform.version");
        if (hy.length() > 0) return "Xiaomi HyperOS " + hy;
        if (miui.length() > 0) return "MIUI " + miui;
        if (m.contains("xiaomi") || m.contains("redmi") || b.contains("xiaomi")) return "小米 / MIUI";
        if (oppo.length() > 0 || m.contains("oppo") || b.contains("oppo")) return "OPPO ColorOS";
        if (m.contains("realme") || b.contains("realme")) return "realme UI";
        if (m.contains("oneplus") || b.contains("oneplus")) return "一加 / ColorOS";
        if (vivo.length() > 0 || m.contains("vivo") || b.contains("vivo")) return "vivo OriginOS / Funtouch";
        if (emui.length() > 0 || hw.length() > 0 || m.contains("huawei") || m.contains("honor"))
            return "HarmonyOS / EMUI";
        if (m.contains("samsung")) return "Samsung One UI";
        if (m.contains("meizu")) return "Flyme";
        return "原生 / 其他 Android " + Build.VERSION.RELEASE;
    }
    public static boolean batteryOk(Context c) {
        try {
            if (Build.VERSION.SDK_INT < 23) return true;
            PowerManager pm = (PowerManager) c.getSystemService(Context.POWER_SERVICE);
            return pm.isIgnoringBatteryOptimizations(c.getPackageName());
        } catch (Throwable t) { return false; }
    }
    public static void requestBattery(Activity a) {
        try {
            a.startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:" + a.getPackageName())));
            return;
        } catch (Throwable ignored) {}
        try {
            a.startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
        } catch (Throwable ignored) {}
    }
    /** 厂商自启动 / 后台高耗电设置；打不开就回退到应用详情页。 */
    public static boolean openVendor(Activity a) {
        String[][] cand = {
            {"com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"},
            {"com.miui.securitycenter", "com.miui.powerkeeper.PowerKeeperService"},
            {"com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity"},
            {"com.coloros.safecenter", "com.coloros.safecenter.startupapp.StartupAppListActivity"},
            {"com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"},
            {"com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"},
            {"com.huawei.systemmanager", "com.huawei.systemmanager.optimize.process.ProtectActivity"},
            {"com.samsung.android.lool", "com.samsung.android.sm.ui.battery.BatteryActivity"}
        };
        for (int i = 0; i < cand.length; i++) {
            try {
                Intent it = new Intent();
                it.setClassName(cand[i][0], cand[i][1]);
                it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                a.startActivity(it);
                return true;
            } catch (Throwable ignored) {}
        }
        try {
            a.startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + a.getPackageName())));
            return true;
        } catch (Throwable t) { return false; }
    }
    public static String hint() {
        String r = rom();
        if (r.contains("HyperOS") || r.contains("MIUI") || r.contains("小米"))
            return "建议：自启动开启 · 省电策略选「无限制」· 多任务里下拉卡片加锁";
        if (r.contains("ColorOS") || r.contains("realme") || r.contains("一加"))
            return "建议：允许自动启动 / 关联启动 · 关闭「睡眠待机优化」· 后台锁定";
        if (r.contains("OriginOS") || r.contains("vivo"))
            return "建议：后台高耗电允许 · i管家白名单 · 多任务加锁";
        if (r.contains("HarmonyOS") || r.contains("EMUI"))
            return "建议：启动管理里关掉「自动管理」，手动全开 · 多任务加锁";
        return "建议：电池优化选「不优化」· 多任务里锁定本 App";
    }
    public static String batteryLine(Context c) {
        return batteryOk(c) ? "✓ 已放行（Doze 不限制）" : "⚠ 未放行，后台可能被冻结";
    }
}
