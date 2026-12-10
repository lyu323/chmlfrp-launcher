package net.lyu323.chmlfrp;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * 【v4.3.3 · 检查更新：多版本选择】
 *
 * 之前更新弹窗只有「一个 ⬇ 本地下载」按钮，用户不知道该下哪个包。
 * 现在把本 App 的**全部 APK 变体**列成卡片，每张写清：
 *   版本 tag · 架构（arm64 / 全 ABI）· 下载大小 · 适用设备
 * 并根据真机状态打两个徽章：
 *   「推荐」= 当前 CPU 是 arm64 → 推荐主包；否则推荐全 ABI 包
 *   「当前」= 运行时打开自己 APK 数 lib/ 下的 ABI 目录，判断装的是哪种
 *
 * 两个版本的启动器（统一、ChmlFrp）显示 2 张卡；Cpolar 只有 1 个包，
 * 显示 1 张卡并注明「单包」。点击卡片把直链交给调用方的下载器。
 *
 * v4.3.3：5 个 APK 各一份（只换 package + 变体表），三仓库同步。
 */
public final class UpdateVariants {
    private UpdateVariants() {}

    private static final int TEXT  = 0xFFEAF2FF;
    private static final int FAINT = 0xFF9AB4CC;
    private static final int MINT  = 0xFF5EE6C4;
    private static final int GOLD  = 0xFFFFC46B;

    private static int dp(Context c, float v) {
        return (int) (v * c.getResources().getDisplayMetrics().density + 0.5f);
    }

    /** 一个可下载的包。asset 里的 %s 会被远端 tag（如 v4.3.3）替换。 */
    private static final class Variant {
        final String name, asset, abi, size, note;
        final boolean primary;     // 是否 arm64 主包
        final boolean multiAbi;    // 是否全 ABI 包
        Variant(String n, String a, String ab, String s, String no,
                boolean p, boolean m) {
            name = n; asset = a; abi = ab; size = s; note = no;
            primary = p; multiAbi = m;
        }
    }

    private static final String REPO = "chmlfrp-launcher";

    private static final Variant[] VARIANTS = {
        new Variant("arm64 独立版", "ChmlFrpLauncher-%s-arm64.apk",
                "arm64-v8a", "13 MB",
                "主流 arm64 手机；只带 arm64 frpc 内核，体积最小", true, false),
        new Variant("allarch 全架构版", "ChmlFrpLauncher-%s-allarch.apk",
                "arm64-v8a / armeabi-v7a / x86_64", "41 MB",
                "32 位 / x86_64 设备；三套 frpc 内核全带，其余完全相同", false, true)
    };

    public interface OnPick {
        /** url 已按远端 tag 拼好，调用方直接交给 ApkDownloader / localDownload。 */
        void onPick(String url, String asset);
    }

