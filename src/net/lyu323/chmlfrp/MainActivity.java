package net.lyu323.chmlfrp;

import android.animation.ObjectAnimator;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.view.animation.DecelerateInterpolator;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import android.view.animation.Animation;
import android.view.animation.RotateAnimation;
import android.view.animation.LinearInterpolator;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;

/** 参考图建模：四页真实数据 + 悬浮胶囊 Dock。纯 Java 代码绘制，无 XML、无第三方库。 */
public class MainActivity extends Activity {

    private static final int MATCH = LinearLayout.LayoutParams.MATCH_PARENT;
    private static final int WRAP  = LinearLayout.LayoutParams.WRAP_CONTENT;
    private static final int BG     = 0xFFFDF3F5;
    private static final int CARD   = 0xFFFFFFFF;
    private static final int TEXT   = 0xFF2E2429;
    private static final int MUTED  = 0xFF8E7D84;
    private static final int LINE   = 0xFFF0E1E6;
    private static final int ACCENT = 0xFFB8657C;
    private static final int PINK   = 0xFFF7DCE4;
    private static final int PINKBG = 0xFFFCEBF0;
    private static final int DARK   = 0xFF3A3035;
    private static final String[] TABS = {"\u96a7\u9053", "\u8282\u70b9", "\u65e5\u5fd7", "\u6211\u7684", "\u8bbe\u7f6e"};
    private static final String[] ENGINE_TAG = {"CHM", "CPO"};

    private SharedPreferences sp;
    private final android.os.Handler h = new android.os.Handler(android.os.Looper.getMainLooper());
    private boolean alive = true;

    private FrameLayout rootView, pageHost;
    private View refreshFabV, refreshIconV, refreshSpinV;
    private boolean refreshing = false;
    private final View[] pages = new View[5];
    private final View[] tabs = new View[5];
    private int sel = 0;

    private LinearLayout tunnelListV, nodeListV, userBoxV, eventListV;
    private TextView accV, cfgV, stateV, nodeCountV, darkToastV;
    private EditText searchV;
    private String filter = "";

    /** 统一的数据模型：所有页面只渲染这里有的真实字段，取不到就不画。 */
    private final java.util.List<Card> cards = new java.util.ArrayList<Card>();
    private final java.util.List<NodeCard> nodes = new java.util.ArrayList<NodeCard>();
    private final java.util.LinkedHashMap<String, String> userFields = new java.util.LinkedHashMap<String, String>();
    private String userTitle = "", userMail = "";
    private long lastPull = 0;

