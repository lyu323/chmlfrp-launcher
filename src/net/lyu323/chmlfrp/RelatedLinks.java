package net.lyu323.chmlfrp;

/**
 * 【新手导读 ⑫】「📦 相关版本」的链接单一来源（ChmlFrp 启动器 版）。
 *
 * 用户要求把「统一两个版本 + chm 两个版本 + cpo 一个版本」共 5 个 APK
 * 和 3 个仓库互相链接起来。三个仓库各放一份事实相同的常量表，
 * 任意一个 App 里都能走到另外两个 —— 这就是「三仓库互链」。
 *
 * 为什么不用网络动态拉取？因为版本号是要跟当前安装包**严格对应**的，
 * 写死在这一轮发布时确定的常量里最可靠；动态拉 GitHub API 反而会因为
 * 缓存 / 限流显示错版本。
 */
public final class RelatedLinks {

    private RelatedLinks() {}

    public static final String UNI_TAG = "v5.1.0";
    public static final String CHM_TAG = "v3.7.0";
    public static final String CPO_TAG = "v1.8.0";

    public static final String UNI_REPO = "https://github.com/lyu323/unified-launcher";
    public static final String CHM_REPO = "https://github.com/lyu323/chmlfrp-launcher";
    public static final String CPO_REPO = "https://github.com/lyu323/cpolar-launcher";

    /** 5 个产物：统一 2 + chm 2 + cpo 1。 */
    public static final String[][] APK = {
        {"统一隧道启动器 · 主包", UNI_TAG, "unified-launcher", "UnifiedLauncher-v5.1.0.apk", "约 12 MB · arm64 手机"},
        {"统一隧道启动器 · 全 ABI", UNI_TAG, "unified-launcher", "UnifiedLauncher-v5.1.0-allabi.apk", "约 29 MB · 32 位 / x86_64"},
        {"ChmlFrp 启动器 · arm64", CHM_TAG, "chmlfrp-launcher", "ChmlFrpLauncher-v3.7.0-arm64.apk", "约 13 MB"},
        {"ChmlFrp 启动器 · allarch", CHM_TAG, "chmlfrp-launcher", "ChmlFrpLauncher-v3.7.0-allarch.apk", "约 41 MB"},
        {"Cpolar 启动器 · 单包", CPO_TAG, "cpolar-launcher", "CpolarLauncher-v1.8.0.apk", "约 17 MB"},
    };

    public static final String[][] REPOS = {
        {" 统一隧道启动器（" + UNI_TAG + "）", UNI_REPO},
        {" ChmlFrp 启动器（" + CHM_TAG + " · 2 个 APK）", CHM_REPO},
        {" Cpolar 启动器（" + CPO_TAG + " · 1 个仓库）", CPO_REPO},
    };

    public static String url(String[] a) {
        return "https://github.com/lyu323/" + a[2] + "/releases/download/" + a[1] + "/" + a[3];
    }

    /** 可复制的完整清单，也给 README 用。 */
    public static String report() {
        StringBuilder b = new StringBuilder();
        b.append(" 全版本互链 · 统一 2 版 + chm 2 版 + cpo 1 版\n");
        b.append("当前仓库：chmlfrp-launcher v3.7.0（同步批次 v5.1.0）\n\n");
        for (String[] a : APK) {
            b.append("  ").append(a[0]).append("  ").append(a[1]).append("\n")
             .append("    ").append(a[3]).append(" · ").append(a[4]).append("\n")
             .append("    ").append(url(a)).append("\n");
        }
        b.append("\n── 三个仓库 ──\n");
        for (String[] r : REPOS) b.append("  ").append(r[0]).append("\n    ").append(r[1]).append("\n");
        b.append("\n主包 / -allabi 的唯一区别是多带几份内核；代码、dex、功能、签名、权限完全相同。\n");
        return b.toString();
    }
}
