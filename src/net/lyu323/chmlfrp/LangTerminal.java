package net.lyu323.chmlfrp;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.webkit.ValueCallback;
import android.webkit.WebView;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.BufferedInputStream;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * 【v4.3.3 · 多语言终端】像图6 那样「真能跑」的终端，而不是只给命令模板。
 *
 * 用户要求：内置 py 等语言 / 或让用户自己下载哪个语言 / 不要强制连 Termux，
 * 但要能自己选「连 Termux / 探查本地 / 自己下载」。三种模式都做成可切换：
 *
 *  · MODE_LOCAL（默认，探查本地）：扫 PATH 与已知 App 的私有路径
 *    （QPython org.qpython.plus、Termux com.termux），探到解释器就用
 *    **绝对路径**执行；装库命令也会按探测结果改写成可执行的完整形式
 *    （例如 QPython 的 qpython.sh qppyi.py install django，见用户图86）。
 *  · MODE_TERMUX（可选）：用官方 RUN_COMMAND Intent 把命令交给 Termux，
 *    在其终端里真跑 Python / Node / Go 等。默认不启用，用户主动选才用。
 *  · MODE_CUSTOM（自己下载 / 指定路径）：用户粘贴解释器或启动脚本的
 *    绝对路径，App 用它前缀执行命令；附官方下载页，装完回来「重新探测」。
 *
 * 如实边界（不吹）：一个纯 Java APK **不能内置** CPython / Node / JVM /
 * Go / C 工具链（几十~上百 MB 原生 ELF + 标准库，且 Android 对私有目录
 * 二进制有执行限制）。本 App 不内置、不代下载闭源运行时、不提权。
 * 但 /system/bin/sh 一定在，所以 Shell 是真终端；其它语言只要本机装了
 * （QPython / Termux / AIDE 等）或用户填了路径，就能在本页真跑。
 *
 * 检测与执行全在子线程，输出回主线程；15 秒超时 destroy。
 * v4.3.4 新增：
 *  · JavaScript（第 11 种语言）用系统 WebView 引擎**真内置真跑**，零依赖
 *  · 「⬇ 下载并运行」：App 代下载 zip/脚本 → 解压到公共存储 → 写脚本文件
 *    → ACTION_VIEW 交给 QPython / Termux 执行（不编造不存在的运行时 URL）
 *  · 「🔎 扫描本机」：扫公共存储里已解压的运行时（对应图90 的 Python3.15 目录）
 *  · resolve() 幂等化，修图87 的 "/sh" "/sh" 嵌套引号语法错误
 *  · 运行时路径校验：目录/不存在直接给可解释错误，修图90 的 Is a directory
 *  · 输出区 260dp 最小高度 + 更高权重，修图87/90 日志被裁
 *
 * 5 个 APK 各一份同款文件（只换 package）。
 */
public final class LangTerminal {
    private LangTerminal() {}

    private static final int BG    = 0xFF0C1420;
    private static final int CARD  = 0xFF16243A;
    private static final int MINT  = 0xFF5EE6C4;
    private static final int TEXT  = 0xFFEAF2FF;
    private static final int FAINT = 0xFF9AB4CC;
    private static final int WARN  = 0xFFFFC46B;
    private static final int ERR   = 0xFFFF8B8B;

    private static final int MODE_LOCAL  = 0;
    private static final int MODE_TERMUX = 1;
    private static final int MODE_CUSTOM = 2;
    private static final String[] MODE_NAMES = {
        "探查本地（默认）", "连接 Termux（可选）", "自己下载 / 指定路径"
    };

    private static int dp(Context c, float v) {
        return (int) (v * c.getResources().getDisplayMetrics().density + 0.5f);
    }

    private static final class Lang {
        final String name, sample, pkg, docs;
        /** 本机候选：可执行名或绝对路径（QPython / Termux）。 */
        final String[] candidates;
        /** 装包命令改写成可执行形式时的模板，{P} = 探测到的路径，{A} = 参数。 */
        final String pkgTemplate;
        Lang(String n, String[] c, String s, String k, String pt, String d) {
            name = n; candidates = c; sample = s; pkg = k; pkgTemplate = pt; docs = d;
        }
    }

    /** QPython / Termux 的常见安装路径（存在≠可跨 App 执行，会如实回显错误）。 */
    private static final String QPY = "/data/user/0/org.qpython.plus/files/bin/qpython.sh";
    private static final String QPY_PIP = "/data/user/0/org.qpython.plus/files/bin/qppyi.py";
    private static final String TMX = "/data/user/0/com.termux/files/usr/bin/";

    private static final Lang[] LANGS = {
        new Lang("Shell", new String[]{"sh", "/system/bin/sh"},
            "echo 'hello from /system/bin/sh'\nuname -a",
            "pkg install ", "{P} {A}", "https://termux.dev/"),
        new Lang("Python", new String[]{"python3", "python", QPY, TMX + "python3", TMX + "python"},
            "python3 -c \"print('hello')\"",
            "pip install ", "{P} -m pip install {A}", "https://www.python.org/downloads/"),
        new Lang("Node.js", new String[]{"node", TMX + "node"},
            "node -e \"console.log('hello')\"",
            "npm install ", "{P} {A}", "https://nodejs.org/"),
        new Lang("Go", new String[]{"go", TMX + "go"},
            "go run main.go",
            "go get ", "{P} {A}", "https://go.dev/dl/"),
        new Lang("Java", new String[]{"javac", TMX + "javac"},
            "javac Main.java && java Main",
            "mvn dependency:get -Dartifact=", "{P} {A}", "https://openjdk.org/"),
        new Lang("C", new String[]{"gcc", "clang", TMX + "clang"},
            "gcc main.c -o main && ./main",
            "pkg install clang", "{P} {A}", "https://gcc.gnu.org/"),
        new Lang("C++", new String[]{"g++", "clang++", TMX + "clang++"},
            "g++ main.cpp -o main && ./main",
            "pkg install clang", "{P} {A}", "https://isocpp.org/"),
        new Lang("Rust", new String[]{"cargo", "rustc", TMX + "cargo"},
            "cargo run",
            "cargo add ", "{P} {A}", "https://rustup.rs/"),
        new Lang("PHP", new String[]{"php", TMX + "php"},
            "php -r \"echo 'hello';\"",
            "composer require ", "{P} {A}", "https://www.php.net/"),
        new Lang("Ruby", new String[]{"ruby", TMX + "ruby"},
            "ruby -e \"puts 'hello'\"",
            "gem install ", "{P} {A}", "https://www.ruby-lang.org/"),
        // v4.3.4：第 11 种语言，App **真内置真跑** —— 用 Android 系统自带
        // WebView 的 JS 引擎，零依赖、不需要 Node、不联网下载任何二进制。
        new Lang("JavaScript（内置）", new String[]{},
            "var a = [1,2,3].map(function(x){return x*x;});\n"
                + "console.log('平方：', a.join(','));\nreturn a.length;",
            "// 内置引擎无 npm，库请用 CDN 脚本 ", "{P} {A}",
            "https://developer.mozilla.org/zh-CN/docs/Web/JavaScript"),
    };