    public static final class Card {
        public String src = "CHM";       // CHM / CPO
        public String id = "", name = "", type = "", official = "", local = "";
        public String node = "", domain = "", conn = "", extra = "";
        public boolean running = false;
        public String title() { return (id.length() > 0 ? "#" + id + "  " : "") + (name.length() > 0 ? name : "\u672a\u547d\u540d"); }
    }
    public static final class NodeCard {
        public String src = "CHM", id = "", name = "", state = "";
        public String tunnel = "", conn = "", load = "", proto = "", uptime = "", traffic = "";
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        try {
            sp = getSharedPreferences("chmlfrp", MODE_PRIVATE);
            build();
            handleOAuth(getIntent());
            refreshInfo();
            afterLogin();
            h.post(tick);
        } catch (Throwable t) {
            TextView e = new TextView(this);
            e.setText("\u521d\u59cb\u5316\u5931\u8d25\uff1a" + t);
            e.setTextColor(TEXT); e.setPadding(dp(20), dp(20), dp(20), dp(20));
            setContentView(e);
        }
    }
    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i); setIntent(i);
        try { handleOAuth(i); refreshInfo(); afterLogin(); } catch (Throwable ignored) {}
    }
    @Override protected void onResume() { super.onResume(); try { refreshInfo(); } catch (Throwable ignored) {} }
    @Override protected void onDestroy() { alive = false; h.removeCallbacksAndMessages(null); super.onDestroy(); }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!alive) return;
            try {
                boolean changed = syncLocalStates();
                if (changed && sel == 0) renderTunnelCards();
                if (stateV != null) stateV.setText(stateText());
            } catch (Throwable ignored) {}
            h.postDelayed(this, 2000);
        }
    };

    // ================================================================ 框架
    private void build() {
        rootView = new FrameLayout(this);
        rootView.setBackgroundColor(BG);
        pageHost = new FrameLayout(this);
        for (int i = 0; i < 5; i++) {
            pages[i] = makePage(i);
            pages[i].setVisibility(i == 0 ? View.VISIBLE : View.GONE);
            pageHost.addView(pages[i], new FrameLayout.LayoutParams(MATCH, MATCH));
        }
        rootView.addView(pageHost, new FrameLayout.LayoutParams(MATCH, MATCH));

        LinearLayout dock = new LinearLayout(this);
        dock.setOrientation(LinearLayout.HORIZONTAL);
        dock.setPadding(dp(6), dp(6), dp(6), dp(6));
        GradientDrawable dg = new GradientDrawable();
        dg.setColor(0xEEFFFFFF); dg.setCornerRadius(dp(28)); dg.setStroke(1, 0x33FFFFFF);
        dock.setBackground(dg); dock.setElevation(dp(6));
        for (int i = 0; i < 5; i++) {
            View t = tabItem(TABS[i], i);
            tabs[i] = t; dock.addView(t, new LinearLayout.LayoutParams(0, MATCH, 1));
        }
        FrameLayout.LayoutParams dpp = new FrameLayout.LayoutParams(MATCH, dp(66), Gravity.BOTTOM);
        dpp.leftMargin = dp(12); dpp.rightMargin = dp(12); dpp.bottomMargin = dp(14);
        rootView.addView(dock, dpp);

        // 固定悬浮刷新钮：位于 Dock 上方，不随内容滚动；点击变转圈，刷新完恢复
        FrameLayout fab = new FrameLayout(this);
        GradientDrawable fg = new GradientDrawable();
        fg.setColor(0xF4FFFFFF); fg.setCornerRadius(dp(22)); fg.setStroke(1, LINE);
        fab.setBackground(fg); fab.setElevation(dp(5));
        refreshIconV = new RefreshIcon(this);
        refreshSpinV = new SpinnerIcon(this);
        refreshSpinV.setVisibility(View.GONE);
        fab.addView(refreshIconV, new FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER));
        fab.addView(refreshSpinV, new FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER));
        fab.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { doRefresh(); }
        });
        refreshFabV = fab;
        FrameLayout.LayoutParams fpp = new FrameLayout.LayoutParams(dp(44), dp(44), Gravity.BOTTOM | Gravity.RIGHT);
        fpp.rightMargin = dp(18); fpp.bottomMargin = dp(92);
        rootView.addView(refreshFabV, fpp);
        setContentView(rootView);
        setSel(0);

        darkToastV = new TextView(this);
        darkToastV.setTextColor(0xFFFFFFFF); darkToastV.setTextSize(13);
        darkToastV.setPadding(dp(18), dp(15), dp(18), dp(15));
        GradientDrawable tg = new GradientDrawable();
        tg.setColor(DARK); tg.setCornerRadius(dp(14));
        darkToastV.setBackground(tg); darkToastV.setVisibility(View.GONE);
        FrameLayout.LayoutParams tp = new FrameLayout.LayoutParams(MATCH, WRAP, Gravity.BOTTOM);
        tp.leftMargin = dp(16); tp.rightMargin = dp(16); tp.bottomMargin = dp(148);
        rootView.addView(darkToastV, tp);

        if (Build.VERSION.SDK_INT >= 23) {
            rootView.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
                @Override public WindowInsets onApplyWindowInsets(View v, WindowInsets ins) {
                    int top = ins.getSystemWindowInsetTop();
                    int nav = ins.getSystemWindowInsetBottom();
                    pageHost.setPadding(0, top, 0, 0);
                    FrameLayout.LayoutParams p = (FrameLayout.LayoutParams) rootView.getChildAt(1).getLayoutParams();
                    p.bottomMargin = dp(14) + nav;
                    rootView.getChildAt(1).setLayoutParams(p);
                    FrameLayout.LayoutParams q = (FrameLayout.LayoutParams) darkToastV.getLayoutParams();
                    q.bottomMargin = dp(148) + nav;
                    darkToastV.setLayoutParams(q);
                    FrameLayout.LayoutParams r = (FrameLayout.LayoutParams) refreshFabV.getLayoutParams();
                    r.bottomMargin = dp(92) + nav;
                    refreshFabV.setLayoutParams(r);
                    return ins;
                }
            });
        }
    }

    private void setSel(int i) {
        if (refreshFabV != null) refreshFabV.setVisibility(i == 4 ? View.GONE : View.VISIBLE);
                for (int k = 0; k < 5; k++) {
            View v = tabs[k]; if (v == null) continue;
            GradientDrawable g = new GradientDrawable();
            g.setColor(k == i ? 0xFFF8DCE5 : 0x00000000);
            g.setCornerRadius(dp(20));
            v.setBackground(g);
            Object tag = v.getTag();
            if (tag instanceof TextView) ((TextView) tag).setTextColor(k == i ? ACCENT : MUTED);
            View ic = ((LinearLayout) v).getChildAt(0);
            if (ic instanceof TabIcon) ((TabIcon) ic).setActive(k == i);
        }
    
    }

    private void doRefresh() {
        if (refreshing) return;
        setRefreshing(true);
        try {
            if (sel == 2) { renderLog(); h.postDelayed(stopRefresh, 420); }
            else { pullRemote(true); h.postDelayed(stopRefresh, 2200); }
        } catch (Throwable t) { setRefreshing(false); }
    }
    private final Runnable stopRefresh = new Runnable() {
        @Override public void run() { setRefreshing(false); }
    };
    private void setRefreshing(boolean on) {
        if (refreshFabV == null) return;
        refreshing = on;
        refreshIconV.setVisibility(on ? View.GONE : View.VISIBLE);
        refreshSpinV.setVisibility(on ? View.VISIBLE : View.GONE);
        refreshSpinV.clearAnimation();
        if (on) {
            RotateAnimation ra = new RotateAnimation(0f, 360f, Animation.RELATIVE_TO_SELF, 0.5f,
                    Animation.RELATIVE_TO_SELF, 0.5f);
            ra.setDuration(780); ra.setRepeatCount(Animation.INFINITE);
            ra.setInterpolator(new LinearInterpolator());
            refreshSpinV.startAnimation(ra);
        }
        refreshFabV.setAlpha(on ? 0.92f : 1f);
    }
    /** 任一页真实渲染完成就提前收起转圈，不等兜底计时。 */
    private void finishRefresh() {
        if (refreshing) { h.removeCallbacks(stopRefresh); h.post(stopRefresh); }
    }

    private void showPage(int i, boolean anim) {
        if (i < 0 || i > 4) return;
        for (int k = 0; k < 5; k++) pages[k].setVisibility(k == i ? View.VISIBLE : View.GONE);
        sel = i; setSel(i);
        if (anim) {
            View v = pages[i];
            v.setAlpha(0f); v.setTranslationY(dp(10));
            v.animate().alpha(1f).translationY(0f).setDuration(180)
                .setInterpolator(new DecelerateInterpolator()).start();
        }
        try { refreshInfo(); } catch (Throwable ignored) {}
        if (i == 1 || i == 3) pullRemote(false);
        if (i == 2) renderLog();
    }

    private View makePage(int idx) {
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(BG); sv.setVerticalScrollBarEnabled(false);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(18), dp(16), dp(128));
        sv.addView(box, new ScrollView.LayoutParams(MATCH, WRAP));
        if (idx == 0) fillTunnelPage(box);
        else if (idx == 1) fillNodePage(box);
        else if (idx == 2) fillLogPage(box);
        else if (idx == 3) fillMePage(box);
        else fillSetPage(box);
        return sv;
    }

    // ================================================================ ① 隧道页（图1/图2）
    private void fillTunnelPage(LinearLayout box) {
        box.addView(title("\u96a7\u9053\u7ba1\u7406", 22, true), lp(0, 0));
        box.addView(hair(12));

        searchV = new EditText(this);
        searchV.setHint("\u641c\u7d22\u96a7\u9053\u540d\u79f0\u3001\u57df\u540d\u6216 ID\u2026");
        searchV.setTextSize(13); searchV.setTextColor(TEXT);
        searchV.setHintTextColor(0xFFB9A8AF);
        searchV.setSingleLine(true);
        searchV.setPadding(dp(12), dp(10), dp(12), dp(10));
        GradientDrawable sg = new GradientDrawable();
        sg.setColor(CARD); sg.setCornerRadius(dp(12)); sg.setStroke(1, LINE);
        searchV.setBackground(sg);
        searchV.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable s) { filter = s.toString().trim(); renderTunnelCards(); }
        });
        box.addView(searchV, lp(0, 12));

        tunnelListV = new LinearLayout(this);
        tunnelListV.setOrientation(LinearLayout.VERTICAL);
        box.addView(tunnelListV, lp(0, 12));
        renderTunnelCards();
    }

    private void renderTunnelCards() {
        if (tunnelListV == null) return;
        tunnelListV.removeAllViews();
        int shown = 0;
        for (int i = 0; i < cards.size(); i++) {
            Card c = cards.get(i);
            if (filter.length() > 0 && !(c.name + " " + c.id + " " + c.domain + " " + c.node)
                    .toLowerCase().contains(filter.toLowerCase())) continue;
            tunnelListV.addView(tunnelCard(c), lp(0, shown == 0 ? 0 : 10));
            shown++;
        }
        if (shown == 0) {
            TextView t = sub(filter.length() > 0 ? "\u6ca1\u6709\u5339\u914d\u7684\u96a7\u9053"
                    : "\u6682\u65e0\u96a7\u9053\uff0c\u767b\u5f55\u540e\u4f1a\u81ea\u52a8\u62c9\u53d6\u5b98\u65b9\u5217\u8868", 13);
            t.setPadding(dp(4), dp(10), dp(4), dp(6));
            tunnelListV.addView(t, lp(0, 4));
        }
        finishRefresh();
    }

    private View tunnelCard(final Card c) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(15), dp(14), dp(15), dp(13));
        GradientDrawable g = new GradientDrawable();
        g.setColor(c.running ? 0xFFFCF4F7 : CARD);
        g.setCornerRadius(dp(16)); g.setStroke(1, c.running ? 0xFFF1D8E1 : LINE);
        card.setBackground(g);

        // 头部：圆形图标 + 「#ID 名称」+「类型 · 官方状态 · 本机状态」+ 来源标签
        LinearLayout head = row(null);
        head.setGravity(Gravity.CENTER_VERTICAL);
        String ty = c.type.toLowerCase();
        View icon = (ty.contains("tcp") || ty.contains("udp")) ? new NodeIcon(this) : new GlobeIcon(this);
        head.addView(icon, new LinearLayout.LayoutParams(dp(38), dp(38)));
        LinearLayout names = new LinearLayout(this);
        names.setOrientation(LinearLayout.VERTICAL);
        names.setPadding(dp(11), 0, 0, 0);
        TextView nm = new TextView(this);
        SpannableStringBuilder sb = new SpannableStringBuilder(c.title());
        if (c.id.length() > 0)
            sb.setSpan(new ForegroundColorSpan(0xFF9B4A63), 0, ("#" + c.id).length(),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        nm.setText(sb); nm.setTextSize(16); nm.setTextColor(TEXT);
        nm.setTypeface(Typeface.DEFAULT_BOLD);
        nm.setSingleLine(true); nm.setEllipsize(android.text.TextUtils.TruncateAt.END);
        names.addView(nm, new LinearLayout.LayoutParams(MATCH, WRAP));
        StringBuilder st = new StringBuilder();
        if (c.type.length() > 0) st.append(c.type.toUpperCase());
        String off = c.official.length() > 0 ? c.official : "\u72b6\u6001\u672a\u77e5";
        st.append(st.length() > 0 ? "  \u00b7  " : "").append(off);
        if (c.local.length() > 0) st.append("  \u00b7  ").append(c.local);
        names.addView(sub(st.toString(), 12), lp(0, 3));
        head.addView(names, new LinearLayout.LayoutParams(0, WRAP, 1));

        card.addView(head, new LinearLayout.LayoutParams(MATCH, WRAP));
        card.addView(hair(12));

        // 节点：参考图里是一句「节点：xxx」
        if (c.node.length() > 0)
            card.addView(title("\u8282\u70b9\uff1a" + c.node, 14, false), lp(0, 10));

        // 连接行：HTTP 给可点域名；端口型给「远程端口：x（本地 y）」；CPO 只给本地
        String local = c.extra.length() > 0 ? c.extra.split("  \u00b7")[0].trim() : "";
        String dom = c.domain;
        boolean portLike = dom.length() > 0;
        for (int i = 0; i < dom.length(); i++) {
            if (!Character.isDigit(dom.charAt(i))) { portLike = false; break; }
        }
        boolean httpLike = ty.contains("http");
        if (dom.length() > 0 && httpLike && !portLike) {
            TextView d = title("\u2197  " + dom, 14, false);
            d.setTextColor(ACCENT);
            d.setSingleLine(true); d.setEllipsize(android.text.TextUtils.TruncateAt.END);
            d.setPaintFlags(d.getPaintFlags() | android.graphics.Paint.UNDERLINE_TEXT_FLAG);
            d.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { openUrl(c.domain); }
            });
            card.addView(d, lp(0, 8));
        } else if (portLike) {
            card.addView(title("\u8fdc\u7aef\u7aef\u53e3\uff1a" + dom
                    + (local.length() > 0 ? "\uff08\u672c\u5730 " + local + "\uff09" : ""), 13, false), lp(0, 8));
        } else if (dom.length() > 0) {
            card.addView(title("\u8fde\u63a5\uff1a" + dom
                    + (local.length() > 0 ? "  \u00b7  \u672c\u5730 " + local : ""), 13, false), lp(0, 8));
        } else if (local.length() > 0) {
            card.addView(title("\u672c\u5730 " + local, 13, false), lp(0, 8));
        }

        LinearLayout ops = row(null);
        ops.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(WRAP, WRAP);
        bp.topMargin = dp(14);
        ops.addView(pill(c.running ? "\u25a0  \u505c\u6b62" : "\u25b6  \u542f\u52a8",
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        if (c.running) stopFor(c.src); else startFor(c.src, c.name);
                    }
                }), bp);
        ops.addView(new LinearLayout(this), new LinearLayout.LayoutParams(0, 1, 1));
        TextView more = title("\u22ee", 20, false);
        more.setPadding(dp(12), dp(6), dp(4), dp(6));
        more.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { tunnelMenu(c); }
        });
        ops.addView(more, new LinearLayout.LayoutParams(WRAP, WRAP));
        card.addView(ops, new LinearLayout.LayoutParams(MATCH, WRAP));
        return card;
    }

    /** TCP/UDP 用节点树图标，对齐参考图第二张卡。 */
    private static final class NodeIcon extends View {
        private final Paint f = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint l = new Paint(Paint.ANTI_ALIAS_FLAG);
        NodeIcon(Context c) {
            super(c);
            f.setStyle(Paint.Style.FILL); f.setColor(0xFFF1DDE4);
            l.setStyle(Paint.Style.STROKE); l.setStrokeWidth(1.6f); l.setColor(0xFFB8657C);
        }
        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), q = Math.min(w, h) * 0.085f;
            c.drawCircle(w / 2f, h * 0.27f, q, f);
            c.drawCircle(w * 0.26f, h * 0.72f, q, f);
            c.drawCircle(w * 0.74f, h * 0.72f, q, f);
            c.drawLine(w / 2f, h * 0.27f, w * 0.26f, h * 0.72f, l);
            c.drawLine(w / 2f, h * 0.27f, w * 0.74f, h * 0.72f, l);
        }
    }

    private void tunnelMenu(final Card c) {
        java.util.List<String> items = new java.util.ArrayList<String>();
        java.util.List<Runnable> acts = new java.util.ArrayList<Runnable>();
        if (c.domain.length() > 0) {
            items.add("\u6253\u5f00 " + c.domain);
            acts.add(new Runnable() { @Override public void run() { openUrl(c.domain); } });
            items.add("\u590d\u5236\u8fde\u63a5\u5730\u5740");
            acts.add(new Runnable() { @Override public void run() { copy(c.domain); toast("\u5df2\u590d\u5236\u5730\u5740"); } });
        }
        items.add("\u5237\u65b0\u5217\u8868");
        acts.add(new Runnable() { @Override public void run() { pullRemote(true); } });
        items.add("\u590d\u5236\u96a7\u9053\u540d");
        acts.add(new Runnable() { @Override public void run() { copy(c.name); toast("\u5df2\u590d\u5236\u96a7\u9053\u540d"); } });
        final Runnable[] arr = acts.toArray(new Runnable[0]);
        new AlertDialog.Builder(this).setTitle(c.title())
            .setItems(items.toArray(new String[0]), new DialogInterface.OnClickListener() {
                @Override public void onClick(DialogInterface d, int w) { if (w < arr.length) arr[w].run(); }
            }).setNegativeButton("\u53d6\u6d88", null).show();
    }

    private void openUrl(String u) {
        try {
            if (!u.startsWith("http")) u = "http://" + u;
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(u)));
        } catch (Throwable t) { toast("\u65e0\u6cd5\u6253\u5f00\u5730\u5740"); }
    }
    private void copy(String s) {
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            cm.setPrimaryClip(ClipData.newPlainText("launcher", s));
        } catch (Throwable ignored) {}
    }

    /** 图2 那种深色底部提示，不挡 Dock。 */
    private void darkToast(String s) {
        try {
            darkToastV.setText(s); darkToastV.setVisibility(View.VISIBLE);
            darkToastV.setAlpha(0f); darkToastV.animate().alpha(1f).setDuration(160).start();
            h.removeCallbacks(hideToast); h.postDelayed(hideToast, 2600);
        } catch (Throwable ignored) { toast(s); }
    }
    private final Runnable hideToast = new Runnable() {
        @Override public void run() {
            try {
                darkToastV.animate().alpha(0f).setDuration(180).withEndAction(new Runnable() {
                    @Override public void run() { darkToastV.setVisibility(View.GONE); }
                }).start();
            } catch (Throwable ignored) {}
        }
    };

    // ================================================================ ② 节点页（图5）
    private void fillNodePage(LinearLayout box) {
        box.addView(title("\u8282\u70b9\u76d1\u63a7", 22, true), lp(0, 0));
        box.addView(hair(12));
        nodeCountV = title("\u8282\u70b9\u5217\u8868 (0)", 14, true);
        nodeCountV.setTextColor(ACCENT);
        box.addView(nodeCountV, lp(0, 12));
        cfgV = sub("", 12); box.addView(cfgV, lp(0, 5));
        stateV = sub("", 12); box.addView(stateV, lp(0, 3));
        nodeListV = new LinearLayout(this);
        nodeListV.setOrientation(LinearLayout.VERTICAL);
        box.addView(nodeListV, lp(0, 10));
        renderNodeCards();
    }

    private void renderNodeCards() {
        if (nodeListV == null) return;
        nodeListV.removeAllViews();
        if (nodeCountV != null) nodeCountV.setText("\u8282\u70b9\u5217\u8868 (" + nodes.size() + ")");
        for (int i = 0; i < nodes.size(); i++) {
            NodeCard n = nodes.get(i);
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(dp(13), dp(11), dp(13), dp(11));
            GradientDrawable g = new GradientDrawable();
            g.setColor(CARD); g.setCornerRadius(dp(14)); g.setStroke(1, LINE);
            card.setBackground(g);

            LinearLayout head = row(null);
            head.setGravity(Gravity.CENTER_VERTICAL);
            String h = (n.id.length() > 0 ? "#" + n.id + "  " : "") + (n.name.length() > 0 ? n.name : "\u8282\u70b9");
            TextView ht = title(h, 16, true);
            ht.setTextColor(ACCENT);
            LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(0, WRAP, 1);
            head.addView(ht, hp);
            if (n.state.length() > 0) {
                TextView st = title(n.state, 13, false);
                st.setTextColor(n.state.contains("\u79bb\u7ebf") ? 0xFFCC5566 : 0xFF5B9E76);
                head.addView(st, new LinearLayout.LayoutParams(WRAP, WRAP));
            }
            if (false) {
                TextView tg = chip(n.src);
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(WRAP, WRAP);
                p.leftMargin = dp(8); head.addView(tg, p);
            }
            card.addView(head, new LinearLayout.LayoutParams(MATCH, WRAP));

            StringBuilder m = new StringBuilder();
            if (n.tunnel.length() > 0) m.append("\u96a7\u9053 ").append(n.tunnel);
            if (n.conn.length() > 0) m.append(m.length() > 0 ? " \u00b7 " : "").append("\u8fde\u63a5 ").append(n.conn);
            if (n.load.length() > 0) m.append(m.length() > 0 ? " \u00b7 " : "").append(n.load).append(" \u8d1f\u8f7d");
            if (m.length() > 0) card.addView(sub(m.toString(), 11), lp(0, 8));
            if (n.load.length() > 0 && isNumber(n.load.replace("%", "").trim()))
                card.addView(loadBar(Integer.parseInt(n.load.replace("%", "").trim())), lp(0, 10));
            card.addView(hair(8));
            if (n.proto.length() > 0) card.addView(kv("\u652f\u6301\u534f\u8bae", n.proto));
            if (n.uptime.length() > 0) card.addView(kv("\u8fd0\u884c\u65f6\u957f", n.uptime));
            if (n.traffic.length() > 0) card.addView(kv("\u4eca\u65e5\u6d41\u91cf", n.traffic));
            nodeListV.addView(card, lp(0, i == 0 ? 0 : 8));
        }
        if (nodes.isEmpty()) {
            TextView t = sub("\u5b98\u65b9\u672a\u8fd4\u56de\u8282\u70b9\u6570\u636e\uff0c\u4e0d\u5c55\u793a\u5047\u5217\u8868", 13);
            t.setPadding(dp(4), dp(10), dp(4), dp(6));
            nodeListV.addView(t, lp(0, 4));
        }
        finishRefresh();
    }

    private View kv(String k, String v) {
        LinearLayout r = row(null);
        r.setPadding(0, dp(4), 0, 0);
        r.addView(sub(k, 14), new LinearLayout.LayoutParams(0, WRAP, 1));
        TextView x = title(v, 14, false);
        r.addView(x, new LinearLayout.LayoutParams(0, WRAP, 1));
        return r;
    }
    private View loadBar(int pct) {
        View track = new View(this) {
            @Override protected void onDraw(Canvas c) {
                super.onDraw(c);
                Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
                p.setColor(0xFFF0E1E6);
                c.drawRoundRect(0, 0, getWidth(), getHeight(), getHeight() / 2, getHeight() / 2, p);
                p.setColor(0xFFA8D5BC);
                float w = getWidth() * Math.max(0, Math.min(100, pct)) / 100f;
                if (w > 0) c.drawRoundRect(0, 0, w, getHeight(), getHeight() / 2, getHeight() / 2, p);
            }
        };
        track.setBackgroundColor(Color.TRANSPARENT);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(MATCH, dp(5));
        track.setLayoutParams(p);
        return track;
    }
    private boolean isNumber(String s) {
        try { Integer.parseInt(s); return true; } catch (Throwable t) { return false; }
    }

    // ================================================================ ③ 我的页（图6）
    private void fillMePage(LinearLayout box) {
        box.addView(title("\u7528\u6237\u4e2d\u5fc3", 22, true), lp(0, 0));
        box.addView(hair(12));
        userBoxV = new LinearLayout(this);
        userBoxV.setOrientation(LinearLayout.VERTICAL);
        box.addView(userBoxV, lp(0, 14));
        box.addView(btn("\u9000\u51fa\u767b\u5f55", false, new View.OnClickListener() {
            @Override public void onClick(View v) { logout(); }
        }), lp(0, 10));
        renderUser();
    }

    private void renderUser() {
        if (userBoxV == null) return;
        userBoxV.removeAllViews();
        if (true) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(13), dp(12), dp(13), dp(12));
        GradientDrawable g = new GradientDrawable();
        g.setColor(PINKBG); g.setCornerRadius(dp(14)); g.setStroke(1, 0xFFF2CBD7);
        card.setBackground(g);

        LinearLayout head = row(null);
        head.setGravity(Gravity.CENTER_VERTICAL);
        if (userTitle.length() > 0) {
            TextView av = new TextView(this);
            av.setText(userTitle.substring(0, 1).toUpperCase());
            av.setTextSize(18); av.setTextColor(0xFFFFFFFF); av.setGravity(Gravity.CENTER);
            GradientDrawable ag = new GradientDrawable();
            ag.setColor(ACCENT); ag.setCornerRadius(dp(30));
            av.setBackground(ag);
            head.addView(av, new LinearLayout.LayoutParams(dp(42), dp(42)));
        }
        LinearLayout names = new LinearLayout(this);
        names.setOrientation(LinearLayout.VERTICAL);
        names.setPadding(dp(14), 0, 0, 0);
        if (userTitle.length() > 0) names.addView(title(userTitle, 18, true), lp(0, 0));
        if (userMail.length() > 0) names.addView(sub(userMail, 13), lp(0, 4));
        if (userTitle.length() == 0 && userMail.length() == 0)
            names.addView(sub("\u672a\u767b\u5f55\u6216\u5b98\u65b9\u672a\u8fd4\u56de\u8d26\u53f7\u8d44\u6599", 14), lp(0, 0));
        head.addView(names, new LinearLayout.LayoutParams(0, WRAP, 1));
        card.addView(head, new LinearLayout.LayoutParams(MATCH, WRAP));

        java.util.ArrayList<String> keys = new java.util.ArrayList<String>(userFields.keySet());
        int i = 0;
        while (i < keys.size()) {
            boolean wide = wideKey(keys.get(i));
            int cols = (!wide && i + 1 < keys.size() && !wideKey(keys.get(i + 1))) ? 2 : 1;
            LinearLayout line = new LinearLayout(this);
            line.setOrientation(LinearLayout.HORIZONTAL);
            line.setPadding(0, dp(8), 0, 0);
            for (int k = 0; k < cols; k++) {
                String key = keys.get(i + k);
                LinearLayout cell = new LinearLayout(this);
                cell.setOrientation(LinearLayout.VERTICAL);
                cell.addView(sub(key, 11), lp(0, 0));
                TextView val = title(userFields.get(key), 13, true);
                val.setSingleLine(true);
                val.setEllipsize(android.text.TextUtils.TruncateAt.END);
                cell.addView(val, lp(0, 3));
                line.addView(cell, new LinearLayout.LayoutParams(0, WRAP, 1));
            }
            card.addView(line, new LinearLayout.LayoutParams(MATCH, WRAP));
            i += cols;
        }
        userBoxV.addView(card, lp(0, 0));
        LinearLayout chmActions = new LinearLayout(this);
        chmActions.setOrientation(LinearLayout.HORIZONTAL);
        chmActions.setPadding(0, dp(12), 0, 0);
        View a1 = btn("\u767b\u5f55 / \u5207\u6362 CHM", false, new View.OnClickListener() {
            @Override public void onClick(View v) { loginDialog(); }
        });
        LinearLayout.LayoutParams p1 = new LinearLayout.LayoutParams(0, WRAP, 1);
        p1.rightMargin = dp(6); chmActions.addView(a1, p1);
        View a2 = btn("\u6253\u5f00 ChmlFrp \u5b98\u7f51", false, new View.OnClickListener() {
            @Override public void onClick(View v) { openPanel(); }
        });
        LinearLayout.LayoutParams p2 = new LinearLayout.LayoutParams(0, WRAP, 1);
        p2.leftMargin = dp(6); chmActions.addView(a2, p2);
        card.addView(chmActions, new LinearLayout.LayoutParams(MATCH, WRAP));

        }

        finishRefresh();
    }

    // ================================================================ ④ 日志页（图7 + 图8）
    private void fillLogPage(LinearLayout box) {
        box.addView(title("\u8fd0\u884c\u65e5\u5fd7", 22, true), lp(0, 0));
        box.addView(hair(12));
        eventListV = new LinearLayout(this);
        eventListV.setOrientation(LinearLayout.VERTICAL);
        box.addView(eventListV, lp(0, 12));
        LinearLayout r = row(box);
        r.addView(btn("\u590d\u5236\u5168\u90e8", false, new View.OnClickListener() {
            @Override public void onClick(View v) { copy(readLogText()); toast("\u5df2\u590d\u5236\u65e5\u5fd7"); }
        }), lpw());
        r.addView(btn("\u5bfc\u51fa", false, new View.OnClickListener() {
            @Override public void onClick(View v) { exportLog(); }
        }), lpw());
        r.addView(btn("\u6e05\u7a7a", false, new View.OnClickListener() {
            @Override public void onClick(View v) { clearLog(); }
        }), lpw());
        renderLog();
    }

    private String readLogText() {
        try {
            java.io.File f = new java.io.File(getFilesDir(), "runtime.log");
            if (!f.exists()) return "";
            java.io.BufferedReader r = new java.io.BufferedReader(new java.io.FileReader(f));
            StringBuilder b = new StringBuilder();
            String l;
            while ((l = r.readLine()) != null) b.append(l).append('\n');
            r.close(); return b.toString();
        } catch (Throwable t) { return ""; }
    }
    private java.util.List<String> logLines() {
        java.util.ArrayList<String> out = new java.util.ArrayList<String>();
        String s = readLogText();
        if (s.length() == 0) return out;
        String[] a = s.split("\n");
        int from = Math.max(0, a.length - 120);
        for (int i = from; i < a.length; i++) if (a[i].trim().length() > 0) out.add(a[i]);
        return out;
    }
    private String levelOf(String s) {
        String l = s.toLowerCase();
        if (l.contains("error") || l.contains("fatal") || l.contains("\u5931\u8d25") || l.contains("\u9519\u8bef") || l.contains("\u5f02\u5e38")) return "ERROR";
        if (l.contains("warn") || l.contains("\u8b66\u544a") || l.contains("\u91cd\u8fde")) return "WARN";
        return "INFO";
    }

    /** 把一行原始日志拆成 时间 / 级别 / 来源 / 正文，白卡只显示正文，不再重复时间戳。 */
    private static final class LogLine {
        String time = "", level = "INFO", tag = "\u672c\u673a\u5b88\u62a4\u8fdb\u7a0b", msg = "";
    }
    private static boolean isKnownTag(String t) {
        String l = t.toLowerCase();
        return l.contains("service") || l.contains("daemon") || l.contains("frpc")
                || l.contains("cpolar") || t.contains("\u5b88\u62a4") || t.equals("APP");
    }
    private LogLine parseLine(String s) {
        LogLine l = new LogLine();
        try {
            java.util.regex.Matcher m = java.util.regex.Pattern.compile(
                "^(\\d{4}[-/]\\d{1,2}[-/]\\d{1,2}\\s+\\d{1,2}:\\d{2}(?::\\d{2})?)\\s+([IWEDV])\\s+(?:(\\S{1,18})\\s+)?(.*)$"
            ).matcher(s);
            if (m.find()) {
                String full = m.group(1);
                java.util.regex.Matcher tm = java.util.regex.Pattern
                        .compile("(\\d{1,2}:\\d{2}(?::\\d{2})?)").matcher(full);
                l.time = tm.find() ? tm.group(1) : full;
                String g3 = m.group(3);
                if (g3 != null && g3.length() > 0 && isKnownTag(g3)) {
                    l.tag = g3; l.msg = m.group(4).trim();
                } else {
                    l.msg = ((g3 != null ? g3 + " " : "") + m.group(4)).trim();
                }
            } else {
                l.msg = s.trim();
                l.time = timeOf(s);
            }
        } catch (Throwable ignored) { l.msg = s.trim(); l.time = timeOf(s); }
        if (l.msg.length() == 0) l.msg = s.trim();
        l.level = levelOf(s);
        return l;
    }

    private void renderLog() {
        if (eventListV == null) return;
        eventListV.removeAllViews();
        java.util.List<String> lines = logLines();
        if (lines.isEmpty()) {
            eventListV.addView(sub("\u6682\u65e0\u8fd0\u884c\u65e5\u5fd7\uff0c\u542f\u52a8\u4e00\u6b21\u96a7\u9053\u540e\u4f1a\u5728\u8fd9\u91cc\u8bb0\u5f55", 11), lp(0, 4));
            finishRefresh();
            return;
        }
        int first = Math.max(0, lines.size() - 10);
        for (int i = lines.size() - 1; i >= first; i--) {
            LogLine l = parseLine(lines.get(i));
            LinearLayout c = new LinearLayout(this);
            c.setOrientation(LinearLayout.VERTICAL);
            c.setPadding(dp(11), dp(8), dp(11), dp(8));
            GradientDrawable g = new GradientDrawable();
            g.setColor(CARD); g.setCornerRadius(dp(12)); g.setStroke(1, LINE);
            c.setBackground(g);

            LinearLayout head = row(null);
            head.setGravity(Gravity.CENTER_VERTICAL);
            TextView tv = title(l.tag, 11, true);
            tv.setSingleLine(true);
            tv.setEllipsize(android.text.TextUtils.TruncateAt.END);
            head.addView(tv, new LinearLayout.LayoutParams(0, WRAP, 1));
            head.addView(sub(l.time, 9), new LinearLayout.LayoutParams(WRAP, WRAP));
            TextView chipV = chip(l.level);
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(WRAP, WRAP);
            cp.leftMargin = dp(7); head.addView(chipV, cp);
            c.addView(head, new LinearLayout.LayoutParams(MATCH, WRAP));

            TextView body = title(l.msg, 11, false);
            body.setMaxLines(2);
            body.setEllipsize(android.text.TextUtils.TruncateAt.END);
            body.setLineSpacing(dp(2), 1f);
            body.setTextColor(TEXT);
            c.addView(body, lp(0, 5));
            eventListV.addView(c, lp(0, 6));
        }
        finishRefresh();
    }
    private String timeOf(String s) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\d{1,2}:\\d{2}(?::\\d{2})?)").matcher(s);
        if (m.find()) return m.group(1);
        return new java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.getDefault()).format(new java.util.Date());
    }

    private void clearLog() {
        try { new java.io.File(getFilesDir(), "runtime.log").delete(); } catch (Throwable ignored) {}
        log("\u65e5\u5fd7\u5df2\u6e05\u7a7a"); renderLog();
    }
    private void exportLog() {
        try {
            java.io.File f = new java.io.File(getFilesDir(), "log-export.txt");
            java.io.FileOutputStream os = new java.io.FileOutputStream(f);
            os.write(readLogText().getBytes("UTF-8")); os.close();
            toast("\u5df2\u5bfc\u51fa\u5230\u672c\u673a\u79c1\u6709\u76ee\u5f55 log-export.txt");
        } catch (Throwable t) { toast("\u5bfc\u51fa\u5931\u8d25\uff1a" + t.getMessage()); }
    }

    // ================================================================ ⑤ 设置页
    private void fillSetPage(LinearLayout box) {
        box.addView(title("\u8bbe\u7f6e", 25, true), lp(0, 0));
        box.addView(hair(16));
        LinearLayout c = card(box);
        c.addView(title("\u5e94\u7528\u66f4\u65b0", 16, true), lp(0, 0));
        c.addView(btn("\u68c0\u67e5\u66f4\u65b0", false, new View.OnClickListener() {
            @Override public void onClick(View v) { checkUpdate(); }
        }), lp(0, 10));
        c.addView(btn("\u8054\u7cfb\u4f5c\u8005 \u00b7 QQ", false, new View.OnClickListener() {
            @Override public void onClick(View v) { openQq(); }
        }), lp(0, 8));
    }

    // ================================================================ 控件工具
    private TextView title(String s, int size, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s); t.setTextSize(size); t.setTextColor(TEXT);
        t.setTypeface(null, bold ? Typeface.BOLD : Typeface.NORMAL);
        return t;
    }
    private TextView sub(String s, int size) {
        TextView t = new TextView(this);
        t.setText(s); t.setTextSize(size); t.setTextColor(MUTED);
        return t;
    }
    private View hair(int top) {
        View v = new View(this); v.setBackgroundColor(LINE);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(MATCH, 1);
        p.topMargin = dp(top); v.setLayoutParams(p);
        return v;
    }
    private LinearLayout card(LinearLayout parent) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(16), dp(16), dp(16), dp(16));
        GradientDrawable g = new GradientDrawable();
        g.setColor(CARD); g.setCornerRadius(dp(18)); g.setStroke(1, LINE);
        c.setBackground(g);
        if (parent != null) parent.addView(c, lp(0, 12));
        return c;
    }
    private LinearLayout row(LinearLayout parent) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        if (parent != null) parent.addView(r, lp(0, 8));
        return r;
    }
    private View btn(String s, boolean primary, View.OnClickListener l) {
        TextView t = new TextView(this);
        t.setText(s); t.setTextSize(13); t.setGravity(Gravity.CENTER);
        t.setTextColor(primary ? Color.WHITE : ACCENT);
        t.setPadding(dp(11), dp(9), dp(11), dp(9));
        GradientDrawable g = new GradientDrawable();
        g.setColor(primary ? ACCENT : CARD);
        g.setCornerRadius(dp(12)); g.setStroke(1, primary ? ACCENT : LINE);
        t.setBackground(g); t.setOnClickListener(l);
        return t;
    }
    private View pill(String s, View.OnClickListener l) {
        TextView t = new TextView(this);
        t.setText(s); t.setTextSize(13); t.setTextColor(0xFF7A4052);
        t.setPadding(dp(20), dp(8), dp(20), dp(8));
        GradientDrawable g = new GradientDrawable();
        g.setColor(0xFFF6E0E8); g.setCornerRadius(dp(16));
        t.setBackground(g); t.setOnClickListener(l);
        return t;
    }
    private TextView chip(String s) {
        TextView t = new TextView(this);
        t.setText(s); t.setTextSize(11); t.setTextColor(ACCENT);
        t.setPadding(dp(9), dp(4), dp(9), dp(4));
        GradientDrawable g = new GradientDrawable();
        g.setColor(0xFFFBE3EA); g.setCornerRadius(dp(9));
        t.setBackground(g);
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
        try { appendLog(s); } catch (Throwable ignored) {}
    }
    private void log(String s) { try { appendLog(s); } catch (Throwable ignored) {} }
    private void appendLog(String s) {
        try {
            java.io.File f = new java.io.File(getFilesDir(), "runtime.log");
            java.io.FileOutputStream os = new java.io.FileOutputStream(f, true);
            os.write((new java.text.SimpleDateFormat("yyyy/MM/dd HH:mm:ss", java.util.Locale.getDefault())
                    .format(new java.util.Date()) + "  I  " + s + "\n").getBytes("UTF-8"));
            os.close();
        } catch (Throwable ignored) {}
    }

    /** 静态刷新箭头。 */
    private static final class RefreshIcon extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        RefreshIcon(Context c) {
            super(c); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2.2f);
            p.setColor(0xFFB8657C); p.setStrokeCap(Paint.Cap.ROUND);
        }
        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), cx = w / 2f, cy = h / 2f, r = Math.min(w, h) / 2f - 3;
            android.graphics.RectF o = new android.graphics.RectF(cx - r, cy - r, cx + r, cy + r);
            c.drawArc(o, -35, 285, false, p);
            double a = Math.toRadians(250);
            float ex = (float) (cx + r * Math.cos(a)), ey = (float) (cy + r * Math.sin(a));
            Path t = new Path();
            t.moveTo(ex - 4, ey - 5); t.lineTo(ex + 4, ey - 1); t.lineTo(ex - 2, ey + 5);
            c.drawPath(t, p);
        }
    }
    /** 转圈圈：一段圆弧，靠 RotateAnimation 无限旋转。 */
    private static final class SpinnerIcon extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        SpinnerIcon(Context c) {
            super(c); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2.6f);
            p.setColor(0xFFB8657C); p.setStrokeCap(Paint.Cap.ROUND);
        }
        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), cx = w / 2f, cy = h / 2f, r = Math.min(w, h) / 2f - 3;
            android.graphics.RectF o = new android.graphics.RectF(cx - r, cy - r, cx + r, cy + r);
            c.drawArc(o, -90, 250, false, p);
        }
    }

    /** 圆形地球线性图标：淡粉底 + 细线经纬，不用 emoji、不用图片资源。 */
    private static final class GlobeIcon extends View {
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
        GlobeIcon(Context c) {
            super(c);
            fill.setStyle(Paint.Style.FILL); fill.setColor(0xFFF7E4EB);
            line.setStyle(Paint.Style.STROKE); line.setStrokeWidth(1.6f);
            line.setColor(0xFFB8657C); line.setStrokeCap(Paint.Cap.ROUND);
        }
        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), cx = w / 2f, cy = h / 2f;
            float r = Math.min(w, h) / 2f - 2;
            c.drawCircle(cx, cy, r, fill);
            c.drawCircle(cx, cy, r - 4, line);
            c.drawLine(cx - r + 4, cy, cx + r - 4, cy, line);
            c.drawLine(cx, cy - r + 4, cx, cy + r - 4, line);
            android.graphics.RectF o = new android.graphics.RectF(
                    cx - (r - 4) * .46f, cy - r + 4, cx + (r - 4) * .46f, cy + r - 4);
            c.drawOval(o, line);
        }
    }

    // ================================================================ 悬浮 Dock
    private View tabItem(String label, final int idx) {
        LinearLayout v = new LinearLayout(this);
        v.setOrientation(LinearLayout.VERTICAL); v.setGravity(Gravity.CENTER);
        v.setPadding(dp(2), dp(4), dp(2), dp(4));
        v.addView(new TabIcon(this, idx), new LinearLayout.LayoutParams(dp(22), dp(22)));
        TextView t = new TextView(this);
        t.setText(label); t.setTextSize(10); t.setGravity(Gravity.CENTER);
        t.setTextColor(MUTED);
        v.addView(t, lp(0, 2));
        v.setTag(t);
        v.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View x) { if (idx != sel) showPage(idx, true); }
        });
        return v;
    }
    private static final class TabIcon extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int type; private boolean active;
        TabIcon(Context c, int t) {
            super(c); type = t; p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(2.2f); p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeJoin(Paint.Join.ROUND);
        }
        void setActive(boolean a) { active = a; invalidate(); }
        @Override protected void onDraw(Canvas c) {
            p.setColor(active ? 0xFFB8657C : 0xFFA99AA0);
            float w = getWidth(), h = getHeight(), cx = w / 2f, cy = h / 2f;
            Path path = new Path();
            if (type == 0) {
                c.drawRoundRect(w * .18f, h * .20f, w * .82f, h * .44f, 3, 3, p);
                c.drawRoundRect(w * .18f, h * .56f, w * .82f, h * .80f, 3, 3, p);
                c.drawCircle(w * .30f, h * .32f, 1.6f, p);
                c.drawCircle(w * .30f, h * .68f, 1.6f, p);
            } else if (type == 1) {
                path.moveTo(w * .12f, h * .64f); path.lineTo(w * .32f, h * .32f);
                path.lineTo(w * .50f, h * .68f); path.lineTo(w * .68f, h * .28f);
                path.lineTo(w * .88f, h * .56f); c.drawPath(path, p);
            } else if (type == 2) {
                c.drawRoundRect(w * .22f, h * .14f, w * .78f, h * .86f, 3, 3, p);
                c.drawLine(w * .34f, h * .36f, w * .66f, h * .36f, p);
                c.drawLine(w * .34f, h * .52f, w * .66f, h * .52f, p);
                c.drawLine(w * .34f, h * .68f, w * .56f, h * .68f, p);
            } else if (type == 3) {
                c.drawCircle(cx, h * .34f, w * .13f, p);
                path.moveTo(w * .22f, h * .82f);
                path.quadTo(w * .22f, h * .56f, cx, h * .56f);
                path.quadTo(w * .78f, h * .56f, w * .78f, h * .82f);
                c.drawPath(path, p);
            } else {
                c.drawCircle(cx, cy, w * .20f, p); c.drawCircle(cx, cy, w * .07f, p);
                for (int k = 0; k < 8; k++) {
                    double a = Math.PI * 2 * k / 8;
                    c.drawLine(cx + (float) Math.cos(a) * w * .27f, cy + (float) Math.sin(a) * w * .27f,
                               cx + (float) Math.cos(a) * w * .37f, cy + (float) Math.sin(a) * w * .37f, p);
                }
            }
        }
    }

    // ================================================================ 账号 / 刷新
    private void refreshInfo() {
        try {
            String t = token();
            if (accV != null) accV.setText(t.length() > 0 ? "\u5df2\u767b\u5f55 \u00b7 " + mask(t) : "\u672a\u767b\u5f55");
            if (cfgV != null) cfgV.setText(configText());
            if (stateV != null) stateV.setText(stateText());
        } catch (Throwable ignored) {}
    }
    private String mask(String t) {
        if (t.length() <= 8) return "****";
        return t.substring(0, 4) + "\u2026" + t.substring(t.length() - 4);
    }
    private void logout() {
        sp.edit().remove("token").remove("oauthRefresh").remove("oauthState").remove("oauthVerifier").commit();
        getSharedPreferences("chmlfrp", MODE_PRIVATE).edit().remove("token").commit();
        getSharedPreferences("cpolar", MODE_PRIVATE).edit().remove("token").commit();
        userTitle = ""; userMail = ""; userFields.clear(); cards.clear(); nodes.clear();
        
        refreshInfo(); renderUser(); renderTunnelCards(); renderNodeCards();
        toast("\u5df2\u9000\u51fa\u767b\u5f55");
    }
    private void loginDialog() {
        LinearLayout b = new LinearLayout(this);
        b.setOrientation(LinearLayout.VERTICAL);
        b.setPadding(dp(18), dp(8), dp(18), dp(6));
        b.addView(sub("\u4ee4\u724c\u53ea\u4fdd\u5b58\u5728\u672c\u673a\uff0c\u4e0d\u4f1a\u4e0a\u4f20\u3002", 11), lp(0, 0));
        b.addView(btn("OAuth \u6388\u6743\u767b\u5f55", true, new View.OnClickListener() {
            @Override public void onClick(View v) { startOAuth(); }
        }), lp(0, 10));
        b.addView(btn("\u7c98\u8d34\u4ee4\u724c", false, new View.OnClickListener() {
            @Override public void onClick(View v) { pasteTokenDialog(); }
        }), lp(0, 6));
        b.addView(btn("\u6253\u5f00 ChmlFrp \u5b98\u7f51", false, new View.OnClickListener() {
            @Override public void onClick(View v) { openPanel(); }
        }), lp(0, 6));

        AlertDialog dlg = new AlertDialog.Builder(this).setTitle("\u8d26\u53f7\u767b\u5f55").setView(b)
            .setNegativeButton("\u53d6\u6d88", null).show();
        try { dlg.getButton(DialogInterface.BUTTON_NEGATIVE).setTextColor(ACCENT); }
        catch (Throwable ignored) {}
    }
    private void pasteTokenDialog() {
        final EditText e = new EditText(this);
        e.setHint("粘贴 Access Token"); e.setPadding(dp(14), dp(12), dp(14), dp(12));
        new AlertDialog.Builder(this).setTitle("\u7c98\u8d34\u4ee4\u724c").setView(e)
            .setPositiveButton("\u4fdd\u5b58", new DialogInterface.OnClickListener() {
                @Override public void onClick(DialogInterface d, int w) {
                    String t = e.getText().toString().trim();
                    if (t.length() < 8) { toast("\u4ee4\u724c\u592a\u77ed"); return; }
                    saveLogin(t); refreshInfo(); afterLogin(); toast("\u5df2\u4fdd\u5b58\u4ee4\u724c");
                }
            }).setNegativeButton("\u53d6\u6d88", null).show();
    }

    private void openPanel() {
        try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://panel.chmlfrp.net/"))); }
        catch (Throwable t) { toast("\u65e0\u6cd5\u6253\u5f00\u6d4f\u89c8\u5668"); }
    }

    // ================================================================ 检查更新 / 联系作者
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
                            new AlertDialog.Builder(MainActivity.this).setTitle("\u68c0\u67e5\u66f4\u65b0").setMessage(msg)
                                .setPositiveButton("\u6253\u5f00\u4e0b\u8f7d\u9875", new DialogInterface.OnClickListener() {
                                    @Override public void onClick(DialogInterface d, int w) {
                                        try {
                                            String u = info.htmlUrl.length() > 0 ? info.htmlUrl : UpdateChecker.LATEST_URL;
                                            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(u)));
                                        } catch (Throwable t) { toast("\u65e0\u6cd5\u6253\u5f00\u6d4f\u89c8\u5668"); }
                                    }
                                }).setNegativeButton("\u5173\u95ed", null).show();
                        }
                    });
                }
            });
        } catch (Throwable t) { toast("\u68c0\u67e5\u66f4\u65b0\u5931\u8d25\uff1a" + t.getMessage()); }
    }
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


    /** 只从官方真实响应里取字段；解析不出来就不加，不写死任何值。 */
    private static org.json.JSONObject objOf(String body) {
        try { return new org.json.JSONObject(body); } catch (Throwable t) { return null; }
    }
    private static org.json.JSONArray arrayOf(String body) {
        org.json.JSONObject o = objOf(body);
        if (o == null) {
            try { return new org.json.JSONArray(body.trim()); } catch (Throwable t) { return null; }
        }
        org.json.JSONArray a = null;
        java.util.Iterator<String> it = o.keys();
        while (it.hasNext()) {
            Object v = o.opt(it.next());
            if (v instanceof org.json.JSONArray) {
                if (a == null || ((org.json.JSONArray) v).length() > a.length()) a = (org.json.JSONArray) v;
            }
        }
        org.json.JSONObject d = o.optJSONObject("data");
        if (d != null) {
            java.util.Iterator<String> i2 = d.keys();
            while (i2.hasNext()) {
                Object v = d.opt(i2.next());
                if (v instanceof org.json.JSONArray && (a == null || ((org.json.JSONArray) v).length() > a.length()))
                    a = (org.json.JSONArray) v;
            }
            org.json.JSONObject d2 = d.optJSONObject("data");
            if (d2 != null) {
                java.util.Iterator<String> i3 = d2.keys();
                while (i3.hasNext()) {
                    Object v = d2.opt(i3.next());
                    if (v instanceof org.json.JSONArray && (a == null || ((org.json.JSONArray) v).length() > a.length()))
                        a = (org.json.JSONArray) v;
                }
            }
        }
        return a;
    }
    private static String pick(org.json.JSONObject o, String... keys) {
        if (o == null) return "";
        for (int i = 0; i < keys.length; i++) {
            Object v = o.opt(keys[i]);
            if (v != null && !(v instanceof org.json.JSONObject) && !(v instanceof org.json.JSONArray)) {
                String s = String.valueOf(v).trim();
                if (s.length() > 0 && !"null".equalsIgnoreCase(s)) return s;
            }
        }
        return "";
    }
    /** 严格在线判定：不再用 contains("1")，避免 ID/端口里的 1 被当成在线。 */
    private static String officialState(String raw) {
        String s = raw == null ? "" : raw.trim().toLowerCase();
        if (s.length() == 0) return "";
        if (s.contains("offline") || s.contains("\u79bb\u7ebf") || s.equals("0") || s.equals("false")) return "\u79bb\u7ebf";
        if (s.equals("1") || s.equals("true") || s.equals("online") || s.contains("\u5728\u7ebf")
                || s.contains("\u6b63\u5e38") || s.contains("\u8fd0\u884c")) return "\u5728\u7ebf";
        return "";
    }
    private static String humanBytes(String raw) {
        if (raw == null || raw.trim().length() == 0) return "";
        try {
            double v = Double.parseDouble(raw.trim());
            if (v < 0) return "";
            if (v >= 1073741824d) return String.format(java.util.Locale.getDefault(), "%.2f GB", v / 1073741824d);
            if (v >= 1048576d) return String.format(java.util.Locale.getDefault(), "%.2f MB", v / 1048576d);
            if (v >= 1024d) return String.format(java.util.Locale.getDefault(), "%.2f KB", v / 1024d);
            return String.format(java.util.Locale.getDefault(), "%.0f B", v);
        } catch (Throwable t) { return ""; }
    }

    /** 拉取 /tunnel /userinfo /node。失败保留上次缓存，不写假值。 */
    private void pullRemote(boolean force) {
        long now = System.currentTimeMillis();
        if (!force && now - lastPull < 30000) return;
        lastPull = now;
        pullTunnels();
        pullUser();
        pullNodes();
    }

    private static void putIf(java.util.LinkedHashMap<String, String> f, String k, String v) {
        if (v != null && v.trim().length() > 0) f.put(k, v.trim());
    }
    private static String realname(String s) {
        if (s.length() == 0) return "";
        String l = s.toLowerCase();
        if (l.equals("0") || l.equals("false") || l.contains("\u672a")) return "\u672a\u5b9e\u540d";
        if (l.equals("1") || l.equals("true") || l.contains("\u5df2")) return "\u5df2\u5b9e\u540d";
        return "";
    }
    /** 官方 bandwidth 是系数：国内 ×1 Mbps、非大陆 ×4 Mbps。 */
    private static String bandwidth(String s) {
        if (s.length() == 0) return "";
        try {
            int b = Integer.parseInt(s.trim());
            return "国内" + b + "m  |  国外" + (b * 4) + "m";
        } catch (Throwable t) { return s + " Mbps"; }
    }
    /** /userinfo 的 regtime 是 ISO UTC，转成北京时间并截到分钟，避免长串撑爆卡片。 */
    private static String regtimeShort(String s) {
        if (s.length() == 0) return "";
        try {
            String t = s.trim().replace('T', ' ');
            int dot = t.indexOf('.');
            if (dot > 0) t = t.substring(0, dot);
            if (t.endsWith("Z")) t = t.substring(0, t.length() - 1).trim();
            java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.getDefault());
            f.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));
            java.util.Date d = f.parse(t);
            java.text.SimpleDateFormat o = new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.getDefault());
            o.setTimeZone(java.util.TimeZone.getTimeZone("GMT+08:00"));
            return o.format(d);
        } catch (Throwable e) {
            String t = s.trim().replace('T', ' ');
            int dot = t.indexOf('.');
            if (dot > 0) t = t.substring(0, dot);
            return t.replace("Z", "").trim();
        }
    }
    /** 长值独占一整行，避免两列挤压。 */
    private static boolean wideKey(String k) {
        return k.equals("注册时间") || k.equals("带宽限制") || k.equals("会员到期");
    }



    private void parseTunnels(String body) {
        java.util.ArrayList<Card> fresh = new java.util.ArrayList<Card>();
        java.util.List<TunnelStore.T> list = TunnelStore.parse(body);
        for (int i = 0; i < list.size(); i++) {
            TunnelStore.T t = list.get(i);
            Card c = new Card();
            c.src = "CHM"; c.id = t.id; c.name = t.name; c.type = t.type;
            c.official = officialState(t.online.length() > 0 ? t.online : t.nodestate);
            c.node = t.node; c.domain = t.domain; c.conn = t.conn;
            // 官方 v2 /tunnel 里外网端口/连接域名叫 dorp，旧解析器没列这个键
            if (c.domain.length() == 0 && t.raw != null)
                c.domain = t.raw.optString("dorp", "");
            if (t.localPort.length() > 0)
                c.extra = "127.0.0.1:" + t.localPort + (t.conn.length() > 0 ? "  \u00b7  \u8fde\u63a5 " + t.conn : "");
            fresh.add(c);
        }
        if (!fresh.isEmpty()) {
            cards.removeAll(chmCards());
            cards.addAll(fresh);
            TunnelStore.save(MainActivity.this, body);
        }
        syncLocalStates();
        refreshInfo();
        runOnUiThread(new Runnable() { @Override public void run() { renderTunnelCards(); } });
    }

    private void parseUser(String body) {
        org.json.JSONObject o = objOf(body);
        if (o == null) return;
        org.json.JSONObject d = o.optJSONObject("data");
        if (d == null) d = o;
        org.json.JSONObject d2 = d.optJSONObject("data");
        if (d2 != null) d = d2;
        String un = pick(d, "username", "name", "user", "nickname");
        String mail = pick(d, "email", "mail");
        java.util.LinkedHashMap<String, String> f = new java.util.LinkedHashMap<String, String>();
        putIf(f, "\u7528\u6237\u540d", un);
        putIf(f, "\u7528\u6237 ID", pick(d, "id", "uid", "userid", "user_id"));
        putIf(f, "\u7528\u6237\u7ec4", pick(d, "usergroup", "group", "user_group"));
        putIf(f, "\u5b9e\u540d\u8ba4\u8bc1", realname(pick(d, "realname", "real_name")));
        putIf(f, "QQ", pick(d, "qq", "qqnum", "qq_number"));
        putIf(f, "\u4f1a\u5458\u5230\u671f", pick(d, "term", "expire", "expiretime", "vip_expire"));
        // 官方：tunnel = 已创建，tunnnelCount = 上限；缺已创建时用真实隧道列表长度兜底
        String cur = pick(d, "tunnel", "tunnelstate", "tunnel_count", "tunnels");
        String lim = pick(d, "tunnnelCount", "tunnelCount", "tunnel_limit", "max_tunnel");
        if (cur.length() == 0) cur = String.valueOf(chmCards().size());
        putIf(f, "\u96a7\u9053\u9650\u5236", lim.length() > 0 ? cur + " / " + lim : cur);
        putIf(f, "\u5e26\u5bbd\u9650\u5236", bandwidth(pick(d, "bandwidth")));
        putIf(f, "\u6ce8\u518c\u65f6\u95f4", regtimeShort(pick(d, "regtime", "reg_time", "createtime", "create_time")));
        putIf(f, "\u5269\u4f59\u79ef\u5206", pick(d, "integral", "points", "score"));
        putIf(f, "\u5f53\u524d\u8fde\u63a5", pick(d, "totalCurConns", "cur_conns", "connections"));
        putIf(f, "\u7d2f\u8ba1\u4e0a\u884c", humanBytes(pick(d, "total_upload", "upload", "totalUpload")));
        putIf(f, "\u7d2f\u8ba1\u4e0b\u884c", humanBytes(pick(d, "total_download", "download", "totalDownload")));
        if (!f.isEmpty() || un.length() > 0 || mail.length() > 0) {
            userTitle = un; userMail = mail;
            userFields.clear(); userFields.putAll(f);
            sp.edit().putString("userinfo_raw", body).commit();
            runOnUiThread(new Runnable() { @Override public void run() { renderUser(); } });
        }
    }
    private void parseNodes(String body) {
        org.json.JSONArray a = arrayOf(body);
        if (a == null) return;
        java.util.ArrayList<NodeCard> fresh = new java.util.ArrayList<NodeCard>();
        for (int i = 0; i < a.length() && i < 60; i++) {
            org.json.JSONObject o = a.optJSONObject(i);
            if (o == null) continue;
            NodeCard n = new NodeCard();
            n.src = "CHM";
            n.id = pick(o, "id", "nodeid", "node_id");
            n.name = pick(o, "name", "nodename", "node_name", "node");
            n.state = officialState(pick(o, "state", "status", "online", "nodestate"));
            n.tunnel = pick(o, "tunnel", "tunnels", "tunnelCount", "tunnel_count");
            n.conn = pick(o, "conn", "connections", "connectnum", "connection");
            String load = pick(o, "load", "cpu", "usage", "loadpercent");
            if (load.length() > 0 && isNumber(load.replace("%", "").trim())) n.load = load.replace("%", "").trim();
            n.proto = pick(o, "protocol", "protocols", "support");
            n.uptime = pick(o, "uptime", "runtime", "run_time");
            String in = humanBytes(pick(o, "today_in", "in", "upload", "input"));
            String out = humanBytes(pick(o, "today_out", "out", "download", "output"));
            if (in.length() > 0 || out.length() > 0)
                n.traffic = (in.length() > 0 ? "\u5165 " + in : "")
                        + (in.length() > 0 && out.length() > 0 ? "  /  " : "")
                        + (out.length() > 0 ? "\u51fa " + out : "");
            if (n.name.length() > 0 || n.id.length() > 0) fresh.add(n);
        }
        if (!fresh.isEmpty()) {
            java.util.ArrayList<NodeCard> old = new java.util.ArrayList<NodeCard>();
            for (int i = 0; i < nodes.size(); i++) if (!"CHM".equals(nodes.get(i).src)) old.add(nodes.get(i));
            nodes.clear(); nodes.addAll(fresh); nodes.addAll(old);
            sp.edit().putString("node_raw", body).commit();
            runOnUiThread(new Runnable() { @Override public void run() { renderNodeCards(); } });
        }
    }



    /** 本机进程状态只从 Service 的静态状态取，且只标到「当前配置真正加载」的隧道。 */
    private boolean syncLocalStates() {
        boolean changed = false;
        String chm = "", cpo = "";
        try { chm = FrpService.stateLabel(); } catch (Throwable ignored) {}
        
        boolean chmRun = chm.contains("\u8fd0\u884c\u4e2d") && !chm.contains("\u672a\u8fd0\u884c");
        boolean cpoRun = cpo.contains("\u8fd0\u884c\u4e2d") && !cpo.contains("\u672a\u8fd0\u884c");
        java.util.HashSet<String> loaded = chmLoadedNames();
        for (int i = 0; i < cards.size(); i++) {
            Card c = cards.get(i);
            boolean run;
            String label;
            if ("CHM".equals(c.src)) {
                // frpc 一次只加载一份 current.conf：只有段名命中的隧道才算本机运行中
                run = chmRun && loaded.contains(c.name);
                label = run ? "\u672c\u673a\u8fd0\u884c\u4e2d" : (chmRun ? "\u672c\u673a\u672a\u52a0\u8f7d" : "");
            } else {
                // cpolar 一次启动会加载 yml 里全部 tunnels，全部标运行中是真实语义
                run = cpoRun;
                label = run ? "\u672c\u673a\u8fd0\u884c\u4e2d" : "";
            }
            boolean nr = (run != c.running) || !label.equals(c.local);
            c.running = run; c.local = label;
            changed |= nr;
        }
        return changed;
    }


    /** 从 current.conf 的 [段名] 读出 frpc 真正加载了哪几条隧道。 */
    private java.util.HashSet<String> chmLoadedNames() {
        java.util.HashSet<String> out = new java.util.HashSet<String>();
        try {
            String conf = Config.readCurrent(MainActivity.this);
            java.util.regex.Matcher m = java.util.regex.Pattern
                    .compile("(?m)^\\s*\\[([^\\]]+)\\]").matcher(conf);
            while (m.find()) {
                String n = m.group(1).trim();
                if (n.length() > 0 && !"common".equalsIgnoreCase(n)
                        && !n.toLowerCase().startsWith("plugin")) out.add(n);
            }
        } catch (Throwable ignored) {}
        return out;
    }


    private java.util.List<Card> chmCards() {
        java.util.ArrayList<Card> out = new java.util.ArrayList<Card>();
        for (int i = 0; i < cards.size(); i++) if ("CHM".equals(cards.get(i).src)) out.add(cards.get(i));
        return out;
    }
    private String token() {
        String t = sp.getString("token", "");
        return t.length() > 0 ? t : getSharedPreferences("chmlfrp", MODE_PRIVATE).getString("token", "");
    }
    private void saveLogin(String t) {
        sp.edit().putString("token", t).commit();
        getSharedPreferences("chmlfrp", MODE_PRIVATE).edit().putString("token", t).commit();
    }
    private void afterLogin() {
        // 先用本机缓存立刻出数据，再联网刷新
        try {
            String cache = sp.getString("tunnel_raw", "");
            if (cache.length() == 0) cache = TunnelStore.raw(MainActivity.this);
            if (cache.length() > 0) parseTunnels(cache);
            String u = sp.getString("userinfo_raw", "");
            if (u.length() > 0) parseUser(u);
            String n = sp.getString("node_raw", "");
            if (n.length() > 0) parseNodes(n);
        } catch (Throwable ignored) {}
        pullRemote(true);
    }
    private void pullTunnels() {
        final String t = token();
        if (t.length() == 0) { syncLocalStates(); renderTunnelCards(); return; }
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    String r = Net.request(Net.API + "tunnel", t, null);
                    sp.edit().putString("tunnel_raw", r).commit();
                    parseTunnels(r);
                } catch (final Throwable e) {
                    runOnUiThread(new Runnable() { @Override public void run() {
                        log("\u96a7\u9053\u5217\u8868\u62c9\u53d6\u5931\u8d25\uff1a" + e.getMessage());
                    } });
                }
            }
        }, "tunnels").start();
    }
    private void pullUser() {
        final String t = token();
        if (t.length() == 0) return;
        new Thread(new Runnable() {
            @Override public void run() {
                try { parseUser(Net.request(Net.API + "userinfo", t, null)); }
                catch (final Throwable e) {
                    runOnUiThread(new Runnable() { @Override public void run() {
                        log("\u8d26\u53f7\u8d44\u6599\u62c9\u53d6\u5931\u8d25\uff1a" + e.getMessage());
                    } });
                }
            }
        }, "userinfo").start();
    }
    private void pullNodes() {
        new Thread(new Runnable() {
            @Override public void run() {
                try { parseNodes(Net.request(Net.API + "node", null, null)); }
                catch (final Throwable e) {
                    runOnUiThread(new Runnable() { @Override public void run() {
                        log("\u8282\u70b9\u5217\u8868\u62c9\u53d6\u5931\u8d25\uff1a" + e.getMessage());
                    } });
                }
            }
        }, "nodes").start();
    }

    private void startFor(String src, String name) { startChm(name); }
    private void stopFor(String src) { stopChm(); }

    /** 点哪条就只拉哪条的官方配置，避免一份 config 把全部隧道都算成运行中。 */
    private void startChm(final String want) {
        final String t = token();
        if (t.length() == 0) { toast("\u8bf7\u5148\u767b\u5f55"); showPage(3, true); return; }
        java.io.File cfg = Config.current(this);
        java.util.HashSet<String> loadedNow = chmLoadedNames();
        boolean already = cfg.exists() && cfg.length() > 0
                && (want.length() == 0 || loadedNow.contains(want));
        if (already) { doStartChm(want); return; }
        toast("\u6b63\u5728\u4ece\u5b98\u65b9\u62c9\u53d6\u914d\u7f6e\u2026");
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    String node = "", names = want;
                    java.util.List<Card> cs = chmCards();
                    for (int i = 0; i < cs.size(); i++) {
                        if (want.length() > 0 && cs.get(i).name.equals(want)) { node = cs.get(i).node; break; }
                    }
                    if (node.length() == 0 && !cs.isEmpty()) node = cs.get(0).node;
                    if (names.length() == 0) {
                        StringBuilder b = new StringBuilder();
                        for (int i = 0; i < cs.size(); i++) {
                            if (i > 0) b.append(',');
                            b.append(cs.get(i).name);
                        }
                        names = b.toString();
                    }
                    final String text = extractConfig(Net.request(Net.configUrl(node, names), t, null));
                    if (text.length() < 10) throw new IllegalStateException("\u5b98\u65b9\u672a\u8fd4\u56de\u914d\u7f6e\u5185\u5bb9");
                    Config.write(MainActivity.this, "default", text);
                    runOnUiThread(new Runnable() { @Override public void run() { doStartChm(want); } });
                } catch (final Throwable e) {
                    runOnUiThread(new Runnable() { @Override public void run() {
                        new AlertDialog.Builder(MainActivity.this).setTitle("\u542f\u52a8\u5931\u8d25")
                            .setMessage("\u65e0\u6cd5\u4ece\u5b98\u65b9\u62c9\u53d6\u914d\u7f6e\uff1a" + e.getMessage()
                                + "\n\n\u8bf7\u786e\u8ba4\u5df2\u767b\u5f55\u3001\u5b98\u65b9\u9762\u677f\u5df2\u521b\u5efa\u96a7\u9053\u3002")
                            .setPositiveButton("\u77e5\u9053", null).show();
                        log("\u542f\u52a8\u5931\u8d25\uff1a" + e.getMessage());
                    } });
                }
            }
        }, "config").start();
    }
    private String extractConfig(String body) {
        if (body == null) return "";
        try {
            org.json.JSONObject o = new org.json.JSONObject(body);
            int code = o.optInt("code", 200);
            String state = o.optString("state", "");
            if (code != 200 && code != 0 && !"success".equalsIgnoreCase(state)) return "";
            Object d = o.opt("data");
            if (d instanceof String && ((String) d).length() > 10) return (String) d;
            if (d instanceof org.json.JSONObject) {
                org.json.JSONObject j = (org.json.JSONObject) d;
                String[] keys = {"config", "data", "text", "content", "file", "ini", "toml", "conf"};
                for (int i = 0; i < keys.length; i++) {
                    String s = j.optString(keys[i], "");
                    if (s.length() > 10) return s;
                }
            }
            String[] top = {"config", "data", "text", "content"};
            for (int i = 0; i < top.length; i++) {
                Object v = o.opt(top[i]);
                if (v instanceof String && ((String) v).length() > 10) return (String) v;
            }
        } catch (Throwable ignored) {}
        String s = body.trim();
        if (s.contains("[common]") || s.contains("serverAddr") || s.contains("server_addr")
                || s.startsWith("[") && s.contains("=")) return body;
        return "";
    }
    private void doStartChm(final String want) {
        try {
            Intent s = new Intent(this, FrpService.class)
                .setAction(FrpService.ACTION_START)
                .putExtra(FrpService.EXTRA_MODE, "config")
                .putExtra(FrpService.EXTRA_UTOKEN, "")
                .putExtra(FrpService.EXTRA_PID, "");
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(s); else startService(s);
            String n = want.length() > 0 ? want
                    : (chmCards().isEmpty() ? "\u96a7\u9053" : chmCards().get(0).name);
            darkToast("\u96a7\u9053 " + n + " \u5df2\u5728\u540e\u53f0\u542f\u52a8");
            log("\u5df2\u8bf7\u6c42\u542f\u52a8 ChmlFrp");
            h.postDelayed(new Runnable() { @Override public void run() { syncLocalStates(); renderTunnelCards(); } }, 1500);
        } catch (Throwable t) { toast("\u542f\u52a8\u5931\u8d25\uff1a" + t.getMessage()); }
    }
    private void stopChm() {
        try {
            startService(new Intent(this, FrpService.class).setAction(FrpService.ACTION_STOP));
            darkToast("ChmlFrp \u5df2\u505c\u6b62");
            log("\u5df2\u8bf7\u6c42\u505c\u6b62 ChmlFrp");
        } catch (Throwable t) { toast("\u505c\u6b62\u5931\u8d25\uff1a" + t.getMessage()); }
    }
    private String stateText() {
        try { return "ChmlFrp\uff1a" + FrpService.stateLabel(); }
        catch (Throwable t) { return "\u72b6\u6001\u4ee5\u901a\u77e5\u680f\u4e3a\u51c6"; }
    }
    private String configText() {
        try {
            java.io.File f = Config.current(this);
            return (f.exists() && f.length() > 0 ? "\u914d\u7f6e\u5df2\u5c31\u7eea" : "\u914d\u7f6e\u672a\u5c31\u7eea")
                + " \u00b7 " + chmCards().size() + " \u6761\u5b98\u65b9\u96a7\u9053";
        } catch (Throwable t) { return "\u914d\u7f6e\u8bfb\u53d6\u4e2d"; }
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
                            refreshInfo(); afterLogin();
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
