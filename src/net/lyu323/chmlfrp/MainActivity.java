package net.lyu323.chmlfrp;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/** 精简版主界面：登录 / 隧道启停 / 检查更新 / 联系作者。纯 Java 代码绘制，无 XML 布局。 */
public class MainActivity extends Activity {

    private static final int MATCH = LinearLayout.LayoutParams.MATCH_PARENT;
    private static final int WRAP  = LinearLayout.LayoutParams.WRAP_CONTENT;
    private static final int BLUE  = 0xFF2F6BED;
    private static final int TEXT  = 0xFF1B2129;
    private static final int MUTED = 0xFF7A8694;
    private static final int LINE  = 0xFFE3E7EC;

    private TextView accV, cfgV, stateV;
    private SharedPreferences sp;
    private final Handler h = new Handler(Looper.getMainLooper());
    private boolean alive = true;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        try {
            sp = getSharedPreferences("chmlfrp", MODE_PRIVATE);
            build();
            refresh();
            h.post(tick);
        } catch (Throwable t) {
            TextView e = new TextView(this);
            e.setText("初始化失败：" + t);
            e.setTextColor(TEXT);
            e.setPadding(dp(20), dp(20), dp(20), dp(20));
            setContentView(e);
        }
    }

    @Override protected void onResume() { super.onResume(); try { refresh(); } catch (Throwable ignored) {} }
    @Override protected void onDestroy() {
        alive = false; h.removeCallbacksAndMessages(null); super.onDestroy();
    }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!alive) return;
            try { stateV.setText(stateText()); } catch (Throwable ignored) {}
            h.postDelayed(this, 2000);
        }
    };

    // ------------------------------------------------------------ 界面
    private void build() {
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(0xFFF4F6F8);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(22), dp(16), dp(28));
        sv.addView(box, new ScrollView.LayoutParams(MATCH, WRAP));
        setContentView(sv);

        box.addView(title("ChmlFrp 启动器", 21, true), lp(0, 2));
        box.addView(sub("版本 3.6.9 · 精简版", 12), lp(0, 20));

        LinearLayout c1 = card(box);
        c1.addView(title("账号", 15, true), lp(0, 2));
        accV = sub("读取中…", 14);
        c1.addView(accV, lp(0, 12));
        LinearLayout r1 = row(c1);
        r1.addView(btn("登录 / 切换账号", true, new View.OnClickListener() {
            @Override public void onClick(View v) { loginDialog(); }
        }), lpw());
        r1.addView(btn("退出", false, new View.OnClickListener() {
            @Override public void onClick(View v) { logout(); }
        }), lpw());

        LinearLayout c2 = card(box);
        c2.addView(title("隧道", 15, true), lp(0, 2));
        cfgV = sub("", 13);
        c2.addView(cfgV, lp(0, 10));
        stateV = sub("", 13);
        c2.addView(stateV, lp(0, 8));
        LinearLayout r2 = row(c2);
        r2.addView(btn("▶ 启动", true, new View.OnClickListener() {
            @Override public void onClick(View v) { startChm(); }
        }), lpw());
        r2.addView(btn("■ 停止", false, new View.OnClickListener() {
            @Override public void onClick(View v) { stopChm(); }
        }), lpw());


        box.addView(btn("检查更新", false, new View.OnClickListener() {
            @Override public void onClick(View v) { checkUpdate(); }
        }), lp(0, 8));
        box.addView(btn("联系作者 · QQ", false, new View.OnClickListener() {
            @Override public void onClick(View v) { openQq(); }
        }), lp(0, 8));
        box.addView(sub("仅保留：启动器基础 · 登录 · 检查更新 · 联系作者", 11), lp(0, 18));
    }

    private TextView title(String s, int size, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s); t.setTextSize(size); t.setTextColor(TEXT);
        t.setTypeface(null, bold ? 1 : 0);
        return t;
    }
    private TextView sub(String s, int size) {
        TextView t = new TextView(this);
        t.setText(s); t.setTextSize(size); t.setTextColor(MUTED);
        return t;
    }
    private LinearLayout card(LinearLayout parent) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(16), dp(16), dp(16), dp(16));
        GradientDrawable g = new GradientDrawable();
        g.setColor(Color.WHITE); g.setCornerRadius(dp(12));
        g.setStroke(1, LINE);
        c.setBackground(g);
        LinearLayout.LayoutParams p = lp(0, 12);
        parent.addView(c, p);
        return c;
    }
    private LinearLayout row(LinearLayout parent) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        parent.addView(r, lp(0, 4));
        return r;
    }
    private View btn(String s, final boolean primary, View.OnClickListener l) {
        TextView t = new TextView(this);
        t.setText(s); t.setTextSize(14); t.setGravity(Gravity.CENTER);
        t.setTextColor(primary ? Color.WHITE : BLUE);
        t.setPadding(dp(12), dp(11), dp(12), dp(11));
        GradientDrawable g = new GradientDrawable();
        g.setColor(primary ? BLUE : Color.WHITE);
        g.setCornerRadius(dp(9));
        g.setStroke(1, primary ? BLUE : LINE);
        t.setBackground(g);
        t.setOnClickListener(l);
        return t;
    }
    private LinearLayout.LayoutParams lp(int a, int b) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(MATCH, WRAP);
        p.topMargin = dp(b);
        return p;
    }
    private LinearLayout.LayoutParams lpw() {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, WRAP, 1);
        p.rightMargin = dp(8);
        return p;
    }
    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density + 0.5f); }
    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }

    // ------------------------------------------------------------ 数据
    private void refresh() {
        try {
            String t = sp.getString("token", "");
            accV.setText(t.length() > 0 ? "已登录 · " + mask(t) : "未登录");
            cfgV.setText(configText());
            stateV.setText(stateText());
        } catch (Throwable e) { accV.setText("状态读取失败"); }
    }
    private String mask(String t) {
        if (t.length() <= 8) return "****";
        return t.substring(0, 4) + "…" + t.substring(t.length() - 4);
    }
    private void logout() {
        sp.edit().remove("token").commit();
        refresh(); toast("已退出登录");
    }

    // ------------------------------------------------------------ 登录
    private void loginDialog() {
        final EditText e = new EditText(this);
        e.setHint("粘贴 Access Token");
        e.setInputType(InputType.TYPE_CLASS_TEXT);
        e.setPadding(dp(16), dp(12), dp(16), dp(12));
        new AlertDialog.Builder(this)
            .setTitle("登录")
            .setMessage("令牌只保存在本机，不会上传。")
            .setView(e)
            .setPositiveButton("保存", new DialogInterface.OnClickListener() {
                @Override public void onClick(DialogInterface d, int w) { saveLogin(e.getText().toString().trim()); }
            })
            .setNeutralButton("打开官网", new DialogInterface.OnClickListener() {
                @Override public void onClick(DialogInterface d, int w) {
                    try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://panel.chmlfrp.net/"))); }
                    catch (Throwable t) { toast("无法打开浏览器"); }
                }
            })
            .setNegativeButton("取消", null)
            .show();
    }

    // ------------------------------------------------------------ 检查更新 / 联系作者
    private void checkUpdate() {
        toast("正在检查…");
        try {
            UpdateChecker.checkAsync(new UpdateChecker.Callback() {
                @Override public void done(final UpdateChecker.Info info) {
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            if (info == null || !info.ok) {
                                toast("检查失败：" + (info == null ? "无响应" : info.error)); return;
                            }
                            String msg = "当前版本 " + info.current + "\n最新版本 " + info.tag
                                + (info.newer ? "\n有新版可用" : "\n已是最新");
                            new AlertDialog.Builder(MainActivity.this)
                                .setTitle("检查更新").setMessage(msg)
                                .setPositiveButton("打开下载页", new DialogInterface.OnClickListener() {
                                    @Override public void onClick(DialogInterface d, int w) {
                                        try {
                                            String u = info.htmlUrl.length() > 0 ? info.htmlUrl : UpdateChecker.LATEST_URL;
                                            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(u)));
                                        } catch (Throwable t) { toast("无法打开浏览器"); }
                                    }
                                })
                                .setNegativeButton("关闭", null).show();
                        }
                    });
                }
            });
        } catch (Throwable t) { toast("检查更新失败：" + t.getMessage()); }
    }
    private void openQq() {
        try { QqHelper.openBrowser(this); }
        catch (Throwable t) {
            try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(QqHelper.QQ_URL))); }
            catch (Throwable e) { toast("无法打开 QQ"); }
        }
    }

    private void startChm() {
        try {
            Intent s = new Intent(this, FrpService.class)
                .setAction(FrpService.ACTION_START)
                .putExtra(FrpService.EXTRA_MODE, "config")
                .putExtra(FrpService.EXTRA_UTOKEN, "")
                .putExtra(FrpService.EXTRA_PID, "");
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(s); else startService(s);
            toast("已请求启动 ChmlFrp");
        } catch (Throwable t) { toast("启动失败：" + t.getMessage()); }
    }
    private void stopChm() {
        try {
            startService(new Intent(this, FrpService.class).setAction(FrpService.ACTION_STOP));
            toast("已请求停止");
        } catch (Throwable t) { toast("停止失败：" + t.getMessage()); }
    }
    private String stateText() {
        try { return "ChmlFrp：" + FrpService.stateLabel(); }
        catch (Throwable t) { return "状态以通知栏为准"; }
    }
    private String configText() {
        try { return Config.names(this).size() + " 个配置文件"; }
        catch (Throwable t) { return "配置文件读取中"; }
    }
    private void saveLogin(String t) {
        if (t.length() < 8) { toast("令牌太短"); return; }
        sp.edit().putString("token", t).commit();
        refresh(); toast("已保存令牌");
    }

}
