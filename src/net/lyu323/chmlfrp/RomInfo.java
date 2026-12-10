package net.lyu323.chmlfrp;

import android.content.Context;
import android.os.Build;

/**
 * 架构分层说明 v2.7。
 *
 * 之前「架构判定」只有一句 arm64-v8a，容易把四件完全不同的事混在一起：
 *   ① CPU / ABI 架构（硬件指令集，决定装哪个 APK 和 libfrpc.so）
 *   ② 内核架构（ChmlFrp 官方魔改 frpc  vs  标准 fatedier/frp）
 *   ③ ROM 架构 / 系统形态（OriginOS、MIUI、ColorOS… 决定后台与权限策略）
 *   ④ 启动器架构（本 App 这套免 Root 的新方案，区别于旧的 Root/Termux 方案）
 *
 * 本类只做只读识别与说明文案，不申请权限、不读隐私、不上传。
 * classify() 是纯字符串函数，可在 JVM 离线测试里跑。
 */
public final class RomInfo {
    private RomInfo() {}

    public static final class Rom {
        public String name = "类原生 / AOSP";
        public String vendor = "原生 Android";
        public String group = "原生";
        public String background = "标准后台策略：电池优化白名单即可。";
        public String autoStartPage = "应用详情";
        public String tips = "";
    }

    /** 纯字符串分类，不依赖 Android 运行时，便于离线回归。 */
    public static Rom classify(String brand, String manufacturer,
                               String display, String fingerprint,
                               String romVersion) { return new Rom(); }

    /** 只读系统属性，取不到返回空串（不申请权限、不读隐私）。 */
    public static String prop(String key) { return ""; }

    public static Rom detect(Context c) { return new Rom(); }

    /** 四层架构说明：每层给「是什么 / 你这台的值 / 为什么重要」。 */
    public static String[][] layers(Context c, String abis, String primaryAbi,
                                    String kernelVersion, boolean chmlfrpKernel,
                                    String model, int sdk) { return new String[0][0]; }

    /**
     * v2.9：按真实首选 ABI 给结论，不再无条件写「是 64 位 ARM」。
     * 之前 x86 / 32 位 ARM 设备也会看到这句错话；机型名同样是运行时传进来的。
     */
    public static String abiAdvice(String abi, String model) { return ""; }

    private static String lower(String s) { return ""; }
}
