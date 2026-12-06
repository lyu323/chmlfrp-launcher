package net.lyu323.chmlfrp;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Typeface;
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

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.List;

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
        cmd[0].setTextSize(12.5f); cmd[0].setMinLines(2); cmd[0].setMaxLines(4);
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
        ext.addView(smallBtn2(a, "📥 装包命令", new View.OnClickListener() {
            @Override public void onClick(View v) {
                cmd[0].setText(LANGS[idx[0]].pkg + "<包名>");
                toast(a, "改成你要的包名再运行");
            }
        }), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(ext, match());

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
        LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        olp.topMargin = dp(a, 8);
        root.addView(outSv, olp);

        TextView note = new TextView(a);
        note.setText("⚠️ 纯 Java APK 不能内置 CPython / Node / JVM / Go / C 工具链，"
                + "不代下载闭源运行时、不提权。Shell 一定真跑；其它语言靠本机已装"
                + "（QPython / Termux / AIDE）或你填的路径。跨 App 私有目录可能无权执行，"
                + "报错会原样回显，不假装成功。识别 ≠ 执行。");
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

                final String real = resolve(raw, L, found[0], customPath[0], mode[0]);
                appendHist(sp, raw);
                run.setEnabled(false); run.setText("⏳ 运行中…");
                out[0].setText("$ " + raw
                        + (real.equals(raw) ? "" : "\n↳ " + real) + "\n");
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
        String p = (mode == MODE_CUSTOM && custom.length() > 0) ? custom : found;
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
        if (mode == MODE_CUSTOM) return "\"" + p + "\" " + raw;
        return raw;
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
                    String raw = L.pkg + lb;
                    cmd.setText(resolve(raw, L, found, "", MODE_LOCAL));
                    toast(c, "已生成可执行命令，点运行");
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
    private static void toast(Context c, String s) {
        try { Toast.makeText(c, s, Toast.LENGTH_SHORT).show(); } catch (Throwable ignored) {}
    }
}
