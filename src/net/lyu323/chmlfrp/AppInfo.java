package net.lyu323.chmlfrp;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.os.Build;

import java.io.File;
import java.io.FileInputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * 【新手导读 ①】ChmlFrp 启动器 的「身份证 + 自检器」。
 *
 * 这次同步统一启动器 v4.0.7 的改动，核心思想是：**版本号只写在一个地方**。
 * 以前 UpdateChecker.APP_VERSION、AndroidManifest.xml、build.sh 三处各写一份，
 * 结果 Cpolar 仓库里 Manifest 是 1.4.0、UpdateChecker 却还是 1.3.0，
 * 用户看到的版本号对不上。现在统一读这里的 VERSION。
 *
 * 这个类只做两件事：
 * <ol>
 *   <li>存常量：版本、名称、内核文件名、能力清单</li>
 *   <li>{@link #report(Context)}：运行时把「系统装了什么版本 / 什么 ABI /
 *       内核是不是真的存在」实测出来，拼成一段能直接显示的文字</li>
 * </ol>
 *
 * 它不碰任何 UI、不联网、不启动服务，所以随时可以调用，也不会崩。
 */
public final class AppInfo {

    private AppInfo() {}

    /** 版本号：改版本时只改这里，再同步 Manifest 与 build.sh。 */
    public static final String VERSION = "3.3.4";
    public static final int VERSION_CODE = 21;
    public static final String NAME = "ChmlFrp 启动器";
    public static final String KERNEL = "libfrpc.so";
    public static final String REPO = "https://github.com/lyu323/chmlfrp-launcher";

    /** 能力清单：加功能时在这里加一行，自检报告自动多一条。 */
    public static final String[] FEATURES = {
        "多隧道批量启动 / 多选",
        "面板 OAuth 授权登录",
        "节点列表与延迟探测",
        "每日签到与积分提醒",
        "守护进程 / 断线自动重连",
        "配置快照与一键回滚",
        "启动前预检（ELF / 令牌 / 权限）",
        "通知栏 15 字段 / 快捷磁贴",
        "3D 启动特效 / 21 套主题",
        "版本自检（自动识别）",
    };

    /** 生成自检报告。失败一律退化成「未知」，绝不抛异常。 */
    public static String report(Context c) {
        StringBuilder b = new StringBuilder();
        b.append("🔍 ").append(NAME).append(" · 版本自检\n");
        b.append("全部数值运行时读取，非写死文案\n\n");

        b.append("── 版本（自动识别）──\n");
        b.append("  代码版本      v").append(VERSION)
         .append("  (code ").append(VERSION_CODE).append(")\n");
        try {
            PackageInfo pi = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
            b.append("  系统已装      ").append(pi.versionName)
             .append("  (code ").append(pi.versionCode).append(")\n");
            b.append("  一致性        ")
             .append(VERSION.equals(pi.versionName) ? "✓ 一致" : "⚠ 不一致，可能覆盖安装未完成")
             .append('\n');
        } catch (Throwable ignored) { b.append("  系统已装      未知\n"); }

        b.append("\n── 设备 / 包型（实测）──\n");
        b.append("  系统          Android ").append(Build.VERSION.RELEASE)
         .append(" (SDK ").append(Build.VERSION.SDK_INT).append(")\n");
        StringBuilder ab = new StringBuilder();
        try {
            String[] a = Build.SUPPORTED_ABIS;
            for (int i = 0; i < a.length; i++) {
                if (i > 0) ab.append(" / ");
                ab.append(a[i]);
            }
        } catch (Throwable ignored) { ab.append("未知"); }
        b.append("  设备 ABI      ").append(ab).append('\n');
        List<String> inApk = abisInApk(c);
        b.append("  APK 内 ABI    ").append(join(inApk)).append('\n');
        b.append("  包型          ").append(inApk.size() <= 1 ? "单 ABI 轻量包" : "多 ABI 兼容包")
         .append('\n');

        b.append("\n── 内核（实测 ELF 头）──\n");
        try {
            File dir = new File(c.getApplicationInfo().nativeLibraryDir);
            File f = new File(dir, KERNEL);
            b.append("  路径          ").append(f.getAbsolutePath()).append('\n');
            b.append("  状态          ").append(f.exists()
                    ? "✓ 已解压 · " + fmtSize(f.length()) : "✗ 缺失，请导入对应架构内核")
             .append('\n');
            b.append("  架构          ").append(describeElf(f)).append('\n');
        } catch (Throwable ignored) { b.append("  内核          读取失败\n"); }

        b.append("\n── 本 App 能力清单（读自 AppInfo.FEATURES）──\n");
        for (String f : FEATURES) b.append("  ✓ ").append(f).append('\n');
        b.append("\n── 与统一启动器的关系 ──\n")
         .append("  本仓库是独立 App（包名 ").append(c.getPackageName()).append("）；\n")
         .append("  统一隧道启动器把这套控制台原样内嵌进一个 APK，两边功能保持同步。\n")
         .append("  主包 / -allabi 的区别只在「多带几份内核」，代码与功能完全相同。\n");
        return b.toString();
    }

    /** 打开 APK（zip）数 lib/ 下的 ABI 目录。 */
    private static List<String> abisInApk(Context c) {
        Set<String> set = new LinkedHashSet<String>();
        ZipFile z = null;
        try {
            z = new ZipFile(c.getApplicationInfo().sourceDir);
            java.util.Enumeration<? extends ZipEntry> en = z.entries();
            while (en.hasMoreElements()) {
                String n = en.nextElement().getName();
                if (!n.startsWith("lib/")) continue;
                String[] p = n.split("/");
                if (p.length >= 3 && p[1].length() > 0) set.add(p[1]);
            }
        } catch (Throwable ignored) {}
        finally { if (z != null) try { z.close(); } catch (Throwable ignored) {} }
        List<String> out = new ArrayList<String>(set);
        Collections.sort(out);
        return out;
    }

    /** 读 ELF 前 20 字节判断架构，不加载整个文件。 */
    private static String describeElf(File f) {
        byte[] h = new byte[20];
        FileInputStream in = null;
        try {
            in = new FileInputStream(f);
            if (in.read(h) < 20) return "文件头不完整";
        } catch (Throwable t) { return "不可读"; }
        finally { if (in != null) try { in.close(); } catch (Throwable ignored) {} }
        if (h[0] != 0x7F || h[1] != 'E' || h[2] != 'L' || h[3] != 'F') return "非 ELF";
        String bits = h[4] == 1 ? "32 位" : h[4] == 2 ? "64 位" : "?";
        int m = (h[18] & 0xFF) | ((h[19] & 0xFF) << 8);
        String arch = m == 0xB7 ? "AArch64" : m == 0x28 ? "ARM"
                    : m == 0x3E ? "x86_64" : m == 0x03 ? "x86" : "machine=0x" + Integer.toHexString(m);
        return arch + " · " + bits;
    }

    private static String join(List<String> l) {
        if (l.isEmpty()) return "（未识别）";
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < l.size(); i++) {
            if (i > 0) b.append(" / ");
            b.append(l.get(i));
        }
        return b.toString();
    }

    private static String fmtSize(long n) {
        return n >= 1048576L ? String.format("%.2f MB", n / 1048576.0)
                             : String.format("%.0f KB", n / 1024.0);
    }
}
