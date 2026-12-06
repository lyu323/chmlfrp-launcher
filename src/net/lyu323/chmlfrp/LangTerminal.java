package net.lyu323.chmlfrp;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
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
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.List;

/**
 * 【v4.3.2 · 多语言终端】一个零依赖、纯 Java 的「语言切换 + 命令运行 + 扩展包」页。
 *
 * 设计目标（如实，不吹）：
 *  · **能真跑的**：本机 /system/bin/sh 一定存在，所以 Shell 会话是真实
 *    ProcessBuilder 执行；其它语言先 {@code command -v} 探测，探测到了就能
 *    直接在框里跑对应命令（Termux 里装了 python/node 的机器可用）。
 *  · **不能真跑的**：本 App 不内置 Python / Node / JVM / Go / C 编译器 /
 *    Docker / MySQL，不联网下载二进制、不提权。探测不到就给「Termux 安装
 *    命令 + 官方文档 + 外部服务器方案」，不假装能执行。
 *  · **扩展包 / 库**：生成 pip / npm / go get / pkg / gem / composer / cargo
 *    等安装命令，可一键填入命令框或直接运行；「下载」只给官方站点入口，
 *    App **不代下载任何闭源运行时**。
 *  · 检测与执行全在子线程，输出回主线程；15 秒超时 destroy，不卡 UI。
 *
 * 5 个 APK 各一份同款文件（只换 package），统一壳在「工具」页、四个
 * 控制台在底栏「＋」快捷菜单里进入。
 */
public final class LangTerminal {
    private LangTerminal() {}

    private static final int BG    = 0xFF0E1622;
    private static final int CARD  = 0xFF162233;
    private static final int MINT  = 0xFF5EE6C4;
    private static final int TEXT  = 0xFFEAF2FF;
    private static final int FAINT = 0xFF8FA6BE;
    private static final int WARN  = 0xFFFFC46B;

    private static int dp(Context c, float v) {
        return (int) (v * c.getResources().getDisplayMetrics().density + 0.5f);
    }

    /** 每种语言：显示名 / 探测命令 / 示例命令 / 装包命令前缀 / 官方入口。 */
    private static final class Lang {
        final String name, probe, sample, pkg, docs;
        Lang(String n, String p, String s, String k, String d) {
            name = n; probe = p; sample = s; pkg = k; docs = d;
        }
    }
    private static final Lang[] LANGS = {
        new Lang("Shell", "sh",
            "echo 'hello from /system/bin/sh'\nuname -a",
            "pkg install ",
            "https://termux.dev/"),
        new Lang("Python", "python3 || python",
            "python3 -c \"print('hello')\"",
            "pip install ",
            "https://www.python.org/downloads/"),
        new Lang("Node.js", "node",
            "node -e \"console.log('hello')\"",
            "npm install ",
            "https://nodejs.org/"),
        new Lang("Go", "go",
            "go run main.go",
            "go get ",
            "https://go.dev/dl/"),
        new Lang("Java", "javac",
            "javac Main.java && java Main",
            "mvn dependency:get -Dartifact=",
            "https://openjdk.org/"),
        new Lang("C", "gcc || clang",
            "gcc main.c -o main && ./main",
            "pkg install clang",
            "https://gcc.gnu.org/"),
        new Lang("C++", "g++ || clang++",
            "g++ main.cpp -o main && ./main",
            "pkg install clang",
            "https://isocpp.org/"),
        new Lang("Rust", "cargo || rustc",
            "cargo run",
            "cargo add ",
            "https://rustup.rs/"),
        new Lang("PHP", "php",
            "php -r \"echo 'hello';\"",
            "composer require ",
            "https://www.php.net/"),
        new Lang("Ruby", "ruby",
            "ruby -e \"puts 'hello'\"",
            "gem install ",
            "https://www.ruby-lang.org/"),
    };

    /** 常用库快捷模板（按语言下标分组，纯命令建议，不自动下载）。 */
    private static final String[][] LIBS = {
        {"curl", "git", "openssh", "tmux", "vim"},                        // Shell
        {"requests", "flask", "fastapi", "uvicorn", "numpy"},               // Python
        {"express", "vite", "react", "axios", "ws"},                       // Node
        {"gin", "echo", "cobra", "grpc", "sqlite"},                        // Go
        {"gson", "okhttp", "junit", "spring-boot", "sqlite-jdbc"},         // Java
        {"libcurl", "openssl", "json-c", "sqlite3", "zlib"},               // C
        {"fmt", "nlohmann-json", "boost", "opencv", "spdlog"},             // C++
        {"serde", "tokio", "clap", "reqwest", "actix-web"},                // Rust
        {"guzzle", "laravel/framework", "monolog/monolog", "pdo", "redis"},// PHP
        {"rails", "sinatra", "rack", "nokogiri", "pg"},                    // Ruby
    };

    // ================================================================ 入口
    public static void show(final Activity a) {
        final SharedPreferences sp = a.getSharedPreferences("lang_terminal", Context.MODE_PRIVATE);
        final int[] idx = {sp.getInt("lang", 0)};

        LinearLayout root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(a, 18), dp(a, 16), dp(a, 18), dp(a, 12));
        root.setBackground(panel(a));

