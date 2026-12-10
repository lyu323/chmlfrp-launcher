package net.lyu323.chmlfrp;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/** 极简启动器：悬浮胶囊 Dock 框架 + 账号/隧道/检查更新/联系作者。纯 Java 代码绘制。 */
public class MainActivity extends Activity {

    private static final int MATCH = LinearLayout.LayoutParams.MATCH_PARENT;
    private static final int WRAP  = LinearLayout.LayoutParams.WRAP_CONTENT;
    private static final int BLUE  = 0xFF2F6BED;
    private static final int TEXT  = 0xFF1B2129;
    private static final int MUTED = 0xFF7A8694;
    private static final int LINE  = 0xFFE3E7EC;
    private static final int BG    = 0xFFF4F6F8;
    private static final String[] TABS = {"\u96a7\u9053", "\u8282\u70b9", "\u65e5\u5fd7", "\u6211\u7684", "\u8bbe\u7f6e"};

    private TextView accV, cfgV, stateV, lastOpV;
    private SharedPreferences sp;
    private final android.os.Handler h = new android.os.Handler(android.os.Looper.getMainLooper());
    private boolean alive = true;
    private ScrollView scroll;
    private LinearLayout box;
    private final View[] anchors = new View[5];
    private final View[] tabs = new View[5];
    private int sel = 0;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        try {
            sp = getSharedPreferences("chmlfrp", MODE_PRIVATE);
            build();
            handleOAuth(getIntent());
            refresh();
            h.post(tick);
        } catch (Throwable t) {
            TextView e = new TextView(this);
            e.setText("\u521d\u59cb\u5316\u5931\u8d25\uff1a" + t);
            e.setTextColor(TEXT); e.setPadding(dp(20), dp(20), dp(20), dp(20));
            setContentView(e);
        }
    }

    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        setIntent(i);
        try { handleOAuth(i); refresh(); } catch (Throwable ignored) {}
    }

    @Override protected void onResume() { super.onResume(); try { refresh(); } catch (Throwable ignored) {} }
    @Override protected void onDestroy() { alive = false; h.removeCallbacksAndMessages(null); super.onDestroy(); }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!alive) return;
            try { stateV.setText(stateText()); } catch (Throwable ignored) {}
            h.postDelayed(this, 2000);
        }
    };

    // ------------------------------------------------------------ 界面
    private void build() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(BG);

        scroll = new ScrollView(this) {
            @Override protected void onScrollChanged(int x, int y, int ox, int oy) {
                super.onScrollChanged(x, y, ox, oy);
                syncTabByScroll(y);
            }
        };
        scroll.setVerticalScrollBarEnabled(false);
        box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(24), dp(16), dp(110));
        scroll.addView(box, new ScrollView.LayoutParams(MATCH, WRAP));
        root.addView(scroll, new FrameLayout.LayoutParams(MATCH, MATCH));

        box.addView(title("ChmlFrp 启动器", 22, true), lp(0, 0));
        box.addView(hair(), new LinearLayout.LayoutParams(MATCH, 1));

        // ① 隧道
        LinearLayout c0 = card(box); anchors[0] = c0;
        c0.addView(title("\u96a7\u9053", 16, true), lp(0, 0));
        c0.addView(sub("\u542f\u52a8 / \u505c\u6b62", 12), lp(0, 6));
        LinearLayout r0 = row(c0);
        r0.addView(btn("\u25b6 \u542f\u52a8", true, new View.OnClickListener() {
            @Override public void onClick(View v) { startChm(); }
        }), lpw());
        r0.addView(btn("\u25a0 \u505c\u6b62", false, new View.OnClickListener() {
            @Override public void onClick(View v) { stopChm(); }
        }), lpw());


        // ② 节点
        LinearLayout c1 = card(box); anchors[1] = c1;
        c1.addView(title("\u8282\u70b9", 16, true), lp(0, 0));
        cfgV = sub("", 13); c1.addView(cfgV, lp(0, 10));
        stateV = sub("", 13); c1.addView(stateV, lp(0, 8));

        // ③ 日志
        LinearLayout c2 = card(box); anchors[2] = c2;
        c2.addView(title("\u65e5\u5fd7", 16, true), lp(0, 0));
        lastOpV = sub("\u6682\u65e0\u64cd\u4f5c", 13); c2.addView(lastOpV, lp(0, 10));

        // ④ 我的
        LinearLayout c3 = card(box); anchors[3] = c3;
        c3.addView(title("\u6211\u7684", 16, true), lp(0, 0));
        accV = sub("\u8bfb\u53d6\u4e2d\u2026", 14); c3.addView(accV, lp(0, 10));
        LinearLayout r1 = row(c3);
        r1.addView(btn("\u767b\u5f55 / \u5207\u6362\u8d26\u53f7", true, new View.OnClickListener() {
            @Override public void onClick(View v) { loginDialog(); }
        }), lpw());
        r1.addView(btn("\u9000\u51fa", false, new View.OnClickListener() {
            @Override public void onClick(View v) { logout(); }
        }), lpw());

        // ⑤ 设置（内容经过 Dock 后方，复刻图中「应用更新」透字效果）
        LinearLayout c4 = card(box); anchors[4] = c4;
        c4.addView(title("\u5e94\u7528\u66f4\u65b0", 16, true), lp(0, 0));
        c4.addView(btn("\u68c0\u67e5\u66f4\u65b0", false, new View.OnClickListener() {
            @Override public void onClick(View v) { checkUpdate(); }
        }), lp(0, 10));
        c4.addView(btn("\u8054\u7cfb\u4f5c\u8005 \u00b7 QQ", false, new View.OnClickListener() {
            @Override public void onClick(View v) { openQq(); }
        }), lp(0, 8));

        // 悬浮胶囊 Dock：半透明白、细描边、轻阴影，内容可从其后透出
        LinearLayout dock = new LinearLayout(this);
        dock.setOrientation(LinearLayout.HORIZONTAL);
        dock.setPadding(dp(6), dp(6), dp(6), dp(6));
        GradientDrawable dg = new GradientDrawable();
        dg.setColor(0xEBFFFFFF); dg.setCornerRadius(dp(28));
        dg.setStroke(1, 0x33FFFFFF);
        dock.setBackground(dg);
        dock.setElevation(dp(6));
        for (int i = 0; i < 5; i++) {
            View t = tabItem(TABS[i], i);
            tabs[i] = t; dock.addView(t, new LinearLayout.LayoutParams(0, MATCH, 1));
        }
        FrameLayout.LayoutParams dp2 = new FrameLayout.LayoutParams(MATCH, dp(66), Gravity.BOTTOM);
        dp2.leftMargin = dp(12); dp2.rightMargin = dp(12); dp2.bottomMargin = dp(14);
        root.addView(dock, dp2);
        setContentView(root);
        setSel(0);

        if (Build.VERSION.SDK_INT >= 23) {
            root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
                @Override public WindowInsets onApplyWindowInsets(View v, WindowInsets ins) {
                    int top = ins.getSystemWindowInsetTop();
                    int nav = ins.getSystemWindowInsetBottom();
                    box.setPadding(dp(16), top + dp(20), dp(16), dp(110));
                    FrameLayout.LayoutParams p = (FrameLayout.LayoutParams) root.getChildAt(1).getLayoutParams();
                    p.bottomMargin = dp(14) + nav;
                    root.getChildAt(1).setLayoutParams(p);
                    return ins;
                }
            });
        }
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
    private View hair() {
        View v = new View(this); v.setBackgroundColor(LINE);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(MATCH, 1);
        p.topMargin = dp(14); v.setLayoutParams(p);
        return v;
    }
    private LinearLayout card(LinearLayout parent) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(16), dp(16), dp(16), dp(16));
        GradientDrawable g = new GradientDrawable();
        g.setColor(Color.WHITE); g.setCornerRadius(dp(14)); g.setStroke(1, LINE);
        c.setBackground(g);
        parent.addView(c, lp(0, 12));
        return c;
    }
    private LinearLayout row(LinearLayout parent) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        parent.addView(r, lp(0, 8));
        return r;
    }
    private View btn(String s, final boolean primary, View.OnClickListener l) {
        TextView t = new TextView(this);
        t.setText(s); t.setTextSize(14); t.setGravity(Gravity.CENTER);
        t.setTextColor(primary ? Color.WHITE : BLUE);
        t.setPadding(dp(12), dp(11), dp(12), dp(11));
        GradientDrawable g = new GradientDrawable();
        g.setColor(primary ? BLUE : Color.WHITE);
        g.setCornerRadius(dp(10)); g.setStroke(1, primary ? BLUE : LINE);
        t.setBackground(g); t.setOnClickListener(l);
        return t;
    }
    private LinearLayout.LayoutParams lp(int a, int b) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(MATCH, WRAP);
        p.topMargin = dp(b); return p;
    }
    private LinearLayout.LayoutParams lpw() {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, WRAP, 1);
        p.rightMargin = dp(8); return p;
    }
    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density + 0.5f); }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
        if (lastOpV != null) { lastOpV.setText(s); lastOpV.setTextColor(TEXT); }
    }

    // ------------------------------------------------------------ 悬浮 Dock
    private View tabItem(String label, final int idx) {
        LinearLayout v = new LinearLayout(this);
        v.setOrientation(LinearLayout.VERTICAL); v.setGravity(Gravity.CENTER);
        v.setPadding(dp(2), dp(4), dp(2), dp(4));
        TabIcon ic = new TabIcon(this, idx);
        v.addView(ic, new LinearLayout.LayoutParams(dp(21), dp(21)));
        TextView t = new TextView(this);
        t.setText(label); t.setTextSize(10); t.setGravity(Gravity.CENTER);
        t.setTextColor(MUTED);
        v.addView(t, lp(0, 2));
        v.setTag(t);
        v.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View x) {
                setSel(idx);
                if (anchors[idx] != null)
                    scroll.smoothScrollTo(0, Math.max(0, anchors[idx].getTop() - dp(12)));
            }
        });
        return v;
    }

    private void setSel(int i) {
        sel = i;
        for (int k = 0; k < 5; k++) {
            View v = tabs[k]; if (v == null) continue;
            GradientDrawable g = new GradientDrawable();
            g.setColor(k == i ? 0xFFE8F0FF : 0x00000000);
            g.setCornerRadius(dp(20));
            v.setBackground(g);
            Object tag = v.getTag();
            if (tag instanceof TextView)
                ((TextView) tag).setTextColor(k == i ? BLUE : MUTED);
            View ic = ((LinearLayout) v).getChildAt(0);
            if (ic instanceof TabIcon) ((TabIcon) ic).setActive(k == i);
        }
    }

    private void syncTabByScroll(int y) {
        int best = 0;
        for (int i = 0; i < 5; i++)
            if (anchors[i] != null && anchors[i].getTop() <= y + dp(100)) best = i;
        if (best != sel) setSel(best);
    }

    /** 线性自绘图标，不用 emoji / 不用图片资源。 */
    private static final class TabIcon extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int type;
        private boolean active;
        TabIcon(android.content.Context c, int t) {
            super(c); type = t;
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2.2f);
            p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeJoin(Paint.Join.ROUND);
        }
        void setActive(boolean a) { active = a; invalidate(); }
        @Override protected void onDraw(Canvas c) {
            p.setColor(active ? 0xFF2F6BED : 0xFF9AA5B1);
            float w = getWidth(), h = getHeight();
            float cx = w / 2f, cy = h / 2f;
            Path path = new Path();
            if (type == 0) {           // 隧道：两条平行线 + 箭头
                c.drawLine(w * .18f, h * .35f, w * .82f, h * .35f, p);
                c.drawLine(w * .18f, h * .65f, w * .82f, h * .65f, p);
                path.moveTo(w * .68f, h * .22f); path.lineTo(w * .84f, h * .35f);
                path.lineTo(w * .68f, h * .48f); c.drawPath(path, p);
            } else if (type == 1) {    // 节点：折线
                path.moveTo(w * .14f, h * .62f); path.lineTo(w * .34f, h * .34f);
                path.lineTo(w * .52f, h * .68f); path.lineTo(w * .70f, h * .30f);
                path.lineTo(w * .86f, h * .55f); c.drawPath(path, p);
            } else if (type == 2) {    // 日志：文档三横线
                c.drawRoundRect(w * .22f, h * .14f, w * .78f, h * .86f, 3, 3, p);
                c.drawLine(w * .34f, h * .36f, w * .66f, h * .36f, p);
                c.drawLine(w * .34f, h * .52f, w * .66f, h * .52f, p);
                c.drawLine(w * .34f, h * .68f, w * .56f, h * .68f, p);
            } else if (type == 3) {    // 我的：人形
                c.drawCircle(cx, h * .34f, w * .13f, p);
                path.moveTo(w * .22f, h * .82f);
                path.quadTo(w * .22f, h * .56f, cx, h * .56f);
                path.quadTo(w * .78f, h * .56f, w * .78f, h * .82f);
                c.drawPath(path, p);
            } else {                   // 设置：齿轮简化
                c.drawCircle(cx, cy, w * .20f, p);
                c.drawCircle(cx, cy, w * .07f, p);
                for (int k = 0; k < 8; k++) {
                    double a = Math.PI * 2 * k / 8;
                    float x1 = cx + (float) Math.cos(a) * w * .27f;
                    float y1 = cy + (float) Math.sin(a) * w * .27f;
                    float x2 = cx + (float) Math.cos(a) * w * .37f;
                    float y2 = cy + (float) Math.sin(a) * w * .37f;
                    c.drawLine(x1, y1, x2, y2, p);
                }
            }
        }
    }

    // ------------------------------------------------------------ 数据
    private void refresh() {
        try {
            String t = sp.getString("token", "");
            accV.setText(t.length() > 0 ? "\u5df2\u767b\u5f55 \u00b7 " + mask(t) : "\u672a\u767b\u5f55");
            cfgV.setText(configText());
            stateV.setText(stateText());
        } catch (Throwable e) { accV.setText("\u72b6\u6001\u8bfb\u53d6\u5931\u8d25"); }
    }
    private String mask(String t) {
        if (t.length() <= 8) return "****";
        return t.substring(0, 4) + "\u2026" + t.substring(t.length() - 4);
    }
    private void logout() {
        sp.edit().remove("token").remove("oauthState").remove("oauthVerifier").commit();
        refresh(); toast("\u5df2\u9000\u51fa\u767b\u5f55");
    }

    // ------------------------------------------------------------ 登录
    private void loginDialog() {
        LinearLayout b = new LinearLayout(this);
        b.setOrientation(LinearLayout.VERTICAL);
        b.setPadding(dp(16), dp(10), dp(16), dp(6));
        b.addView(sub("\u4ee4\u724c\u53ea\u4fdd\u5b58\u5728\u672c\u673a\uff0c\u4e0d\u4f1a\u4e0a\u4f20\u3002", 12), lp(0, 0));
        b.addView(btn("OAuth \u6388\u6743\u767b\u5f55", true, new View.OnClickListener() {
            @Override public void onClick(View v) { startOAuth(); }
        }), lp(0, 12));
        b.addView(btn("\u7c98\u8d34\u4ee4\u724c", false, new View.OnClickListener() {
            @Override public void onClick(View v) { pasteTokenDialog(); }
        }), lp(0, 8));
        b.addView(btn("\u6253\u5f00\u5b98\u65b9\u9762\u677f", false, new View.OnClickListener() {
            @Override public void onClick(View v) { openPanel(); }
        }), lp(0, 8));

        new AlertDialog.Builder(this)
            .setTitle("\u767b\u5f55")
            .setView(b)
            .setNegativeButton("\u53d6\u6d88", null)
            .show();
    }

    private void pasteTokenDialog() {
        final EditText e = new EditText(this);
        e.setHint("粘贴 Access Token");
        e.setPadding(dp(14), dp(12), dp(14), dp(12));
        new AlertDialog.Builder(this)
            .setTitle("\u7c98\u8d34\u4ee4\u724c")
            .setView(e)
            .setPositiveButton("\u4fdd\u5b58", new DialogInterface.OnClickListener() {
                @Override public void onClick(DialogInterface d, int w) {
                    String t = e.getText().toString().trim();
                    if (t.length() < 8) { toast("\u4ee4\u724c\u592a\u77ed"); return; }
                    saveLogin(t); refresh(); toast("\u5df2\u4fdd\u5b58\u4ee4\u724c");
                }
            })
            .setNegativeButton("\u53d6\u6d88", null).show();
    }

    private void openPanel() {
        try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://panel.chmlfrp.net/"))); }
        catch (Throwable t) { toast("\u65e0\u6cd5\u6253\u5f00\u6d4f\u89c8\u5668"); }
    }

    // ------------------------------------------------------------ 检查更新 / 联系作者
    private void checkUpdate() {
        toast("\u6b63\u5728\u68c0\u67e5\u2026");
        try {
            UpdateChecker.checkAsync(new UpdateChecker.Callback() {
                @Override public void done(final UpdateChecker.Info info) {
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            if (info == null || !info.ok) {
                                toast("\u68c0\u67e5\u5931\u8d25\uff1a" + (info == null ? "\u65e0\u54cd\u5e94" : info.error)); return;
                            }
                            String msg = "\u5f53\u524d\u7248\u672c " + info.current + "\n\u6700\u65b0\u7248\u672c " + info.tag
                                + (info.newer ? "\n\u6709\u65b0\u7248\u53ef\u7528" : "\n\u5df2\u662f\u6700\u65b0");
                            new AlertDialog.Builder(MainActivity.this)
                                .setTitle("\u68c0\u67e5\u66f4\u65b0").setMessage(msg)
                                .setPositiveButton("\u6253\u5f00\u4e0b\u8f7d\u9875", new DialogInterface.OnClickListener() {
                                    @Override public void onClick(DialogInterface d, int w) {
                                        try {
                                            String u = info.htmlUrl.length() > 0 ? info.htmlUrl : UpdateChecker.LATEST_URL;
                                            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(u)));
                                        } catch (Throwable t) { toast("\u65e0\u6cd5\u6253\u5f00\u6d4f\u89c8\u5668"); }
                                    }
                                })
                                .setNegativeButton("\u5173\u95ed", null).show();
                        }
                    });
                }
            });
        } catch (Throwable t) { toast("\u68c0\u67e5\u66f4\u65b0\u5931\u8d25\uff1a" + t.getMessage()); }
    }

    /** 联系作者：优先 QQ 原生 scheme 直达加好友页，没装 QQ 才退浏览器。 */
    private void openQq() {
        try {
            QqHelper.Result r = QqHelper.launch(this, QqHelper.QQ_LANDING_DEFAULT,
                    QqHelper.QQ_RAWUIN_DEFAULT, QqHelper.QQ_CARDTYPE_DEFAULT, "");
            if (r != null && r.ok) { toast("\u5df2\u6253\u5f00 QQ\uff08" + r.channel + "\uff09"); return; }
        } catch (Throwable ignored) {}
        try { QqHelper.openBrowser(this); toast("\u672a\u68c0\u6d4b\u5230 QQ\uff0c\u5df2\u7528\u6d4f\u89c8\u5668\u6253\u5f00"); }
        catch (Throwable t) {
            try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(QqHelper.QQ_URL))); }
            catch (Throwable e) { toast("\u65e0\u6cd5\u6253\u5f00 QQ"); }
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


    /** OAuth2 PKCE \u6388\u6743\u767b\u5f55\uff0c\u56de\u8c03\u7531 Manifest \u7684 chmlerp scheme \u63a5\u6536\u3002 */
    private void startOAuth() {
        try {
            String[] pk = Net.pkce();
            String state = java.util.UUID.randomUUID().toString().replace("-", "");
            sp.edit().putString("oauthVerifier", pk[0]).putString("oauthState", state).commit();
            startActivity(new Intent(Intent.ACTION_VIEW,
                    Uri.parse(Net.authorizeUrl(pk[1], state))));
            toast("\u5df2\u6253\u5f00\u6388\u6743\u9875\uff0c\u5b8c\u6210\u540e\u81ea\u52a8\u8fd4\u56de");
        } catch (Throwable t) { toast("\u65e0\u6cd5\u6253\u5f00\u6388\u6743\u9875\uff1a" + t); }
    }

    private void handleOAuth(Intent i) {
        if (i == null || i.getData() == null) return;
        final Uri u = i.getData();
        if (!"chmlerp".equals(u.getScheme())) return;
        final String code = u.getQueryParameter("code");
        final String state = u.getQueryParameter("state");
        if (code == null) { toast("\u6388\u6743\u672a\u5b8c\u6210"); return; }
        if (state == null || !state.equals(sp.getString("oauthState", ""))) {
            toast("state \u6821\u9a8c\u5931\u8d25\uff0c\u5df2\u5ffd\u7565\u56de\u8c03"); return;
        }
        final String verifier = sp.getString("oauthVerifier", "");
        setIntent(new Intent());
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    String r = Net.exchangeCode(code, verifier);
                    org.json.JSONObject o = new org.json.JSONObject(r);
                    final String at = o.optString("access_token", "");
                    final String rt = o.optString("refresh_token", "");
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            if (at.length() == 0) { toast("\u6388\u6743\u5931\u8d25\uff1a\u672a\u62ff\u5230\u4ee4\u724c"); return; }
                            getSharedPreferences("chmlfrp", MODE_PRIVATE).edit().putString("token", at).commit();
                            sp.edit().putString("token", at).putString("oauthRefresh", rt)
                                .remove("oauthState").remove("oauthVerifier").commit();
                            refresh();
                            toast("OAuth \u767b\u5f55\u6210\u529f\uff0c\u4e0b\u6b21\u6253\u5f00\u65e0\u9700\u518d\u6388\u6743");
                        }
                    });
                } catch (final Throwable t) {
                    runOnUiThread(new Runnable() {
                        @Override public void run() { toast("\u6388\u6743\u5931\u8d25\uff1a" + t.getMessage()); }
                    });
                }
            }
        }, "oauth").start();
    }

}