    private static final String[][] LIBS = {
        {"curl", "git", "openssh", "tmux", "vim"},
        {"requests", "flask", "fastapi", "uvicorn", "numpy"},
        {"express", "vite", "react", "axios", "ws"},
        {"gin", "echo", "cobra", "grpc", "sqlite"},
        {"gson", "okhttp", "junit", "spring-boot", "sqlite-jdbc"},
        {"libcurl", "openssl", "json-c", "sqlite3", "zlib"},
        {"fmt", "nlohmann-json", "boost", "opencv", "spdlog"},
        {"serde", "tokio", "clap", "reqwest", "actix-web"},
        {"guzzle", "laravel/framework", "monolog/monolog", "pdo", "redis"},
        {"rails", "sinatra", "rack", "nokogiri", "pg"},
        {"JSON", "Math", "Date", "Promise", "Array"},       // JavaScript（内置）
    };

    /** Android 上获取运行时的官方/常见入口（用户自己下载，App 不代下载）。 */
    private static final String[][] RUNTIME_SOURCES = {
        {"QPython（手机上的 Python，含 pip）", "https://github.com/qpython-android/qpython"},
        {"Termux（Python / Node / Go / Rust / C/C++ 全都有）", "https://termux.dev/"},
        {"AIDE（Android 上写 Java / C++）", "https://www.android-ide.com/"},
        {"Python 官方下载页", "https://www.python.org/downloads/"},
        {"Node.js 官方下载页", "https://nodejs.org/"},
        {"Go 官方下载页", "https://go.dev/dl/"},
    };

    // ================================================================ 入口
    public static void show(final Activity a) {
        final SharedPreferences sp = a.getSharedPreferences("lang_terminal", Context.MODE_PRIVATE);
        final int[] idx = {sp.getInt("lang", 0)};
        final int[] mode = {sp.getInt("mode", MODE_LOCAL)};
        final String[] found = {""};
        final String[] customPath = {sp.getString("custom_path", "")};
        // 先声明：下面多个按钮的匿名内部类会引用它，Java 局部变量不能后置
        final Runnable[] refresh = {null};

        LinearLayout root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(a, 18), dp(a, 16), dp(a, 18), dp(a, 12));
        root.setBackground(panel(a, BG));

        TextView h = new TextView(a);
        h.setText("💻  多语言终端");
        h.setTextSize(18); h.setTextColor(TEXT);
        h.setTypeface(null, Typeface.BOLD);
        root.addView(h);
        TextView sub = new TextView(a);
        sub.setText("切换语言 → 找本机运行时 → 真跑命令 / 装库。"
                + " 不强制连 Termux，三种方式自己选。");
        sub.setTextSize(11); sub.setTextColor(FAINT);
        sub.setPadding(0, dp(a, 4), 0, dp(a, 12));
        root.addView(sub);

