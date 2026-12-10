package net.lyu323.chmlfrp;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 把 ChmlFrp 面板生成的 frpc.ini（frp 0.51 风格）转成 frp 0.6x 标准 TOML。
 *
 * frp 0.61 仍兼容 INI，但启动时会打印 "ini format is deprecated" 警告，
 * 未来版本会移除。转换是可选的「面向未来」功能，转换结果可用「配置自检」验证。
 */
public final class Ini2Toml {
    private Ini2Toml() {}

    /** 只认真正的 INI，避免把 TOML 的 [[proxies]] / serverAddr 误判进来。 */
    public static boolean looksLikeIni(String s) { return false; }

    /** 返回 {toml文本, 警告说明}；非 INI 时原样返回。 */
    public static String[] convert(String src) { return new String[0]; }

    private static String mapCommon(String k) { return ""; }

    private static String mapProxy(String k) { return ""; }

    private static String value(String key, String v) { return ""; }

    private static boolean isIntKey(String k) { return false; }

    private static boolean isBoolKey(String k) { return false; }

    private static String camel(String s) { return ""; }

    private static boolean eq(String a, String b) { return false; }

    private static String unquote(String v) { return ""; }

    private static String quote(String s) { return ""; }

    private static String join(List<String> xs) { return ""; }
}
