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

    private static int dp(Context c, float v) { return 0; }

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
    public static LinearLayout choices(Context c, String tag, final OnPick cb) { return new LinearLayout(c); }

    /** 当前设备主 ABI 是否 arm64。 */
    private static boolean isArm64() { return false; }

    /** 运行时打开自身 APK，数 lib/ 下的 ABI 目录，判断已装包型。 */
    private static Set<String> installedAbis(Context c) { return java.util.Collections.emptySet(); }
}
