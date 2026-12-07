package net.lyu323.chmlfrp;

/*
 * AppDocs · v4.3.7 文档详情页
 * ============================================================================
 * 给新手的一句话：以前「使用流程 / 实现要点 / 更新记录 / 数据源 / 项目与更新」
 * 这些大段说明散落在设置页、关于弹窗里，一屏滚不到底、还和按钮挤在一起。
 * 现在全部收进这一个「文档详情页」：顶部有目录，点一下直接跳到对应段落。
 *
 * 入口放在「设置」第一行和「关于」里；功能性按钮（检查更新 / 仓库 / Star /
 * 免责 / 域名清单）仍留在原来的位置，不因为收文档而丢功能。
 *
 * 5 个 APK 各一份同款文件，只有 package 与 "chm" / "ChmlFrp 启动器" / AppInfo.VERSION 不同。
 */

import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

public final class AppDocs {
    private AppDocs() {}

    private static final String KIND = "chm";
    private static final String APP  = "ChmlFrp 启动器";
    private static final String VER  = AppInfo.VERSION;

    private static int dp(Context c, float v) {
        return (int) (v * c.getResources().getDisplayMetrics().density + 0.5f);
    }

    /** 段落标题 + 正文。所有文档内容都在这里，别再往设置页堆 osTip。 */
    private static String[][] sections() {
        String commonStart =
            "① 这是什么\n"
            + APP + " 是一个本机启动器：它把第三方内网穿透客户端作为普通进程跑在 Android 上，"
            + "读取本机面板接口显示公网地址，并提供配置、日志、通知与检查更新。\n"
            + "它不提供服务器、节点、域名或证书；账号、令牌、套餐与可用性由对应官方决定。\n\n"
            + "② 快速开始\n"
            + "1. 在官方面板注册并复制令牌（ChmlFrp 用 user token，Cpolar 用 authtoken）\n"
            + "2. 回到 App 的「配置」页填入令牌，添加隧道：名称 / 协议 / 本地端口 / 节点或地区\n"
            + "3. 生成配置后点「启动」，看「日志」里出现 login / proxy 成功\n"
            + "4. 控制台或首页会显示分配的公网地址，复制 / 打开 / 分享给别人\n"
            + "5. 免费版域名可能定期变化；固定域名请在官方面板配置\n\n";
        String engine =
            "③ 引擎与内核\n"
            + (KIND.equals("cpo")
                ? "Cpolar：内置 2022 年官方 Linux ARM 客户端（ELF32 / 静态 Go / 约 16 MB）。\n"
                  + "纯 64 位 ROM 与 x86 设备可能执行失败，可在「内核体检」里导入对应架构客户端。\n"
                  + "Android 10+ 从 nativeLibraryDir 执行 libcpolar.so，不放 filesDir；\n"
                  + "环境变量指向 /system/etc/security/cacerts 以适配系统 TLS。\n\n"
                : "ChmlFrp：arm64 使用魔改 frpc 0.51.2（INI 格式），其它 ABI 使用 frp 0.61.1（TOML）。\n"
                  + "Kernel 会读真实 ELF 头按 ABI 自动判断配置格式，两套内核不混用。\n\n");
        String features =
            "④ 功能一览\n"
            + "· 配置管理：多隧道、本地端口、协议、节点 / 地区、令牌只存本机\n"
            + "· 运行日志：实时输出、崩溃日志（脱敏）、日志中心可查看 / 复制 / 清空\n"
            + "· 通知栏：运行状态、公网地址、上下行流量、延迟与抖动、守护重连\n"
            + "· 21 套主题、悬浮玻璃底栏、启动动画、字号 / 密度 / 动效偏好\n"
            + "· 启动前预检、内核体检、设备兼容报告、冲突自检、通知体检\n"
            + "· 检查更新、App 内本地下载、配置快照 / 回滚、设置备份 / 恢复\n\n";
        String download =
            "⑤ 检查更新与下载（v4.3.7 新）\n"
            + "· 检查更新只读取 GitHub Releases 的版本信息，10 分钟缓存，不上传设备 / 账号 / 令牌\n"
            + "· 有两个 APK 的启动器会列出两个版本，显示架构、大小、✅ 推荐，并标注当前装的是哪种\n"
            + "· 本地下载支持 Range 4 连接并发与断点续传，关掉弹窗不会中断\n"
            + "· 下载进度会同步到**通知栏**：百分比 / 已下大小 / 总大小 / 实时网速 / 预计剩余\n"
            + "· 通知栏三个按钮：暂停（保留 .part 分段）、继续（从断点续）、取消（清通知但保留进度）\n"
            + "· Android 13+ 首次下载会申请通知权限；下载完用 ACTION_INSTALL_PACKAGE 拉起系统安装界面，"
            + "是否安装由你确认，不静默安装\n\n";
        String source =
            "⑥ 版本与源码\n"
            + "当前版本 v" + VER + "\n"
            + "· 统一启动器仓库  github.com/lyu323/unified-launcher\n"
            + "· ChmlFrp 独立版  github.com/lyu323/chmlfrp-launcher\n"
            + "· Cpolar 独立版   github.com/lyu323/cpolar-launcher\n"
            + "· 三个仓库 MIT 开源；内置内核是第三方闭源二进制，不随源码分发\n"
            + "· 历史版本 APK 与源码包在归档 Release（prerelease），不影响 App 内检查更新\n\n";
        String limits =
            "⑦ 免责与边界\n"
            + "· 本 App 只是本地启动器，不承诺 7×24 保活；前台服务 / 通知 / 开机自启仅用于维持隧道\n"
            + "· 不内置 Python / Node / JVM / Go / C 编译器 / Docker / MySQL，不下载二进制、不提权；"
            + "隧道转发的是本机端口，后端用任何语言写在外部服务都行\n"
            + "· 令牌 / 配置 / 日志只存本机，卸载即清除；不申请定位 / 通讯录 / 电话 / 相机 / 短信权限\n"
            + "· 请勿在公网暴露敏感服务；遵守当地法律法规与服务条款\n\n";
        String faq =
            "⑧ 常见问题\n"
            + "Q：显示「页面不存在」？ → 本地那个端口没有服务在跑，先启动本地站点再配隧道。\n"
            + "Q：免费域名打不开 / 证书报错？ → 免费隧道用 http，不要手动改成 https。\n"
            + "Q：装了之后比下载包大？ → 系统会解压 primary ABI 的内核到 nativeLibraryDir，"
            + "这是必须的可执行文件，清缓存也清不掉；主包已只带一个 ABI 来减小占用。\n"
            + "Q：令牌过期？ → access_token 的有效期由授权服务器决定，OAuth2 刻意用短有效期"
            + "压缩泄露窗口，App 无权延长；「半永久」其实是 refresh_token 静默续期。\n"
            + "Q：Cpolar 在纯 64 位 / x86 手机上跑不起来？ → 官方只有 32 位 ARM 客户端，"
            + "请用「导入自定义内核」或只用 ChmlFrp 引擎。\n";
        return new String[][]{
            {"目录", "① 这是什么 / ② 快速开始 / ③ 引擎与内核 / ④ 功能一览 / "
                     + "⑤ 检查更新与下载 / ⑥ 版本与源码 / ⑦ 免责与边界 / ⑧ 常见问题"},
            {"① 这是什么", commonStart.split("② 快速开始")[0].replace("① 这是什么\n", "")},
            {"② 快速开始", commonStart.split("② 快速开始")[1].trim()},
            {"③ 引擎与内核", engine.replace("③ 引擎与内核\n", "")},
            {"④ 功能一览", features.replace("④ 功能一览\n", "")},
            {"⑤ 检查更新与下载", download.replace("⑤ 检查更新与下载（v4.3.7 新）\n", "")},
            {"⑥ 版本与源码", source.replace("⑥ 版本与源码\n", "")},
            {"⑦ 免责与边界", limits.replace("⑦ 免责与边界\n", "")},
            {"⑧ 常见问题", faq.replace("⑧ 常见问题\n", "")},
        };
    }