        // ---- 模式行 ----
        LinearLayout modeBar = row(a);
        final TextView[] modeLabel = {new TextView(a)};
        modeLabel[0].setTextSize(12.5f); modeLabel[0].setTextColor(MINT);
        modeLabel[0].setTypeface(null, Typeface.BOLD);
        modeBar.addView(modeLabel[0], new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        modeBar.addView(smallBtn2(a, "⇄ 运行方式", new View.OnClickListener() {
            @Override public void onClick(View v) {
                darkList(a, "选择运行方式", MODE_NAMES, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        mode[0] = w;
                        sp.edit().putInt("mode", w).apply();
                        refresh[0].run();
                    }
                });
            }
        }));
        root.addView(modeBar, match());

        // ---- 语言行 ----
        LinearLayout langBar = row(a);
        final TextView[] langName = {new TextView(a)};
        langName[0].setTextSize(15); langName[0].setTextColor(TEXT);
        langName[0].setTypeface(null, Typeface.BOLD);
        langBar.addView(langName[0], new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        langBar.addView(smallBtn2(a, "⇄  切换语言", new View.OnClickListener() {
            @Override public void onClick(View v) {
                CharSequence[] names = new CharSequence[LANGS.length];
                for (int i = 0; i < LANGS.length; i++) names[i] = LANGS[i].name;
                // v4.3.3：图82 的「黑字糊深底」根因是系统 AlertDialog.setItems
                // 在深色主题下用了黑色文字。改成自定义 TextView 列表，文字染 TEXT。
                darkList(a, "选择语言 / 运行时", names,
                        new DialogInterface.OnClickListener() {
                            @Override public void onClick(DialogInterface d, int w) {
                                idx[0] = w;
                                sp.edit().putInt("lang", w).apply();
                                refresh[0].run();
                            }
                        });
            }
        }));
        root.addView(langBar, match());

        final TextView[] probe = {new TextView(a)};
        probe[0].setTextSize(11); probe[0].setTextColor(WARN);
        probe[0].setPadding(0, dp(a, 8), 0, dp(a, 6));
        root.addView(probe[0]);

        // ---- 自定义路径（仅 MODE_CUSTOM 显示）----
        final EditText[] customEdit = {new EditText(a)};
        customEdit[0].setHint("粘贴解释器 / 启动脚本绝对路径，如 " + QPY);
        customEdit[0].setText(customPath[0]);
        customEdit[0].setTextColor(TEXT); customEdit[0].setHintTextColor(0xFF627A96);
        customEdit[0].setTextSize(11.5f); customEdit[0].setSingleLine(true);
        customEdit[0].setBackground(panel(a, CARD));
        customEdit[0].setPadding(dp(a, 10), dp(a, 8), dp(a, 10), dp(a, 8));
        root.addView(customEdit[0], match());

        // ---- 命令输入 ----
        final EditText[] cmd = {new EditText(a)};
        cmd[0].setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        cmd[0].setHint("输入命令，例如 echo hello / pip install flask");
        cmd[0].setTextColor(TEXT); cmd[0].setHintTextColor(0xFF627A96);
        cmd[0].setTextSize(12.5f); cmd[0].setMinLines(2); cmd[0].setMaxLines(6);
        cmd[0].setGravity(Gravity.TOP | Gravity.LEFT);
        cmd[0].setBackground(panel(a, CARD));
        cmd[0].setPadding(dp(a, 10), dp(a, 9), dp(a, 10), dp(a, 9));
        root.addView(cmd[0], match());

        // ---- 动作行 ----
        LinearLayout acts = row(a);
        final TextView[] out = {new TextView(a)};
        final Button run = smallBtn(a, "▶  运行");
        acts.addView(run, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        acts.addView(smallBtn2(a, "📋 示例", new View.OnClickListener() {
            @Override public void onClick(View v) { cmd[0].setText(LANGS[idx[0]].sample); }
        }), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        acts.addView(smallBtn2(a, "🔄 重探", new View.OnClickListener() {
            @Override public void onClick(View v) { refresh[0].run(); }
        }), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        acts.addView(smallBtn2(a, "🧹 清空", new View.OnClickListener() {
            @Override public void onClick(View v) { out[0].setText(""); }
        }), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(acts, match());

        // ---- 扩展包 / 库 ----
        TextView libTitle = new TextView(a);
        libTitle.setText("📦  扩展包 / 库（生成可执行命令，不代下载）");
        libTitle.setTextSize(12.5f); libTitle.setTextColor(TEXT);
        libTitle.setTypeface(null, Typeface.BOLD);
        libTitle.setPadding(0, dp(a, 8), 0, dp(a, 4));
        root.addView(libTitle);
        final LinearLayout[] libRow = {new LinearLayout(a)};
        libRow[0].setOrientation(LinearLayout.HORIZONTAL);
        root.addView(libRow[0], match());

        LinearLayout ext = row(a);
        ext.addView(smallBtn2(a, "⬇ 获取运行时", new View.OnClickListener() {
            @Override public void onClick(View v) { runtimeSources(a); }
        }), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        ext.addView(smallBtn2(a, "🌐 官方下载/文档", new View.OnClickListener() {
            @Override public void onClick(View v) {
                try { a.startActivity(new Intent(Intent.ACTION_VIEW,
                        Uri.parse(LANGS[idx[0]].docs))); }
                catch (Throwable t) { toast(a, "打不开浏览器"); }
            }
        }), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(ext, match());

        // v4.3.4：App 代下载 + 解压 + 交给 QPython/Termux 真跑；
        // 以及扫描公共存储里你已经解压好的运行时（对应图90）。
        LinearLayout ext2 = row(a);
        ext2.addView(smallBtn2(a, "⬇ 下载并运行", new View.OnClickListener() {
            @Override public void onClick(View v) {
                downloadAndRun(a, LANGS[idx[0]], cmd[0], out[0], run);
            }
        }), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        ext2.addView(smallBtn2(a, "🔎 扫描本机", new View.OnClickListener() {
            @Override public void onClick(View v) {
                String hit = scanPublicRuntime(LANGS[idx[0]]);
                if (hit.length() == 0) {
                    toast(a, "没在公共存储扫到 " + LANGS[idx[0]].name + " 可执行文件");
                    out[0].append("\n🔎 未扫到。可点「⬇ 获取运行时」下载，"
                            + "或切「自己下载 / 指定路径」手动填。\n$ _");
                } else {
                    customEdit[0].setText(hit);
                    customPath[0] = hit;
                    sp.edit().putString("custom_path", hit).apply();
                    out[0].append("\n🔎 扫到：\n  " + hit
                            + "\n⚠️ 公共存储(/storage/emulated/0) 是 noexec 挂载，"
                            + "App 不能直接执行这里的 ELF。请点「⬇ 下载并运行」把脚本"
                            + "交给 QPython / Termux，或把运行时移到对应 App 的私有目录。\n$ _");
                    toast(a, "已填入路径，注意公共存储不可直接执行");
                }
            }
        }), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        ext2.addView(smallBtn2(a, "📥 装包命令", new View.OnClickListener() {
            @Override public void onClick(View v) {
                // 只写「用户原文」，绝不写改写后的绝对路径命令
                cmd[0].setText(LANGS[idx[0]].pkg + "<包名>");
                toast(a, "改成你要的包名再运行");
            }
        }), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(ext2, match());

        // ---- 输出（终端观感：等宽、深黑、提示符）----
        out[0].setText("$ _");
        out[0].setTextSize(12); out[0].setTextColor(0xFFC8E6DC);
        out[0].setTypeface(Typeface.MONOSPACE);
        GradientDrawable og = new GradientDrawable();
        og.setColor(0xFF050A10); og.setCornerRadius(dp(a, 12));
        og.setStroke(dp(a, 1), 0x335EE6C4);
        out[0].setBackground(og);
        out[0].setPadding(dp(a, 12), dp(a, 10), dp(a, 12), dp(a, 10));
        ScrollView outSv = new ScrollView(a);
        outSv.addView(out[0]);
        outSv.setFillViewport(true);
        // v4.3.4：图87/90 输出区被压成两三行，日志一多就被裁。
        // 给 260dp 最小高度 + 更高权重；弹窗整体撑满屏，内容可滚。
        outSv.setMinimumHeight(dp(a, 260));
        LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 2.2f);
        olp.topMargin = dp(a, 8);
        root.addView(outSv, olp);

        TextView note = new TextView(a);
        note.setText("⚠️ 内置且真跑：Shell（/system/bin/sh）、JavaScript（系统 WebView 引擎，"
                + "不是 Node，无 npm/fs）。纯 Java APK 不能内置 CPython / JVM / Go / Clang "
                + "（几百 MB 原生 ELF + 标准库，Android 10 起私有目录禁止执行二进制）；"
                + "公共存储是 noexec，图90 那种目录也不能直接跑。所以「⬇ 下载并运行」"
                + "由 App 代下载 + 解压 + 写脚本，再交给 QPython / Termux 执行。"
                + "报错原样回显，不假装成功。识别 ≠ 执行。");
        note.setTextSize(10.5f); note.setTextColor(FAINT);
        note.setPadding(0, dp(a, 8), 0, 0);
        root.addView(note);

        // ---- 逻辑 ----
        refresh[0] = new Runnable() {
            @Override public void run() {
                final Lang L = LANGS[idx[0]];
                modeLabel[0].setText("方式：" + MODE_NAMES[mode[0]]);
                langName[0].setText("当前：" + L.name + "   （" + (idx[0] + 1) + "/" + LANGS.length + "）");
                customEdit[0].setVisibility(mode[0] == MODE_CUSTOM ? View.VISIBLE : View.GONE);
                customPath[0] = customEdit[0].getText().toString().trim();
                sp.edit().putString("custom_path", customPath[0]).apply();
                probe[0].setText("⏳ 正在探测本机 " + L.name + " 运行时 …");
                rebuildLibs(a, libRow[0], L, idx[0], cmd[0], found[0]);
                new Thread(new Runnable() {
                    @Override public void run() {
                        final String r = (mode[0] == MODE_CUSTOM && customPath[0].length() > 0)
                                ? customPath[0] : probeCmd(L.candidates);
                        a.runOnUiThread(new Runnable() {
                            @Override public void run() {
                                found[0] = r;
                                if (mode[0] == MODE_TERMUX) {
                                    probe[0].setText("ℹ️ 已选「连接 Termux」：命令会交给 Termux 终端执行，"
                                            + "输出请到 Termux 里看（装了才有效）");
                                    probe[0].setTextColor(MINT);
                                } else if (r.length() > 0 && r.startsWith("/")
                                        && !new File(r).isFile()) {
                                    probe[0].setText("⚠️ 这个路径不是可执行文件（是目录或不存在）："
                                            + r + "\n公共存储是 noexec，不能当解释器跑；"
                                            + "点「🔎 扫描本机」找 bin/ 下的真 ELF，或用「⬇ 下载并运行」交给 QPython");
                                    probe[0].setTextColor(ERR);
                                } else if (r.length() > 0) {
                                    probe[0].setText("✓ 找到运行时：" + r + "  → 运行/装库会用它");
                                    probe[0].setTextColor(MINT);
                                } else {
                                    probe[0].setText("✗ 本机没探到 " + L.name
                                            + "：点「⬇ 获取运行时」装一个，或切「自己下载 / 指定路径」填路径，不假装能跑");
                                    probe[0].setTextColor(ERR);
                                }
                                rebuildLibs(a, libRow[0], LANGS[idx[0]], idx[0], cmd[0], r);
                            }
                        });
                    }
                }).start();
            }
        };

        run.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                final String raw = cmd[0].getText().toString().trim();
                if (raw.length() == 0) { toast(a, "先输入命令"); return; }
                customPath[0] = customEdit[0].getText().toString().trim();
                sp.edit().putString("custom_path", customPath[0]).apply();
                final Lang L = LANGS[idx[0]];

                if (mode[0] == MODE_TERMUX) {
                    appendHist(sp, raw);
                    String termux = runTermux(a, raw);
                    out[0].setText("$ " + raw + "\n" + termux);
                    return;
                }

                // v4.3.4：JavaScript 是 App 真内置的引擎，不需要任何外部运行时
                if (L.name.startsWith("JavaScript")) {
                    appendHist(sp, raw);
                    evalJs(a, raw, out[0], run);
                    return;
                }
                final String real = resolve(raw, L, found[0], customPath[0], mode[0]);
                appendHist(sp, raw);
                run.setEnabled(false); run.setText("⏳ 运行中…");
                out[0].setText("$ " + raw
                        + (real.equals(raw) ? "" : "\n↳ 实际执行：" + real) + "\n");
                new Thread(new Runnable() {
                    @Override public void run() {
                        final String r = exec(real);
                        a.runOnUiThread(new Runnable() {
                            @Override public void run() {
                                out[0].append(r + "\n$ _");
                                run.setEnabled(true); run.setText("▶  运行");
                            }
                        });
                    }
                }).start();
            }
        });

        refresh[0].run();

        // ---- 弹窗 ----
        AlertDialog.Builder b = new AlertDialog.Builder(a);
        b.setView(root);
        b.setPositiveButton("复制输出", new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int w) {
                try {
                    android.content.ClipboardManager cm = (android.content.ClipboardManager)
                            a.getSystemService(Context.CLIPBOARD_SERVICE);
                    cm.setPrimaryClip(android.content.ClipData.newPlainText("terminal", out[0].getText()));
                    toast(a, "输出已复制");
                } catch (Throwable ignored) {}
            }
        });
        b.setNeutralButton("历史", new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int w) { showHist(a, sp, cmd[0]); }
        });
        b.setNegativeButton("关闭", null);
        final AlertDialog dlg = b.show();
        if (dlg.getWindow() != null) {
            dlg.getWindow().setBackgroundDrawable(new ColorDrawable(BG));
            dlg.getWindow().setLayout(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT);
        }
        styleBtns(dlg);
    }

    // ================================================================ 解析 / 执行

    /**
     * 把用户输入的命令改写成「本机真能执行」的形式。
     * 图86 的 QPython 例子：pip install django → qpython.sh qppyi.py install django。
     */
    private static String resolve(String raw, Lang L, String found,
                                  String custom, int mode) {
        // v4.3.4 真 bug 修复：图87 出现
        //   "/system/bin/sh" "/system/bin/sh" pkg install tmux
        // 根因是命令框里存了「上一次改写后的命令」，再运行时又被包一层，
        // 嵌套引号 → sh 语法错误。现在命令框永远只存用户原文，且改写前
        // 先剥掉任何已有的 "绝对路径" 前缀，保证幂等。
        raw = stripWrapper(raw);
        String p = (mode == MODE_CUSTOM && custom.length() > 0) ? custom : found;
        if (p.length() > 0 && !new File(p).isFile() && p.startsWith("/")) {
            // 图90：用户填的是**目录**而不是可执行文件，原样执行只会
            // 报 "can't execute: Is a directory"。这里直接返回可解释的错误。
            return "echo '运行时路径不是可执行文件（是目录或不存在）：" + p + "' ; "
                 + "echo '请指向 bin/ 下的 python3 / node / qpython.sh，或点 🔎 扫描本机' ; exit 127";
        }
        if (p.length() == 0) return raw;                 // 没运行时：原样执行，错误如实回显
        boolean qpython = p.contains("qpython.sh");
        // 装包命令（pip / npm / go get / gem / composer / cargo / pkg）→ 按运行时包装
        String[] pm = {"pip install ", "npm install ", "go get ", "gem install ",
                       "composer require ", "cargo add ", "pkg install "};
        for (String pre : pm) {
            if (raw.startsWith(pre)) {
                String arg = raw.substring(pre.length()).trim();
                if (qpython && pre.equals("pip install "))
                    return "\"" + p + "\" \"" + QPY_PIP + "\" install " + arg;
                if (L.name.equals("Python") && !qpython)
                    return "\"" + p + "\" -m pip install " + arg;
                return "\"" + p + "\" " + raw;
            }
        }
        // 语言本体命令：python3 -c "..." → /abs/python3 -c "..."
        String first = raw.split("\\s+")[0];
        for (String cand : L.candidates) {
            String tail = cand.contains("/") ? cand.substring(cand.lastIndexOf('/') + 1) : cand;
            if (first.equals(tail)) return "\"" + p + "\"" + raw.substring(first.length());
        }
        return raw;
    }

    /** 剥掉已有的 "\"\"/abs/path\"\" " 前缀，让 resolve 可以重复调用。 */
    private static String stripWrapper(String s) {
        String x = s.trim();
        // 反复剥离，直到不再是 "路径" 开头
        for (int i = 0; i < 4 && x.startsWith("\"") && x.length() > 2; i++) {
            int q = x.indexOf('"', 1);
            if (q < 0) break;
            String inside = x.substring(1, q);
            if (!inside.startsWith("/")) break;
            x = x.substring(q + 1).trim();
            // 若剥完又跟了一个 "路径"（图87 的双前缀），继续下一轮
        }
        return x;
    }

    /** 真跑 sh -c；15 秒超时 destroy，绝不卡死。 */
    private static String exec(String cmd) {
        Process p = null;
        try {
            p = new ProcessBuilder("/system/bin/sh", "-c", cmd)
                    .redirectErrorStream(true).start();
            final Process fp = p;
            Thread watchdog = new Thread(new Runnable() {
                @Override public void run() {
                    try { Thread.sleep(15000); fp.destroy(); } catch (Throwable ignored) {}
                }
            });
            watchdog.setDaemon(true); watchdog.start();
            BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()));
            StringBuilder sb = new StringBuilder();
            String line; int n = 0;
            while ((line = r.readLine()) != null && n++ < 400) sb.append(line).append('\n');
            try { p.waitFor(); } catch (InterruptedException ignored) {}
            String s = sb.toString().trim();
            return s.length() > 0 ? s : "(无输出 · 退出码 " + p.exitValue() + ")";
        } catch (Throwable t) {
            return "执行失败：" + t.getClass().getSimpleName() + " " + t.getMessage();
        } finally {
            if (p != null) try { p.destroy(); } catch (Throwable ignored) {}
        }
    }

    /** 依次试候选名（PATH）与绝对路径，返回第一个存在的。 */
    private static String probeCmd(String[] candidates) {
        for (String x : candidates) {
            if (x.startsWith("/")) {
                if (new File(x).exists()) return x;
            } else {
                String out = exec("command -v " + x + " 2>/dev/null");
                if (out.startsWith("/")) return out.trim();
            }
        }
        return "";
    }

    /**
     * 可选的 Termux 通道：官方 RUN_COMMAND Intent。默认不启用，用户主动切到
     * 这个模式才用。输出在 Termux 自己的终端里，本页如实说明拿不到回显。
     */
    private static String runTermux(Activity a, String cmd) {
        try {
            Intent i = new Intent("com.termux.RUN_COMMAND");
            i.setClassName("com.termux", "com.termux.app.RunCommandService");
            i.putExtra("com.termux.RUN_COMMAND_PATH", "/data/data/com.termux/files/usr/bin/sh");
            i.putExtra("com.termux.RUN_COMMAND_ARGUMENTS", new String[]{"-c", cmd});
            i.putExtra("com.termux.RUN_COMMAND_WORKDIR", "/data/data/com.termux/files/home");
            i.putExtra("com.termux.RUN_COMMAND_BACKGROUND", false);
            a.startService(i);
            return "已交给 Termux 执行。\n⚠️ 输出显示在 Termux 终端里，本页拿不到回显。"
                    + "\n没装 Termux / 没给 RUN_COMMAND 权限时会失败，请切回「探查本地」。";
        } catch (Throwable t) {
            return "连接 Termux 失败：" + t.getClass().getSimpleName() + " " + t.getMessage()
                    + "\n请切回「探查本地」或「自己下载 / 指定路径」。";
        }
    }

    // ================================================================ 小组件

    /** 深色自定义列表：修图82「黑字糊深底」，文字统一染 TEXT。 */
    private static void darkList(Activity a, String title, final CharSequence[] names,
                                 final DialogInterface.OnClickListener onPick) {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(a, 18), dp(a, 16), dp(a, 18), dp(a, 10));
        box.setBackground(panel(a, BG));
        TextView t = new TextView(a);
        t.setText(title); t.setTextSize(16); t.setTextColor(TEXT);
        t.setTypeface(null, Typeface.BOLD);
        t.setPadding(0, 0, 0, dp(a, 10));
        box.addView(t);
        final AlertDialog[] holder = {null};
        for (int i = 0; i < names.length; i++) {
            final int w = i;
            TextView it = new TextView(a);
            it.setText("   " + names[i]);
            it.setTextSize(14.5f); it.setTextColor(TEXT);
            it.setPadding(dp(a, 12), dp(a, 13), dp(a, 12), dp(a, 13));
            GradientDrawable g = new GradientDrawable();
            g.setColor(0xFF1B2C42); g.setCornerRadius(dp(a, 12));
            g.setStroke(dp(a, 1), 0x225EE6C4);
            it.setBackground(g);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = dp(a, 6);
            it.setLayoutParams(lp);
            it.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (onPick != null) onPick.onClick(null, w);
                    if (holder[0] != null) holder[0].dismiss();
                }
            });
            box.addView(it);
        }
        ScrollView sv = new ScrollView(a);
        sv.addView(box);
        AlertDialog.Builder b = new AlertDialog.Builder(a);
        b.setView(sv);
        b.setNegativeButton("关闭", null);
        AlertDialog dlg = b.show();
        holder[0] = dlg;
        if (dlg.getWindow() != null) dlg.getWindow().setBackgroundDrawable(new ColorDrawable(BG));
        styleBtns(dlg);
    }

    /** 「⬇ 获取运行时」：用户自己下载哪个语言，App 不代下载任何二进制。 */
    private static void runtimeSources(final Activity a) {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(a, 18), dp(a, 16), dp(a, 18), dp(a, 10));
        box.setBackground(panel(a, BG));
        TextView t = new TextView(a);
        t.setText("⬇  自己下载运行时"); t.setTextSize(16);
        t.setTextColor(TEXT); t.setTypeface(null, Typeface.BOLD);
        box.addView(t);
        TextView tip = new TextView(a);
        tip.setText("选一个装到手机上，回来点「🔄 重探」；或切到「自己下载 / 指定路径」"
                + "粘贴它的绝对路径。App 不代下载、不内置、不提权。");
        tip.setTextSize(11.5f); tip.setTextColor(FAINT);
        tip.setPadding(0, dp(a, 6), 0, dp(a, 10));
        box.addView(tip);
        final AlertDialog[] holder = {null};
        for (final String[] src : RUNTIME_SOURCES) {
            TextView it = new TextView(a);
            it.setText("   " + src[0] + "\n   " + src[1]);
            it.setTextSize(12.5f); it.setTextColor(MINT);
            it.setPadding(dp(a, 12), dp(a, 11), dp(a, 12), dp(a, 11));
            GradientDrawable g = new GradientDrawable();
            g.setColor(0xFF1B2C42); g.setCornerRadius(dp(a, 12));
            it.setBackground(g);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = dp(a, 6);
            it.setLayoutParams(lp);
            it.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    try { a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(src[1]))); }
                    catch (Throwable ignored) { toast(a, "打不开浏览器"); }
                }
            });
            box.addView(it);
        }
        ScrollView sv = new ScrollView(a);
        sv.addView(box);
        AlertDialog.Builder b = new AlertDialog.Builder(a);
        b.setView(sv);
        b.setNegativeButton("关闭", null);
        holder[0] = b.show();
        if (holder[0].getWindow() != null)
            holder[0].getWindow().setBackgroundDrawable(new ColorDrawable(BG));
        styleBtns(holder[0]);
    }

    private static GradientDrawable panel(Context c, int color) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color); g.setCornerRadius(dp(c, 18));
        g.setStroke(dp(c, 1), 0x335EE6C4);
        return g;
    }
    private static LinearLayout row(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        l.setPadding(0, dp(c, 6), 0, dp(c, 6));
        return l;
    }
    private static LinearLayout.LayoutParams match() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
    }
    private static Button smallBtn(Context c, String s) {
        Button b = new Button(c);
        b.setText(s); b.setTextSize(12.5f); b.setAllCaps(false);
        b.setTextColor(0xFF06231D); b.setBackground(btnBg(c, true));
        return b;
    }
    private static Button smallBtn2(Context c, String s, View.OnClickListener l) {
        Button b = new Button(c);
        b.setText(s); b.setTextSize(11.5f); b.setAllCaps(false);
        b.setTextColor(TEXT); b.setBackground(btnBg(c, false));
        b.setPadding(dp(c, 4), 0, dp(c, 4), 0);
        if (l != null) b.setOnClickListener(l);
        return b;
    }
    private static GradientDrawable btnBg(Context c, boolean primary) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(primary ? MINT : CARD);
        g.setCornerRadius(dp(c, 11));
        if (!primary) g.setStroke(dp(c, 1), 0x335EE6C4);
        return g;
    }

    private static void rebuildLibs(Context c, LinearLayout row, final Lang L,
                                     final int idx, final EditText cmd, final String found) {
        row.removeAllViews();
        for (String lib : LIBS[idx]) {
            final String lb = lib;
            TextView t = new TextView(c);
            t.setText(lib);
            t.setTextSize(11); t.setTextColor(MINT);
            t.setPadding(dp(c, 9), dp(c, 6), dp(c, 9), dp(c, 6));
            GradientDrawable g = new GradientDrawable();
            g.setColor(0xFF1C3040); g.setCornerRadius(dp(c, 9));
            g.setStroke(dp(c, 1), 0x335EE6C4);
            t.setBackground(g);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMargins(0, 0, dp(c, 6), 0);
            t.setLayoutParams(lp);
            t.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    // 只回填用户原文；改写统一在「运行」时做，保证幂等
                    cmd.setText(L.pkg + lb);
                    toast(c, "已填入包名，点运行即可");
                }
            });
            row.addView(t);
        }
    }

    private static void appendHist(SharedPreferences sp, String cmd) {
        List<String> l = hist(sp);
        l.remove(cmd); l.add(0, cmd);
        while (l.size() > 20) l.remove(l.size() - 1);
        sp.edit().putString("hist", join(l, "\u0001")).apply();
    }
    private static List<String> hist(SharedPreferences sp) {
        List<String> l = new ArrayList<String>();
        String s = sp.getString("hist", "");
        if (s.length() > 0) for (String x : s.split("\u0001")) if (x.length() > 0) l.add(x);
        return l;
    }
    private static String join(List<String> l, String sep) {
        StringBuilder sb = new StringBuilder();
        for (String x : l) { if (sb.length() > 0) sb.append(sep); sb.append(x); }
        return sb.toString();
    }
    private static void showHist(final Context c, SharedPreferences sp, final EditText cmd) {
        final List<String> l = hist(sp);
        if (l.isEmpty()) { toast(c, "还没有运行记录"); return; }
        CharSequence[] arr = l.toArray(new CharSequence[l.size()]);
        final AlertDialog[] holder = {null};
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(c, 18), dp(c, 16), dp(c, 18), dp(c, 10));
        box.setBackground(panel(c, BG));
        TextView t = new TextView(c);
        t.setText("最近 20 条命令"); t.setTextSize(16);
        t.setTextColor(TEXT); t.setTypeface(null, Typeface.BOLD);
        box.addView(t);
        for (int i = 0; i < l.size(); i++) {
            final String x = l.get(i);
            TextView it = new TextView(c);
            it.setText("   " + x); it.setTextSize(12.5f); it.setTextColor(TEXT);
            it.setPadding(dp(c, 12), dp(c, 11), dp(c, 12), dp(c, 11));
            GradientDrawable g = new GradientDrawable();
            g.setColor(0xFF1B2C42); g.setCornerRadius(dp(c, 12));
            it.setBackground(g);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = dp(c, 6);
            it.setLayoutParams(lp);
            it.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    cmd.setText(x);
                    if (holder[0] != null) holder[0].dismiss();
                }
            });
            box.addView(it);
        }
        ScrollView sv = new ScrollView(c);
        sv.addView(box);
        AlertDialog.Builder b = new AlertDialog.Builder(c);
        b.setView(sv);
        b.setNegativeButton("关闭", null);
        AlertDialog dlg = b.show();
        holder[0] = dlg;
        if (dlg.getWindow() != null) dlg.getWindow().setBackgroundDrawable(new ColorDrawable(BG));
        styleBtns(dlg);
    }
    private static void styleBtns(final AlertDialog dlg) {
        if (dlg == null || dlg.getWindow() == null) return;
        dlg.getWindow().getDecorView().post(new Runnable() {
            @Override public void run() {
                int[] ids = {DialogInterface.BUTTON_POSITIVE,
                             DialogInterface.BUTTON_NEUTRAL,
                             DialogInterface.BUTTON_NEGATIVE};
                for (int i : ids) {
                    Button b = dlg.getButton(i);
                    if (b != null) { b.setTextColor(MINT); b.setAllCaps(false); b.setTextSize(12.5f); }
                }
            }
        });
    }

    // ================================================================ v4.3.4 新增

    /**
     * 【真内置 · JavaScript】用 Android 系统自带 WebView 的 JS 引擎执行代码。
     * 零依赖、不联网、不需要 Node；但它是纯 ECMAScript，没有 npm / fs / require。
     * 捕获 console.log 和返回值，回显到终端；8 秒超时兜底。
     */
    private static void evalJs(final Activity a, final String code,
                               final TextView out, final Button run) {
        final boolean[] done = {false};
        final Handler h = new Handler(Looper.getMainLooper());
        run.setEnabled(false); run.setText("⏳ 运行中…");
        out.setText("$ " + code + "\n");
        WebView wv = null;
        try {
            final WebView v = new WebView(a);
            wv = v;
            v.getSettings().setJavaScriptEnabled(true);
            v.setVisibility(View.INVISIBLE);
            ((ViewGroup) a.getWindow().getDecorView()).addView(v,
                    new ViewGroup.LayoutParams(1, 1));
            final String js = "(function(){var __l=[];var __o=console.log;"
                    + "console.log=function(){__l.push(Array.prototype.slice.call(arguments).join(' '));};"
                    + "try{var __v=(function(){\n" + code + "\n})();"
                    + "if(__v!==undefined)__l.push(String(__v));"
                    + "return __l.length?__l.join('\\n'):'(无输出)';"
                    + "}catch(e){return 'JS ERROR: '+(e&&e.message?e.message:e);}"
                    + "finally{console.log=__o;}})()";
            final WebView fv = v;
            v.loadDataWithBaseURL(null, "<html><body></body></html>",
                    "text/html", "utf-8", null);
            v.post(new Runnable() {
                @Override public void run() {
                    try {
                        fv.evaluateJavascript(js, new ValueCallback<String>() {
                            @Override public void onReceiveValue(String value) {
                                if (done[0]) return;
                                done[0] = true;
                                out.append(unescapeJs(value) + "\n$ _");
                                run.setEnabled(true); run.setText("▶  运行");
                                cleanupJs(a, fv);
                            }
                        });
                    } catch (Throwable t) {
                        if (!done[0]) {
                            done[0] = true;
                            out.append("JS 引擎启动失败：" + t.getMessage() + "\n$ _");
                            run.setEnabled(true); run.setText("▶  运行");
                            cleanupJs(a, fv);
                        }
                    }
                }
            });
            h.postDelayed(new Runnable() {
                @Override public void run() {
                    if (done[0]) return;
                    done[0] = true;
                    out.append("⏱ JS 执行超时（8 秒）\n$ _");
                    run.setEnabled(true); run.setText("▶  运行");
                    cleanupJs(a, fv);
                }
            }, 8000L);
        } catch (Throwable t) {
            done[0] = true;
            out.append("WebView 不可用：" + t.getMessage() + "\n$ _");
            run.setEnabled(true); run.setText("▶  运行");
            if (wv != null) cleanupJs(a, wv);
        }
    }
    private static void cleanupJs(Activity a, WebView v) {
        try { ((ViewGroup) a.getWindow().getDecorView()).removeView(v); }
        catch (Throwable ignored) {}
        try { v.destroy(); } catch (Throwable ignored) {}
    }
    private static String unescapeJs(String v) {
        if (v == null || v.equals("null")) return "null";
        String s = v;
        if (s.length() >= 2 && s.startsWith("\"") && s.endsWith("\""))
            s = s.substring(1, s.length() - 1);
        return s.replace("\\n", "\n").replace("\\\"", "\"")
                .replace("\\\\", "\\").replace("\\t", "\t");
    }

    /** 「⬇ 下载并运行」入口：输入 URL，或直接用当前命令生成脚本。 */
    private static void downloadAndRun(final Activity a, final Lang L,
                                       final EditText cmd, final TextView out,
                                       final Button run) {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(a, 18), dp(a, 16), dp(a, 18), dp(a, 10));
        box.setBackground(panel(a, BG));
        TextView t = new TextView(a);
        t.setText("⬇  代下载并运行"); t.setTextSize(16);
        t.setTextColor(TEXT); t.setTypeface(null, Typeface.BOLD);
        box.addView(t);
        TextView tip = new TextView(a);
        tip.setText("App 真下载到你手机、真解压，然后按文件类型运行：\n"
                + "  · .sh  → 本 App 直接用 /system/bin/sh 跑\n"
                + "  · .js  → 本 App 内置 JS 引擎跑\n"
                + "  · .py 等 → 写好脚本，拉起应用选择器交给 QPython / Termux\n\n"
                + "不内置、不伪造任何语言二进制；公共存储 noexec 的限制仍在。");
        tip.setTextSize(11.5f); tip.setTextColor(FAINT);
        tip.setPadding(0, dp(a, 6), 0, dp(a, 10));
        box.addView(tip);
        final EditText url = new EditText(a);
        url.setHint("粘贴 zip / 脚本 URL（可留空，直接用左边命令框的代码）");
        url.setTextColor(TEXT); url.setHintTextColor(0xFF627A96);
        url.setTextSize(12); url.setSingleLine(true);
        url.setBackground(panel(a, CARD));
        url.setPadding(dp(a, 10), dp(a, 9), dp(a, 10), dp(a, 9));
        box.addView(url, match());

        final AlertDialog[] holder = {null};
        LinearLayout btns = row(a);
        Button go = smallBtn(a, "⬇ 下载并运行");
        btns.addView(go, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        btns.addView(smallBtn2(a, "仅生成脚本并运行", new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (holder[0] != null) holder[0].dismiss();
                runScript(a, L, stripWrapper(cmd.getText().toString()), out, run);
            }
        }), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        box.addView(btns, match());

        go.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                String u = url.getText().toString().trim();
                if (u.length() == 0) {
                    toast(a, "留空就点「仅生成脚本并运行」"); return;
                }
                if (holder[0] != null) holder[0].dismiss();
                fetchAndRun(a, L, u, stripWrapper(cmd.getText().toString()), out, run);
            }
        });
        ScrollView sv = new ScrollView(a); sv.addView(box);
        AlertDialog.Builder b = new AlertDialog.Builder(a);
        b.setView(sv); b.setNegativeButton("关闭", null);
        holder[0] = b.show();
        if (holder[0].getWindow() != null)
            holder[0].getWindow().setBackgroundDrawable(new ColorDrawable(BG));
        styleBtns(holder[0]);
    }

    /** 真下载（子线程，带进度、60MB 上限、超时），完成后交给 runScript。 */
    private static void fetchAndRun(final Activity a, final Lang L,
                                    final String urlStr, final String script,
                                    final TextView out, final Button run) {
        out.setText("⬇ 正在下载：\n  " + urlStr + "\n");
        new Thread(new Runnable() {
            @Override public void run() {
                HttpURLConnection c = null;
                try {
                    URL u = new URL(urlStr);
                    c = (HttpURLConnection) u.openConnection();
                    c.setConnectTimeout(15000); c.setReadTimeout(30000);
                    c.setInstanceFollowRedirects(true);
                    c.setRequestProperty("User-Agent", "UnifiedLauncher-Terminal");
                    int code = c.getResponseCode();
                    if (code < 200 || code >= 300) throw new Exception("HTTP " + code);
                    File dir = new File(a.getExternalFilesDir("runtime"), "download");
                    if (!dir.exists()) dir.mkdirs();
                    String fn = urlStr.substring(urlStr.lastIndexOf('/') + 1);
                    if (fn.length() < 1 || fn.length() > 80) fn = "package.zip";
                    fn = fn.replaceAll("[^A-Za-z0-9._-]", "_");
                    final File dst = new File(dir, fn);
                    InputStream in = new BufferedInputStream(c.getInputStream());
                    FileOutputStream fo = new FileOutputStream(dst);
                    byte[] buf = new byte[16384]; long total = 0; int n;
                    while ((n = in.read(buf)) > 0) {
                        fo.write(buf, 0, n); total += n;
                        if (total > 60L * 1048576L) throw new Exception("超过 60MB 上限");
                        final long cur = total;
                        a.runOnUiThread(new Runnable() {
                            @Override public void run() {
                                out.append("  … 已下载 " + (cur / 1024) + " KB\n");
                            }
                        });
                    }
                    fo.close(); in.close();
                    int unz = 0;
                    if (fn.endsWith(".zip")) {
                        File ex = new File(dir, fn + ".out");
                        if (!ex.exists()) ex.mkdirs();
                        unz = unzip(dst, ex);
                    }
                    final int files = unz;
                    final File saved = dst;
                    a.runOnUiThread(new Runnable() {
                        @Override public void run() {
                            out.append("✓ 已保存到 " + saved.getAbsolutePath()
                                    + (files > 0 ? "\n✓ 解压出 " + files + " 个文件" : "")
                                    + "\n");
                            if (saved.getName().endsWith(".sh")) {
                                out.append("$ sh " + saved.getAbsolutePath() + "\n");
                                out.append(exec("/system/bin/sh \"" + saved.getAbsolutePath() + "\"")
                                        + "\n$ _");
                            } else if (saved.getName().endsWith(".js")) {
                                out.append("↳ 交给内置 JS 引擎\n");
                                evalJs(a, script, out, run);
                            } else {
                                runScript(a, L, script, out, run);
                            }
                        }
                    });
                } catch (final Throwable t) {
                    a.runOnUiThread(new Runnable() {
                        @Override public void run() {
                            out.append("✗ 下载失败：" + t.getClass().getSimpleName()
                                    + " " + t.getMessage()
                                    + "\n请检查 URL / 网络；也可点「仅生成脚本并运行」。\n$ _");
                        }
                    });
                } finally {
                    if (c != null) try { c.disconnect(); } catch (Throwable ignored) {}
                }
            }
        }, "term-download").start();
    }

    private static int unzip(File zip, File dir) {
        int n = 0;
        ZipInputStream z = null;
        try {
            z = new ZipInputStream(new BufferedInputStream(
                    new java.io.FileInputStream(zip)));
            ZipEntry e; byte[] buf = new byte[16384];
            while ((e = z.getNextEntry()) != null && n < 500) {
                String name = e.getName().replace("..", "_");
                File f = new File(dir, name);
                if (e.isDirectory()) { f.mkdirs(); z.closeEntry(); continue; }
                if (f.getParentFile() != null) f.getParentFile().mkdirs();
                FileOutputStream o = new FileOutputStream(f);
                int k;
                while ((k = z.read(buf)) > 0) o.write(buf, 0, k);
                o.close(); z.closeEntry(); n++;
            }
        } catch (Throwable ignored) {
        } finally {
            if (z != null) try { z.close(); } catch (Throwable ignored) {}
        }
        return n;
    }

    /** 写脚本 → 按类型真跑 / 交给能跑的 App（ACTION_SEND 文本，无 file:// 权限坑）。 */
    private static void runScript(final Activity a, Lang L, String code,
                                  final TextView out, final Button run) {
        if (code.length() == 0) { toast(a, "命令框是空的"); return; }
        boolean js = L.name.startsWith("JavaScript") || code.startsWith("//js");
        String ext = js ? ".js" : (L.name.equals("Shell") ? ".sh" : ".py");
        String mime = js ? "text/javascript"
                : (ext.equals(".sh") ? "text/x-sh" : "text/x-python");
        // .sh 由本 App 真跑
        if (ext.equals(".sh")) {
            out.append("\n↳ 本 App /system/bin/sh 直接执行\n$ " + code + "\n");
            out.append(exec(code) + "\n$ _");
            return;
        }
        if (js) {
            out.append("\n↳ 本 App 内置 JS 引擎执行\n");
            evalJs(a, code, out, run);
            return;
        }
        // 其它语言：把脚本写成文件 + 用 chooser 交给 QPython / Termux
        try {
            File dir = new File(a.getExternalFilesDir("runtime"), "scripts");
            if (!dir.exists()) dir.mkdirs();
            File f = new File(dir, "script" + ext);
            FileOutputStream o = new FileOutputStream(f);
            o.write(code.getBytes("UTF-8")); o.close();
            Intent send = new Intent(Intent.ACTION_SEND);
            send.setType(mime);
            send.putExtra(Intent.EXTRA_TEXT, code);
            send.putExtra(Intent.EXTRA_SUBJECT, "script" + ext);
            Intent chooser = Intent.createChooser(send, "选一个能跑 " + L.name + " 的 App（QPython / Termux）");
            chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            a.startActivity(chooser);
            out.append("\n✓ 脚本已写到 " + f.getAbsolutePath()
                    + "\n↳ 已拉起应用选择器：请选 QPython 终端 / Termux 打开执行。"
                    + "\n   App 本身不能执行公共存储的 ELF（noexec），这不是失败，是平台限制。\n$ _");
        } catch (Throwable t) {
            out.append("\n✗ 生成脚本失败：" + t.getMessage() + "\n$ _");
        }
    }

    /** 扫公共存储里用户已解压的运行时（对应图90 的 Python3.15 目录）。只扫 3 层。 */
    private static String scanPublicRuntime(Lang L) {
        try {
            File base = Environment.getExternalStorageDirectory();
            if (base == null || !base.isDirectory()) return "";
            String[] keys = L.name.toLowerCase().contains("python")
                    ? new String[]{"python", "qpython", "python3"}
                    : new String[]{L.name.toLowerCase().replace(".js", ""),
                                   "node", "go", "ruby", "php", "clang", "gcc", "java"};
            for (File d1 : safeList(base)) {
                if (!d1.isDirectory()) continue;
                for (File d2 : safeList(d1)) {
                    if (d2.isFile() && matchRuntime(d2, keys)) return d2.getAbsolutePath();
                    if (!d2.isDirectory()) continue;
                    for (File d3 : safeList(d2)) {
                        if (d3.isFile() && matchRuntime(d3, keys)) return d3.getAbsolutePath();
                        if (d3.isDirectory()) {
                            for (File d4 : safeList(d3))
                                if (d4.isFile() && matchRuntime(d4, keys))
                                    return d4.getAbsolutePath();
                        }
                    }
                }
            }
        } catch (Throwable ignored) {}
        return "";
    }
    private static File[] safeList(File d) {
        File[] r = d.listFiles();
        return r == null ? new File[0] : r;
    }
    private static boolean matchRuntime(File f, String[] keys) {
        String n = f.getName().toLowerCase();
        if (n.endsWith(".so") || n.endsWith(".py") || n.endsWith(".zip")
                || n.endsWith(".txt") || n.endsWith(".md")) return false;
        for (String k : keys)
            if (n.contains(k) && (n.equals(k) || n.startsWith(k) || n.endsWith(k)
                    || n.contains(k + "3") || n.contains(k + "-"))) return true;
        return false;
    }

    private static void toast(Context c, String s) {
        try { Toast.makeText(c, s, Toast.LENGTH_SHORT).show(); } catch (Throwable ignored) {}
    }
}