    /** 生成可 addView 的卡片列表；tag 来自 UpdateChecker.Info.tag。 */
    public static LinearLayout choices(Context c, String tag, final OnPick cb) {
        LinearLayout root = new LinearLayout(c);
        root.setOrientation(LinearLayout.VERTICAL);

        boolean arm64 = isArm64();
        Set<String> installed = installedAbis(c);
        boolean installedMulti = installed.size() > 1;

        TextView title = new TextView(c);
        title.setText("📦  选择要下载的版本（共 " + VARIANTS.length + " 个）");
        title.setTextSize(13); title.setTextColor(TEXT);
        title.setTypeface(null, Typeface.BOLD);
        title.setPadding(0, dp(c, 6), 0, dp(c, 4));
        root.addView(title);

        TextView env = new TextView(c);
        env.setText("本机 CPU：" + (Build.SUPPORTED_ABIS.length > 0
                    ? Build.SUPPORTED_ABIS[0] : "未知")
                + "   ·   当前已装包型："
                + (installed.isEmpty() ? "未知" : (installedMulti ? "全 ABI 兼容包" : "主包（arm64）"))
                + "\n两个包的代码 / 功能 / 签名 / 权限完全相同，只是多带几份内核。");
        env.setTextSize(10.5f); env.setTextColor(FAINT);
        env.setPadding(0, 0, 0, dp(c, 8));
        root.addView(env);

        for (int i = 0; i < VARIANTS.length; i++) {
            final Variant v = VARIANTS[i];
            final String asset = v.asset.replace("%s", tag);
            final String url = "https://github.com/lyu323/" + REPO
                    + "/releases/download/" + tag + "/" + asset;

            boolean recommend = arm64 ? v.primary : (v.multiAbi || VARIANTS.length == 1);
            boolean current = installedMulti ? v.multiAbi
                    : (v.primary && !installedMulti);

            LinearLayout card = new LinearLayout(c);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(dp(c, 14), dp(c, 11), dp(c, 14), dp(c, 11));
            GradientDrawable g = new GradientDrawable();
            g.setColor(recommend ? 0xFF1D3A34 : 0xFF16243A);
            g.setCornerRadius(dp(c, 14));
            g.setStroke(dp(c, 1), recommend ? 0x885EE6C4 : 0x335EE6C4);
            card.setBackground(g);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            clp.bottomMargin = dp(c, 8);
            card.setLayoutParams(clp);

            String badge = "";
            if (recommend) badge = "  ✅ 推荐";
            if (current) badge += "  · 当前就是这个包";
            TextView n = new TextView(c);
            n.setText("⬇  " + v.name + badge);
            n.setTextSize(13.5f); n.setTextColor(recommend ? MINT : TEXT);
            n.setTypeface(null, Typeface.BOLD);
            card.addView(n);

            TextView meta = new TextView(c);
            meta.setText(tag + "   ·   " + v.abi + "   ·   约 " + v.size);
            meta.setTextSize(11.5f); meta.setTextColor(GOLD);
            meta.setPadding(0, dp(c, 4), 0, 0);
            card.addView(meta);

            TextView note = new TextView(c);
            note.setText(v.note);
            note.setTextSize(10.5f); note.setTextColor(FAINT);
            note.setPadding(0, dp(c, 4), 0, 0);
            card.addView(note);

            card.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View x) {
                    if (cb != null) cb.onPick(url, asset);
                }
            });
            root.addView(card);
        }

        TextView foot = new TextView(c);
        foot.setText(VARIANTS.length == 1
                ? "ℹ️ 本项目只有一个安装包，无需选择。"
                : "ℹ️ 不确定选哪个就点带「推荐」的；装错也不影响功能，只是多占一点存储。");
        foot.setTextSize(10.5f); foot.setTextColor(FAINT);
        foot.setPadding(0, dp(c, 2), 0, dp(c, 6));
        root.addView(foot);
        return root;
    }

    /** 当前设备主 ABI 是否 arm64。 */
    private static boolean isArm64() {
        if (Build.SUPPORTED_ABIS != null)
            for (String a : Build.SUPPORTED_ABIS)
                if (a != null && (a.contains("arm64") || a.contains("aarch64"))) return true;
        return false;
    }

    /** 运行时打开自身 APK，数 lib/ 下的 ABI 目录，判断已装包型。 */
    private static Set<String> installedAbis(Context c) {
        Set<String> set = new HashSet<String>();
        ZipFile z = null;
        try {
            String path = c.getPackageCodePath();
            if (path == null || !new File(path).exists()) return set;
            z = new ZipFile(path);
            Enumeration<? extends ZipEntry> en = z.entries();
            while (en.hasMoreElements()) {
                ZipEntry e = en.nextElement();
                String n = e.getName();
                if (!n.startsWith("lib/") || n.length() < 5) continue;
                int slash = n.indexOf('/', 4);
                String abi = slash > 0 ? n.substring(4, slash) : "";
                if (abi.length() > 0) set.add(abi);
            }
        } catch (Throwable ignored) {
        } finally {
            if (z != null) try { z.close(); } catch (Throwable ignored) {}
        }
        return set;
    }
}