    /** 打开文档详情页。带目录，点目录跳到对应段落。 */
    public static void show(Context c) {
        final String[][] sec = sections();
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFF0E1622); bg.setCornerRadius(dp(c, 20));
        bg.setStroke(1, 0x335EE6C4);
        box.setBackground(bg);
        box.setPadding(dp(c, 18), dp(c, 16), dp(c, 18), dp(c, 12));

        TextView h = new TextView(c);
        h.setText("📖  文档详情");
        h.setTextSize(18); h.setTextColor(0xFFEAF2FF);
        h.setTypeface(null, Typeface.BOLD);
        box.addView(h);
        TextView sub = new TextView(c);
        sub.setText(APP + "  v" + VER + " · 全部说明一处看，设置页不再堆长文");
        sub.setTextSize(10.5f); sub.setTextColor(0xFF627A96);
        sub.setPadding(0, dp(c, 3), 0, dp(c, 10));
        box.addView(sub);

        final ScrollView sv = new ScrollView(c);
        final LinearLayout body = new LinearLayout(c);
        body.setOrientation(LinearLayout.VERTICAL);
        final View[] anchors = new View[sec.length];

        // 目录：一行两个 chip，点击 smoothScrollTo 对应段落
        LinearLayout toc = new LinearLayout(c);
        toc.setOrientation(LinearLayout.VERTICAL);
        for (int i = 1; i < sec.length; i++) {
            final int k = i;
            TextView chip = new TextView(c);
            chip.setText("   " + sec[i][0]);
            chip.setTextSize(12); chip.setTextColor(0xFF5EE6C4);
            chip.setPadding(dp(c, 8), dp(c, 6), dp(c, 8), dp(c, 6));
            GradientDrawable g = new GradientDrawable();
            g.setColor(0x182A3C52); g.setCornerRadius(dp(c, 10));
            chip.setBackground(g);
            chip.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    sv.post(new Runnable() {
                        @Override public void run() {
                            if (anchors[k] != null) sv.smoothScrollTo(0, anchors[k].getTop());
                        }
                    });
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = dp(c, 3);
            toc.addView(chip, lp);
        }
        body.addView(toc);
        anchors[0] = toc;

