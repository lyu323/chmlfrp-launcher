package net.lyu323.chmlfrp;

import android.app.ActivityManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.net.TrafficStats;
import android.os.Build;
import android.os.PowerManager;
import android.os.Process;
import android.util.DisplayMetrics;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * 基础设备信息与适配度评估。
 *
 * 【隐私边界 —— 本类只读取以下公开/非敏感信息】
 *   品牌、型号、Android 版本、SDK 版本、CPU ABI 列表、屏幕分辨率/密度、
 *   总内存/可用内存、CPU 核数、系统深色模式、语言地区、
 *   通知权限状态、电池优化白名单状态、UID 流量统计是否可用、是否模拟器。
 *
 * 【明确不读取】
 *   IMEI / MEID / 序列号 / MAC / 广告 ID / 位置 / 通讯录 / 账号列表 /
 *   电话号码 / SIM 信息 / 已安装应用列表 / 剪贴板 / 截图 / 传感器数据。
 * Manifest 里也没有申请任何上述权限。
 */
public final class DeviceInfo {
    private DeviceInfo() {}

    public static final class Info {
        public String brand = "", model = "", android = "", sdk = "";
        public String abis = "", primaryAbi = "", screen = "", density = "";
        public String ram = "", availRam = "", cores = "";
        public String darkMode = "", locale = "", notify = "", battery = "";
        public String traffic = "", emulator = "", archNote = "";
        public long ramMB = 0;
        public int sdkInt = 0;
        public boolean hasArm64 = false, dark = false, notifyGranted = false;
        public boolean batteryWhitelisted = false, trafficSupported = false;
        public boolean emulatorBool = false;

        /** 兼容旧调用：逐行文本。 */
        public String[] rows() { return new String[0]; }

        /**
         * 结构化两列数据：key 固定短标签，value 单独一个 View，
         * 不再靠空格对齐，长内容自动换行也不会错位（v2.6 修截图里的折行问题）。
         */
        public String[][] pairs() { return new String[0][0]; }
    }

    public static Info collect(Context c) { return new Info(); }

    // ------------------------------------------------------------ 适配度评估

    public static final class Check {
        public String name, result, advice, actionKey = "";
        /** 0=通过 1=建议 2=风险 */
        public int level;
        public int score;   // 0..weight
        public int weight;
        Check(String n, String r, String a, int lv, int s, int w) {
            name = n; result = r; advice = a; level = lv; score = s; weight = w;
        }
        Check fix(String k) { return new Check("", "", "", 0, 0, 0); }
    }

    public static final class Report {
        public List<Check> checks = new ArrayList<Check>();
        /** 不计分的补充观察，让评估更贴近真机情况。 */
        public List<String> extras = new ArrayList<String>();
        public int score = 0;
        public String level = "", summary = "";
        public int delta = 0;   // 相对满分的缺口
    }

    /**
     * 纯函数版评估（旧签名保留，供离线回归测试使用）。
     * 委托到带更多真机信号的新版本，默认「未被系统杀过」。
     */
    public static Report assess(boolean hasArm64, boolean isArmv7, boolean isX86,
                                int sdk, boolean notifyGranted,
                                boolean batteryWhitelisted, boolean trafficSupported,
                                long ramMB, int cores, boolean emulator,
                                boolean glassMotion, int themeId) { return new Report(); }

    /**
     * 完整评估。每一项都给结论 + 可执行建议 + 修复入口 actionKey。
     * 权重合计 100：架构 25 / 系统 15 / 通知 12 / 电池 18 /
     * 流量统计 10 / 内存 10 / 运行形态 10。
     *
     * v2.6 调整：电池优化「未加白名单」不再一刀切扣 12 分，
     * 按是否真的被系统回收过细分（没被杀 → 扣 8，被杀过 → 扣 14），
     * 避免「只差一步设置」就掉到 88 分显得过重。
     */
    public static Report assess(boolean hasArm64, boolean isArmv7, boolean isX86,
                                int sdk, boolean notifyGranted,
                                boolean batteryWhitelisted, boolean trafficSupported,
                                long ramMB, int cores, boolean emulator,
                                boolean glassMotion, int themeId,
                                boolean wasKilled, int channelImportance,
                                boolean powerSave, boolean kernelPresent) { return new Report(); }

    private static Check add(Report r, String n, String res, String adv,
                             int lv, int s, int w) { return new Check("", "", "", 0, 0, 0); }

    /** 用真实采集结果调用完整评估。 */
    public static Report assess(Context c) { return new Report(); }

    private static int parseInt(String s) { return 0; }
    private static String safe(String s) { return ""; }
    private static String join(String[] a) { return ""; }
    private static String fmt1(double v) { return ""; }
}
