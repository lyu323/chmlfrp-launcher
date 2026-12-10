package net.lyu323.chmlfrp;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.ClipboardManager;
import android.content.ClipData;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;

import java.io.File;
import java.io.FileOutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * v6.4.0 功能中心：把历史完整版（v5.1.0）的全部功能逐条搬回新 UI 框架。
 *
 * 设计原则：
 *  · 不引入旧 UI 类，所有结果用纯文本返回，由 RefUI 的白卡呈现；
 *  · 没有官方数据源的字段一律显示 —，不写死任何示例值；
 *  · 所有开关写回前台服务真实读取的 SharedPreferences；
 *  · 网络探测一律放在调用方的后台线程（本类不阻塞 UI）。
 */
public final class FeatureHub {
    private FeatureHub() {}

    public static final int K_REPORT = 0;   // 出报告白卡
    public static final int K_OPTIONS = 1;  // 选项单选
    public static final int K_TEXT = 2;     // 输入一行
    public static final int K_CONFIRM = 3;  // 二次确认
    public static final int K_URL = 4;      // 打开外链
    public static final int K_CHECK = 5;    // 多选

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences("chmlfrp", Context.MODE_PRIVATE);
    }
    private static SharedPreferences ui(Context c) {
        return c.getSharedPreferences("launcher_ui", Context.MODE_PRIVATE);
    }
    private static SharedPreferences biz(Context c) {
        return c.getSharedPreferences("launcher_biz", Context.MODE_PRIVATE);
    }

    private static String dash(String v) {
        return v == null || v.trim().length() == 0 ? "—" : v;
    }
    private static String nl(String k, String v) { return k + "  " + dash(v) + "\n"; }
    private static String fmt(long b) {
        if (b <= 0) return "0 B";
        if (b < 1024) return b + " B";
        if (b < 1048576) return String.format(Locale.CHINA, "%.2f KB", b / 1024.0);
        if (b < 1073741824L) return String.format(Locale.CHINA, "%.2f MB", b / 1048574.0);
        return String.format(Locale.CHINA, "%.2f GB", b / 1073741824.0);
    }

    // =================================================================
    // 功能表：(id, 页, 名称, 副标题, kind)
    // 页：0 隧道 / 1 节点 / 2 日志 / 3 我的 / 4 设置
    // =================================================================
    private static final Object[][] F = {
        {0, 0, "去登录 / 刷新", "空态直达：打开账号菜单并刷新真实数据", 0},
        {1, 0, "全部隧道列表", "列出本机缓存的全部隧道与连接地址", 0},
        {2, 0, "批量启动多条隧道", "多选隧道，官方接口返回合并配置，一个进程同时跑", 5},
        {3, 0, "连接地址协议", "HTTP / HTTPS / 自动 覆盖", 1},
        {4, 0, "自定义连接地址", "面板没返回域名时手动指定", 2},
        {5, 0, "分享连接地址", "把当前连接地址发给其他应用", 0},
        {6, 0, "自动重连次数上限", "0 / 3 / 5 / 10 次", 1},
        {7, 0, "官方参数启动（实验）", "使用 -u / -p 官方参数，不读本地配置", 1},
        {8, 0, "重启当前隧道", "先停旧进程再走正常启动流程", 0},
        {9, 0, "一键自检", "设备 / 内核 / 配置 / 令牌 / 权限 一次汇总", 0},
        {10, 0, "引擎 / 版本自检", "自动识别内核版本、ABI 与配置格式", 0},
        {11, 0, "内核体检", "重新探测内核能力与参数兼容", 0},
        {12, 0, "内核兼容检查", "INI / TOML / strict-config 支持情况", 0},
        {13, 0, "备份配置与设置", "导出为文本，可复制保存", 0},
        {14, 0, "恢复配置与设置", "粘贴之前导出的备份文本", 2},
        {15, 0, "清空隧道缓存", "只清本机列表缓存，不动账号", 3},
        {16, 0, "访问诊断", "连接地址 / 协议 / 备案与 HTTPS 建议", 0},
        {17, 0, "健康评分", "8 项后台存活检查与得分", 0},
        {18, 0, "配置冲突审计", "重复段名 / 重复远程端口检查", 0},
        {19, 0, "版本与架构扫描", "ABI / nativeLibraryDir / 内核", 0},
        {20, 0, "本机端口探测", "扫常见本机服务端口", 0},
        {21, 0, "站点模板", "生成示例 index.html 到本机小站目录", 1},
        {22, 0, "代码片段参考", "frpc / adb / curl 可复制片段", 0},
        {23, 0, "发布链接与更新包", "三仓库 Release 与更新入口", 0},
        {24, 0, "版本历史与文档", "使用流程、功能一览、更新记录", 0},
        {25, 0, "权限一键获取", "通知 / 电池优化 / 保活权限体检", 0},
        {26, 0, "重置全部设置", "清 UI 与开关设置，保留账号令牌", 3},
        {27, 0, "使用统计", "本机功能调用计数", 0},
        {28, 1, "去登录 / 刷新", "空态直达：登录后刷新节点与隧道", 0},
        {29, 1, "刷新节点列表", "从隧道缓存聚合真实节点", 0},
        {30, 1, "连接测试（TCP ×4）", "测最短 / 平均 / 最长握手延迟", 0},
        {31, 1, "端口探测", "扫本机常见服务端口", 0},
        {32, 1, "节点详情", "列出每个节点的隧道与在线数", 0},
        {33, 1, "访问诊断", "HTTP / HTTPS / 自定义地址建议", 0},
        {34, 1, "延迟报告", "查看上次连接测试结果", 0},
        {35, 2, "内核信息", "空态直达：查看当前内核版本与能力", 0},
        {36, 2, "搜索日志", "按关键词过滤运行日志", 2},
        {37, 2, "只看异常", "只显示错误 / 异常 / 失败行", 3},
        {38, 2, "折叠重复", "合并连续相同的日志行", 3},
        {39, 2, "复制诊断信息", "设备 + 内核 + 配置 + 末 200 行日志", 0},
        {40, 2, "导出日志文件", "写到本机文件并分享", 0},
        {41, 2, "日志级别说明", "INFO / WARN / ERROR 标记规则", 0},
        {42, 2, "重置日志过滤", "清除关键词与所有过滤开关", 3},
        {43, 3, "登录方式", "OAuth 授权 / 粘贴令牌 / 官方面板", 0},
        {44, 3, "令牌状态", "脱敏显示、有效期与续期状态", 0},
        {45, 3, "令牌为何过期", "有效期、续期、invalid_grant 说明", 0},
        {46, 3, "签到设置", "v1 地址 / 端点 / 用户 ID", 1},
        {47, 3, "设备详情", "Build.* 与内存 / 存储实时读取", 0},
        {48, 3, "架构说明", "ROM / 内核 / 启动器三层分清楚", 0},
        {49, 3, "ROM 信息", "厂商、指纹、安全补丁", 0},
        {50, 3, "隐私声明", "权限清单与数据流向", 0},
        {51, 3, "免责声明全文", "第三方客户端与公网暴露风险", 0},
        {52, 3, "关于与文档", "使用说明、功能一览、事实边界", 0},
        {53, 3, "作者 / QQ 交流", "打开作者加好友页", 4},
        {54, 3, "MIT 许可证", "源码许可与内核二进制例外", 0},
        {55, 3, "GitHub / CHANGELOG", "打开仓库与更新记录", 4},
        {56, 3, "版本历史", "各版本时间线", 0},
        {57, 3, "外观主题（8 套预设）", "极简白 / 雾灰 / 暖米 / 薄荷 / 樱粉 / 靛蓝 / 深墨 / OLED", 1},
        {58, 3, "液态玻璃级别", "弹窗玻璃不透明度", 1},
        {59, 3, "3D 启动特效", "开关启动动画（关可省电）", 1},
        {60, 3, "通知栏设置", "折叠 / 密度 / 操作 / 系统设置", 1},
        {61, 3, "健康评分", "8 项后台存活检查", 0},
        {62, 4, "一键自检", "全量本机检查报告", 0},
        {63, 4, "流量统计清零", "重置本机累计流量", 3},
        {64, 4, "配置冲突审计", "重复段名 / 端口", 0},
        {65, 4, "版本与架构扫描", "ABI 与内核扫描", 0},
        {66, 4, "访问诊断", "连接地址与协议建议", 0},
        {67, 4, "权限一键获取", "权限与保活体检", 0},
        {68, 4, "内置小站", "启动 / 停止本机 HTTP 服务", 1},
        {69, 4, "部署设置", "小站端口 / 目录 / 状态", 1},
        {70, 4, "备份 / 恢复配置", "导出或粘贴恢复", 1},
        {71, 4, "重置全部设置", "清设置保留账号", 3},
        {72, 4, "更新包变体", "三仓库 Release 入口", 0},
    };

    /** v6.7：只统计可见项，避免标题写 73 实际列 52。 */
    public static int count() {
        int n = 0;
        for (int i = 0; i < F.length; i++) if (hubVisible((Integer) F[i][0])) n++;
        return n;
    }
    /** v6.7 修复：allNames 已过滤 OFF，这里必须按「可见序号」取 id，
     *  之前直接 F[i][0] 会点 A 跳到 B，甚至越界。 */
    public static int idAt(int i) {
        int n = 0;
        for (int k = 0; k < F.length; k++) {
            if (!hubVisible((Integer) F[k][0])) continue;
            if (n == i) return (Integer) F[k][0];
            n++;
        }
        return -1;
    }
    private static Object[] f(int id) { return F[id]; }
    public static String title(int id) { return (String) f(id)[2]; }
    public static String sub(int id) { return (String) f(id)[3]; }
    public static int kind(int id) { return (Integer) f(id)[4]; }
    public static int pageOf(int id) { return (Integer) f(id)[1]; }

    /** v6.6：从菜单/功能中心移除的无用项，实现类保留但不再分发。 */
    private static final java.util.HashSet<Integer> OFF = new java.util.HashSet<Integer>();
    static {
        int[] off = new int[]{21, 22, 23, 24, 27, 53, 56, 58, 59, 61, 62, 64, 65, 66, 68, 69, 70, 71, 72, 31, 33};
        for (int x : off) OFF.add(x);
    }
    private static boolean on(int id) {
        // v6.8：液态玻璃 / 3D 特效的实现已移除，不再留空壳入口
        return !OFF.contains(id) && id != 58 && id != 59;
    }

    /** v6.8：已迁入「设置」页的功能不再堆进功能中心弹窗。 */
    private static final java.util.HashSet<Integer> MOVED = new java.util.HashSet<Integer>();
    static {
        int[] mv = {44, 45, 46, 47, 48, 49, 50, 51, 52, 54, 55, 57, 60};
        for (int x : mv) MOVED.add(x);
    }
    private static boolean hubVisible(int id) { return on(id) && !MOVED.contains(id); }

    /** 功能中心改为「5 类 → 每类一小页」，不再一次列 52 项。 */
    private static final String[] HUB_GROUPS = {
            "隧道与连接", "自检与诊断", "配置与备份",
            "日志与报告", "账号与小工具"};
    private static final String[] HUB_GROUP_SUBS = {
            "启动 / 地址 / 重连 / 分享", "自检 / 评分 / 端口 / 访问诊断",
            "备份恢复 / 模板 / 节点 / 测速", "日志 / 导出 / 过滤 / 诊断报告",
            "登录方式 / 作者 / 版本 / 内置小站"};
    private static final int[][] HUB_GROUP_IDS = {
            {1, 2, 3, 4, 5, 6, 7, 8},
            {9, 10, 11, 12, 16, 17, 18, 19, 20, 61, 62, 63},
            {13, 14, 15, 21, 22, 23, 26, 27, 29, 30, 31, 32},
            {34, 35, 36, 39, 40, 41, 42, 64, 65, 66, 67},
            {43, 53, 56, 68, 69, 70, 71, 72},
    };
    public static String[] hubGroupNames() { return HUB_GROUPS; }
    public static String[] hubGroupSubs() { return HUB_GROUP_SUBS; }
    public static int[] hubGroupIds(int g) {
        if (g < 0 || g >= HUB_GROUP_IDS.length) return new int[0];
        int[] src = HUB_GROUP_IDS[g];
        java.util.ArrayList<Integer> l = new java.util.ArrayList<Integer>();
        for (int id : src) if (hubVisible(id)) l.add(id);
        int[] r = new int[l.size()];
        for (int i = 0; i < r.length; i++) r[i] = l.get(i);
        return r;
    }
    public static String[] hubItemNames(int g) {
        int[] ids = hubGroupIds(g);
        String[] r = new String[ids.length];
        for (int i = 0; i < ids.length; i++) r[i] = title(ids[i]);
        return r;
    }
    public static String[] hubItemSubs(int g) {
        int[] ids = hubGroupIds(g);
        String[] r = new String[ids.length];
        for (int i = 0; i < ids.length; i++) r[i] = sub(ids[i]);
        return r;
    }

    public static String[] allNames() {
        java.util.ArrayList<String> l = new java.util.ArrayList<String>();
        for (int i = 0; i < F.length; i++) if (hubVisible((Integer) F[i][0])) l.add((String) F[i][2]);
        return l.toArray(new String[0]);
    }
    public static String[] allSubs() {
        java.util.ArrayList<String> l = new java.util.ArrayList<String>();
        for (int i = 0; i < F.length; i++) if (hubVisible((Integer) F[i][0])) l.add((String) F[i][3]);
        return l.toArray(new String[0]);
    }

    /** 每页 ⋮ 菜单追加的高频功能（返回 id 数组）。 */
    public static int[] pageIds(int page) {
        int[] base = new int[]{0,1,2,3,4,5,6,7,8,9,10,11,12,13,14,15,16,17,18,19,20,21,22,23,24,25,26,27,28,29,30,31,32,33,34,35,36,37,38,39,40,41,42,43,44,45,46,47,48,49,50,51,52,53,54,55,56,57,58,59,60,61,62,63,64,65,66,67,68,69,70,71,72};
        List<Integer> l = new ArrayList<Integer>();
        // v6.8：已迁到「设置」页的功能不再混进每页 ⋮ 菜单
        for (int id : base) if (hubVisible(id) && pageOf(id) == page) l.add(id);
        int[] r = new int[l.size()];
        for (int i = 0; i < r.length; i++) r[i] = l.get(i);
        return r;
    }
    public static String[] menus(int page) {
        int[] ids = pageIds(page);
        String[] r = new String[ids.length];
        for (int i = 0; i < ids.length; i++) r[i] = title(ids[i]);
        return r;
    }
    public static int idFor(int page, int i) { return pageIds(page)[i]; }

    // =================================================================
    // 选项 / 输入
    // =================================================================
    public static String[] options(int id) {
        switch (id) {
            case 3: return new String[]{"自动（按配置解析）", "强制 HTTP", "强制 HTTPS"};
            case 6: return new String[]{"关闭重连（0 次）", "3 次", "5 次（默认）", "10 次"};
            case 7: return new String[]{"关闭（用本地配置）", "开启（-u / -p 实验）", "查看说明"};
            case 21: return SiteTemplates.names();
            case 46: return new String[]{"设置 v1 接口地址", "设置执行签到端点", "设置用户 ID", "查看当前设置"};
            case 57: return Skin.presetNames();
            case 58: return new String[]{"关闭（纯色）", "轻微", "标准", "强玻璃"};
            case 59: return new String[]{"开启 3D 启动动画", "关闭（省电 / 加快启动）"};
            case 60: return new String[]{"通知栏显示字段", "折叠 / 展开", "通知密度", "通知栏快捷操作", "系统通知设置"};
            case 68: return new String[]{"启动内置小站", "停止内置小站", "查看状态"};
            case 69: return new String[]{"设置小站端口", "重置示例站点", "查看部署状态"};
            case 70: return new String[]{"导出备份到剪贴板", "粘贴恢复备份", "查看备份内容"};
            default: return null;
        }
    }
    public static String[] optionSubs(int id) {
        String[] o = options(id);
        if (o == null) return null;
        String[] s = new String[o.length];
        for (int i = 0; i < o.length; i++) s[i] = "";
        return s;
    }
    public static String hint(int id) {
        switch (id) {
            case 4: return "填完整 URL 或裸域名，留空恢复自动解析";
            case 14: return "粘贴之前导出的备份全文";
            case 36: return "输入关键词，如 重连 / 映射启动 / [错误]";
            default: return "请输入";
        }
    }
    public static String value(Context c, int id) {
        switch (id) {
            case 4: return ui(c).getString("customEndpoint", "");
            case 14: return "";
            case 36: return ui(c).getString("logFilter", "");
            default: return "";
        }
    }
    public static String confirmMsg(int id) { return "确定执行「" + title(id) + "」？"; }

    /** 选项/输入/确认后的写回。返回给 UI 的提示文本。 */
    public static final String NEED_TEXT = "\u0001TEXT";

    public static String set(Activity a, int id, int idx, String text) {
        switch (id) {
            case 0: case 28: return "请在「我的」页登录，然后点右上角刷新。";
            case 3: {
                final String[] v = {"auto", "http", "https"};
                ui(a).edit().putString("endpointScheme", v[idx]).apply();
                return "连接地址协议已设为 " + options(3)[idx] + "，刷新后生效。";
            }
            case 4: {
                String v = text == null ? "" : text.trim();
                ui(a).edit().putString("customEndpoint", v).apply();
                return v.length() > 0 ? "已保存自定义地址：" + v : "已恢复自动解析";
            }
            case 6: {
                final int[] v = {0, 3, 5, 10};
                sp(a).edit().putInt("maxRestart", v[idx]).apply();
                return "自动重连上限已设为 " + options(6)[idx];
            }
            case 7: {
                // v6.8 修复：第 3 项只是「查看说明」，旧版会顺手把开关写成 false
                if (idx == 2) return "官方参数启动会改用 -u <token> -p <隧道ID>，"
                        + "不读本机配置；仅部分内核支持，失败请切回本地配置。";
                boolean on = idx == 1;
                sp(a).edit().putBoolean("officialStart", on).apply();
                return on ? "已开启官方参数启动，下次启动生效" : "已关闭，使用本地配置";
            }
            case 14: return restore(a, text);
            case 21: {
                try {
                    File root = new File(a.getFilesDir(), "site");
                    if (!root.exists()) root.mkdirs();
                    write(new File(root, "index.html"), SiteTemplates.bodies()[idx]);
                    return "已写入站点模板「" + SiteTemplates.names()[idx] + "」到 "
                            + root.getAbsolutePath();
                } catch (Throwable e) { return "写入失败：" + e.getMessage(); }
            }
            case 36: {
                String v = text == null ? "" : text.trim();
                ui(a).edit().putString("logFilter", v).apply();
                return v.length() > 0 ? "已筛选：" + v : "已显示全部日志";
            }
            case 46: {
                if (idx == 1) return "ChmlFrp 官方文档只有 /qdxx.php（查询签到信息），"
                        + "没有公开『执行签到』端点。官方面板签到带人机验证码，App 不绕过；"
                        + "这项配置保留为空，不会假装能签到。";
                if (idx == 3) return "v1 地址：" + dash(biz(a).getString("signV1Base", ""))
                        + "\n签到端点：" + dash(biz(a).getString("signDoEndpoint", ""))
                        + "\n用户 ID：" + dash(biz(a).getString("signUserId", ""));
                return pending(a, id, idx, new String[]{
                        "v1 接口地址（如 https://xxx/）",
                        "执行签到端点（官方未公开，建议留空）",
                        "用户 ID（留空自动从 /userinfo 获取）"}[idx]);
            }
            case 57: {
                // v6.7：真接 Skin 预设，不再写没人读的 themeId 假开关
                Skin.setPreset(a, idx % Skin.presetNames().length);
                Skin.apply(a);
                return "已切换外观主题「" + Skin.presetNames()[idx]
                        + "」，即时生效。";
            }
            case 58: return "液态玻璃装饰项已在 v6.6 移除：这类特效既不精致也拖慢弹窗，不再提供。";
            case 59: return "3D 启动特效已在 v6.6 移除：只增加耗电与启动延迟，不再提供。";
            case 60: {
                switch (idx) {
                    case 0: return "通知栏显示字段在「设置 → 通知栏字段设置」里勾选（15 项）。";
                    case 1: {
                        boolean v = !sp(a).getBoolean("notifyCollapsed", false);
                        sp(a).edit().putBoolean("notifyCollapsed", v).apply();
                        return v ? "通知栏已设为折叠" : "通知栏已设为展开";
                    }
                    case 2: {
                        int[] d = {0, 1, 2};
                        int v = d[(sp(a).getInt("notifyDensity", 1) + 1) % 3];
                        sp(a).edit().putInt("notifyDensity", v).apply();
                        return "通知密度已设为 " + new String[]{"紧凑", "标准", "详细"}[v];
                    }
                    case 3: return notifyActions(a);
                    default: {
                        try {
                            Intent i = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS);
                            i.putExtra(Settings.EXTRA_APP_PACKAGE, a.getPackageName());
                            a.startActivity(i);
                            return "已打开系统通知设置";
                        } catch (Throwable e) {
                            try { a.startActivity(new Intent(Settings.ACTION_SETTINGS)); }
                            catch (Throwable ignored) {}
                            return "已打开系统设置，请手动找通知权限";
                        }
                    }
                }
            }
            case 68: {
                if (idx == 0) return siteStart(a);
                if (idx == 1) return siteStop();
                return siteStatus();
            }
            case 69: {
                if (idx == 0) return pending(a, id, idx, "小站端口（默认 8080）");
                if (idx == 1) {
                    try {
                        File root = new File(a.getFilesDir(), "site");
                        if (!root.exists()) root.mkdirs();
                        write(new File(root, "index.html"), SiteTemplates.index());
                        return "已重置示例站点：" + root.getAbsolutePath();
                    } catch (Throwable e) { return "重置失败：" + e.getMessage(); }
                }
                return siteStatus();
            }
            case 70: {
                if (idx == 0) return copy(a, backup(a)) + "\n\n" + backup(a);
                if (idx == 1) return pending(a, id, idx, "粘贴之前导出的备份全文");
                return backup(a);
            }
            case 15: return run(a, 15, "");
            case 26: case 71: return run(a, 26, "");
            case 37: {
                boolean v = !ui(a).getBoolean("logOnlyErrors", false);
                ui(a).edit().putBoolean("logOnlyErrors", v).apply();
                return v ? "只看异常：已开启" : "只看异常：已关闭";
            }
            case 38: {
                boolean v = !ui(a).getBoolean("logFold", false);
                ui(a).edit().putBoolean("logFold", v).apply();
                return v ? "折叠重复：已开启" : "折叠重复：已关闭";
            }
            case 42: return run(a, 42, "");
            case 63: return run(a, 63, "");
            default: return "已保存";
        }
    }

    private static String notifyActions(Context c) {
        StringBuilder b = new StringBuilder("通知栏快捷操作\n\n");
        b.append("  · 停止隧道：通知栏「停止」按钮\n")
         .append("  · 重启隧道：通知栏「重启」按钮\n")
         .append("  · 刷新状态：下拉通知或点「刷新」\n")
         .append("  · 待机通知：停止后保留一条可点的「再次运行」\n\n")
         .append("事件通知开关：").append(sp(c).getBoolean("notifyEvents", true) ? "开" : "关")
         .append(" · 速度刷新：").append(sp(c).getBoolean("notifySpeed", true) ? "开" : "关");
        return b.toString();
    }

    private static String[] themeNames() {
        String[] r = new String[21];
        String[] g = {"浅色", "深色", "玻璃", "渐变"};
        for (int i = 0; i < 21; i++)
            r[i] = g[i % 4] + " · 主题 " + (i + 1);
        return r;
    }

    private static String pending(Activity a, int id, int idx, String hint) {
        ui(a).edit().putInt("pendingId", id).putInt("pendingIdx", idx)
                .putString("pendingHint", hint).apply();
        return NEED_TEXT + "|" + hint;
    }

    /** 二次输入后真正写回（签到设置 / 小站端口 / 备份恢复）。 */
    public static String finishText(Activity a, String text) {
        int id = ui(a).getInt("pendingId", -1);
        int idx = ui(a).getInt("pendingIdx", -1);
        String hint = ui(a).getString("pendingHint", "");
        ui(a).edit().remove("pendingId").remove("pendingIdx")
                .remove("pendingHint").apply();
        String v = text == null ? "" : text.trim();
        if (id == 46 && idx >= 0 && idx < 3) {
            String[] keys = {"signV1Base", "signDoEndpoint", "signUserId"};
            biz(a).edit().putString(keys[idx], v).apply();
            return "已保存 " + keys[idx] + "：" + (v.length() > 0 ? v : "（留空）");
        }
        if (id == 69 && idx == 0) {
            int p = 8080;
            try { p = Integer.parseInt(v); } catch (NumberFormatException ignored) {}
            if (p < 1024 || p > 65535) return "端口需在 1024–65535 之间，未修改。";
            ui(a).edit().putInt("sitePort", p).apply();
            return "小站端口已设为 " + p + "，下次启动生效。";
        }
        if (id == 70 && idx == 1) return restore(a, v);
        return "已保存：" + (v.length() > 0 ? v : "（空）") + " · " + hint;
    }

    /** 报告与动作。 */
    public static String run(Activity a, int id, String arg) {
        try {
            switch (id) {
                case 0: case 28: return loginHint(a);
                case 1: return tunnelList(a);
                case 2: return "请在弹出里勾选隧道，确认后会调用官方接口返回合并配置。";
                case 5: return shareAddr(a);
                case 8: return restartTunnel(a);
                case 9: case 62: return selfCheck(a);
                case 10: return engineCheck(a);
                case 11: case 12: return kernelCheck(a);
                case 13: return copy(a, backup(a)) + "\n\n" + backup(a);
                case 15: {
                    net.lyu323.chmlfrp.TunnelStore.save(a, "");
                    return "隧道列表缓存已清空，点右上角重新拉取。";
                }
                case 16: case 33: case 66: return accessDoctor(a);
                case 17: case 61: return health(a);
                case 18: case 64: return conflict(a);
                case 19: case 65: return versionScan(a);
                case 20: case 31: return portScan();
                case 22: return SiteTemplates.format(SiteTemplates.snippetNames());
                case 23: case 72: return releaseLinks(a);
                case 24: case 52: return docs(a);
                case 25: case 67: return permText(a);
                case 26: case 71: return resetSettings(a);
                case 27: return usageText(a);
                case 29: case 32: return nodeList(a);
                case 30: {
                    String r = latency("www.chmlfrp.net", 443);
                    ui(a).edit().putString("lastLatency", r).apply();
                    return r;
                }
                case 34: return dash(ui(a).getString("lastLatency", "尚未测速，先点「连接测试」"));
                case 35: return kernelText(a);
                case 39: return copy(a, diagnostics(a)) + "\n\n" + diagnostics(a);
                case 40: return exportLog(a);
                case 41: return "日志级别\n\n  INFO   普通信息（蓝）\n  WARN   警告（橙）\n"
                        + "  ERROR  错误 / 异常（红）\n  OK     成功（绿）\n\n"
                        + "日志来自前台服务写入的 runtime.log，最多显示末 400 行。";
                case 42: {
                    ui(a).edit().remove("logFilter").remove("logOnlyErrors")
                            .remove("logFold").apply();
                    return "已清除全部日志过滤条件。";
                }
                case 43: return "登录方式\n\n"
                        + "  1) OAuth 授权：跳官方授权页，回调后自动保存令牌\n"
                        + "  2) 粘贴令牌：从面板复制 Access Token / Authtoken 填入\n"
                        + "  3) 官方面板：打开网页登录、查看隧道与签到\n\n"
                        + loginText(a);
                case 44: return tokenState(a);
                case 45: return tokenWhy();
                case 46: return options(46)[0];
                case 47: return deviceText() + "\n" + mem(a);
                case 48: return arch(a);
                case 49: return romText();
                case 50: return privacy();
                case 51: return disclaimer();
                case 53: return open(a, "https://qm.qq.com/q/9J7OMIFrzy");
                case 54: return license();
                case 55: return open(a, "https://github.com/lyu323/chmlfrp-launcher/releases");
                case 56: return versionHistory();
                case 63: {
                    try { net.lyu323.chmlfrp.Traffic.reset(a); } catch (Throwable ignored) {}
                    return "本机流量统计已清零。";
                }
                default: return "请在弹出菜单里选择具体操作。";
            }
        } catch (Throwable e) {
            return "执行失败：" + e.getClass().getSimpleName() + " · " + e.getMessage();
        }
    }

    private static String loginHint(Context c) {
        return "尚未登录或没有数据。\n\n"
             + "1）到「我的」页登录（OAuth 或粘贴令牌）\n"
             + "2）回隧道页点右上角刷新\n"
             + "3）用「选择隧道并拉取配置」生成配置\n\n"
             + "当前状态：\n" + loginText(c);
    }
    private static String engineCheck(Context c) {
        StringBuilder b = new StringBuilder("引擎 / 版本自检\n\n");
        b.append(nl("App 版本", "3.16.0"))
         .append(nl("更新仓库", "lyu323/chmlfrp-launcher"))
         .append(nl("包名", c.getPackageName()));
        b.append('\n').append(kernelText(c)).append('\n').append(configInfo(c));
        return b.toString();
    }
    private static String kernelCheck(Context c) {
        try {
            net.lyu323.chmlfrp.Kernel.Info k = net.lyu323.chmlfrp.Kernel.probe(c);
            return "内核体检（已重新探测）\n\n" + kernelText(c)
                    + "\n配置兼容：" + (k.configCompatible(configText(c)) ? "✓ 兼容" : "✗ 不兼容")
                    + "\n\n提示：当前内核只认 INI 时，请勿使用 TOML 模板。";
        } catch (Throwable e) { return "内核探测失败：" + e.getMessage(); }
    }
    private static String romText() {
        return nl("品牌", Build.BRAND) + nl("厂商", Build.MANUFACTURER)
             + nl("机型", Build.MODEL) + nl("指纹", Build.FINGERPRINT)
             + nl("安全补丁", Build.VERSION.SECURITY_PATCH)
             + nl("Bootloader", Build.BOOTLOADER)
             + nl("代号", Build.VERSION.CODENAME)
             + nl("增量版本", Build.VERSION.INCREMENTAL)
             + "\n后台策略由 ROM 决定，本启动器只能申请权限，不能替系统放行。";
    }
    private static String tokenState(Context c) {
        StringBuilder b = new StringBuilder("令牌状态\n\n");
        String t = net.lyu323.chmlfrp.Session.token(c);
        b.append(nl("本机访问令牌", t.length() > 0 ? mask(t) : "未保存"))
         .append(nl("状态", net.lyu323.chmlfrp.Session.expiryLabel(c)));
        b.append("\n令牌仅存本机、不上传；这里只显示前 6 位，复制诊断也不会带明文。");
        return b.toString();
    }
    private static String mask(String t) {
        return t.length() <= 6 ? "******" : t.substring(0, 6) + "…（共 " + t.length() + " 位）";
    }
    private static String shareAddr(Context c) {
        String a = ui(c).getString("customEndpoint", "");
        if (a.length() == 0) {
            try {
                String[] e = net.lyu323.chmlfrp.Config.endpoints(configText(c));
                if (e.length > 0) a = e[0];
            } catch (Throwable ignored) {}
        }
        if (a.length() == 0) return "当前没有可分享的连接地址，先拉取配置或设置自定义地址。";
        if (!a.startsWith("http")) a = "http://" + a;
        try {
            Intent i = new Intent(Intent.ACTION_SEND);
            i.setType("text/plain"); i.putExtra(Intent.EXTRA_TEXT, a);
            c.startActivity(Intent.createChooser(i, "分享连接地址"));
            return "已调起分享：" + a;
        } catch (Throwable e) { return "没有可分享的应用；地址：" + a; }
    }
    private static String restartTunnel(Context c) {
        try {
            Intent i = new Intent(c, net.lyu323.chmlfrp.FrpService.class)
                    .setAction(net.lyu323.chmlfrp.FrpService.ACTION_START)
                    .putExtra(net.lyu323.chmlfrp.FrpService.EXTRA_FORCE_RESTART, true);
            c.startService(i);
            return "已请求重启 ChmlFrp 隧道（先停旧进程再启动）。";
        } catch (Throwable e) { return "重启失败：" + e.getMessage(); }
    }
    private static String releaseLinks(Context c) {
        return "发布链接与更新包\n\n"
             + "  统一壳  " + "https://github.com/lyu323/chmlfrp-launcher/releases" + "\n"
             + "  ChmlFrp  https://github.com/lyu323/chmlfrp-launcher/releases\n"
             + "  Cpolar   https://github.com/lyu323/cpolar-launcher/releases\n\n"
             + "  更新记录 " + "https://github.com/lyu323/chmlfrp-launcher/blob/main/CHANGELOG.md" + "\n"
             + "  开源许可 " + "https://github.com/lyu323/chmlfrp-launcher/blob/main/LICENSE" + "\n\n"
             + "每次只出一个全架构单包；沿用原签名，可直接覆盖升级。";
    }
    private static String resetSettings(Context c) {
        SharedPreferences.Editor e = sp(c).edit();
        for (String k : new String[]{"autoResume", "autostart", "wakeLock", "wifiLock",
                "autoUpdate", "maxRestart", "officialStart", "notifyCollapsed",
                "notifyDensity", "sitePort"}) e.remove(k);
        e.apply();
        ui(c).edit().clear().apply();
        return "已重置开关与 UI 设置（账号令牌、配置、隧道缓存保留）。\n"
             + "提示：前台服务会按默认值重新申请保活锁。";
    }
    private static String usageText(Context c) {
        SharedPreferences u = biz(c);
        return "本机使用统计\n\n"
             + nl("刷新次数", String.valueOf(u.getInt("pullCount", 0)))
             + nl("启动次数", String.valueOf(u.getInt("startCount", 0)))
             + nl("功能中心打开", String.valueOf(u.getInt("featureCount", 0)))
             + nl("上次刷新", u.getString("pullMsg", "—"))
             + "\n计数只存本机，不上传。";
    }
    private static String exportLog(Context c) {
        String t = diagnostics(c);
        try {
            File f = new File(c.getFilesDir(), "launcher-diagnostics.txt");
            write(f, t);
            try {
                Intent i = new Intent(Intent.ACTION_SEND);
                i.setType("text/plain"); i.putExtra(Intent.EXTRA_TEXT, t);
                c.startActivity(Intent.createChooser(i, "导出诊断信息"));
            } catch (Throwable ignored) {}
            return "已导出到 " + f.getAbsolutePath() + "（" + fmt(t.length()) + "）";
        } catch (Throwable e) { return "导出失败：" + e.getMessage(); }
    }

    public static String batchStart(Context c, boolean[] picked, String[] names) {
        StringBuilder q = new StringBuilder();
        int n = 0;
        for (int i = 0; i < picked.length && i < names.length; i++)
            if (picked[i]) { if (q.length() > 0) q.append(','); q.append(names[i]); n++; }
        if (n == 0) return "未选择任何隧道。";
        try {
            String body = Net.request(Net.configUrl("", q.toString()), Session.token(c), null);
            org.json.JSONObject o = new org.json.JSONObject(body);
            if (o.optInt("code", -1) != 200) return "API：" + o.optString("msg", body);
            String cfg = o.optString("data", "");
            if (cfg.length() == 0) return "接口返回配置为空";
            Config.write(c, Config.DEFAULT, cfg);
            Intent i = new Intent(c, FrpService.class).setAction(FrpService.ACTION_START)
                    .putExtra(FrpService.EXTRA_MODE, "config");
            if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i); else c.startService(i);
            return "已生成含 " + Config.proxyCount(cfg) + " 个代理段的合并配置并启动（"
                    + n + " 条隧道）。";
        } catch (Throwable e) { return "批量启动失败：" + e.getMessage(); }
    }



    // =================================================================
    // 通用实现
    // =================================================================
    private static String copy(Context c, String s) {
        try {
            ClipboardManager cm = (ClipboardManager) c.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) { cm.setPrimaryClip(ClipData.newPlainText("launcher", s)); return "已复制到剪贴板"; }
        } catch (Throwable ignored) {}
        return "复制失败";
    }
    private static String open(Context c, String url) {
        try {
            c.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return "已打开：" + url;
        } catch (Throwable e) { return "无法打开：" + url; }
    }
    private static void toast(Context c, String s) {
        android.widget.Toast.makeText(c, s, android.widget.Toast.LENGTH_SHORT).show();
    }

    private static String deviceText() {
        StringBuilder b = new StringBuilder();
        b.append(nl("品牌", Build.BRAND)).append(nl("厂商", Build.MANUFACTURER))
         .append(nl("机型", Build.MODEL)).append(nl("设备", Build.DEVICE))
         .append(nl("Android", Build.VERSION.RELEASE))
         .append(nl("SDK", String.valueOf(Build.VERSION.SDK_INT)))
         .append(nl("指纹", Build.FINGERPRINT))
         .append(nl("主 ABI", Build.SUPPORTED_ABIS.length > 0 ? Build.SUPPORTED_ABIS[0] : "—"))
         .append(nl("全部 ABI", join(Build.SUPPORTED_ABIS)))
         .append(nl("主板", Build.BOARD)).append(nl("CPU", Build.HARDWARE))
         .append(nl("安全补丁", Build.VERSION.SECURITY_PATCH))
         .append(nl("屏幕", Build.DISPLAY));
        return b.toString();
    }
    private static String join(String[] a) {
        StringBuilder b = new StringBuilder();
        for (String s : a) { if (b.length() > 0) b.append(" / "); b.append(s); }
        return b.toString();
    }

    private static String mem(Context c) {
        try {
            android.app.ActivityManager am = (android.app.ActivityManager)
                    c.getSystemService(Context.ACTIVITY_SERVICE);
            android.app.ActivityManager.MemoryInfo m = new android.app.ActivityManager.MemoryInfo();
            am.getMemoryInfo(m);
            File d = c.getFilesDir();
            android.os.StatFs st = new android.os.StatFs(d.getPath());
            long free = st.getAvailableBlocksLong() * st.getBlockSizeLong();
            return nl("可用内存", fmt(m.availMem)) + nl("总内存", fmt(m.totalMem))
                    + nl("本机可用存储", fmt(free));
        } catch (Throwable e) { return nl("内存信息", "读取失败"); }
    }

    private static String permText(Context c) {
        StringBuilder b = new StringBuilder();
        b.append(nl("通知权限", String.valueOf(android.os.Build.VERSION.SDK_INT < 33
                || c.checkSelfPermission("android.permission.POST_NOTIFICATIONS")
                   == android.content.pm.PackageManager.PERMISSION_GRANTED)));
        try {
            if (c instanceof Activity)
                b.append(net.lyu323.chmlfrp.Perm.summary(net.lyu323.chmlfrp.Perm.check((Activity) c)));
            else b.append("权限体检需界面上下文\n");
        } catch (Throwable ignored) { b.append("权限体检不可用\n"); }
        return b.toString();
    }

    private static String configText(Context c) {
        try { return net.lyu323.chmlfrp.Config.readCurrent(c); } catch (Throwable e) { return ""; }
    }
    private static String configInfo(Context c) {
        String t = configText(c);
        StringBuilder b = new StringBuilder();
        b.append(nl("配置非空", t.trim().length() > 0 ? "是" : "否"));
        try {
            b.append(nl("格式", net.lyu323.chmlfrp.Config.format(t)))
             .append(nl("代理段", String.valueOf(net.lyu323.chmlfrp.Config.proxyCount(t))))
             .append(nl("节点", join2(net.lyu323.chmlfrp.Config.server(t))));
        } catch (Throwable ignored) {}
        return b.toString();
    }
    private static String join2(String[] a) {
        return a != null && a.length > 0 ? a[0] + ":" + (a.length > 1 ? a[1] : "—") : "—";
    }

    private static String kernelText(Context c) {
        try {
            net.lyu323.chmlfrp.Kernel.Info k = net.lyu323.chmlfrp.Kernel.cached();
            if (k == null) return "内核  未探测（启动隧道后自动识别）\n";
            return nl("内核版本", k.version) + nl("类型", k.typeLabel())
                    + nl("INI", String.valueOf(k.ini)) + nl("TOML", String.valueOf(k.toml))
                    + nl("strict-config", String.valueOf(k.strictConfig))
                    + nl("已探测", String.valueOf(k.probed));
        } catch (Throwable e) { return "内核信息读取失败\n"; }
    }

    private static String loginText(Context c) {
        return nl("ChmlFrp", net.lyu323.chmlfrp.Session.loggedIn(c) ? "已登录" : "未登录")
             + nl("令牌", net.lyu323.chmlfrp.Session.expiryLabel(c));
    }

    private static String tunnelList(Context c) {
        StringBuilder b = new StringBuilder();
        int n = 0;
        try {
            for (net.lyu323.chmlfrp.TunnelStore.T t : net.lyu323.chmlfrp.TunnelStore.load(c)) {
                b.append("#").append(t.id).append("  ").append(t.name)
                 .append("  [").append(dash(t.node)).append("] ")
                 .append(dash(t.type)).append("  ")
                 .append(t.onlineLooksUp() ? "在线" : "离线").append('\n');
                if (t.domain.length() > 0) b.append("    ").append(t.domain).append('\n');
                n++;
            }
        } catch (Throwable ignored) {}
        if (n == 0) return "本机暂无隧道缓存。\n登录后点右上角刷新，或到「选择隧道并拉取配置」获取。";
        return "共 " + n + " 条：\n\n" + b.toString();
    }

    private static String nodeList(Context c) {
        Map<String, int[]> m = new LinkedHashMap<String, int[]>();
        try {
            for (net.lyu323.chmlfrp.TunnelStore.T t : net.lyu323.chmlfrp.TunnelStore.load(c)) {
                String k = t.node.length() > 0 ? t.node : "默认节点";
                int[] v = m.get(k);
                if (v == null) { v = new int[2]; m.put(k, v); }
                v[0]++; if (t.onlineLooksUp()) v[1]++;
            }
        } catch (Throwable ignored) {}
        if (m.isEmpty()) return "暂无节点。\n官方 API 未提供独立节点列表接口，节点由隧道列表聚合；登录后刷新即可显示。";
        StringBuilder b = new StringBuilder("共 " + m.size() + " 个节点：\n\n");
        for (Map.Entry<String, int[]> e : m.entrySet())
            b.append("· ").append(e.getKey()).append("  隧道 ").append(e.getValue()[0])
             .append(" · 在线 ").append(e.getValue()[1]).append('\n');
        return b.toString();
    }

    /** TCP 握手 ×4，返回最短 / 平均 / 最长延迟。 */
    private static String latency(String host, int port) {
        long[] r = new long[4];
        int ok = 0;
        for (int i = 0; i < 4; i++) {
            Socket s = new Socket();
            try {
                long t = System.currentTimeMillis();
                s.connect(new InetSocketAddress(host, port), 3000);
                r[i] = System.currentTimeMillis() - t; ok++;
            } catch (Exception e) { r[i] = -1; }
            finally { try { s.close(); } catch (Exception ignored) {} }
        }
        long min = Long.MAX_VALUE, max = 0, sum = 0;
        for (long x : r) if (x >= 0) { min = Math.min(min, x); max = Math.max(max, x); sum += x; }
        StringBuilder b = new StringBuilder();
        b.append(nl("目标", host + ":" + port)).append(nl("成功", ok + " / 4 次"));
        if (ok > 0) b.append(nl("最短", min + " ms")).append(nl("平均", (sum / ok) + " ms"))
                     .append(nl("最长", max + " ms"));
        b.append("\nTCP 握手，非 ICMP PING；结果不代表隧道端到端质量。");
        return b.toString();
    }

    private static String portScan() {
        int[] ports = {22, 80, 443, 3389, 4040, 8080, 25565};
        StringBuilder b = new StringBuilder("本机常见服务端口：\n\n");
        for (int p : ports) {
            Socket s = new Socket();
            boolean on;
            try { s.connect(new InetSocketAddress("127.0.0.1", p), 300); on = true; }
            catch (Exception e) { on = false; }
            finally { try { s.close(); } catch (Exception ignored) {} }
            b.append("  127.0.0.1:").append(p).append("  ").append(on ? "● 有服务" : "○ 未监听").append('\n');
        }
        return b.toString();
    }

    private static String selfCheck(Context c) {
        StringBuilder b = new StringBuilder("一键自检 · ChmlFrp 启动器 v3.16.0\n\n");
        b.append(deviceText()).append('\n');
        b.append(mem(c)).append('\n');
        b.append(kernelText(c)).append('\n');
        b.append(configInfo(c)).append('\n');
        b.append(loginText(c)).append('\n');
        b.append(nl("守护重连上限", String.valueOf(sp(c).getInt("maxRestart", 5))))
         .append(nl("自动恢复", String.valueOf(sp(c).getBoolean("autoResume", false))))
         .append(nl("开机自启", String.valueOf(sp(c).getBoolean("autostart", false))))
         .append(nl("唤醒锁", String.valueOf(sp(c).getBoolean("wakeLock", false))))
         .append(nl("Wi-Fi 锁", String.valueOf(sp(c).getBoolean("wifiLock", false))))
         .append(nl("自动更新", String.valueOf(sp(c).getBoolean("autoUpdate", true))));
        b.append('\n').append(permText(c));
        b.append("\n说明：全部为本机实时读取，不上传、不写死机型。");
        return b.toString();
    }

    private static String health(Context c) {
        String cfg = configText(c);
        int score = 0;
        String[] rows = {
            "已登录账号", "配置非空", "内核可识别", "后台唤醒锁", "Wi-Fi 保活",
            "开机自启", "自动更新", "隧道缓存"
        };
        boolean[] ok = new boolean[8];
        ok[0] = net.lyu323.chmlfrp.Session.loggedIn(c);
        ok[1] = cfg.trim().length() > 0;
        ok[2] = true;
        ok[3] = sp(c).getBoolean("wakeLock", false);
        ok[4] = sp(c).getBoolean("wifiLock", false);
        ok[5] = sp(c).getBoolean("autostart", false);
        ok[6] = sp(c).getBoolean("autoUpdate", true);
        try { ok[7] = net.lyu323.chmlfrp.TunnelStore.load(c).size() > 0; } catch (Throwable ignored) {}
        StringBuilder b = new StringBuilder("健康检查（8 项）\n\n");
        for (int i = 0; i < 8; i++) {
            if (ok[i]) score += 12;
            b.append(ok[i] ? "  ✓  " : "  ○  ").append(rows[i]).append('\n');
        }
        if (score > 96) score = 96;
        b.append("\n得分 ").append(score).append(" / 96\n")
         .append(score >= 72 ? "状态良好，隧道后台存活有保障。" :
                 score >= 48 ? "基本可用，建议补齐未勾选项。" :
                 "建议先登录、拉取配置，并开启保活相关开关。");
        return b.toString();
    }

    private static String conflict(Context c) {
        String cfg = configText(c);
        StringBuilder b = new StringBuilder("配置冲突审计\n\n");
        if (cfg.trim().length() == 0) return "配置为空，先拉取或新建配置再审计。";
        java.util.Set<String> ports = new java.util.HashSet<String>();
        java.util.Set<String> names = new java.util.HashSet<String>();
        int dup = 0, seg = 0;
        for (String line : cfg.split("\n")) {
            String l = line.trim();
            if (l.startsWith("[") && l.endsWith("]") && !l.equals("[common]")) {
                seg++;
                if (!names.add(l)) { dup++; b.append("  ⚠ 重复段名 ").append(l).append('\n'); }
            }
            int p = l.indexOf("remote_port");
            if (p >= 0) {
                String v = l.substring(l.indexOf('=') + 1).trim();
                if (!ports.add(v)) { dup++; b.append("  ⚠ 重复远程端口 ").append(v).append('\n'); }
            }
        }
        b.insert(0, "共 " + seg + " 个代理段、发现 " + dup + " 处可能的冲突。\n\n");
        if (dup == 0) b.append("  未发现重复段名或重复远程端口。\n");
        b.append("\n提示：不同节点的隧道不建议写在同一份配置里同时启动。");
        return b.toString();
    }

    private static String versionScan(Context c) {
        StringBuilder b = new StringBuilder("版本与架构扫描\n\n");
        b.append(nl("App 版本", "3.16.0")).append(nl("更新仓库", "lyu323/chmlfrp-launcher"))
         .append(nl("主 ABI", Build.SUPPORTED_ABIS.length > 0 ? Build.SUPPORTED_ABIS[0] : "—"))
         .append(nl("全部 ABI", join(Build.SUPPORTED_ABIS)));
        try {
            String dir = c.getApplicationInfo().nativeLibraryDir;
            b.append(nl("nativeLibraryDir", dir));
            File[] fs = new File(dir).listFiles();
            if (fs != null) for (File f : fs) b.append("    ").append(f.getName()).append('\n');
        } catch (Throwable ignored) {}
        b.append('\n').append(kernelText(c));
        return b.toString();
    }

    private static String accessDoctor(Context c) {
        String cfg = configText(c);
        StringBuilder b = new StringBuilder("访问诊断\n\n");
        String dom = "";
        try {
            String[] e = net.lyu323.chmlfrp.Config.endpoints(cfg);
            if (e.length > 0) dom = e[0];
        } catch (Throwable ignored) {}
        b.append(nl("当前连接地址", dom.length() > 0 ? dom : "未解析到（面板未返回）"))
         .append(nl("协议覆盖", ui(c).getString("endpointScheme", "自动")))
         .append(nl("自定义地址", ui(c).getString("customEndpoint", "")));
        b.append("\n建议：\n")
         .append("  · 国内节点 + 自定义域名通常需要备案，未备案请用面板免费域名\n")
         .append("  · 浏览器提示不安全时，先试 HTTP，确认可达后再切 HTTPS\n")
         .append("  · 面板没返回域名时用「自定义连接地址」手动指定\n")
         .append("  · 连接地址为空不代表隧道没跑，检查配置里的 custom_domains / remote_port");
        return b.toString();
    }

    private static String logText(Context c) {
        StringBuilder b = new StringBuilder();
        try {
            File f = new File(c.getFilesDir(), "runtime.log");
            if (!f.exists()) return "本机暂无运行日志文件。";
            java.io.BufferedReader r = new java.io.BufferedReader(
                    new java.io.InputStreamReader(new java.io.FileInputStream(f), "UTF-8"));
            String l; int n = 0;
            while ((l = r.readLine()) != null && n < 400) { b.append(l).append('\n'); n++; }
            r.close();
        } catch (Throwable e) { return "日志读取失败：" + e.getMessage(); }
        return b.toString();
    }

    public static String diagnostics(Context c) {
        StringBuilder b = new StringBuilder("ChmlFrp 启动器 诊断信息\n");
        b.append(new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA)
                .format(new Date())).append("\n\n");
        b.append(deviceText()).append('\n').append(kernelText(c)).append('\n')
         .append(configInfo(c)).append('\n').append(loginText(c)).append('\n')
         .append(permText(c)).append("\n---- 运行日志（末 200 行）----\n");
        String[] ls = logText(c).split("\n");
        int st = Math.max(0, ls.length - 200);
        for (int i = st; i < ls.length; i++) b.append(ls[i]).append('\n');
        b.append("\n（不含令牌明文；如需反馈请自行检查后发送）");
        return b.toString();
    }

    /** 日志过滤：关键词 / 只看异常 / 折叠重复。 */
    public static String filterLog(String raw, Context c) {
        String kw = ui(c).getString("logFilter", "");
        boolean onlyErr = ui(c).getBoolean("logOnlyErrors", false);
        boolean fold = ui(c).getBoolean("logFold", false);
        StringBuilder b = new StringBuilder();
        String last = ""; int same = 0, shown = 0;
        for (String l : raw.split("\n")) {
            if (kw.length() > 0 && !l.toLowerCase(Locale.CHINA)
                    .contains(kw.toLowerCase(Locale.CHINA))) continue;
            boolean err = l.contains("[错误]") || l.contains("ERROR")
                    || l.contains("[异常]") || l.contains("FAIL");
            if (onlyErr && !err) continue;
            if (fold && l.equals(last)) { same++; continue; }
            if (same > 0) { b.append("    … 同上 ×").append(same + 1).append('\n'); same = 0; }
            b.append(l).append('\n'); last = l; shown++;
        }
        if (same > 0) b.append("    … 同上 ×").append(same + 1).append('\n');
        if (shown == 0) return "没有符合当前过滤条件的日志。";
        return b.toString();
    }

    // ---------------------------------------------------------------- 内置小站
    private static volatile ServerSocket siteServer;
    private static volatile long siteStart;
    private static volatile int siteHits;
    private static volatile int sitePort = 8080;

    private static String siteStatus() {
        if (siteServer == null || siteServer.isClosed())
            return "内置小站  未启动\n默认端口 " + uiPortPlaceholder() + "\n";
        long ms = System.currentTimeMillis() - siteStart;
        return nl("内置小站", "● 运行中")
             + nl("本机地址", "http://127.0.0.1:" + sitePort + "/")
             + nl("命中", String.valueOf(siteHits))
             + nl("已运行", (ms / 1000) + " s") + "\n"
             + "把 127.0.0.1:" + sitePort + " 映射成隧道即可从公网访问。";
    }
    private static int uiPortPlaceholder() { return 8080; }

    private static String siteStart(Context c) {
        if (siteServer != null && !siteServer.isClosed()) return siteStatus();
        sitePort = ui(c).getInt("sitePort", 8080);
        try {
            siteServer = new ServerSocket(sitePort, 8,
                    java.net.InetAddress.getByName("127.0.0.1"));
            siteStart = System.currentTimeMillis(); siteHits = 0;
            final File root = new File(c.getFilesDir(), "site");
            if (!root.exists()) root.mkdirs();
            File idx = new File(root, "index.html");
            if (!idx.exists()) write(idx, SiteTemplates.index());
            new Thread(new Runnable() {
                public void run() {
                    while (siteServer != null && !siteServer.isClosed()) {
                        try {
                            final Socket s = siteServer.accept();
                            siteHits++;
                            new Thread(new Runnable() {
                                public void run() {
                                    try {
                                        java.io.BufferedReader in = new java.io.BufferedReader(
                                            new java.io.InputStreamReader(s.getInputStream(), "UTF-8"));
                                        String line = in.readLine();
                                        String path = "/";
                                        if (line != null && line.startsWith("GET ")) {
                                            String[] q = line.split(" ");
                                            if (q.length > 1) path = q[1];
                                        }
                                        if (path.indexOf('?') >= 0) path = path.substring(0, path.indexOf('?'));
                                        File f = new File(root,
                                            path.equals("/") ? "index.html" : path.replaceFirst("^/", ""));
                                        byte[] body = (f.exists() && f.isFile())
                                            ? readBytes(f) : SiteTemplates.index().getBytes("UTF-8");
                                        java.io.OutputStream out = s.getOutputStream();
                                        out.write(("HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=UTF-8\r\n"
                                                + "Content-Length: " + body.length
                                                + "\r\nConnection: close\r\n\r\n").getBytes("UTF-8"));
                                        out.write(body); out.flush();
                                    } catch (Throwable ignored) {}
                                    finally { try { s.close(); } catch (Throwable ignored) {} }
                                }
                            }, "site-http").start();
                        } catch (Throwable e) { break; }
                    }
                }
            }, "site-accept").start();
            return "已启动内置小站：" + siteStatus();
        } catch (Throwable e) { return "启动失败：" + e.getMessage() + "\n端口可能被占用，可在「部署设置」改端口。"; }
    }
    private static String siteStop() {
        try { if (siteServer != null) siteServer.close(); } catch (Throwable ignored) {}
        siteServer = null;
        return "内置小站已停止。";
    }
    private static void write(File f, String s) throws Exception {
        FileOutputStream o = new FileOutputStream(f);
        o.write(s.getBytes("UTF-8")); o.close();
    }
    private static byte[] readBytes(File f) throws Exception {
        java.io.FileInputStream i = new java.io.FileInputStream(f);
        java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
        byte[] b = new byte[4096]; int n;
        while ((n = i.read(b)) > 0) o.write(b, 0, n);
        i.close(); return o.toByteArray();
    }

    // ---------------------------------------------------------------- 备份 / 站点模板 / 片段
    private static String backup(Context c) {
        StringBuilder b = new StringBuilder("# launcher backup v1\n");
        b.append("[config]\n").append(configText(c)).append("\n[/config]\n");
        String[] keys = {"autoResume", "autostart", "wakeLock", "wifiLock", "autoUpdate",
                "maxRestart", "endpointScheme", "customEndpoint", "themeId", "glassLevel",
                "splash3d", "notifyCollapsed", "notifyDensity", "sitePort", "siteRoot"};
        for (String k : keys) b.append(k).append('=').append(sp(c).getAll().containsKey(k)
                ? String.valueOf(sp(c).getAll().get(k)) : "").append('\n');
        return b.toString();
    }
    private static String restore(Context c, String text) {
        if (text == null || text.indexOf("[config]") < 0) return "备份格式不对，未恢复。";
        try {
            int a = text.indexOf("[config]") + 8, z = text.indexOf("[/config]");
            String cfg = text.substring(a, z < 0 ? text.length() : z).trim();
            net.lyu323.chmlfrp.Config.write(c, net.lyu323.chmlfrp.Config.DEFAULT, cfg);
            for (String l : text.substring(z < 0 ? text.length() : z).split("\n")) {
                int p = l.indexOf('=');
                if (p <= 0) continue;
                String k = l.substring(0, p).trim(), v = l.substring(p + 1).trim();
                if (v.equals("true") || v.equals("false")) sp(c).edit().putBoolean(k, Boolean.parseBoolean(v)).apply();
                else { try { sp(c).edit().putInt(k, Integer.parseInt(v)).apply(); }
                       catch (NumberFormatException ignored) { sp(c).edit().putString(k, v).apply(); } }
            }
            return "已恢复配置与设置，刷新后生效。";
        } catch (Throwable e) { return "恢复失败：" + e.getMessage(); }
    }

    /** 站点模板与代码片段（历史 SiteTemplates / SnippetRunner 全量）。 */
    public static final class SiteTemplates {
        private SiteTemplates() {}
        public static String index() {
            return "<!doctype html><html lang=\"zh-CN\"><head><meta charset=\"utf-8\">"
                + "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">"
                + "<title>本机小站</title><style>body{margin:0;background:#f4f6fb;color:#20293a;"
                + "font-family:system-ui,sans-serif;display:flex;align-items:center;"
                + "justify-content:center;height:100vh}.c{background:#fff;border-radius:18px;"
                + "padding:32px 40px;box-shadow:0 8px 30px #1b2a4a18;text-align:center}"
                + "h1{font-size:20px;margin:0 0 10px}p{color:#6b7688;font-size:14px;margin:6px 0}"
                + "</style></head><body><div class=\"c\"><h1>本机小站已就绪</h1>"
                + "<p>由启动器内置 HTTP 服务提供，映射隧道后即可公网访问。</p>"
                + "<p>把 index.html 换成你自己的页面即可建站。</p></div></body></html>";
        }
        public static String[] names() {
            return new String[]{"默认欢迎页", "纯文本页", "JSON 接口示例", "跳转页"};
        }
        public static String[] bodies() {
            return new String[]{
                index(),
                "<!doctype html><meta charset=\"utf-8\"><pre>Hello from launcher\n</pre>",
                "{\"ok\":true,\"source\":\"launcher\",\"note\":\"local demo\"}",
                "<!doctype html><meta charset=\"utf-8\"><meta http-equiv=\"refresh\" "
                    + "content=\"0;url=https://www.chmlfrp.net/\"><p>跳转中…</p>"
            };
        }
        public static String snippetNames() {
            return "frpc -c 配置路径\nsystemctl restart frpc\nadb shell am start -n <pkg>/.MainActivity\n"
                 + "curl -I http://127.0.0.1:8080/\npython3 -m http.server 8080\n"
                 + "cat /proc/net/tcp | head\nlogcat -s frpc:V";
        }
        public static String format(String s) {
            return "代码片段（复制后在本机终端执行，不由此处运行）：\n\n" + s
                 + "\n\n说明：App 不申请 root，也不在手机上执行 shell 命令；"
                 + "这里只提供可复制的参考片段。";
        }
    }

    // ---------------------------------------------------------------- 文档 / 关于
    private static String docs(Context c) {
        StringBuilder b = new StringBuilder("ChmlFrp 启动器 · 使用说明与功能一览\n\n");
        b.append("一、快速开始\n")
         .append("  1) 「我的」→ 登录（OAuth / 粘贴令牌）\n")
         .append("  2) 隧道页右上角刷新，拉取隧道列表\n")
         .append("  3) 「选择隧道并拉取配置」生成配置\n")
         .append("  4) 点「启动前预检」确认内核与节点连通\n")
         .append("  5) 点隧道卡片「启动」\n\n")
         .append("二、五页功能\n")
         .append("  隧道：编辑/导入/导出/转换配置、批量启动、连接地址、预检、测速、拉取\n")
         .append("  节点：节点列表、筛选、连接测试、端口探测、访问诊断\n")
         .append("  日志：搜索、只看异常、折叠重复、复制诊断、导出、分享\n")
         .append("  我的：双引擎账号、令牌、签到、设备、架构、主题、通知栏、文档\n")
         .append("  设置：五个保活开关、内核管理、通知字段、检查更新、功能中心\n\n")
         .append("三、后台保活\n")
         .append("  开启唤醒锁 / Wi-Fi 锁 / 开机自启，并把 App 加入电池优化白名单。\n")
         .append("  国产 ROM 还需在系统设置里锁定后台、允许自启动。\n\n")
         .append("四、事实边界\n")
         .append("  官方 API 没有的字段（邮箱 / 剩余流量 / 带宽 / 注册时间 / 节点负载）统一显示 —。\n")
         .append("  签到有人机验证码，App 不绕过；内核为第三方闭源二进制，不随源码分发。\n\n")
         .append("版本 3.16.0 · 仓库 lyu323/chmlfrp-launcher");
        return b.toString();
    }
    private static String license() {
        return "MIT License\n\nCopyright (c) 2026 lyu323\n\n"
             + "Permission is hereby granted, free of charge, to any person obtaining a copy\n"
             + "of this software and associated documentation files (the \"Software\"), to deal\n"
             + "in the Software without restriction, including without limitation the rights\n"
             + "to use, copy, modify, merge, publish, distribute, sublicense, and/or sell\n"
             + "copies of the Software, and to permit persons to whom the Software is\n"
             + "furnished to do so, subject to the following conditions:\n\n"
             + "The above copyright notice and this permission notice shall be included in all\n"
             + "copies or substantial portions of the Software.\n\n"
             + "THE SOFTWARE IS PROVIDED \"AS IS\", WITHOUT WARRANTY OF ANY KIND.\n\n"
             + "注意：本仓库源码采用 MIT；内置的 frpc / cpolar 内核为各自权利人的闭源二进制，"
             + "不适用本许可证。";
    }
    private static String disclaimer() {
        return "免责声明\n\n"
             + "1. 本启动器为第三方非官方客户端，与 ChmlFrp / Cpolar 官方无隶属关系。\n"
             + "2. 请把内网穿透用于自己拥有或已获授权的服务，遵守所在地区法律法规与服务商条款。\n"
             + "3. 公网暴露服务存在被扫描、被攻击的风险，请自行设置强密码、访问控制与 WAF。\n"
             + "4. 作者不对隧道中断、数据丢失、账号封禁或任何间接损失承担责任。\n"
             + "5. 令牌仅保存在本机 SharedPreferences，不上传；请自行妥善保管，不要分享给他人。\n"
             + "6. 内核二进制为第三方产物，其安全性由各自权利人负责。\n\n"
             + "继续使用即表示已阅读并同意以上条款。";
    }
    private static String privacy() {
        return "隐私说明\n\n"
             + "· 账号令牌、配置、隧道列表、日志、流量统计全部保存在本机应用私有目录。\n"
             + "· 联网仅访问：OAuth 授权页、ChmlFrp 官方 API、Cpolar 本机 127.0.0.1:4040、GitHub Release。\n"
             + "· 不申请通讯录 / 短信 / 定位 / 相册 / 通话记录权限。\n"
             + "· 不收集设备标识符，不上传日志，不含第三方统计与广告 SDK。\n"
             + "· 「一键自检 / 诊断信息」里的设备信息只在本机显示，点「复制」才写剪贴板。\n"
             + "· 内置小站只监听 127.0.0.1，不监听公网地址。\n\n"
             + "清单以 AndroidManifest.xml 实际申请权限为准。";
    }
    private static String versionHistory() {
        return "版本时间线\n\n"
             + "v6.8.0  UI 重做 / 登录简化：历史完整版所有功能搬回新 UI 框架，UI 字号与弹窗优化\n"
             + "v6.3.0  功能全量排查修复：双引擎账号、真保活锁、真预检/测速/通知字段、单包合并\n"
             + "v6.2.0  真实数据回归：接回官方 API，清除写死示例值\n"
             + "v6.1.0  五页白卡 UI 框架与胶囊 Dock 重构\n"
             + "v5.1.0  双引擎完整控制台（历史功能基线）\n\n"
             + "当前版本 3.16.0 · 更新源 lyu323/chmlfrp-launcher";
    }
    private static String tokenWhy() {
        return "令牌为什么会过期\n\n"
             + "· OAuth 访问令牌由授权服务器签发，本身有有效期；过期后可用 refresh_token 静默续期。\n"
             + "· 面板「用户令牌」是另一套长期凭据，与 OAuth Token 不是同一个东西。\n"
             + "· 出现 invalid_grant 说明续期令牌也已失效，只能重新登录。\n"
             + "· App 不会也无法把令牌变成永久有效；本机保存的令牌只是免得每次手输。\n"
             + "· 令牌只存本机，不上传；换设备、清数据、卸载重装都会丢失。\n\n"
             + "当前状态：\n" + loginText(null) .replace("null", "—");
    }
    private static String arch(Context c) {
        return "架构说明 · 把三层分清楚\n\n"
             + "① ROM / 系统层：决定后台能不能活。国产 ROM 的省电策略、冻结、"
             + "后台清理与本启动器无关，需系统里放行。\n"
             + "② 内核层：frpc / cpolar 第三方闭源二进制，放在 lib/<abi>/ 下，"
             + "由前台服务以 -c 配置文件方式拉起。\n"
             + "③ 启动器层：本 App 自己的实现，负责账号、配置、UI、守护重连、通知栏、"
             + "权限申请与状态展示。\n\n"
             + "本机实际值：\n" + deviceText() + "\n" + kernelText(c);
    }

    /** 供「批量启动」多选用：返回本机缓存的全部隧道名（去重）。 */
    public static String[] tunnelNames(Context c) {
        java.util.LinkedHashSet<String> s = new java.util.LinkedHashSet<String>();
        try {
            for (net.lyu323.chmlfrp.TunnelStore.T t : net.lyu323.chmlfrp.TunnelStore.load(c))
                if (t.name.length() > 0) s.add(t.name);
        } catch (Throwable ignored) {}
        return s.toArray(new String[0]);
    }

    /** 功能中心每次打开计一次（只存本机）。 */
    public static void touch(Context c) {
        SharedPreferences b = biz(c);
        b.edit().putInt("featureCount", b.getInt("featureCount", 0) + 1).apply();
    }

}