        for (int i = 1; i < sec.length; i++) {
            TextView title = new TextView(c);
            title.setText("▍ " + sec[i][0]);
            title.setTextSize(14); title.setTextColor(0xFF5EE6C4);
            title.setTypeface(null, Typeface.BOLD);
            title.setPadding(0, dp(c, 16), 0, dp(c, 5));
            body.addView(title);
            anchors[i] = title;
            TextView txt = new TextView(c);
            txt.setText(sec[i][1]);
            txt.setTextSize(11.5f); txt.setTextColor(0xFFC6D6E8);
            txt.setLineSpacing(dp(c, 3), 1f);
            body.addView(txt);
        }
        sv.addView(body, new ScrollView.LayoutParams(
                ScrollView.LayoutParams.MATCH_PARENT,
                ScrollView.LayoutParams.WRAP_CONTENT));
        int hpx = c.getResources().getDisplayMetrics().heightPixels;
        box.addView(sv, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                (int) (hpx * 0.62f)));

        AlertDialog.Builder b = new AlertDialog.Builder(c);
        b.setView(box);
        b.setPositiveButton("关闭", null);
        AlertDialog d = b.show();
        if (d.getWindow() != null)
            d.getWindow().setBackgroundDrawable(
                    new android.graphics.drawable.ColorDrawable(0x00000000));
    }

    /** 设置页第一行的入口（行式菜单，与统一壳 menuRow 同款）。 */
    public static TextView entry(final Context c) {
        TextView t = new TextView(c);
        t.setText("  📖  文档详情（使用说明 / 更新记录 / 免责 / 常见问题）   ›");
        t.setTextSize(13.5f); t.setTextColor(0xFFEAF2FF);
        t.setPadding(dp(c, 10), dp(c, 13), dp(c, 10), dp(c, 13));
        GradientDrawable g = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{0xE62A3C52, 0xE6162436});
        g.setCornerRadius(dp(c, 14));
        g.setStroke(1, 0x335EE6C4);
        t.setBackground(g);
        t.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { AppDocs.show(c); }
        });
        return t;
    }
}
