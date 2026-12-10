package net.lyu323.chmlfrp;

/**
 * 【新手导读 ⑮】「🩺 公网访问排障」——独立控制台版。
 *
 * 和统一壳的 AccessDoctor 是同一套事实：把两张真机截图里的错误做成可点选诊断。
 * 纯 Java、零 Android 依赖，浅色/深色主题都能直接显示。
 */
public final class AccessTips {

    private AccessTips() {}

    public static final String[] TITLES = {
        "🔒 -159 / ERR_SSL_UNRECOGNIZED_NAME_ALERT",
        "📄 页面不存在 / Powered by ChmlFrp",
        "🏠 本机 127.0.0.1 能开，公网打不开",
        "⏱ 超时 / 502 / 空白页",
    };

    public static final String[] DETAILS = {
        "你看到：浏览器「出错了」、错误代码 -159、ERR_SSL_UNRECOGNIZED_NAME_ALERT，\n"
            + "失败网址是 https://xxx.frp.one/ 一类免费域名，DNS 也解析出了 IP。\n\n"
            + "原因：用 https:// 访问了只提供 HTTP 的免费三级域名。节点没有为该域名签证书，\n"
            + "浏览器发 SNI 时服务端不认这个名字，TLS 握手直接断开。浏览器地址栏自动补 https、\n"
            + "或云端加速/代理强制升级，都会触发。\n\n"
            + "✅ 一句话修法：把 https:// 改成 http:// 再打开，关掉「安全升级 HTTPS」。\n"
            + "这不是隧道挂了，改协议就行；真的要 HTTPS 需要服务端自己配证书。",

        "你看到：「页面不存在. 请检查隧道是否正在运行，以及域名 DNS 设置和隧道配置是否正确后重试」。\n\n"
            + "原因：请求到了节点，但节点找不到对应隧道/域名，或隧道连上了却没把流量\n"
            + "转发到本地服务。最常见的两种：隧道根本没启动、本地端口上没有服务。\n\n"
            + "✅ 按顺序查：\n"
            + "  1. 控制台里隧道状态是不是「在线 / 已连接」\n"
            + "  2. 隧道配置里的本地端口，和实际服务的端口是不是同一个\n"
            + "  3. 本地端口上真的有服务在跑吗（连不上就先启动服务）\n"
            + "  4. 域名有没有拼错、刚改过配置等 1~2 分钟\n"
            + "  5. 令牌有没有过期（过期会连上又立刻断）\n"
            + "  6. 确认浏览器用的是 http:// 不是 https://",

        "本机 http://127.0.0.1:端口 正常，换公网地址就不行。\n\n"
            + "说明本地服务是好的，问题在「隧道 → 节点 → 域名 → DNS → 访问协议」这一链路。\n\n"
            + "✅ 从内往外查：隧道进程在跑吗 → 控制台给的地址复制全了吗 → 是不是误用了 https\n"
            + "→ 换个网络试试 → 节点是不是维护中。看运行日志里的 login / proxy / error 行。",

        "一直转圈、ERR_CONNECTION_TIMED_OUT、502 Bad Gateway 或白屏。\n\n"
            + "常见原因：本地服务已退出 / 端口改过但隧道没同步改 / 手机锁屏把进程杀了 /\n"
            + "节点到本机这一段不通。\n\n"
            + "✅ 先确认本地服务仍在运行且返回 HTTP 200，再回控制台重启一次隧道；\n"
            + "把 App 加进电池优化白名单，避免被系统回收。",
    };

    /** 免费三级域名的「一键修法」：https → http。 */
    public static String forceHttp(String raw) {
        if (raw == null) return "";
        String s = raw.trim();
        if (s.startsWith("https://")) s = "http://" + s.substring(8);
        else if (!s.startsWith("http://") && s.length() > 0) s = "http://" + s;
        return s;
    }

    public static String httpNote(String raw) {
        return "把 https:// 改成 http://（免费三级域名没有对应证书）\n\n"
             + "原地址  " + raw + "\n"
             + "改之后  " + forceHttp(raw) + "\n\n"
             + "复制上面这行粘贴到浏览器地址栏，别让它又自动补回 https。\n"
             + "「云端加速 / 安全升级 HTTPS」开着的话先关掉。";
    }

    public static String guide() {
        return "📖 3 分钟上手\n\n"
             + "① 这个 App 是干什么的\n"
             + "   它只是「本地启动器」，把手机上的服务通过 ChmlFrp / Cpolar 隧道发出去。\n"
             + "   本 App 不提供任何服务器、节点、域名或证书；账号、令牌、节点、可用性由官方决定。\n\n"
             + "② 公网从哪来\n"
             + "   手机服务 → frpc/cpolar 隧道 → 官方节点 → 公网地址。\n"
             + "   所以你必须有账号、有效令牌、控制台里建好的隧道（本地端口要对得上）。\n\n"
             + "③ 最快跑通一次\n"
             + "   1. 在控制台建隧道，填对本地端口\n"
             + "   2. 本机先开 http://127.0.0.1:端口 确认服务正常\n"
             + "   3. 回本 App 启动隧道，看状态变成「已连接」\n"
             + "   4. 复制控制台给的完整 http:// 地址，在浏览器打开\n\n"
             + "④ 打不开时先查这两条\n"
             + "   · 「页面不存在」→ 隧道没连上，或本地端口上根本没有服务\n"
             + "   · 「-159 / 证书名不匹配」→ 用了 https://，改成 http://\n\n"
             + "记住：先本机 127.0.0.1 能开，再谈公网。";
    }
}