        TextView h = new TextView(a);
        h.setText("💻  多语言终端");
        h.setTextSize(17); h.setTextColor(TEXT);
        h.setTypeface(null, Typeface.BOLD);
        root.addView(h);
        TextView sub = new TextView(a);
        sub.setText("切换语言 → 探测本机运行时 → 跑命令 / 装库。"
                + " 只有具备解释器的语言能真跑，其余给官方方案，不假装执行。");
        sub.setTextSize(11); sub.setTextColor(FAINT);
        sub.setPadding(0, dp(a, 5), 0, dp(a, 12));
        root.addView(sub);

        // ---- 语言切换条 ----
        LinearLayout bar = new LinearLayout(a);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        final TextView[] langName = {new TextView(a)};
        langName[0].setTextSize(14); langName[0].setTextColor(MINT);
        langName[0].setTypeface(null, Typeface.BOLD);
        bar.addView(langName[0], new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button sw = smallBtn(a, "⇄  切换语言");
        bar.addView(sw);
        root.addView(bar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        final TextView[] probe = {new TextView(a)};
        probe[0].setTextSize(11); probe[0].setTextColor(WARN);
        probe[0].setPadding(0, dp(a, 6), 0, dp(a, 8));
        root.addView(probe[0]);

        // ---- 命令输入 ----
        final EditText[] cmd = {new EditText(a)};
        cmd[0].setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        cmd[0].setHint("输入命令，例如 echo hello / pip install requests");
        cmd[0].setTextColor(TEXT); cmd[0].setHintTextColor(0xFF627A96);
        cmd[0].setTextSize(12.5f); cmd[0].setMinLines(2); cmd[0].setMaxLines(4);
        cmd[0].setGravity(Gravity.TOP | Gravity.LEFT);
        cmd[0].setBackground(panel(a));
        cmd[0].setPadding(dp(a, 10), dp(a, 8), dp(a, 10), dp(a, 8));
        root.addView(cmd[0], new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // ---- 动作行 ----
        LinearLayout acts = new LinearLayout(a);
        acts.setOrientation(LinearLayout.HORIZONTAL);
        acts.setPadding(0, dp(a, 8), 0, dp(a, 8));
        final TextView[] out = {new TextView(a)};
        final Button run = smallBtn(a, "▶  运行");
        acts.addView(run, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        acts.addView(smallBtn2(a, "📋 示例", new View.OnClickListener() {
            @Override public void onClick(View v) { cmd[0].setText(LANGS[idx[0]].sample); }
        }), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        acts.addView(smallBtn2(a, "🧹 清空", new View.OnClickListener() {
            @Override public void onClick(View v) { out[0].setText(""); }
        }), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(acts, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // ---- 扩展包 / 库 ----
        TextView libTitle = new TextView(a);
        libTitle.setText("📦  扩展包 / 库（生成命令，不代下载）");
        libTitle.setTextSize(12.5f); libTitle.setTextColor(TEXT);
        libTitle.setTypeface(null, Typeface.BOLD);
        libTitle.setPadding(0, dp(a, 6), 0, dp(a, 4));
        root.addView(libTitle);
        final LinearLayout[] libRow = {new LinearLayout(a)};
        libRow[0].setOrientation(LinearLayout.HORIZONTAL);
        root.addView(libRow[0], new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout ext = new LinearLayout(a);
        ext.setOrientation(LinearLayout.HORIZONTAL);
        ext.setPadding(0, dp(a, 6), 0, dp(a, 8));
        ext.addView(smallBtn2(a, "🌐 官方下载/文档", new View.OnClickListener() {
            @Override public void onClick(View v) {
                try {
                    a.startActivity(new Intent(Intent.ACTION_VIEW,
                            Uri.parse(LANGS[idx[0]].docs)));
                } catch (Throwable t) { toast(a, "打不开浏览器"); }
            }
        }), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        ext.addView(smallBtn2(a, "📥 生成装包命令", new View.OnClickListener() {
            @Override public void onClick(View v) {
                cmd[0].setText(LANGS[idx[0]].pkg + "<包名>");
                toast(a, "已填入命令，改成你要的包名再运行");
            }
        }), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(ext, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // ---- 输出 ----
        out[0].setText("（输出会显示在这里）");
        out[0].setTextSize(11.5f); out[0].setTextColor(0xFFB9D7CE);
        out[0].setTypeface(Typeface.MONOSPACE);
        out[0].setBackground(panel(a));
        out[0].setPadding(dp(a, 10), dp(a, 8), dp(a, 10), dp(a, 8));
        ScrollView outSv = new ScrollView(a);
        outSv.addView(out[0]);
        LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        olp.topMargin = dp(a, 6);
        root.addView(outSv, olp);

        TextView note = new TextView(a);
        note.setText("⚠️ 本 App 不内置 Python / Node / JVM / Go / C 编译器，不下载闭源运行时、不提权。"
                + "「识别 ≠ 执行」；要在本机跑多语言请装 Termux，或把服务放到局域网/服务器，"
                + "再用本 App 的隧道把端口映射出去。");
        note.setTextSize(10.5f); note.setTextColor(FAINT);
        note.setPadding(0, dp(a, 8), 0, 0);
        root.addView(note);

        // ---- 逻辑 ----
        final Runnable[] refresh = {null};
        refresh[0] = new Runnable() {
            @Override public void run() {
                Lang L = LANGS[idx[0]];
                langName[0].setText("当前：" + L.name + "   （" + (idx[0] + 1) + "/" + LANGS.length + "）");
                probe[0].setText("⏳ 正在探测 " + L.probe + " …");
                rebuildLibs(a, libRow[0], L, idx[0], cmd[0]);
                new Thread(new Runnable() {
                    @Override public void run() {
                        final String r = probeCmd(L.probe);
                        a.runOnUiThread(new Runnable() {
                            @Override public void run() {
                                if (r.length() > 0)
                                    probe[0].setText("✓ 本机可用：" + r + "  → 可直接运行命令");
                                else
                                    probe[0].setText("✗ 本机没有 " + LANGS[idx[0]].name
                                            + " 运行时：用下方装包命令 / Termux / 外部服务器，不假装能跑");
                            }
                        });
                    }
                }).start();
            }
        };

        sw.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                CharSequence[] names = new CharSequence[LANGS.length];
                for (int i = 0; i < LANGS.length; i++) names[i] = LANGS[i].name;
                AlertDialog.Builder b = new AlertDialog.Builder(a);
                b.setTitle("选择语言 / 运行时");
                b.setItems(names, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        idx[0] = w;
                        sp.edit().putInt("lang", w).apply();
                        refresh[0].run();
                    }
                });
                AlertDialog dlg = b.show();
                if (dlg.getWindow() != null)
                    dlg.getWindow().setBackgroundDrawable(new ColorDrawable(BG));
            }
        });

        run.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                final String c = cmd[0].getText().toString().trim();
                if (c.length() == 0) { toast(a, "先输入命令"); return; }
                appendHist(sp, c);
                run.setEnabled(false); run.setText("⏳ 运行中…");
                out[0].setText("$ " + c + "\n");
                new Thread(new Runnable() {
                    @Override public void run() {
                        final String r = exec(c);
                        a.runOnUiThread(new Runnable() {
                            @Override public void run() {
                                out[0].append(r + "\n");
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

    // ================================================================ 执行 / 探测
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
            return s.length() > 0 ? s : "(无输出 · 退出码 " + (p.exitValue()) + ")";
        } catch (Throwable t) {
            return "执行失败：" + t.getClass().getSimpleName() + " " + t.getMessage();
        } finally {
            if (p != null) try { p.destroy(); } catch (Throwable ignored) {}
        }
    }

    private static String probeCmd(String probe) {
        String[] parts = probe.split("\\s*\\|\\|\\s*");
        for (String x : parts) {
            String out = exec("command -v " + x.trim() + " 2>/dev/null");
            if (out.startsWith("/")) return out.trim();
        }
        // Android 上 sh 通常自带；再查常见路径
        for (String x : parts) {
            if (new java.io.File("/system/bin/" + x.trim()).exists())
                return "/system/bin/" + x.trim();
        }
        return "";
    }

    // ================================================================ 小组件
    private static GradientDrawable panel(Context c) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(CARD); g.setCornerRadius(dp(c, 12));
        g.setStroke(dp(c, 1), 0x225EE6C4);
        return g;
    }
    private static Button smallBtn(Context c, String s) {
        Button b = new Button(c);
        b.setText(s); b.setTextSize(12); b.setAllCaps(false);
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
        g.setCornerRadius(dp(c, 10));
        if (!primary) g.setStroke(dp(c, 1), 0x335EE6C4);
        return g;
    }

    private static void rebuildLibs(Context c, LinearLayout row, final Lang L,
                                     final int idx, final EditText cmd) {
        row.removeAllViews();
        // row 是 Horizontal，包一层可横向滚动
        row.removeAllViews();
        for (String lib : LIBS[idx]) {
            final String lb = lib;
            TextView t = new TextView(c);
            t.setText(lib);
            t.setTextSize(11); t.setTextColor(MINT);
            t.setPadding(dp(c, 9), dp(c, 5), dp(c, 9), dp(c, 5));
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
                    cmd.setText(L.pkg + lb);
                    toast(c, "已填 " + L.pkg + lb + "，点运行即可");
                }
            });
            row.addView(t);
        }
    }

    private static void appendHist(SharedPreferences sp, String cmd) {
        List<String> l = hist(sp);
        l.remove(cmd);
        l.add(0, cmd);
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
        AlertDialog.Builder b = new AlertDialog.Builder(c);
        b.setTitle("最近 20 条命令（点一条填回输入框）");
        b.setItems(arr, new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int w) { cmd.setText(l.get(w)); }
        });
        AlertDialog dlg = b.show();
        if (dlg.getWindow() != null) dlg.getWindow().setBackgroundDrawable(new ColorDrawable(BG));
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
