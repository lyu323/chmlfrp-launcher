package net.lyu323.chmlfrp;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * 免责声明（v2.8）。
 *
 * 按事实写，不做「完全不联网」这类虚假声明：
 * 本 App 自己不提供/不托管/不中转任何服务器，但它必须连接
 *   · ChmlFrp 官方 API（OAuth 授权、隧道/配置查询、签到状态）
 *   · ChmlFrp 官方 frp 节点（隧道流量本身）
 * 否则隧道根本跑不起来。除了这两类官方地址，App 不向任何第三方
 * 服务器发送账号、令牌、配置、设备信息或日志。
 */
public final class Disclaimer {
    private Disclaimer() {}

    public static final String VERSION = "3.2";

    /** 首次启动弹窗用的短版，读一遍就能明白边界。 */
    public static final String SHORT =
        "本应用是第三方本地启动器，不是 ChmlFrp 官方客户端，与官方无隶属关系。\n\n"
      + "· App 本身：只在你手机本地运行，不提供、不托管、不自行中转任何服务器，"
      + "不代存到任何外部服务器、不上传你的数据。\n"
      + "· 网络行为：仅连接 ChmlFrp 官方 API（授权 / 隧道与配置查询 / 签到状态）"
      + "与官方 frp 节点（隧道流量）。除此之外不向任何第三方地址发送数据。\n"
      + "· 更新检查：启动后自动检查一次（可在设置关闭），手动点「检查更新」可随时检查；"
      + "只访问 GitHub 公开 API 读取本项目 Release 版本信息，只读取、不上传任何数据；"
      + "有新版本才弹窗提醒，不强制更新、同一版本只提醒一次，不自动下载或安装。\n"
      + "· 本地下载：只有你点「本地下载」时，App 才从 GitHub Release 资产下载 APK 到本机私有目录，"
      + "下载完调起系统安装界面，是否安装由你确认；不自动下载、不静默安装、不绕过系统校验。\n"
      + "· 本机数据：令牌、配置、日志、隧道列表、签到记录都只存在本机，"
      + "卸载即清除；不读 IMEI / MAC / 位置 / 通讯录 / 应用列表 / 剪贴板。\n"
      + "· 隧道风险：启动隧道等于把本机端口开放到公网，"
      + "账号、流量、服务可用性及由此产生的后果由你自行承担。\n"
      + "· 内核来自 ChmlFrp 官方客户端与 fatedier/frp（Apache-2.0）。";

    /** 完整版：把「本地 / 官方 API / 官方节点」三条边界逐条写清。 */
    public static String full() { return ""; }

    /** 本版本实际会访问的域名清单（给「网络与隐私」页展示，可核对）。 */
    public static String[] hosts() { return new String[0]; }

    public static boolean agreed(Context c) { return false; }

    public static void agree(Context c) {}

    public static void reset(Context c) {}

    private static SharedPreferences sp(Context c) { return c.getSharedPreferences("slim", 0); }
}
