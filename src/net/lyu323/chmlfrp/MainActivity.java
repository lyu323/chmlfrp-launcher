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
import android.widget.PopupWindow;
import android.graphics.drawable.ColorDrawable;
import android.content.pm.PackageManager;
import android.content.ComponentName;
import android.os.PowerManager;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.provider.Settings;
import android.view.WindowManager;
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
    private static final String[] TABS = {"\u96a7\u9053", "\u8282\u70b9", "\u65e5\u5fd7", "\u529f\u80fd", "\u6211\u7684", "\u8bbe\u7f6e"};
    private static final String[] ENGINE_TAG = {"CHM", "CPO"};

    private SharedPreferences sp;
    private final android.os.Handler h = new android.os.Handler(android.os.Looper.getMainLooper());
    private boolean alive = true;

    private FrameLayout rootView, pageHost;
    private View refreshFabV, refreshIconV, refreshSpinV;
    private AlertDialog loginDlg = null;
    private boolean refreshing = false;
    private final View[] pages = new View[6];
    private final View[] tabs = new View[6];
    private int sel = 0;

    private LinearLayout tunnelListV, nodeListV, userBoxV, eventListV;
    private LinearLayout nodeStatsV, nodeFlowV;
    private EditText nodeSearchV;
    private View onlineBoxV, overloadBoxV;
    private TextView briefV, detailV;
    private String nodeQuery = "";
    private boolean nodeOnlyOnline = false, nodeNotOverload = false, nodeDetailed = false;
    private long lastNodeInfo = 0;
    private View logBarV;
    private LinearLayout trendBoxV, securityBoxV;
    private int trendDays = 14;
    private final java.util.LinkedHashMap<String, long[]> dailyFlow = new java.util.LinkedHashMap<String, long[]>();
    private TextView setWifiV, setBatteryV;
    private LinearLayout setBoxV;
    private boolean autoBootDone = false;
    // 第十四步：功能页 / 内置网站 / 绑定隧道
    private LinearLayout toolsBoxV;
    private int toolsTab = 0;
    private LinearLayout toolsRootV;
    private TextView webStateV, webHitV, bindInfoV, webSourceV;
    private EditText webPortV, webTitleV;
    private int webPort = 8080;
    private String webTitle = "";
    private org.json.JSONObject webBound = null;
    private static final int REQ_WEB_HTML = 1001;
    private static final int REQ_WEB_FILES = 1002;
    private AlertDialog bindPopup;
    private String officialSyncAt = "";
    private Toast lastToast;
    private String lastToastText = "";
    private long lastToastAt = 0;
    private boolean chmWarned = false;
    private long lastOfficialPull = 0;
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
        public org.json.JSONObject raw = null;   // 官方 /tunnel 单条原始响应
        public String title() { return (id.length() > 0 ? "#" + id + "  " : "") + (name.length() > 0 ? name : "\u672a\u547d\u540d"); }
    }
    public static final class NodeCard {
        public String src = "CHM", id = "", name = "", state = "";
        public String area = "", group = "", notes = "", china = "", web = "", udp = "", fangyu = "";
        public String proto = "", load = "", cpu = "", bw = "", cores = "", ver = "", ip = "";
        public String uptime = "", trafficOut = "", tunnel = "", conn = "", traffic = "";
        public String load1 = "", load5 = "", load15 = "", bwPct = "", cpuPct = "";
        public String memPct = "", ioPct = "", connRate = "", ctrlTime = "";
        public String tunnelCount = "", connCount = "", trafficIn = "", todayIn = "", todayOut = "";
        public String nodeIn = "", nodeOut = "", collectState = "";
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        try {
            sp = getSharedPreferences("chmlfrp", MODE_PRIVATE);
            restoreCredentials();
            build();
            handleOAuth(getIntent());
            refreshInfo();
            ensureLogin();
            afterLogin();
            applyHideRecentsSetting();
            h.post(tick);
            h.postDelayed(autoStartOnce, 1600);
            h.postDelayed(autoBootOnce, 2400);
            try { applyWake(sp.getBoolean("setWake", false)); } catch (Throwable ignored) {}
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
    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_WEB_HTML && res == RESULT_OK && data != null && data.getData() != null)
            importWebHtml(data.getData());
        if (req == REQ_WEB_FILES && res == RESULT_OK && data != null)
            importWebFiles(data);
    }
    @Override protected void onResume() {
        super.onResume();
        try { restoreCredentials(); ensureLogin(); } catch (Throwable ignored) {}
        try { refreshInfo(); } catch (Throwable ignored) {}
        try { applyHideRecentsSetting(); } catch (Throwable ignored) {}
        try { if (setBoxV != null && sel == 5) renderSettings(); } catch (Throwable ignored) {}
        try { if (toolsRootV != null && sel == 3) renderTools(); } catch (Throwable ignored) {}
    }
    @Override protected void onDestroy() {
        alive = false; h.removeCallbacksAndMessages(null);
        // 内置网站由前台服务持有，Activity 销毁不停止；只有用户点「停止」才停
        super.onDestroy();
    }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!alive) return;
            try {
                boolean changed = syncLocalStates();
                if (changed && sel == 0) renderTunnelCards();
                if (stateV != null) stateV.setText(stateText());
                try { ensureLogin(); } catch (Throwable ignored) {}
                // 第十七步：服务明确判失败后自动复位，卡片回到「启动」，不再一直挂「重连中」
                try {
                    boolean failed = FrpService.isFailed();
                    if (failed && !chmWarned) {
                        chmWarned = true;
                        saveActiveNames(new java.util.LinkedHashSet<String>());
                        try { startService(new Intent(MainActivity.this, FrpService.class).setAction(FrpService.ACTION_STOP)); } catch (Throwable ignored) {}
                        logEx("状态", "E", "启动失败，已复位本机启动状态 · " + shortErr(FrpService.lastError()));
                        darkToast("启动失败：" + shortErr(FrpService.lastError()));
                        if (sel == 0) renderTunnelCards();
                    } else if (!failed) chmWarned = false;
                } catch (Throwable ignored) {}
                // 第十六步：本机跑着时每 12 秒回查官方在线状态，不再拿缓存当「在线」
                long now = System.currentTimeMillis();
                if (sp.getBoolean("setAutoSyncOfficial", true) && hasRunningCard()
                        && now - lastOfficialPull > 12000) {
                    lastOfficialPull = now;
                    try { pullTunnels(); } catch (Throwable ignored) {}
                }
            } catch (Throwable ignored) {}
            h.postDelayed(this, 2000);
        }
    };

    // ================================================================ 框架
    private void build() {
        rootView = new FrameLayout(this);
        rootView.setBackgroundColor(BG);
        pageHost = new FrameLayout(this);
        for (int i = 0; i < 6; i++) {
            pages[i] = makePage(i);
            pages[i].setVisibility(i == 0 ? View.VISIBLE : View.GONE);
            pageHost.addView(pages[i], new FrameLayout.LayoutParams(MATCH, MATCH));
        }
        rootView.addView(pageHost, new FrameLayout.LayoutParams(MATCH, MATCH));
        // 第二十三步：Dock 后方加一层「透明 → 背景色」渐变护底。
        // 内容滚到底时自然淡出，Dock 悬浮在干净背景上，不再透出下面的标题文字。
        View fade = new View(this);
        GradientDrawable fgd = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x00FDF3F5, 0xE6FDF3F5, 0xFFFDF3F5});
        fade.setBackground(fgd);
        FrameLayout.LayoutParams fppp = new FrameLayout.LayoutParams(MATCH, dp(104), Gravity.BOTTOM);
        pageHost.addView(fade, fppp);

        LinearLayout dock = new LinearLayout(this);
        dock.setOrientation(LinearLayout.HORIZONTAL);
        dock.setPadding(dp(6), dp(6), dp(6), dp(6));
        GradientDrawable dg = new GradientDrawable();
        dg.setColor(0xFFFFFFFF); dg.setCornerRadius(dp(28)); dg.setStroke(1, LINE);
        dock.setBackground(dg); dock.setElevation(dp(6));
        for (int i = 0; i < 6; i++) {
            View t = tabItem(TABS[i], i);
            tabs[i] = t; dock.addView(t, new LinearLayout.LayoutParams(0, MATCH, 1));
        }
        FrameLayout.LayoutParams dpp = new FrameLayout.LayoutParams(MATCH, dp(66), Gravity.BOTTOM);
        dpp.leftMargin = dp(12); dpp.rightMargin = dp(12); dpp.bottomMargin = dp(14);
        rootView.addView(dock, dpp);

        // 日志页专用固定工具条：和 Dock 同材质，悬浮不随内容滚动
        LinearLayout logBar = new LinearLayout(this);
        logBar.setOrientation(LinearLayout.HORIZONTAL);
        logBar.setPadding(dp(6), dp(6), dp(6), dp(6));
        GradientDrawable lbg = new GradientDrawable();
        lbg.setColor(0xEEFFFFFF); lbg.setCornerRadius(dp(24)); lbg.setStroke(1, 0x33FFFFFF);
        logBar.setBackground(lbg); logBar.setElevation(dp(6));
        String[] logActs = {"\u590d\u5236\u5168\u90e8", "\u5bfc\u51fa", "\u6e05\u7a7a"};
        View.OnClickListener[] logLs = {
            new View.OnClickListener() { @Override public void onClick(View v) {
                copy(readLogText()); toast("\u5df2\u590d\u5236\u65e5\u5fd7"); } },
            new View.OnClickListener() { @Override public void onClick(View v) { exportLog(); } },
            new View.OnClickListener() { @Override public void onClick(View v) { clearLog(); } }
        };
        for (int i = 0; i < 3; i++) {
            TextView t = new TextView(this);
            t.setText(logActs[i]); t.setTextSize(12); t.setTextColor(ACCENT);
            t.setGravity(Gravity.CENTER);
            t.setPadding(dp(10), dp(8), dp(10), dp(8));
            GradientDrawable tg2 = new GradientDrawable();
            tg2.setColor(0x00000000); tg2.setCornerRadius(dp(18));
            t.setBackground(tg2); t.setOnClickListener(logLs[i]);
            logBar.addView(t, new LinearLayout.LayoutParams(0, WRAP, 1));
            if (i < 2) {
                View sep = new View(this);
                sep.setBackgroundColor(LINE);
                LinearLayout.LayoutParams sp3 = new LinearLayout.LayoutParams(1, dp(18));
                sp3.gravity = Gravity.CENTER_VERTICAL;
                logBar.addView(sep, sp3);
            }
        }
        logBarV = logBar;
        FrameLayout.LayoutParams lpp = new FrameLayout.LayoutParams(MATCH, WRAP, Gravity.BOTTOM);
        lpp.leftMargin = dp(46); lpp.rightMargin = dp(46); lpp.bottomMargin = dp(92);
        rootView.addView(logBarV, lpp);
        logBarV.setVisibility(View.GONE);

        // 固定悬浮刷新钮：右上角，像导航栏一样固定；点击变转圈，刷新完恢复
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
        FrameLayout.LayoutParams fpp = new FrameLayout.LayoutParams(dp(44), dp(44), Gravity.TOP | Gravity.RIGHT);
        fpp.rightMargin = dp(16); fpp.topMargin = dp(10);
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
        tp.leftMargin = dp(16); tp.rightMargin = dp(16); tp.bottomMargin = dp(104);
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
                    q.bottomMargin = dp(104) + nav;
                    darkToastV.setLayoutParams(q);
                    FrameLayout.LayoutParams r = (FrameLayout.LayoutParams) refreshFabV.getLayoutParams();
                    r.topMargin = top + dp(10);
                    refreshFabV.setLayoutParams(r);
                    FrameLayout.LayoutParams lp3 = (FrameLayout.LayoutParams) logBarV.getLayoutParams();
                    lp3.bottomMargin = dp(92) + nav;
                    logBarV.setLayoutParams(lp3);
                    return ins;
                }
            });
        }
    }

    private void setSel(int i) {
        if (refreshFabV != null) refreshFabV.setVisibility(i == 3 || i == 5 ? View.GONE : View.VISIBLE);
        if (logBarV != null) logBarV.setVisibility(i == 2 ? View.VISIBLE : View.GONE);
        for (int k = 0; k < 6; k++) {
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
            else if (sel == 3) { renderTools(); h.postDelayed(stopRefresh, 320); }
            else if (sel == 1 && nodeDetailed) {
                pullRemote(true); pullNodeInfos(); h.postDelayed(stopRefresh, 2600);
            } else { pullRemote(true); h.postDelayed(stopRefresh, 2200); }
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
        if (i < 0 || i > 5) return;
        for (int k = 0; k < 6; k++) pages[k].setVisibility(k == i ? View.VISIBLE : View.GONE);
        sel = i; setSel(i);
        if (anim) {
            View v = pages[i];
            v.setAlpha(0f); v.setTranslationY(dp(10));
            v.animate().alpha(1f).translationY(0f).setDuration(180)
                .setInterpolator(new DecelerateInterpolator()).start();
        }
        try { refreshInfo(); } catch (Throwable ignored) {}
        if (i == 1 || i == 4) pullRemote(false);
        if (i == 1) pullNodeInfos();
        if (i == 2) renderLog();
        if (i == 3) renderTools();
    }

    private View makePage(int idx) {
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(BG); sv.setVerticalScrollBarEnabled(false);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(18), dp(16), dp(172));
        sv.addView(box, new ScrollView.LayoutParams(MATCH, WRAP));
        if (idx == 0) fillTunnelPage(box);
        else if (idx == 1) fillNodePage(box);
        else if (idx == 2) fillLogPage(box);
        else if (idx == 3) fillToolsPage(box);
        else if (idx == 4) fillMePage(box);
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
        card.setPadding(dp(13), dp(12), dp(13), dp(11));
        GradientDrawable g = new GradientDrawable();
        g.setColor(isMarked(c, "disabled") ? 0xFFF5F1F2 : ((c.running && !c.local.contains("失败")) ? 0xFFFCF4F7 : CARD));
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
        if (isMarked(c, "disabled")) st.append("  \u00b7  \u5df2\u7981\u7528");
        else if (isMarked(c, "autostart")) st.append("  \u00b7  \u81ea\u542f");
        names.addView(sub(st.toString(), 12), lp(0, 3));
        head.addView(names, new LinearLayout.LayoutParams(0, WRAP, 1));

        card.addView(head, new LinearLayout.LayoutParams(MATCH, WRAP));
        card.addView(hair(12));

        // 第十五步：每条隧道都显示本地地址与端口、ID / 协议 / 连接数（真值，取不到写 —）
        String localFull = c.extra.length() > 0 ? c.extra.split("  \u00b7")[0].trim() : "";
        StringBuilder meta = new StringBuilder();
        if (c.id.length() > 0) meta.append("#").append(c.id);
        if (c.type.length() > 0) meta.append(meta.length() > 0 ? "  \u00b7  " : "").append(c.type.toUpperCase());
        meta.append(meta.length() > 0 ? "  \u00b7  " : "").append("\u8fde\u63a5 ")
             .append(c.conn.length() > 0 ? c.conn : "0");
        card.addView(kv("本地地址", localFull.length() > 0 ? localFull : "—"), lp(0, 9));
        String stateLine = "官方 " + off + "  ·  本机 "
                + (c.local.length() > 0 ? shortState(c.local) : (c.running ? "运行中" : "未运行"));
        card.addView(kv("状态", stateLine), lp(0, 4));
        card.addView(sub("同步 " + (officialSyncAt.length() > 0 ? officialSyncAt : "—")
                + "  ·  连接 " + (c.conn.length() > 0 ? c.conn : "0"), 10), lp(0, 3));
        String[] tv = truth();
        String pb = probeBadge();
        if (c.running && truthWarning()) {
            TextView pw = sub(pb + "  ·  点此重新校准", 11);
            pw.setTextColor(0xFFC05A76); pw.setSingleLine(false);
            pw.setPadding(dp(11), dp(9), dp(11), dp(9));
            GradientDrawable pg = new GradientDrawable();
            pg.setColor(0xFFFDEEF2); pg.setCornerRadius(dp(11)); pg.setStroke(1, 0xFFF3D6DF);
            pw.setBackground(pg);
            pw.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { recalibrate(c); }
            });
            card.addView(pw, lp(0, 8));
            if (tv[2].length() > 0) {
                TextView why = sub(tv[2], 10);
                why.setSingleLine(false); why.setTextColor(0xFFA77C88);
                card.addView(why, lp(0, 3));
            }
            if (tv[3].length() > 0) {
                TextView how = sub("建议：" + tv[3], 10);
                how.setSingleLine(false); how.setTextColor(0xFF8E7D84);
                card.addView(how, lp(0, 3));
            }
            if (tv[4].length() > 0) {
                TextView nt = sub(tv[4], 10);
                nt.setSingleLine(false); nt.setTextColor(0xFF3E9B6C);
                card.addView(nt, lp(0, 3));
            }
        }
        if ("本机运行中".equals(c.local) && !"在线".equals(off)) {
            TextView warn = sub("◌ 官网状态可能延迟 1-2 分钟（本机已启动）· 以实时流量为准  ·  点此强制回查", 11);
            warn.setTextColor(MUTED);
            warn.setSingleLine(false);
            warn.setPadding(dp(11), dp(9), dp(11), dp(9));
            GradientDrawable wg = new GradientDrawable();
            wg.setColor(0xFFF7F1F3); wg.setCornerRadius(dp(11)); wg.setStroke(1, 0xFFEADDE2);
            warn.setBackground(wg);
            warn.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { forceRefreshOfficial(); }
            });
            card.addView(warn, lp(0, 8));
        }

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
        ops.setClipChildren(false); ops.setClipToPadding(false);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(WRAP, dp(40));
        final boolean dis = isMarked(c, "disabled");
        ops.addView(pill(dis ? "\u25b6  \u5df2\u7981\u7528" : (c.running ? "\u25a0  \u505c\u6b62" : "\u25b6  \u542f\u52a8"),
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        if (dis) {
                            sp.edit().putBoolean(markKey(c, "disabled"), false).commit();
                            renderTunnelCards(); toast("\u5df2\u6062\u590d\u96a7\u9053 " + c.name);
                        } else if (c.running) stopFor(c.src, c); else startFor(c.src, c);
                    }
                }), bp);
        ops.addView(new LinearLayout(this), new LinearLayout.LayoutParams(0, 1, 1));
        TextView more = title("\u22ee", 20, false);
        more.setPadding(dp(12), dp(6), dp(4), dp(6));
        more.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showTunnelMenu(more, c); }
        });
        ops.addView(more, new LinearLayout.LayoutParams(WRAP, WRAP));
        LinearLayout.LayoutParams opp = new LinearLayout.LayoutParams(MATCH, dp(44));
        opp.topMargin = dp(12);
        card.addView(ops, opp);
        card.setClickable(true);
        card.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { tunnelDetail(c); }
        });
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

    private String markKey(Card c, String kind) {
        return kind + "_" + c.src + "_" + c.id + "_" + c.name;
    }
    private boolean isMarked(Card c, String kind) {
        return sp.getBoolean(markKey(c, kind), false);
    }
    private boolean autoStarted = false;
    /** 标记为「自启」的隧道，冷启动后自动拉起一次（真动作，只跑一次）。 */
    private final Runnable autoStartOnce = new Runnable() {
        @Override public void run() {
            if (autoStarted || cards.isEmpty()) return;
            autoStarted = true;
            for (int i = 0; i < cards.size(); i++) {
                final Card c = cards.get(i);
                if (isMarked(c, "autostart") && !isMarked(c, "disabled") && !c.running) {
                    try { startFor(c.src, c); } catch (Throwable ignored) {}
                    break;
                }
            }
        }
    };

    // ================================================================ 隧道官方详情（图3 底部卡片）
    private AlertDialog detailDlg = null;
    private LinearLayout detailBoxV = null;
    private Card detailCard = null;
    private TextView dnsResultV = null;

    /** 从官方 /tunnel 响应缓存里按 name/id 取单条原始对象，绝不编字段。 */
    private org.json.JSONObject findTunnelRaw(String name, String id) {
        if (detailCard != null && detailCard.raw != null) return detailCard.raw;
        try {
            String body = getSharedPreferences("chmlfrp", MODE_PRIVATE).getString("tunnelListJson", "");
            org.json.JSONArray a = arrayOf(body);
            if (a == null) return null;
            for (int i = 0; i < a.length(); i++) {
                org.json.JSONObject o = a.optJSONObject(i);
                if (o == null) continue;
                String n = pick(o, "name", "tunnel_name"), q = pick(o, "id", "proxyid", "tunnel_id");
                if ((name.length() > 0 && name.equals(n)) || (id.length() > 0 && id.equals(q))) return o;
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private void tunnelDetail(final Card c) {
        detailCard = c;
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable wg = new GradientDrawable();
        wg.setColor(0xFFFFFFFF); wg.setCornerRadius(dp(22));
        wrap.setBackground(wg);
        wrap.setPadding(0, dp(10), 0, dp(18));

        View handle = new View(this);
        GradientDrawable hg = new GradientDrawable();
        hg.setColor(0xFFE4D2D9); hg.setCornerRadius(dp(3));
        handle.setBackground(hg);
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(dp(38), dp(4));
        hp.gravity = Gravity.CENTER_HORIZONTAL; hp.bottomMargin = dp(12);
        wrap.addView(handle, hp);

        int maxH = (int) (getResources().getDisplayMetrics().heightPixels * 0.70);
        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        sv.setLayoutParams(new LinearLayout.LayoutParams(MATCH, maxH));
        detailBoxV = new LinearLayout(this);
        detailBoxV.setOrientation(LinearLayout.VERTICAL);
        detailBoxV.setPadding(dp(22), dp(6), dp(22), dp(8));
        sv.addView(detailBoxV, new ScrollView.LayoutParams(MATCH, WRAP));
        wrap.addView(sv);
        renderTunnelDetail();

        AlertDialog d = new AlertDialog.Builder(this).setView(wrap).create();
        try {
            android.view.Window w = d.getWindow();
            if (w != null) {
                w.setGravity(Gravity.BOTTOM);
                w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0));
            }
        } catch (Throwable ignored) {}
        d.setOnDismissListener(new DialogInterface.OnDismissListener() {
            @Override public void onDismiss(DialogInterface x) {
                detailBoxV = null; detailCard = null; dnsResultV = null; detailDlg = null;
            }
        });
        d.show(); detailDlg = d;

        // 打开即向官方拉一次最新 /tunnel，回来重绘详情，保证不是空壳
        pullRemote(true);
        h.postDelayed(detailRefresh, 900);
        h.postDelayed(detailRefresh, 2600);
    }
    private final Runnable detailRefresh = new Runnable() {
        @Override public void run() { try { renderTunnelDetail(); } catch (Throwable ignored) {} }
    };

    private View detailRow(String k, String v, boolean copyable) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.VERTICAL);
        r.setPadding(0, dp(13), 0, 0);
        r.addView(sub(k, 12), lp(0, 0));
        LinearLayout vr = row(null);
        vr.setGravity(Gravity.CENTER_VERTICAL);
        TextView tv = title(v, 15, false);
        tv.setSingleLine(false);
        vr.addView(tv, new LinearLayout.LayoutParams(0, WRAP, 1));
        if (copyable) {
            TextView cp = new TextView(this);
            cp.setText("\u590d\u5236"); cp.setTextSize(12); cp.setTextColor(ACCENT);
            cp.setPadding(dp(10), dp(5), dp(6), dp(5));
            final String val = v;
            cp.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View x) { copy(val); toast("\u5df2\u590d\u5236"); }
            });
            vr.addView(cp, new LinearLayout.LayoutParams(WRAP, WRAP));
        }
        r.addView(vr, lp(0, 4));
        return r;
    }

    private void renderTunnelDetail() {
        if (detailBoxV == null || detailCard == null) return;
        detailBoxV.removeAllViews();
        final Card c = detailCard;
        org.json.JSONObject raw = findTunnelRaw(c.name, c.id);
        String ty = c.type.toUpperCase();
        String head = (c.name.length() > 0 ? c.name : "\u96a7\u9053")
                + " (" + (c.id.length() > 0 ? "#" + c.id + "  \u00b7  " : "")
                + (ty.length() > 0 ? ty : c.src) + ")";
        TextView t = title(head, 21, true);
        t.setSingleLine(false);
        detailBoxV.addView(t, lp(0, 4));
        detailBoxV.addView(sub(c.src.equals("CPO") ? "CPO  \u00b7  cpolar \u672c\u673a\u914d\u7f6e"
                : "CHM  \u00b7  ChmlFrp \u5b98\u65b9\u6570\u636e", 12), lp(0, 5));
        detailBoxV.addView(hair(12));

        if (raw != null) {
            String node = pick(raw, "node", "nodename");
            String ip = pick(raw, "ip", "realIp");
            if (node.length() > 0)
                detailBoxV.addView(detailRow("\u8282\u70b9", node + (ip.length() > 0 ? " (" + ip + ")" : ""), false), lp(0, 0));
            String lip = pick(raw, "localip", "local_ip"), lp2 = pick(raw, "nport", "localport");
            if (lip.length() > 0 || lp2.length() > 0)
                detailBoxV.addView(detailRow("\u672c\u5730\u670d\u52a1", lip + (lp2.length() > 0 ? ":" + lp2 : ""), false), lp(0, 0));
            String dorp = pick(raw, "dorp", "domain", "connectaddress");
            if (dorp.length() > 0)
                detailBoxV.addView(detailRow("\u7ed1\u5b9a\u57df\u540d / \u5916\u7f51\u7aef\u53e3", dorp, true), lp(0, 0));
            String proto = pick(raw, "ap", "protocol");
            if (proto.length() == 0) proto = ty;
            if (proto.length() > 0) detailBoxV.addView(detailRow("\u4f20\u8f93\u534f\u8bae", proto, false), lp(0, 0));
            String st = officialState(pick(raw, "state", "online"));
            String ns = officialState(pick(raw, "nodestate"));
            if (st.length() > 0) detailBoxV.addView(detailRow("\u96a7\u9053\u72b6\u6001", st, false), lp(0, 0));
            if (ns.length() > 0) detailBoxV.addView(detailRow("\u8282\u70b9\u72b6\u6001", ns, false), lp(0, 0));
            String up = pick(raw, "uptime", "laststart", "last_start");
            if (up.length() > 0) detailBoxV.addView(detailRow("\u4e0a\u6b21\u542f\u52a8", up, false), lp(0, 0));
            String enc = pick(raw, "encryption"), cmp = pick(raw, "compression");
            if (enc.length() > 0 || cmp.length() > 0)
                detailBoxV.addView(detailRow("\u52a0\u5bc6 / \u538b\u7f29",
                        (enc.length() > 0 ? enc : "\u2014") + "  /  " + (cmp.length() > 0 ? cmp : "\u2014"), false), lp(0, 0));
            String ver = pick(raw, "client_version", "frpc_version");
            if (ver.length() > 0) detailBoxV.addView(detailRow("frpc \u7248\u672c", ver, false), lp(0, 0));
            String conns = pick(raw, "cur_conns", "connections");
            if (conns.length() > 0) detailBoxV.addView(detailRow("\u5f53\u524d\u8fde\u63a5", conns, false), lp(0, 0));
            String in = humanBytes(pick(raw, "today_traffic_in")), out = humanBytes(pick(raw, "today_traffic_out"));
            if (in.length() > 0 || out.length() > 0)
                detailBoxV.addView(detailRow("\u4eca\u65e5\u6d41\u91cf", "\u5165 " + in + "  /  \u51fa " + out, false), lp(0, 0));
        } else if ("CPO".equals(c.src)) {
            if (c.node.length() > 0) detailBoxV.addView(detailRow("\u5730\u533a", c.node, false), lp(0, 0));
            if (c.extra.length() > 0) detailBoxV.addView(detailRow("\u672c\u5730\u670d\u52a1", c.extra, false), lp(0, 0));
            if (c.type.length() > 0) detailBoxV.addView(detailRow("\u534f\u8bae", c.type, false), lp(0, 0));
            if (c.domain.length() > 0) detailBoxV.addView(detailRow("\u8fde\u63a5", c.domain, true), lp(0, 0));
            detailBoxV.addView(sub("cpolar \u5b98\u65b9\u65e0\u516c\u5f00\u96a7\u9053\u8be6\u60c5\u63a5\u53e3\uff0c\u4ee5\u4e0a\u4e3a\u672c\u673a cpolar.yml \u771f\u5b9e\u914d\u7f6e", 11), lp(0, 14));
        } else {
            detailBoxV.addView(sub("\u6b63\u5728\u4ece\u5b98\u65b9\u83b7\u53d6\u8be5\u96a7\u9053\u8be6\u60c5\u2026\uff0c\u8bf7\u7a0d\u5019\u6216\u70b9\u53f3\u4e0a\u89d2\u5237\u65b0", 12), lp(0, 16));
        }

        dnsResultV = sub("", 12);
        detailBoxV.addView(dnsResultV, lp(0, 12));
        final String dom = raw != null ? pick(raw, "dorp", "domain", "connectaddress") : c.domain;
        boolean dot = dom.indexOf('.') > 0;
        if (dot) {
            detailBoxV.addView(btn("\u68c0\u6d4b\u57df\u540d DNS \u89e3\u6790", true, new View.OnClickListener() {
                @Override public void onClick(View v) { resolveDns(dom); }
            }), lp(0, 16));
        }
    }

    /** 真解析：不写死任何 IP。 */
    private void resolveDns(final String dom) {
        if (dnsResultV != null) dnsResultV.setText("\u6b63\u5728\u89e3\u6790 " + dom + " \u2026");
        new Thread(new Runnable() {
            @Override public void run() {
                String r;
                try { r = java.net.InetAddress.getByName(dom).getHostAddress(); }
                catch (Throwable t) { r = "\u89e3\u6790\u5931\u8d25\uff1a" + t.getMessage(); }
                final String out = r;
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        if (dnsResultV != null) dnsResultV.setText(dom + "  \u2192  " + out);
                    }
                });
            }
        }, "dns").start();
    }

    // ================================================================ ⋮ 悬浮菜单（图2）
    private PopupWindow tunnelPopup = null;

    private void showTunnelMenu(View anchor, final Card c) {
        try { if (tunnelPopup != null && tunnelPopup.isShowing()) tunnelPopup.dismiss(); }
        catch (Throwable ignored) {}

        // 内容放 ScrollView：项多或可用高度不足时可以上下滑动，绝不再被屏幕底裁掉
        LinearLayout inner = new LinearLayout(this);
        inner.setOrientation(LinearLayout.VERTICAL);
        inner.setPadding(dp(6), dp(7), dp(6), dp(7));

        TextView hd = sub((c.id.length() > 0 ? "#" + c.id + "  " : "")
                + (c.name.length() > 0 ? c.name : "\u96a7\u9053") + "  \u00b7  " + c.src, 11);
        hd.setPadding(dp(13), dp(3), dp(13), dp(7));
        inner.addView(hd, new LinearLayout.LayoutParams(MATCH, WRAP));
        View hline = new View(this);
        hline.setBackgroundColor(LINE);
        inner.addView(hline, new LinearLayout.LayoutParams(MATCH, 1));

        final String[] items = {
            "\u67e5\u770b\u8be6\u60c5 / DNS \u68c0\u6d4b",
            "\u751f\u6210\u542f\u52a8\u914d\u7f6e (TOML)",
            "\u8bbf\u95ee\u6388\u6743 / \u4e00\u6b21\u6027\u94fe\u63a5",
            "\u5347\u7ea7\u5efa\u7ad9\u53cc\u96a7\u9053 (308)",
            "\u8bbe\u4e3a\u81ea\u542f",
            "\u7f16\u8f91\u914d\u7f6e",
            "\u7981\u7528\u96a7\u9053",
            "强制下线",
            "重新校准官方状态 / 重拉配置",
            "删除隧道"
        };
        final Runnable[] acts = {
            new Runnable() { @Override public void run() { menuDetail(c); } },
            new Runnable() { @Override public void run() { menuConfig(c); } },
            new Runnable() { @Override public void run() { menuShare(c); } },
            new Runnable() { @Override public void run() { menuUpgrade(c); } },
            new Runnable() { @Override public void run() { menuAutostart(c); } },
            new Runnable() { @Override public void run() { menuEdit(c); } },
            new Runnable() { @Override public void run() { menuDisable(c); } },
            new Runnable() { @Override public void run() { menuForceOff(c); } },
            new Runnable() { @Override public void run() { recalibrate(c); } },
            new Runnable() { @Override public void run() { menuDelete(c); } }
        };
        for (int i = 0; i < items.length; i++) {
            TextView t = new TextView(this);
            t.setText(items[i]); t.setTextSize(14);
            t.setTextColor(i == items.length - 1 ? 0xFFCC4455 : TEXT);
            t.setPadding(dp(15), dp(10), dp(15), dp(10));
            t.setSingleLine(true);
            t.setEllipsize(android.text.TextUtils.TruncateAt.END);
            GradientDrawable ig = new GradientDrawable();
            ig.setColor(0x00000000); ig.setCornerRadius(dp(10));
            t.setBackground(ig);
            final int idx = i;
            t.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    try { if (tunnelPopup != null) tunnelPopup.dismiss(); } catch (Throwable ignored) {}
                    try { acts[idx].run(); } catch (Throwable ex) { toast("\u64cd\u4f5c\u5931\u8d25\uff1a" + ex.getMessage()); }
                }
            });
            inner.addView(t, new LinearLayout.LayoutParams(MATCH, WRAP));
        }

        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        sv.setFillViewport(false);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFFFFFAFB); bg.setCornerRadius(dp(18)); bg.setStroke(1, 0xFFF0E1E6);
        sv.setBackground(bg);
        sv.addView(inner, new ScrollView.LayoutParams(MATCH, WRAP));

        // 先量自然高度，再按锚点上下可用空间决定展开方向与窗口高度
        int W = dp(246);
        sv.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY),
                   View.MeasureSpec.UNSPECIFIED);
        int natural = sv.getMeasuredHeight();
        int[] loc = new int[2];
        anchor.getLocationOnScreen(loc);
        int scrW = getResources().getDisplayMetrics().widthPixels;
        int scrH = getResources().getDisplayMetrics().heightPixels;
        int below = scrH - (loc[1] + anchor.getHeight()) - dp(14);
        int above = loc[1] - dp(14);
        boolean down = below >= above;
        int avail = Math.max(dp(190), down ? below : above);
        final int H = Math.max(dp(190), Math.min(natural, avail));

        int x = loc[0] + anchor.getWidth() - W;
        if (x < dp(12)) x = dp(12);
        if (x > scrW - W - dp(12)) x = scrW - W - dp(12);
        final int y = down ? loc[1] + anchor.getHeight() - dp(2)
                           : Math.max(dp(12), loc[1] - H + dp(2));

        PopupWindow pw = new PopupWindow(sv, W, H, true);
        pw.setOutsideTouchable(true);
        pw.setFocusable(true);
        pw.setBackgroundDrawable(new ColorDrawable(0));
        pw.setElevation(dp(12));
        pw.setAnimationStyle(0);
        pw.setOnDismissListener(new PopupWindow.OnDismissListener() {
            @Override public void onDismiss() { tunnelPopup = null; }
        });
        try { pw.showAtLocation(anchor, Gravity.NO_GRAVITY, x, y); }
        catch (Throwable t) { toast("\u65e0\u6cd5\u5c55\u5f00\u83dc\u5355\uff1a" + t.getMessage()); return; }
        tunnelPopup = pw;
    }

    private void menuDetail(Card c) { tunnelDetail(c); }

    /** 真配置：CHM 调官方 /tunnel_config，CPO 读本机 cpolar.yml；拉不到就说明原因。 */
    private void menuConfig(final Card c) {
        final AlertDialog d = new AlertDialog.Builder(this)
            .setTitle("\u542f\u52a8\u914d\u7f6e \u00b7 " + c.title())
            .setMessage("\u6b63\u5728\u4ece\u5b98\u65b9\u83b7\u53d6\u8be5\u96a7\u9053\u914d\u7f6e\u2026")
            .setPositiveButton("\u590d\u5236", new DialogInterface.OnClickListener() {
                @Override public void onClick(DialogInterface x, int w) {
                    CharSequence m = ((AlertDialog) x).findViewById(android.R.id.message) instanceof TextView
                            ? ((TextView) ((AlertDialog) x).findViewById(android.R.id.message)).getText() : "";
                    copy(m.toString()); toast("\u5df2\u590d\u5236\u914d\u7f6e");
                }
            }).setNegativeButton("\u5173\u95ed", null).show();
        new Thread(new Runnable() {
            @Override public void run() {
                final String text = fetchMenuConfig(c);
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        try {
                            String show = text.length() > 3000 ? text.substring(0, 3000) + "\n\u2026" : text;
                            d.setMessage(show);
                        } catch (Throwable ignored) {}
                    }
                });
            }
        }, "menu-config").start();
    }

    /** 真链接：域名来自官方 dorp，端口型给 节点:端口；不编造服务端一次性链接。 */
    private void menuShare(final Card c) {
        String dom = c.domain;
        boolean dot = dom.indexOf('.') > 0;
        final String link = dot ? "https://" + dom
                : (dom.length() > 0 ? (c.node.length() > 0 ? c.node + ":" + dom : dom) : "");
        String msg = link.length() > 0
                ? "\u94fe\u63a5\uff1a" + link
                  + "\n\n\u6765\u6e90\uff1a" + ("CHM".equals(c.src) ? "\u5b98\u65b9 /tunnel \u7684 dorp \u5b57\u6bb5" : "\u672c\u673a cpolar.yml")
                  + "\n\u8bf4\u660e\uff1a\u5b98\u65b9\u65e0\u300c\u4e00\u6b21\u6027\u6388\u6743\u94fe\u63a5\u300d\u516c\u5f00\u63a5\u53e3\uff0c\u6b64\u5904\u53ea\u5206\u4eab\u771f\u5b9e\u8fde\u63a5\u5730\u5740"
                : "\u8be5\u96a7\u9053\u5b98\u65b9\u672a\u8fd4\u56de\u8fde\u63a5\u5730\u5740\uff0c\u65e0\u6cd5\u751f\u6210\u94fe\u63a5\uff08\u4e0d\u7f16\u5047\u5730\u5740\uff09";
        AlertDialog.Builder b = new AlertDialog.Builder(this)
            .setTitle("\u8bbf\u95ee\u6388\u6743 / \u4e00\u6b21\u6027\u94fe\u63a5 \u00b7 " + c.title())
            .setMessage(msg)
            .setNegativeButton("\u5173\u95ed", null);
        if (link.length() > 0) {
            b.setPositiveButton("\u590d\u5236\u94fe\u63a5", new DialogInterface.OnClickListener() {
                @Override public void onClick(DialogInterface x, int w) { copy(link); toast("\u5df2\u590d\u5236"); }
            });
            b.setNeutralButton("\u6253\u5f00", new DialogInterface.OnClickListener() {
                @Override public void onClick(DialogInterface x, int w) { openUrl(link); }
            });
        }
        b.show();
    }

    /** 不假装升级成功：展示该隧道全部真实字段 + 前往官方面板。 */
    private void menuUpgrade(final Card c) {
        StringBuilder m = new StringBuilder();
        m.append("\u6765\u6e90\uff1a").append("CHM".equals(c.src) ? "ChmlFrp \u5b98\u65b9 /tunnel" : "\u672c\u673a cpolar.yml").append('\n');
        if (c.id.length() > 0) m.append("\u96a7\u9053 ID\uff1a").append(c.id).append('\n');
        m.append("\u540d\u79f0\uff1a").append(c.name).append('\n');
        if (c.type.length() > 0) m.append("\u7c7b\u578b\uff1a").append(c.type.toUpperCase()).append('\n');
        if (c.node.length() > 0) m.append("\u8282\u70b9\uff1a").append(c.node).append('\n');
        if (c.domain.length() > 0) m.append("\u8fde\u63a5\uff1a").append(c.domain).append('\n');
        if (c.extra.length() > 0) m.append("\u672c\u5730\uff1a").append(c.extra).append('\n');
        m.append("\u5b98\u65b9\u72b6\u6001\uff1a").append(c.official.length() > 0 ? c.official : "\u672a\u8fd4\u56de").append('\n');
        m.append("\u672c\u673a\u72b6\u6001\uff1a").append(c.running ? "\u8fd0\u884c\u4e2d" : "\u672a\u8fd0\u884c").append('\n');
        m.append("\n\u5b98\u65b9\u65e0\u300c\u5347\u7ea7\u5efa\u7ad9\u53cc\u96a7\u9053\u300d\u516c\u5f00\u63a5\u53e3\uff0c\u8bf7\u524d\u5f80\u9762\u677f\u64cd\u4f5c");
        new AlertDialog.Builder(this)
            .setTitle("\u5347\u7ea7\u5efa\u7ad9\u53cc\u96a7\u9053 (308) \u00b7 " + c.title())
            .setMessage(m.toString())
            .setPositiveButton("\u524d\u5f80\u5b98\u65b9\u9762\u677f", new DialogInterface.OnClickListener() {
                @Override public void onClick(DialogInterface x, int w) { menuEdit(c); }
            }).setNegativeButton("\u5173\u95ed", null).show();
    }

    private void menuAutostart(final Card c) {
        String k = markKey(c, "autostart");
        boolean on = !sp.getBoolean(k, false);
        sp.edit().putBoolean(k, on).commit();
        renderTunnelCards();
        toast(on ? "\u5df2\u8bbe\u4e3a\u81ea\u542f\uff1a" + c.name + "\uff08\u4e0b\u6b21\u51b7\u542f\u52a8\u81ea\u52a8\u62c9\u8d77\uff09"
                 : "\u5df2\u53d6\u6d88\u81ea\u542f\uff1a" + c.name);
    }

    private void menuEdit(final Card c) { openPanel();; }

    private void menuDisable(final Card c) {
        String k = markKey(c, "disabled");
        boolean on = !sp.getBoolean(k, false);
        sp.edit().putBoolean(k, on).commit();
        renderTunnelCards();
        toast(on ? "\u5df2\u7981\u7528\uff1a" + c.name + "\uff08\u70b9\u542f\u52a8\u53ef\u6062\u590d\uff09" : "\u5df2\u6062\u590d\uff1a" + c.name);
    }

    private void menuForceOff(final Card c) {
        String r = forceOff(c);
        renderTunnelCards();
        toast(r);
        log("\u5f3a\u5236\u4e0b\u7ebf " + c.title() + "\uff1a" + r);
    }

    /** 官方 v2 /delete_tunnel 文档标注「开发中，暂时无法使用」，绝不假装已删服务端数据。 */
    private void menuDelete(final Card c) {
        new AlertDialog.Builder(this)
            .setTitle("\u5220\u9664\u96a7\u9053 \u00b7 " + c.title())
            .setMessage("\u5b98\u65b9 v2 /delete_tunnel \u63a5\u53e3\u6587\u6863\u6807\u6ce8\u300c\u5f00\u53d1\u4e2d\u3001\u6682\u65f6\u65e0\u6cd5\u4f7f\u7528\u300d\uff0c\n"
                    + "App \u4e0d\u4f1a\u5047\u88c5\u5df2\u5220\u9664\u670d\u52a1\u5668\u6570\u636e\u3002\n\n"
                    + "\u53ef\u524d\u5f80\u5b98\u65b9\u9762\u677f\u5220\u9664\uff0c\u6216\u4ec5\u4ece\u672c\u673a\u5217\u8868\u79fb\u9664\u3002")
            .setPositiveButton("\u524d\u5f80\u5b98\u65b9\u9762\u677f", new DialogInterface.OnClickListener() {
                @Override public void onClick(DialogInterface x, int w) { menuEdit(c); }
            })
            .setNeutralButton("\u4ec5\u79fb\u9664\u672c\u673c\u5217\u8868", new DialogInterface.OnClickListener() {
                @Override public void onClick(DialogInterface x, int w) {
                    cards.remove(c); renderTunnelCards();
                    toast("\u5df2\u4ece\u672c\u673a\u5217\u8868\u79fb\u9664\uff08\u670d\u52a1\u5668\u6570\u636e\u4ecd\u5728\uff09");
                }
            })
            .setNegativeButton("\u53d6\u6d88", null).show();
    }

    private String menuConfigText(String r) {
        try {
            org.json.JSONObject o = objOf(r);
            if (o != null) {
                Object d = o.opt("data");
                if (d instanceof String && ((String) d).length() > 10) return (String) d;
                if (d instanceof org.json.JSONObject) {
                    org.json.JSONObject q = (org.json.JSONObject) d;
                    String v = pick(q, "config", "text", "ini", "toml", "content", "data");
                    if (v.length() > 10) return v;
                }
                String v = pick(o, "config", "text", "ini", "toml", "content", "data");
                if (v.length() > 10) return v;
            }
        } catch (Throwable ignored) {}
        return r;
    }


    private String fetchMenuConfig(Card c) {
        try {
            String t = token();
            if (t.length() == 0) return "\u672a\u767b\u5f55\uff0c\u65e0\u6cd5\u62c9\u53d6\u5b98\u65b9\u914d\u7f6e";
            if (c.node.length() == 0) return "\u5b98\u65b9\u672a\u8fd4\u56de\u8be5\u96a7\u9053\u7684\u6240\u5c5e\u8282\u70b9\uff0c\u65e0\u6cd5\u8c03 /tunnel_config";
            String r = Net.request(Net.configUrl(c.node, c.name), t, null);
            String v = menuConfigText(r);
            if (v.length() < 10) return "\u5b98\u65b9\u672a\u8fd4\u56de\u914d\u7f6e\u5185\u5bb9\uff1a" + r;
            return v;
        } catch (Throwable e) { return "\u5b98\u65b9\u62c9\u53d6\u5931\u8d25\uff1a" + e.getMessage(); }
    }

    private String forceOff(Card c) {
        try { stopChmAll(); } catch (Throwable ignored) {}
        boolean cleared = false;
        try {
            java.io.File f = Config.current(this);
            cleared = f.exists() && f.delete();
        } catch (Throwable ignored) {}
        return "\u5df2\u505c\u6b62 ChmlFrp" + (cleared ? " \u5e76\u6e05\u9664\u672c\u673a current.conf" : "")
                + "\uff08\u5b98\u65b9\u65e0\u516c\u5f00\u5f3a\u5236\u4e0b\u7ebf\u63a5\u53e5\uff09";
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

        nodeStatsV = new LinearLayout(this);
        nodeStatsV.setOrientation(LinearLayout.VERTICAL);
        box.addView(nodeStatsV, lp(0, 12));
        nodeFlowV = new LinearLayout(this);
        nodeFlowV.setOrientation(LinearLayout.HORIZONTAL);
        box.addView(nodeFlowV, lp(0, 8));

        nodeSearchV = new EditText(this);
        nodeSearchV.setHint("\u641c\u7d22\u8282\u70b9\u540d\u79f0\u6216 ID\u2026");
        nodeSearchV.setTextSize(12); nodeSearchV.setTextColor(TEXT);
        nodeSearchV.setHintTextColor(0xFFB9A8AF);
        nodeSearchV.setSingleLine(true);
        nodeSearchV.setPadding(dp(12), dp(9), dp(12), dp(9));
        GradientDrawable sg = new GradientDrawable();
        sg.setColor(0xFFF7EDF1); sg.setCornerRadius(dp(12));
        nodeSearchV.setBackground(sg);
        nodeSearchV.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence a, int b, int c, int d) {}
            @Override public void onTextChanged(CharSequence a, int b, int c, int d) {}
            @Override public void afterTextChanged(Editable e) {
                nodeQuery = e.toString().trim(); renderNodeCards();
            }
        });
        box.addView(nodeSearchV, lp(0, 12));

        LinearLayout flt = row(null);
        flt.setGravity(Gravity.CENTER_VERTICAL);
        View c1 = nodeCheck("\u4ec5\u5728\u7ebf", 1);
        flt.addView(c1, new LinearLayout.LayoutParams(0, WRAP, 1));
        View c2 = nodeCheck("\u672a\u8fc7\u8f7d", 2);
        flt.addView(c2, new LinearLayout.LayoutParams(0, WRAP, 1));
        flt.addView(nodeSegment(), new LinearLayout.LayoutParams(0, WRAP, 2));
        box.addView(flt, new LinearLayout.LayoutParams(MATCH, WRAP));

        nodeCountV = title("\u8282\u70b9\u5217\u8868 (0)", 14, true);
        nodeCountV.setTextColor(ACCENT);
        box.addView(nodeCountV, lp(0, 14));
        nodeListV = new LinearLayout(this);
        nodeListV.setOrientation(LinearLayout.VERTICAL);
        box.addView(nodeListV, lp(0, 10));
        renderNodeStats();
        renderNodeCards();
    }

    /** 自绘复选框：不引第三方控件、不用 emoji。 */
    private View nodeCheck(String label, final int kind) {
        LinearLayout r = row(null);
        r.setGravity(Gravity.CENTER_VERTICAL);
        final View box = new View(this);
        box.setLayoutParams(new LinearLayout.LayoutParams(dp(14), dp(14)));
        if (kind == 1) onlineBoxV = box; else overloadBoxV = box;
        paintCheck(box, kind == 1 ? nodeOnlyOnline : nodeNotOverload);
        TextView t = sub(label, 11);
        t.setPadding(dp(7), 0, 0, 0);
        r.addView(box); r.addView(t);
        r.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (kind == 1) nodeOnlyOnline = !nodeOnlyOnline; else nodeNotOverload = !nodeNotOverload;
                paintCheck(box, kind == 1 ? nodeOnlyOnline : nodeNotOverload);
                renderNodeCards();
            }
        });
        return r;
    }
    private void paintCheck(View v, boolean on) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(on ? ACCENT : 0x00000000);
        g.setCornerRadius(dp(3)); g.setStroke(1, on ? ACCENT : 0xFFD9C4CC);
        v.setBackground(g);
    }
    /** 简略 / 详细 分段控件。 */
    private View nodeSegment() {
        LinearLayout r = row(null);
        r.setGravity(Gravity.CENTER_VERTICAL | Gravity.RIGHT);
        LinearLayout seg = new LinearLayout(this);
        seg.setOrientation(LinearLayout.HORIZONTAL);
        GradientDrawable sg = new GradientDrawable();
        sg.setColor(0xFFFBF3F6); sg.setCornerRadius(dp(12)); sg.setStroke(1, LINE);
        seg.setBackground(sg);
        briefV = segText("\u7b80\u7565", !nodeDetailed);
        detailV = segText("\u8be6\u7ec6", nodeDetailed);
        seg.addView(briefV); seg.addView(detailV);
        briefV.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { setNodeDetailed(false); }
        });
        detailV.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { setNodeDetailed(true); }
        });
        r.addView(seg, new LinearLayout.LayoutParams(WRAP, WRAP));
        return r;
    }
    private TextView segText(String s, boolean on) {
        TextView t = new TextView(this);
        t.setText(s); t.setTextSize(11); t.setGravity(Gravity.CENTER);
        t.setTextColor(on ? 0xFF7A4052 : MUTED);
        t.setPadding(dp(13), dp(6), dp(13), dp(6));
        GradientDrawable g = new GradientDrawable();
        g.setColor(on ? 0xFFF6DCE5 : 0x00000000); g.setCornerRadius(dp(11));
        t.setBackground(g);
        return t;
    }
    private void setNodeDetailed(boolean on) {
        nodeDetailed = on;
        paintSeg(briefV, !on); paintSeg(detailV, on);
        renderNodeCards();
        if (on) pullNodeInfos();
    }
    private void paintSeg(TextView t, boolean on) {
        if (t == null) return;
        t.setTextColor(on ? 0xFF7A4052 : MUTED);
        GradientDrawable g = new GradientDrawable();
        g.setColor(on ? 0xFFF6DCE5 : 0x00000000); g.setCornerRadius(dp(11));
        t.setBackground(g);
    }

    /** 官方 /nodeinfo 采到的真值落盘：离线/采集超时/非会员 VIP 节点也能显示上次真实指标。 */
    private org.json.JSONObject nodeCacheAll() {
        try { return new org.json.JSONObject(sp.getString("nodeinfo_cache", "{}")); }
        catch (Throwable t) { return new org.json.JSONObject(); }
    }
    private void saveNodeCache(String name, org.json.JSONObject v) {
        try {
            org.json.JSONObject all = nodeCacheAll();
            all.put(name, v);
            sp.edit().putString("nodeinfo_cache", all.toString()).commit();
        } catch (Throwable ignored) {}
    }
    private void applyNodeCache(NodeCard n, org.json.JSONObject q) {
        if (q == null) return;
        n.state = q.optString("state", n.state);
        n.load = q.optString("load", n.load);
        n.load1 = q.optString("load1", ""); n.load5 = q.optString("load5", ""); n.load15 = q.optString("load15", "");
        n.bwPct = q.optString("bwPct", ""); n.cpuPct = q.optString("cpuPct", "");
        n.memPct = q.optString("memPct", ""); n.ioPct = q.optString("ioPct", "");
        n.connRate = q.optString("connRate", ""); n.ctrlTime = q.optString("ctrlTime", "");
        n.ver = q.optString("ver", ""); n.cores = q.optString("cores", "");
        n.ip = q.optString("ip", ""); n.trafficOut = q.optString("trafficOut", "");
        n.uptime = q.optString("uptime", ""); n.connCount = q.optString("connCount", "");
        n.tunnelCount = q.optString("tunnelCount", "");
        n.nodeIn = q.optString("nodeIn", ""); n.nodeOut = q.optString("nodeOut", "");
        n.collectState = q.optString("collectState", "");
    }

    /** 按节点名聚合官方 /tunnel 的真实今日流量、隧道数、连接数。 */
    private String nodeToday(NodeCard n) {
        String in = n.nodeIn.length() > 0 ? n.nodeIn : n.todayIn;
        String out = n.nodeOut.length() > 0 ? n.nodeOut : n.todayOut;
        if (in.length() == 0 && out.length() == 0) return "";
        return "\u5165 " + (in.length() > 0 ? in : "0 B")
                + "  /  \u51fa " + (out.length() > 0 ? out : "0 B");
    }
    private void aggregateNodeStats() {
        for (int i = 0; i < nodes.size(); i++) {
            NodeCard n = nodes.get(i);
            if (!"CHM".equals(n.src)) continue;
            long in = 0, out = 0, conns = 0; int cnt = 0;
            for (int k = 0; k < cards.size(); k++) {
                Card c = cards.get(k);
                if (!"CHM".equals(c.src) || c.raw == null) continue;
                String nd = pick(c.raw, "node", "nodename");
                if (!n.name.equals(nd)) continue;
                cnt++;
                in += flowNum(pick(c.raw, "today_traffic_in"));
                out += flowNum(pick(c.raw, "today_traffic_out"));
                conns += flowNum(pick(c.raw, "cur_conns", "connections"));
            }
            if (cnt > 0) {
                if (n.tunnelCount.length() == 0) n.tunnelCount = String.valueOf(cnt);
                if (n.connCount.length() == 0) n.connCount = String.valueOf(conns);
                n.todayIn = humanBytes(String.valueOf(in));
                n.todayOut = humanBytes(String.valueOf(out));
            }
        }
    }

    /** 统计卡里的真实聚合：节点数来自 /node，隧道/连接/流量来自 /tunnel 原始字段。 */
    private void renderNodeStats() {
        if (nodeStatsV == null || nodeFlowV == null) return;
        nodeStatsV.removeAllViews(); nodeFlowV.removeAllViews();
        int total = nodes.size(), checked = 0, online = 0;
        for (int i = 0; i < nodes.size(); i++) {
            NodeCard n = nodes.get(i);
            if (n.state.length() > 0) {
                checked++;
                if ("\u5728\u7ebf".equals(n.state)) online++;
            }
        }
        int myTunnels = 0; long conns = 0, tin = 0, tout = 0;
        for (int i = 0; i < cards.size(); i++) {
            Card c = cards.get(i);
            if (!"CHM".equals(c.src)) continue;
            myTunnels++;
            if (c.raw == null) continue;
            try { conns += Long.parseLong(pick(c.raw, "cur_conns", "connections")); } catch (Throwable ignored) {}
            try { tin += Long.parseLong(pick(c.raw, "today_traffic_in")); } catch (Throwable ignored) {}
            try { tout += Long.parseLong(pick(c.raw, "today_traffic_out")); } catch (Throwable ignored) {}
        }

        LinearLayout top = row(null);
        top.setGravity(Gravity.CENTER_VERTICAL);
        View big = statCard("\u8282\u70b9\u603b\u6570", String.valueOf(total),
                checked > 0 ? "\u5df2\u68c0\u6d4b\u5728\u7ebf " + online + " / " + checked : "\u5f85\u68c0\u6d4b", true);
        top.addView(big, new LinearLayout.LayoutParams(0, WRAP, 1));
        LinearLayout right = new LinearLayout(this);
        right.setOrientation(LinearLayout.VERTICAL);
        right.setPadding(dp(8), 0, 0, 0);
        right.addView(statCard("\u6211\u7684\u96a7\u9053", String.valueOf(myTunnels), "", false), lp(0, 0));
        right.addView(statCard("\u5f53\u524d\u8fde\u63a5", String.valueOf(conns), "", false), lp(0, 8));
        top.addView(right, new LinearLayout.LayoutParams(0, WRAP, 1));
        nodeStatsV.addView(top, new LinearLayout.LayoutParams(MATCH, WRAP));

        LinearLayout flow = row(null);
        flow.addView(statCard("\u4eca\u65e5\u5165\u7ad9", humanBytes(String.valueOf(tin)), "\u2193", false),
                new LinearLayout.LayoutParams(0, WRAP, 1));
        View out = statCard("\u4eca\u65e5\u51fa\u7ad9", humanBytes(String.valueOf(tout)), "\u2191", false);
        LinearLayout.LayoutParams op = new LinearLayout.LayoutParams(0, WRAP, 1);
        op.leftMargin = dp(8); flow.addView(out, op);
        nodeFlowV.addView(flow, new LinearLayout.LayoutParams(MATCH, WRAP));
    }

    private View statCard(String label, String value, String extra, boolean big) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(13), dp(11), dp(13), dp(11));
        GradientDrawable g = new GradientDrawable();
        g.setColor(big ? 0xFFF8DCE5 : CARD);
        g.setCornerRadius(dp(15)); g.setStroke(1, big ? 0xFFF2CBD7 : LINE);
        c.setBackground(g);
        if (big) {
            TextView tick = new TextView(this);
            tick.setText("\u2713"); tick.setTextSize(14); tick.setTextColor(0xFFFFFFFF);
            tick.setGravity(Gravity.CENTER);
            GradientDrawable tg = new GradientDrawable();
            tg.setColor(0xFFB8657C); tg.setCornerRadius(dp(13));
            tick.setBackground(tg);
            c.addView(tick, new LinearLayout.LayoutParams(dp(26), dp(26)));
            c.addView(sub(label, 11), lp(0, 12));
        } else {
            c.addView(sub(label, 11), lp(0, 0));
        }
        TextView v = title(value, big ? 24 : 19, true);
        v.setSingleLine(true); v.setEllipsize(android.text.TextUtils.TruncateAt.END);
        c.addView(v, lp(0, 4));
        if (extra.length() > 0) c.addView(sub(extra, 10), lp(0, 3));
        return c;
    }

    private boolean nodeVisible(NodeCard n) {
        if (nodeQuery.length() > 0 && !(n.name + " " + n.id + " " + n.area)
                .toLowerCase().contains(nodeQuery.toLowerCase())) return false;
        if (nodeOnlyOnline && !"\u5728\u7ebf".equals(n.state)) return false;
        if (nodeNotOverload && n.load.length() > 0) {
            try { if (Double.parseDouble(n.load) > 80) return false; } catch (Throwable ignored) {}
        }
        return true;
    }

    private void renderNodeCards() {
        if (nodeListV == null) return;
        nodeListV.removeAllViews();
        aggregateNodeStats();
        renderNodeStats();
        int shown = 0;
        for (int i = 0; i < nodes.size(); i++) {
            final NodeCard n = nodes.get(i);
            if (!nodeVisible(n)) continue;
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(dp(14), dp(12), dp(14), dp(12));
            GradientDrawable g = new GradientDrawable();
            g.setColor(CARD); g.setCornerRadius(dp(15)); g.setStroke(1, LINE);
            card.setBackground(g);

            LinearLayout head = row(null);
            head.setGravity(Gravity.CENTER_VERTICAL);
            String h = (n.id.length() > 0 ? "#" + n.id + "  " : "") + (n.name.length() > 0 ? n.name : "\u8282\u70b9");
            TextView ht = title(h, 16, true);
            ht.setTextColor(ACCENT);
            ht.setSingleLine(true); ht.setEllipsize(android.text.TextUtils.TruncateAt.END);
            head.addView(ht, new LinearLayout.LayoutParams(0, WRAP, 1));
            if (n.state.length() > 0) {
                TextView st = title(n.state, 13, false);
                st.setTextColor("\u79bb\u7ebf".equals(n.state) ? 0xFFCC5566 : 0xFF5B9E76);
                head.addView(st, new LinearLayout.LayoutParams(WRAP, WRAP));
            }
            if (false) {
                TextView tg = chip(n.src);
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(WRAP, WRAP);
                p.leftMargin = dp(8); head.addView(tg, p);
            }
            card.addView(head, new LinearLayout.LayoutParams(MATCH, WRAP));

            // 图9/图10：隧道 x · 连接 y · z% 负载（数值来自官方 /nodeinfo 或 /tunnel 聚合）
            StringBuilder m = new StringBuilder();
            if (n.tunnelCount.length() > 0) m.append("隧道 ").append(n.tunnelCount);
            if (n.connCount.length() > 0) m.append(m.length() > 0 ? "  ·  " : "").append("连接 ").append(n.connCount);
            if (n.load.length() > 0) m.append(m.length() > 0 ? "  ·  " : "").append(n.load).append("% 负载");
            if ("离线".equals(n.state)) m.append(m.length() > 0 ? "  ·  " : "").append("离线");
            if (m.length() > 0) card.addView(sub(m.toString(), 11), lp(0, 9));
            if (n.area.length() > 0 || n.group.length() > 0) {
                StringBuilder area = new StringBuilder();
                if (n.area.length() > 0) area.append(n.area);
                if (n.group.length() > 0) area.append(area.length() > 0 ? "  ·  " : "").append("组 ").append(n.group);
                card.addView(sub(area.toString(), 10), lp(0, 5));
            }
            if (n.load.length() > 0) {
                int pct;
                try { pct = (int) Double.parseDouble(n.load); } catch (Throwable t) { pct = -1; }
                if (pct >= 0) card.addView(loadBar(pct), lp(0, 8));
            }
            card.addView(hair(8));

            // 简略 / 详细共有：支持协议、运行时长、今日流量，取不到写「未知」不删行
            card.addView(kv("支持协议", n.proto.length() > 0 ? n.proto : "未知"));
            card.addView(kv("运行时长", n.uptime.length() > 0 ? n.uptime : "未知"));
            String today = nodeToday(n);
            card.addView(kv("今日流量", today.length() > 0 ? today : "未知"));

            if (nodeDetailed) {
                card.addView(kv("版本", n.ver.length() > 0 ? n.ver : "未知"));
                String loads = (n.load1.length() > 0 ? n.load1 : "—") + " / "
                        + (n.load5.length() > 0 ? n.load5 : "—") + " / "
                        + (n.load15.length() > 0 ? n.load15 : "—");
                card.addView(kv("Load 1m / 5m / 15m", loads));
                String net = (n.bwPct.length() > 0 ? n.bwPct : "未知") + " / "
                        + (n.cpuPct.length() > 0 ? n.cpuPct : "未知") + " / "
                        + (n.connCount.length() > 0 ? n.connCount : "未知");
                card.addView(kv("网络 / CPU / 连接", net));
                card.addView(kv("内存 / I/O 等待",
                        (n.memPct.length() > 0 ? n.memPct : "未知") + " / "
                                + (n.ioPct.length() > 0 ? n.ioPct : "未知")));
                if (n.connRate.length() > 0) card.addView(kv("新增连接速率", n.connRate));
                card.addView(kv("中控接收", n.ctrlTime.length() > 0 ? n.ctrlTime : "未知"));
                if (n.collectState.length() > 0 && !"正常".equals(n.collectState))
                    card.addView(kv("采集状态", n.collectState));
                if (n.cores.length() > 0) card.addView(kv("CPU 核心", n.cores));
                if (n.ip.length() > 0) card.addView(kv("节点 IP", n.ip));
                if (n.trafficOut.length() > 0) card.addView(kv("传出总流量", n.trafficOut));
            }
            if (n.notes.length() > 0) card.addView(sub(n.notes, 10), lp(0, 8));
            nodeListV.addView(card, lp(0, shown == 0 ? 0 : 9));
            shown++;
        }
        if (nodeCountV != null) nodeCountV.setText("\u8282\u70b9\u5217\u8868 (" + nodes.size() + ")");
        if (shown == 0) {
            TextView t = sub(nodes.isEmpty()
                    ? "\u5b98\u65b9\u672a\u8fd4\u56de\u8282\u70b9\u6570\u636e\uff0c\u4e0d\u5c55\u793a\u5047\u5217\u8868"
                    : "\u5f53\u524d\u7b5b\u9009\u4e0b\u6ca1\u6709\u8282\u70b9", 12);
            t.setPadding(dp(4), dp(8), dp(4), dp(4));
            nodeListV.addView(t, lp(0, 4));
        }
        finishRefresh();
    }

    /** 详细模式：逐个向官方 /nodeinfo 取真实状态/负载，失败就跳过，绝不填假值。 */
    private void pullNodeInfos() {

        if (System.currentTimeMillis() - lastNodeInfo < 60000) return;
        lastNodeInfo = System.currentTimeMillis();
        new Thread(new Runnable() {
            @Override public void run() {
                final String t;
                try { t = token(); } catch (Throwable e) { return; }
                if (t.length() == 0) return;
                java.util.ArrayList<String> names = new java.util.ArrayList<String>();
                for (int i = 0; i < nodes.size() && names.size() < 40; i++)
                    if ("CHM".equals(nodes.get(i).src) && nodes.get(i).name.length() > 0)
                        names.add(nodes.get(i).name);
                for (int i = 0; i < names.size(); i++) {
                    final String nm = names.get(i);
                    try {
                        String url = Net.API + "nodeinfo?token="
                                + java.net.URLEncoder.encode(t, "UTF-8")
                                + "&node=" + java.net.URLEncoder.encode(nm, "UTF-8");
                        String r = Net.request(url, t, null);
                        org.json.JSONObject root = objOf(r);
                        if (root == null) continue;
                        org.json.JSONObject d = root.optJSONObject("data");
                        if (d == null) d = root;
                        org.json.JSONObject d2 = d.optJSONObject("data");
                        if (d2 != null) d = d2;
                        org.json.JSONObject src = d.optJSONObject("node_details");
                        if (src == null) src = d;
                        org.json.JSONArray sl = d.optJSONArray("status_list");
                        org.json.JSONObject last = (sl != null && sl.length() > 0)
                                ? sl.optJSONObject(sl.length() - 1) : null;
                        org.json.JSONObject prev = (sl != null && sl.length() > 1)
                                ? sl.optJSONObject(sl.length() - 2) : null;
                        if (last == null) last = src;

                        final String st = officialState(pick(d, "state", "status"));
                        final String load = pick(last, "bandwidth_usage_percent", "cpu_usage", "load1");
                        final String l1 = pick(src, "load1"), l5 = pick(src, "load5"), l15 = pick(src, "load15");
                        final String bwp = pick(last, "bandwidth_usage_percent", "upload_bandwidth");
                        final String cpup = pick(last, "cpu_usage");
                        final String mem = percentPair(last, src, "memory_used", "memory_total");
                        final String io = pick(last, "iowait", "io_wait", "iowait_percent");
                        final String rate = connRate(prev, last);
                        final String ctrl = beijingTime(pick(last, "timestamp"));
                        final String ver = pick(src, "version");
                        final String cores = pick(src, "num_cores");
                        final String ip = pick(src, "realIp", "ip");
                        final String out = humanBytes(pick(src, "total_traffic_out"));
                        final String nin = humanBytes(pick(src, "total_traffic_in", "today_traffic_in"));
                        final String nout = humanBytes(pick(src, "total_traffic_out", "today_traffic_out"));
                        final String upRaw = pick(src, "uptime", "uptime_str", "uptime_seconds");
                        final String up = uptimeText(upRaw);
                        String cc = pick(last, "cur_conns", "active_conn", "client_counts");
                        long prox = 0;
                        String[] pk = {"proxy_tcp", "proxy_udp", "proxy_http", "proxy_https"};
                        for (int q = 0; q < pk.length; q++) prox += flowNum(pick(last, pk[q]));
                        final String conns = cc;
                        final String tunnels = prox > 0 ? String.valueOf(prox) : "";
                        final String stateOk = "正常";
                        runOnUiThread(new Runnable() {
                            @Override public void run() {
                                for (int k = 0; k < nodes.size(); k++) {
                                    NodeCard n = nodes.get(k);
                                    if (!"CHM".equals(n.src) || !n.name.equals(nm)) continue;
                                    if (st.length() > 0) n.state = st;
                                    if (load.length() > 0) n.load = load;
                                    if (l1.length() > 0) n.load1 = l1;
                                    if (l5.length() > 0) n.load5 = l5;
                                    if (l15.length() > 0) n.load15 = l15;
                                    if (bwp.length() > 0) n.bwPct = bwp;
                                    if (cpup.length() > 0) n.cpuPct = cpup;
                                    if (mem.length() > 0) n.memPct = mem;
                                    if (io.length() > 0) n.ioPct = io;
                                    if (rate.length() > 0) n.connRate = rate;
                                    if (ctrl.length() > 0) n.ctrlTime = ctrl;
                                    if (ver.length() > 0) n.ver = ver;
                                    if (cores.length() > 0) n.cores = cores;
                                    if (ip.length() > 0) n.ip = ip;
                                    if (out.length() > 0) n.trafficOut = out;
                                    if (nin.length() > 0) n.nodeIn = nin;
                                    if (nout.length() > 0) n.nodeOut = nout;
                                    if (up.length() > 0) n.uptime = up;
                                    if (conns.length() > 0) n.connCount = conns;
                                    if (tunnels.length() > 0) n.tunnelCount = tunnels;
                                    n.collectState = stateOk;
                                    try {
                                        org.json.JSONObject q = new org.json.JSONObject();
                                        q.put("state", n.state); q.put("load", n.load);
                                        q.put("load1", n.load1); q.put("load5", n.load5); q.put("load15", n.load15);
                                        q.put("bwPct", n.bwPct); q.put("cpuPct", n.cpuPct);
                                        q.put("memPct", n.memPct); q.put("ioPct", n.ioPct);
                                        q.put("connRate", n.connRate); q.put("ctrlTime", n.ctrlTime);
                                        q.put("ver", n.ver); q.put("cores", n.cores); q.put("ip", n.ip);
                                        q.put("trafficOut", n.trafficOut); q.put("uptime", n.uptime);
                                        q.put("connCount", n.connCount); q.put("tunnelCount", n.tunnelCount);
                                        q.put("nodeIn", n.nodeIn); q.put("nodeOut", n.nodeOut);
                                        q.put("collectState", n.collectState);
                                        saveNodeCache(nm, q);
                                    } catch (Throwable ignored) {}
                                }
                                aggregateNodeStats();
                                renderNodeCards();
                            }
                        });
                    } catch (Throwable ignored) {}
                }
                runOnUiThread(new Runnable() {
                    @Override public void run() { aggregateNodeStats(); renderNodeCards(); finishRefresh(); }
                });
            }
        }, "nodeinfo").start();

    }

    private View kv(String k, String v) {
        LinearLayout r = row(null);
        r.setPadding(0, dp(5), 0, 0);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.addView(sub(k, 13), new LinearLayout.LayoutParams(0, WRAP, 0.9f));
        TextView x = title(v, 12, false);
        x.setSingleLine(true);
        x.setEllipsize(android.text.TextUtils.TruncateAt.END);
        r.addView(x, new LinearLayout.LayoutParams(0, WRAP, 1.25f));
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

        trendBoxV = new LinearLayout(this);
        trendBoxV.setOrientation(LinearLayout.VERTICAL);
        box.addView(trendBoxV, lp(0, 14));

        TextView secH = title("\u8d26\u6237\u4e0e\u5b89\u5168", 15, true);
        secH.setTextColor(ACCENT);
        box.addView(secH, lp(0, 18));
        securityBoxV = new LinearLayout(this);
        securityBoxV.setOrientation(LinearLayout.VERTICAL);
        box.addView(securityBoxV, lp(0, 10));

        box.addView(btn("\u9000\u51fa\u767b\u5f55", false, new View.OnClickListener() {
            @Override public void onClick(View v) { logout(); }
        }), lp(0, 16));
        renderUser();
        renderTrend();
        renderSecurity();
        pullDailyFlow();
    }

    // ================================================================ 每日用量趋势（图4，真实数据）
    private PopupWindow trendPopup = null;
    /** 图6 那种紧贴「最近 N 天」的小下拉，白底圆角、选中项灰底，不整屏变暗。 */
    private void showTrendRange(View anchor, final int[] opts, final String[] labels) {
        try { if (trendPopup != null && trendPopup.isShowing()) trendPopup.dismiss(); }
        catch (Throwable ignored) {}
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(5), dp(5), dp(5), dp(5));
        GradientDrawable g = new GradientDrawable();
        g.setColor(0xFFFFFFFF); g.setCornerRadius(dp(13)); g.setStroke(1, 0xFFF0E1E6);
        box.setBackground(g);
        for (int i = 0; i < labels.length; i++) {
            TextView t = new TextView(this);
            t.setText(labels[i]); t.setTextSize(15); t.setTextColor(TEXT);
            t.setPadding(dp(16), dp(13), dp(26), dp(13));
            GradientDrawable ig = new GradientDrawable();
            boolean sel = opts[i] == trendDays;
            ig.setColor(sel ? 0xFFEDEDED : 0x00000000);
            ig.setCornerRadius(dp(9));
            t.setBackground(ig);
            final int idx = i;
            t.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    try { if (trendPopup != null) trendPopup.dismiss(); } catch (Throwable ignored) {}
                    trendDays = opts[idx];
                    renderTrend();
                }
            });
            box.addView(t, new LinearLayout.LayoutParams(MATCH, WRAP));
        }
        PopupWindow pw = new PopupWindow(box, dp(186), WRAP, true);
        pw.setOutsideTouchable(true); pw.setFocusable(true);
        pw.setBackgroundDrawable(new ColorDrawable(0));
        pw.setElevation(dp(10)); pw.setAnimationStyle(0);
        pw.setOnDismissListener(new PopupWindow.OnDismissListener() {
            @Override public void onDismiss() { trendPopup = null; }
        });
        int[] loc = new int[2]; anchor.getLocationOnScreen(loc);
        int scrW = getResources().getDisplayMetrics().widthPixels;
        int w = dp(186);
        int x = loc[0] + anchor.getWidth() - w;
        if (x < dp(10)) x = dp(10);
        if (x > scrW - w - dp(10)) x = scrW - w - dp(10);
        try { pw.showAtLocation(anchor, Gravity.NO_GRAVITY, x, loc[1] + anchor.getHeight() + dp(2)); }
        catch (Throwable t) { toast("\u65e0\u6cd5\u5c55\u5f00\uff1a" + t.getMessage()); return; }
        trendPopup = pw;
    }

    private void renderTrend() {
        if (trendBoxV == null) return;
        trendBoxV.removeAllViews();
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(14), dp(13), dp(14), dp(13));
        GradientDrawable g = new GradientDrawable();
        g.setColor(CARD); g.setCornerRadius(dp(16)); g.setStroke(1, LINE);
        c.setBackground(g);

        LinearLayout head = row(null);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(title("\u6bcf\u65e5\u7528\u91cf\u8d8b\u52bf", 15, true),
                new LinearLayout.LayoutParams(0, WRAP, 1));
        TextView sw = sub("\u6700\u8fd1 " + trendDays + " \u5929  \u25be", 11);
        sw.setTextColor(ACCENT);
        sw.setPadding(dp(10), dp(5), dp(4), dp(5));
        final int[] opts = {7, 14, 30};
        final String[] labels = {"\u6700\u8fd1 7 \u5929", "\u6700\u8fd1 14 \u5929", "\u6700\u8fd1 30 \u5929"};
        sw.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showTrendRange(v, opts, labels); }
        });
        head.addView(sw, new LinearLayout.LayoutParams(WRAP, WRAP));
        c.addView(head, new LinearLayout.LayoutParams(MATCH, WRAP));

        java.util.ArrayList<String> keys = new java.util.ArrayList<String>(dailyFlow.keySet());
        int from = Math.max(0, keys.size() - trendDays);
        java.util.List<String> use = keys.subList(from, keys.size());
        long sum = 0;
        long max = 1;
        for (int i = 0; i < use.size(); i++) {
            long[] v = dailyFlow.get(use.get(i));
            long t = v[0] + v[1]; sum += t; if (t > max) max = t;
        }
        c.addView(sub("\u8fd1 " + trendDays + " \u5929\u7d2f\u8ba1\uff1a" + humanBytes(String.valueOf(sum)), 11), lp(0, 10));

        if (use.isEmpty()) {
            c.addView(sub("\u5b98\u65b9\u672a\u8fd4\u56de\u6bcf\u65e5\u6d41\u91cf\u6570\u636e\uff0c\u8fd9\u91cc\u4e0d\u586b\u5047\u503c", 11), lp(0, 12));
            trendBoxV.addView(c, lp(0, 0));
            return;
        }
        for (int i = 0; i < use.size(); i++) {
            String k = use.get(i);
            long[] v = dailyFlow.get(k);
            long total = v[0] + v[1];
            LinearLayout line = row(null);
            line.setGravity(Gravity.CENTER_VERTICAL);
            TextView d = sub(k, 11);
            line.addView(d, new LinearLayout.LayoutParams(0, WRAP, 1));
            // 粉色比例条：按近 N 天最大值算，数值真实
            View bar = new View(this);
            GradientDrawable bg2 = new GradientDrawable();
            bg2.setColor(0xFFF6DCE5); bg2.setCornerRadius(dp(4));
            bar.setBackground(bg2);
            int w = (int) (dp(110) * total / (double) max);
            if (w < dp(3)) w = dp(3);
            line.addView(bar, new LinearLayout.LayoutParams(w, dp(7)));
            TextView n = sub(humanBytes(String.valueOf(total)), 10);
            LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(WRAP, WRAP);
            np.leftMargin = dp(8);
            line.addView(n, np);
            c.addView(line, new LinearLayout.LayoutParams(MATCH, WRAP));
        }
        trendBoxV.addView(c, lp(0, 0));
    }

    // ================================================================ 账户与安全（只做到「修改登录密码」这一行）
    private View securityRow(String t, String d, String right,
                             View.OnClickListener act) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.HORIZONTAL);
        c.setGravity(Gravity.CENTER_VERTICAL);
        c.setPadding(dp(14), dp(12), dp(14), dp(12));
        GradientDrawable g = new GradientDrawable();
        g.setColor(CARD); g.setCornerRadius(dp(14)); g.setStroke(1, LINE);
        c.setBackground(g);
        LinearLayout txt = new LinearLayout(this);
        txt.setOrientation(LinearLayout.VERTICAL);
        txt.addView(title(t, 14, true), lp(0, 0));
        txt.addView(sub(d, 11), lp(0, 4));
        c.addView(txt, new LinearLayout.LayoutParams(0, WRAP, 1));
        TextView r = sub(right, 13);
        r.setTextColor(ACCENT);
        r.setPadding(dp(8), dp(5), dp(4), dp(5));
        c.addView(r, new LinearLayout.LayoutParams(WRAP, WRAP));
        if (act != null) { c.setClickable(true); c.setOnClickListener(act); }
        return c;
    }

    private void renderSecurity() {
        if (securityBoxV == null) return;
        securityBoxV.removeAllViews();
        String tk = "";
        try { tk = token(); } catch (Throwable ignored) {}
        final String key = tk;
        // ① 账户访问密钥：真令牌（掩码显示），复制 / 刷新都是真动作
        securityBoxV.addView(securityRow("\u8d26\u6237\u8bbf\u95ee\u5bc6\u94a5",
                "\u7528\u4e8e\u8d26\u6237\u767b\u5f55\u4e0e\u63a7\u5236\u9762\u677f\u9274\u6743  \u00b7  "
                        + (tk.length() > 0 ? mask(tk) : "\u672a\u767b\u5f55") + "  \u00b7  \u590d\u5236 / \u91cd\u65b0\u6388\u6743",
                "\u590d\u5236", new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        if (key.length() == 0) { toast("\u8bf7\u5148\u767b\u5f55"); return; }
                        copy(key); toast("\u5df2\u590d\u5236\u8bbf\u95ee\u5bc6\u94a5");
                    }
                }), lp(0, 0));
        // ② 通行密钥：本机真实状态（未绑定任何 Passkey，不编数字）
        int passkeys = 0;
        securityBoxV.addView(securityRow("\u901a\u884c\u5bc6\u94a5 (Passkey)",
                "\u5df2\u7ed1\u5b9a " + passkeys + " \u679a  \u00b7  \u672c\u673a\u672a\u5b58\u50a8\u4efb\u4f55\u901a\u884c\u5bc6\u94a5",
                "\u203a", null), lp(0, 8));
        // ③ 修改登录密码：只做到这一行，真跳官网；这一行之后的功能一个都不加
        securityBoxV.addView(securityRow("\u4fee\u6539\u767b\u5f55\u5bc6\u7801",
                "\u524d\u5f80\u5b98\u65b9\u8d26\u6237\u5b89\u5168\u8bbe\u7f6e\u4fee\u6539",
                "\u203a", new View.OnClickListener() {
                    @Override public void onClick(View v) { openPanel(); }
                }), lp(0, 8));
    }


    /** 官方 v1 /flow_zong.php 返回每日 {time,traffic_in,traffic_out}；多基址探测，失败只用今日真值兜底。 */
    private void pullDailyFlow() {
        final String t;
        try { t = token(); } catch (Throwable e) { return; }
        if (t.length() == 0) { runOnUiThread(new Runnable() { @Override public void run() { renderTrend(); } }); return; }
        new Thread(new Runnable() {
            @Override public void run() {
                final java.util.LinkedHashMap<String, long[]> got = new java.util.LinkedHashMap<String, long[]>();
                String[] bases = {
                    "https://cf-v1.uapis.cn/flow_zong.php",
                    "https://api.chmlfrp.net/flow_zong.php",
                    "https://v1.chmlfrp.net/flow_zong.php"
                };
                boolean ok = false;
                for (int b = 0; b < bases.length && !ok; b++) {
                    try {
                        String url = bases[b] + "?usertoken=" + java.net.URLEncoder.encode(t, "UTF-8");
                        String r = Net.request(url, null, null);
                        org.json.JSONObject o = objOf(r);
                        if (o == null) continue;
                        if (!"success".equalsIgnoreCase(pick(o, "status", "state"))) continue;
                        org.json.JSONArray a = arrayOf(r);
                        if (a == null || a.length() == 0) continue;
                        for (int i = 0; i < a.length(); i++) {
                            org.json.JSONObject q = a.optJSONObject(i);
                            if (q == null) continue;
                            String day = pick(q, "time", "date");
                            if (day.length() == 0) continue;
                            long in = flowNum(pick(q, "traffic_in", "in", "download"));
                            long out = flowNum(pick(q, "traffic_out", "out", "upload"));
                            got.put(day, new long[]{in, out});
                        }
                        ok = !got.isEmpty();
                    } catch (Throwable ignored) {}
                }
                if (!ok) {
                    // 兜底只放官方 /tunnel 的今日真实流量，不编历史 0
                    long in = 0, out = 0;
                    for (int i = 0; i < cards.size(); i++) {
                        Card c = cards.get(i);
                        if (!"CHM".equals(c.src) || c.raw == null) continue;
                        in += flowNum(pick(c.raw, "today_traffic_in"));
                        out += flowNum(pick(c.raw, "today_traffic_out"));
                    }
                    if (in > 0 || out > 0) {
                        String day = new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.getDefault())
                                .format(new java.util.Date());
                        got.put(day, new long[]{in, out});
                    }
                }
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        dailyFlow.clear(); dailyFlow.putAll(got);
                        renderTrend();
                    }
                });
            }
        }, "daily-flow").start();
    }
    private static long flowNum(String s) {
        if (s.length() == 0) return 0;
        try { return (long) Double.parseDouble(s.trim()); } catch (Throwable t) { return 0; }
    }


    private View fieldCell(String key) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(0, dp(8), dp(8), 0);
        c.addView(sub(key, 10), lp(0, 0));
        TextView v = title(userFields.get(key), 12, true);
        v.setSingleLine(true);
        v.setEllipsize(android.text.TextUtils.TruncateAt.END);
        c.addView(v, lp(0, 2));
        return c;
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

        java.util.ArrayList<String> shorts = new java.util.ArrayList<String>();
        java.util.ArrayList<String> longs = new java.util.ArrayList<String>();
        java.util.ArrayList<String> keys = new java.util.ArrayList<String>(userFields.keySet());
        for (int q = 0; q < keys.size(); q++)
            (shortVal(userFields.get(keys.get(q))) ? shorts : longs).add(keys.get(q));
        int i = 0;
        while (i < shorts.size()) {
            int n = Math.min(3, shorts.size() - i);
            LinearLayout line = row(null);
            if (n == 1 && !longs.isEmpty()) {
                // 长值 + 短值 2 列（长值占 2 份宽）
                line.addView(fieldCell(longs.remove(0)), new LinearLayout.LayoutParams(0, WRAP, 2));
                line.addView(fieldCell(shorts.get(i)), new LinearLayout.LayoutParams(0, WRAP, 1));
                i++;
            } else {
                for (int k = 0; k < n; k++)
                    line.addView(fieldCell(shorts.get(i + k)), new LinearLayout.LayoutParams(0, WRAP, 1));
                i += n;
            }
            card.addView(line, new LinearLayout.LayoutParams(MATCH, WRAP));
        }
        for (int q = 0; q < longs.size(); q++)
            card.addView(fieldCell(longs.get(q)), new LinearLayout.LayoutParams(MATCH, WRAP));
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
    // ================================================================ ④ 功能页（内置网站 + 绑定隧道·测试）
    private void fillToolsPage(LinearLayout box) {
        toolsRootV = box;
        renderTools();
    }

    /** 第二十一步：功能页顶部三段导航，沿用底部 Dock 的玻璃胶囊质感。 */
    private View buildToolsNav() {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.HORIZONTAL);
        wrap.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout seg = new LinearLayout(this);
        seg.setOrientation(LinearLayout.HORIZONTAL);
        seg.setPadding(dp(5), dp(5), dp(5), dp(5));
        GradientDrawable sg = new GradientDrawable();
        sg.setColor(0xFFFFFFFF); sg.setCornerRadius(dp(23)); sg.setStroke(1, LINE);
        seg.setBackground(sg); seg.setElevation(dp(4));
        final String[] labels = {"内置网站", "社区功能", "未知"};
        final String[] icons = {"\u25c9", "\u2726", "\u25cc"};
        for (int i = 0; i < 3; i++) {
            final int idx = i;
            boolean on = (toolsTab == i);
            LinearLayout it = new LinearLayout(this);
            it.setOrientation(LinearLayout.VERTICAL);
            it.setGravity(Gravity.CENTER);
            it.setPadding(dp(4), dp(7), dp(4), dp(7));
            GradientDrawable ig = new GradientDrawable();
            ig.setColor(on ? ACCENT : 0x00000000);
            ig.setCornerRadius(dp(18));
            it.setBackground(ig);
            TextView ic = new TextView(this);
            ic.setText(icons[i]); ic.setTextSize(12); ic.setGravity(Gravity.CENTER);
            ic.setTextColor(on ? Color.WHITE : ACCENT);
            it.addView(ic, lp(0, 0));
            TextView tx = new TextView(this);
            tx.setText(labels[i]); tx.setTextSize(11); tx.setGravity(Gravity.CENTER);
            tx.setTypeface(null, on ? Typeface.BOLD : Typeface.NORMAL);
            tx.setTextColor(on ? Color.WHITE : MUTED);
            it.addView(tx, lp(0, 1));
            it.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (toolsTab == idx) { renderTools(); return; }
                    toolsTab = idx;
                    logEx("功能", "I", "切换功能子页 · " + labels[idx]);
                    renderTools();
                }
            });
            seg.addView(it, new LinearLayout.LayoutParams(0, WRAP, 1));
        }
        wrap.addView(seg, new LinearLayout.LayoutParams(0, WRAP, 1));
        TextView rf = new TextView(this);
        rf.setText("\u21bb"); rf.setTextSize(18); rf.setTextColor(ACCENT);
        rf.setGravity(Gravity.CENTER);
        GradientDrawable rg = new GradientDrawable();
        rg.setShape(GradientDrawable.OVAL);
        rg.setColor(0xFFFFFFFF); rg.setStroke(1, LINE);
        rf.setBackground(rg); rf.setElevation(dp(3));
        rf.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { doRefresh(); }
        });
        LinearLayout.LayoutParams rpp = new LinearLayout.LayoutParams(dp(40), dp(40));
        rpp.leftMargin = dp(10);
        wrap.addView(rf, rpp);
        return wrap;
    }

    /** 内置网站页顶部三格概览，不和下面状态卡重复。 */
    private View webOverview() {
        LinearLayout line = row(null);
        String[] lab = {"访问次数", "可下载文件", "公网链路"};
        String[] val = new String[3];
        try { val[0] = String.valueOf(net.lyu323.chmlfrp.BuiltinWeb.hits()); } catch (Throwable t) { val[0] = "—"; }
        try { val[1] = net.lyu323.chmlfrp.BuiltinWeb.files(MainActivity.this).length + " 个"; } catch (Throwable t) { val[1] = "—"; }
        val[2] = linkShort();
        for (int i = 0; i < 3; i++) {
            LinearLayout cell = new LinearLayout(this);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setGravity(Gravity.CENTER);
            cell.setPadding(dp(6), dp(11), dp(6), dp(11));
            GradientDrawable cg = new GradientDrawable();
            cg.setColor(CARD); cg.setCornerRadius(dp(14)); cg.setStroke(1, LINE);
            cell.setBackground(cg);
            TextView v = title(val[i], 12, true);
            v.setTextColor(i == 2 && val[i].startsWith("⚠") ? 0xFFC05A76 : ACCENT);
            v.setGravity(Gravity.CENTER); v.setSingleLine(true);
            v.setEllipsize(android.text.TextUtils.TruncateAt.END);
            cell.addView(v, lp(0, 0));
            TextView l = sub(lab[i], 10); l.setGravity(Gravity.CENTER);
            cell.addView(l, lp(0, 3));
            LinearLayout.LayoutParams cpp = new LinearLayout.LayoutParams(0, WRAP, 1);
            cpp.rightMargin = i < 2 ? dp(8) : 0;
            line.addView(cell, cpp);
        }
        return line;
    }
    private String linkShort() {
        String s = LinkTruth.readAny(this, "chmlfrp", "chmlfrp")[0];
        if (LinkTruth.OK.equals(s)) return "✓ 可访问";
        if (LinkTruth.VHOST.equals(s)) return "⚠ 未命中";
        if (LinkTruth.NOREPLY.equals(s)) return "⚠ 无响应";
        if (LinkTruth.LOCAL.equals(s)) return "⚠ 本机异常";
        if (LinkTruth.IDLE.equals(s)) return "○ 未运行";
        return "◌ 确认中";
    }

    /** 社区行：圆形徽章 + 标题 + 副标题 + 右箭头，整行可点。 */
    private View communityRow(String icon, int color, String ttl, String desc,
                              View.OnClickListener l) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(dp(4), dp(9), dp(4), dp(9));
        TextView b = new TextView(this);
        b.setText(icon); b.setTextSize(14); b.setGravity(Gravity.CENTER);
        b.setTextColor(color);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.argb(26, Color.red(color), Color.green(color), Color.blue(color)));
        bg.setCornerRadius(dp(12));
        b.setBackground(bg);
        r.addView(b, new LinearLayout.LayoutParams(dp(34), dp(34)));
        LinearLayout mid = new LinearLayout(this);
        mid.setOrientation(LinearLayout.VERTICAL);
        TextView t = title(ttl, 13, true);
        mid.addView(t, lp(0, 0));
        TextView d = sub(desc, 10);
        d.setSingleLine(false);
        mid.addView(d, lp(0, 2));
        LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(0, WRAP, 1);
        mp.leftMargin = dp(11);
        r.addView(mid, mp);
        if (l != null) {
            TextView arrow = new TextView(this);
            arrow.setText("\u203a"); arrow.setTextSize(19); arrow.setTextColor(0xFFC9AEB8);
            r.addView(arrow, new LinearLayout.LayoutParams(WRAP, WRAP));
            r.setOnClickListener(l);
        }
        return r;
    }
    private View communityDivider() {
        View v = new View(this);
        v.setBackgroundColor(LINE);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(MATCH, 1);
        p.leftMargin = dp(48);
        v.setLayoutParams(p);
        return v;
    }
    private void communityGroup(LinearLayout box, String name, String count, View[] rows) {
        LinearLayout hr = row(null);
        hr.setGravity(Gravity.CENTER_VERTICAL);
        TextView h = title(name, 14, true); h.setTextColor(ACCENT);
        hr.addView(h, new LinearLayout.LayoutParams(0, WRAP, 1));
        hr.addView(sub(count, 10), new LinearLayout.LayoutParams(WRAP, WRAP));
        box.addView(hr, lp(0, 18));
        LinearLayout c = card(null);
        c.setPadding(dp(10), dp(6), dp(10), dp(6));
        for (int i = 0; i < rows.length; i++) {
            c.addView(rows[i], lp(0, 0));
            if (i < rows.length - 1) c.addView(communityDivider(), lp(0, 0));
        }
        box.addView(c, lp(0, 8));
    }
    private View communityHero() {
        LinearLayout h = new LinearLayout(this);
        h.setOrientation(LinearLayout.VERTICAL);
        h.setPadding(dp(18), dp(18), dp(18), dp(16));
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xFFFFE7EF, 0xFFFFFFFF});
        g.setCornerRadius(dp(20)); g.setStroke(1, LINE);
        h.setBackground(g);
        LinearLayout top = row(null); top.setGravity(Gravity.CENTER_VERTICAL);
        TextView tag = sub("COMMUNITY  ·  社区", 10); tag.setTextColor(ACCENT);
        top.addView(tag, new LinearLayout.LayoutParams(0, WRAP, 1));
        TextView star = new TextView(this); star.setText("\u2726");
        star.setTextSize(20); star.setTextColor(ACCENT);
        top.addView(star, new LinearLayout.LayoutParams(WRAP, WRAP));
        h.addView(top, lp(0, 0));
        h.addView(title("一起把隧道玩明白", 18, true), lp(0, 6));
        TextView d = sub("官方入口、交流群、实用工具与关于信息，都收在这里。", 11);
        d.setSingleLine(false); h.addView(d, lp(0, 5));
        LinearLayout acts = row(null);
        acts.addView(btn("加入交流群", true, new View.OnClickListener() {
            @Override public void onClick(View v) { openQq(); }
        }), lpw());
        acts.addView(btn("检查更新", false, new View.OnClickListener() {
            @Override public void onClick(View v) { checkUpdate(); }
        }), lpw());
        h.addView(acts, new LinearLayout.LayoutParams(MATCH, WRAP));
        return h;
    }
    private View communityQuick() {
        final String[] ic = {"\u25c9", "\u25c8", "\u2726", "\u21bb"};
        final String[] lb = {"官网", "管理面板", "QQ 群", "检查更新"};
        final int[] cl = {0xFFB8657C, 0xFF5B8DEF, 0xFF3E9B6C, 0xFFD98B3A};
        final View.OnClickListener[] ac = {
            new View.OnClickListener() { @Override public void onClick(View v) { openUrl("https://www.chmlfrp.net/"); } },
            new View.OnClickListener() { @Override public void onClick(View v) { openUrl("https://panel.chmlfrp.net/"); } },
            new View.OnClickListener() { @Override public void onClick(View v) { openQq(); } },
            new View.OnClickListener() { @Override public void onClick(View v) { checkUpdate(); } }
        };
        LinearLayout outer = new LinearLayout(this);
        outer.setOrientation(LinearLayout.VERTICAL);
        for (int r = 0; r < 2; r++) {
            LinearLayout line = row(null);
            for (int q = 0; q < 2; q++) {
                final int i = r * 2 + q;
                LinearLayout cell = new LinearLayout(this);
                cell.setOrientation(LinearLayout.VERTICAL);
                cell.setGravity(Gravity.CENTER);
                cell.setPadding(dp(8), dp(11), dp(8), dp(11));
                GradientDrawable cg = new GradientDrawable();
                cg.setColor(Color.argb(18, Color.red(cl[i]), Color.green(cl[i]), Color.blue(cl[i])));
                cg.setCornerRadius(dp(16)); cg.setStroke(1, LINE);
                cell.setBackground(cg);
                TextView a = new TextView(this);
                a.setText(ic[i]); a.setTextSize(18); a.setTextColor(cl[i]);
                a.setGravity(Gravity.CENTER);
                cell.addView(a, lp(0, 0));
                TextView t = title(lb[i], 11, true); t.setGravity(Gravity.CENTER);
                cell.addView(t, lp(0, 3));
                cell.setOnClickListener(ac[i]);
                LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, WRAP, 1);
                cp.rightMargin = q == 0 ? dp(8) : 0;
                line.addView(cell, cp);
            }
            outer.addView(line, lp(0, 8));
        }
        return outer;
    }

    private String appVersion() {
        try { return getPackageManager().getPackageInfo(getPackageName(), 0).versionName; }
        catch (Throwable t) { return "—"; }
    }
    private String firstPublicLink() {
        try {
            for (int i = 0; i < cards.size(); i++) {
                String d = cards.get(i).domain;
                if (d != null && d.indexOf('.') > 0)
                    return "https://" + d.replaceAll("^https?://", "").replaceAll("/.*$", "");
            }
        } catch (Throwable ignored) {}
        return "";
    }
    private void copyDiag() {
        StringBuilder b = new StringBuilder();
        b.append("版本 ").append(appVersion()).append('\n');
        b.append("ROM ").append(RomCompat.rom()).append('\n');
        b.append("电池 ").append(RomCompat.batteryLine(this)).append('\n');
        b.append("内核 ").append(kernelDiag()).append('\n');
        b.append("链路 ").append(LinkTruth.diag(this, "chmlfrp", "chmlfrp")).append('\n');
        b.append("登录 ").append(CredVault.diag(this)).append('\n');
        b.append("配置 ").append(configText()).append('\n');
        b.append("时间 ").append(nowHms());
        copy(b.toString()); toast("诊断信息已复制");
        logEx("社区", "I", "复制诊断信息 · 版本 " + appVersion());
    }
    private void simpleDialog(String ttl, String msg) {
        try {
            new AlertDialog.Builder(this).setTitle(ttl).setMessage(msg)
                    .setPositiveButton("知道了", null).show();
        } catch (Throwable t) { toast(msg); }
    }

    private int communityTab = 0;
    private String communityCat = "\u5168\u90e8", communityQuery = "";
    private int communitySort = 0;

    private String nz(String s, String d) { return s == null || s.length() == 0 ? d : s; }

    /** 社区页内部二级导航：帖子广场 / 我的 / 发现。 */
    private View buildCommunityNav() {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.HORIZONTAL);
        wrap.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout seg = new LinearLayout(this);
        seg.setOrientation(LinearLayout.HORIZONTAL);
        seg.setPadding(dp(5), dp(5), dp(5), dp(5));
        GradientDrawable sg = new GradientDrawable();
        sg.setColor(0xFFFFFFFF); sg.setCornerRadius(dp(22)); sg.setStroke(1, LINE);
        seg.setBackground(sg); seg.setElevation(dp(3));
        final String[] lb = {"\u5e16\u5b50\u5e7f\u573a", "\u6211\u7684", "\u53d1\u73b0"};
        final String[] ic = {"\u25a4", "\u263a", "\u2726"};
        for (int i = 0; i < 3; i++) {
            final int idx = i;
            boolean on = communityTab == i;
            LinearLayout it = new LinearLayout(this);
            it.setOrientation(LinearLayout.VERTICAL);
            it.setGravity(Gravity.CENTER);
            it.setPadding(dp(3), dp(6), dp(3), dp(6));
            GradientDrawable ig = new GradientDrawable();
            ig.setColor(on ? ACCENT : 0x00000000); ig.setCornerRadius(dp(17));
            it.setBackground(ig);
            TextView a = new TextView(this);
            a.setText(ic[i]); a.setTextSize(11); a.setTextColor(on ? Color.WHITE : ACCENT);
            a.setGravity(Gravity.CENTER);
            it.addView(a, lp(0, 0));
            TextView t = new TextView(this);
            t.setText(lb[i]); t.setTextSize(10); t.setGravity(Gravity.CENTER);
            t.setTypeface(null, on ? Typeface.BOLD : Typeface.NORMAL);
            t.setTextColor(on ? Color.WHITE : MUTED);
            it.addView(t, lp(0, 1));
            it.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    communityTab = idx; renderTools();
                }
            });
            seg.addView(it, new LinearLayout.LayoutParams(0, WRAP, 1));
        }
        wrap.addView(seg, new LinearLayout.LayoutParams(0, WRAP, 1));
        TextView add = new TextView(this);
        add.setText("+"); add.setTextSize(22); add.setTextColor(Color.WHITE);
        add.setGravity(Gravity.CENTER);
        GradientDrawable ag = new GradientDrawable();
        ag.setShape(GradientDrawable.OVAL); ag.setColor(ACCENT);
        add.setBackground(ag); add.setElevation(dp(3));
        add.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showPostEditor(null); }
        });
        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(dp(40), dp(40));
        ap.leftMargin = dp(10);
        wrap.addView(add, ap);
        return wrap;
    }

    private View statStrip(int[] s) {
        String[] lab = {"\u5e16\u5b50", "\u56de\u590d", "\u70b9\u8d5e", "\u4eca\u65e5\u65b0\u589e"};
        LinearLayout line = row(null);
        for (int i = 0; i < 4; i++) {
            LinearLayout cell = new LinearLayout(this);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setGravity(Gravity.CENTER);
            cell.setPadding(dp(4), dp(10), dp(4), dp(10));
            GradientDrawable cg = new GradientDrawable();
            cg.setColor(CARD); cg.setCornerRadius(dp(13)); cg.setStroke(1, LINE);
            cell.setBackground(cg);
            TextView v = title(String.valueOf(s[i]), 16, true);
            v.setTextColor(ACCENT); v.setGravity(Gravity.CENTER);
            cell.addView(v, lp(0, 0));
            TextView l = sub(lab[i], 10); l.setGravity(Gravity.CENTER);
            cell.addView(l, lp(0, 2));
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, WRAP, 1);
            cp.rightMargin = i < 3 ? dp(6) : 0;
            line.addView(cell, cp);
        }
        return line;
    }
    private TextView chip(String s, int color, boolean on) {
        TextView t = new TextView(this);
        t.setText(s); t.setTextSize(11); t.setGravity(Gravity.CENTER);
        t.setTypeface(null, on ? Typeface.BOLD : Typeface.NORMAL);
        t.setTextColor(on ? Color.WHITE : color);
        t.setPadding(dp(13), dp(7), dp(13), dp(7));
        GradientDrawable g = new GradientDrawable();
        g.setColor(on ? color : Color.argb(16, Color.red(color), Color.green(color), Color.blue(color)));
        g.setCornerRadius(dp(999)); g.setStroke(1, on ? color : LINE);
        t.setBackground(g);
        return t;
    }

    private void renderCommunity(LinearLayout box) {
        box.addView(buildCommunityNav(), lp(0, 4));
        if (communityTab == 0) renderForum(box);
        else if (communityTab == 1) renderMine(box);
        else renderDiscover(box);
    }

    private void renderForum(LinearLayout box) {
        int[] s = CommunityStore.stats(MainActivity.this);
        box.addView(statStrip(s), lp(0, 12));

        LinearLayout cloud = card(null);
        cloud.setPadding(dp(12), dp(11), dp(12), dp(11));
        cloud.addView(title("☁  云端社区", 12, true), lp(0, 0));
        TextView cst = sub(CommunityApi.status(MainActivity.this) + "\n远端 "
                + CommunityStore.remoteCount(MainActivity.this) + " 篇 · 待同步 "
                + CommunityStore.pendingCount(MainActivity.this) + " 篇", 10);
        cst.setSingleLine(false); cloud.addView(cst, lp(0, 5));
        LinearLayout cr0 = row(null);
        cr0.addView(btn("立即同步", true, new View.OnClickListener() {
            @Override public void onClick(View v) {
                toast("正在同步…");
                CommunityApi.sync(MainActivity.this, new CommunityApi.Callback() {
                    @Override public void done(final boolean good, final String m,
                                              final int cnt, final int pend) {
                        runOnUiThread(new Runnable() {
                            @Override public void run() { toast(m); renderTools(); }
                        });
                    }
                });
            }
        }), lpw());
        cr0.addView(btn("后端设置", false, new View.OnClickListener() {
            @Override public void onClick(View v) { showPage(5, true); }
        }), lpw());
        cloud.addView(cr0, new LinearLayout.LayoutParams(MATCH, WRAP));
        box.addView(cloud, lp(0, 10));

        LinearLayout main = card(null);
        main.setPadding(dp(12), dp(12), dp(12), dp(12));
        LinearLayout sr = row(null); sr.setGravity(Gravity.CENTER_VERTICAL);
        final EditText se = new EditText(this);
        se.setHint("\u641c\u7d22\u6807\u9898 / \u5185\u5bb9 / \u4f5c\u8005");
        se.setText(communityQuery); se.setTextSize(12); se.setTextColor(TEXT);
        se.setSingleLine(true); se.setPadding(dp(11), dp(8), dp(11), dp(8));
        se.setBackground(editBg());
        sr.addView(se, new LinearLayout.LayoutParams(0, WRAP, 1));
        sr.addView(btn("\u641c\u7d22", false, new View.OnClickListener() {
            @Override public void onClick(View v) {
                communityQuery = se.getText().toString().trim(); renderTools();
            }
        }), new LinearLayout.LayoutParams(WRAP, WRAP));
        main.addView(sr, new LinearLayout.LayoutParams(MATCH, WRAP));
        LinearLayout sr2 = row(null); sr2.setGravity(Gravity.CENTER_VERTICAL);
        final String[] sorts = {"\u6392\u5e8f\uff1a\u6700\u65b0", "\u6392\u5e8f\uff1a\u6700\u70ed", "\u6392\u5e8f\uff1a\u6700\u591a\u56de\u590d"};
        sr2.addView(btn(sorts[communitySort], false, new View.OnClickListener() {
            @Override public void onClick(View v) {
                communitySort = (communitySort + 1) % 3; renderTools();
            }
        }), lpw());
        sr2.addView(btn("\u53d1\u5e16\u5b50", true, new View.OnClickListener() {
            @Override public void onClick(View v) { showPostEditor(null); }
        }), lpw());
        sr2.addView(btn("\u5237\u65b0", false, new View.OnClickListener() {
            @Override public void onClick(View v) { renderTools(); }
        }), lpw());
        main.addView(sr2, new LinearLayout.LayoutParams(MATCH, WRAP));
        LinearLayout chips = new LinearLayout(this);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < CommunityStore.CATS.length; i++) {
            final String cat = CommunityStore.CATS[i];
            TextView ch = chip(cat, ACCENT, cat.equals(communityCat));
            ch.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { communityCat = cat; renderTools(); }
            });
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(WRAP, WRAP);
            cp.rightMargin = dp(7);
            chips.addView(ch, cp);
        }
        android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        hs.addView(chips, new FrameLayout.LayoutParams(WRAP, WRAP));
        main.addView(hs, lp(0, 10));
        box.addView(main, lp(0, 10));

        java.util.List<CommunityStore.Post> list = CommunityStore.query(
                MainActivity.this, communityCat, communityQuery, communitySort, false);
        int shown = Math.min(list.size(), 40);
        for (int i = 0; i < shown; i++) box.addView(postCard(list.get(i)), lp(0, 8));
        if (list.size() == 0) {
            TextView e = sub("\u6ca1\u6709\u627e\u5230\u5e16\u5b50\uff0c\u70b9\u53f3\u4e0a\u89d2 + \u53d1\u7b2c\u4e00\u7bc7\u5427\u3002", 11);
            e.setGravity(Gravity.CENTER); e.setSingleLine(false);
            box.addView(e, lp(0, 22));
        } else if (list.size() > shown) {
            TextView m = sub("\u2026\u8fd8\u6709 " + (list.size() - shown) + " \u7bc7\uff0c\u7528\u641c\u7d22\u6216\u5206\u7c7b\u7b5b\u9009", 10);
            m.setGravity(Gravity.CENTER); box.addView(m, lp(0, 10));
        }
        TextView foot = sub("\u5e16\u5b50\u4ec5\u4fdd\u5b58\u5728\u672c\u673a \u00b7 \u5f00\u542f\u8bbf\u5ba2\u7559\u8a00\u540e\uff0c\u522b\u4eba\u7ecf\u516c\u7f51\u57df\u540d\u4e5f\u80fd\u53d1\u5e16\u4e0e\u56de\u590d", 10);
        foot.setSingleLine(false); foot.setGravity(Gravity.CENTER);
        box.addView(foot, lp(0, 14));
    }

    private View postCard(final CommunityStore.Post p) {
        LinearLayout c = card(null);
        c.setPadding(dp(13), dp(12), dp(13), dp(12));
        LinearLayout top = row(null); top.setGravity(Gravity.CENTER_VERTICAL);
        if (p.pinned) top.addView(chip("\u7f6e\u9876", 0xFFB8657C, true), new LinearLayout.LayoutParams(WRAP, WRAP));
        if (p.official) top.addView(chip("\u5b98\u65b9", 0xFF5B8DEF, true), new LinearLayout.LayoutParams(WRAP, WRAP));
        if (p.guest) top.addView(chip("\u8bbf\u5ba2", 0xFF3E9B6C, true), new LinearLayout.LayoutParams(WRAP, WRAP));
        if (p.remote) top.addView(chip("\u4e91\u7aef", 0xFF5B8DEF, true), new LinearLayout.LayoutParams(WRAP, WRAP));
        if (p.pending) top.addView(chip("\u5f85\u540c\u6b65", 0xFFD98B3A, true), new LinearLayout.LayoutParams(WRAP, WRAP));
        TextView t = title(p.title, 14, true);
        t.setSingleLine(false);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, WRAP, 1);
        tp.leftMargin = dp(6);
        top.addView(t, tp);
        c.addView(top, new LinearLayout.LayoutParams(MATCH, WRAP));
        TextView body = sub(CommunityStore.shortText(p.body, 88), 11);
        body.setSingleLine(false); body.setMaxLines(2);
        c.addView(body, lp(0, 7));
        LinearLayout meta = row(null); meta.setGravity(Gravity.CENTER_VERTICAL);
        TextView cat = chip(p.cat, 0xFF9B6CC6, false);
        meta.addView(cat, new LinearLayout.LayoutParams(WRAP, WRAP));
        TextView info = sub(p.author + " \u00b7 " + CommunityStore.ago(p.at)
                + "  \u00b7 \u56de\u590d " + p.replies.size()
                + " \u00b7 \u8d5e " + p.likes + " \u00b7 \u6d4f\u89c8 " + p.views, 10);
        info.setSingleLine(true);
        info.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(0, WRAP, 1);
        ip.leftMargin = dp(8);
        meta.addView(info, ip);
        c.addView(meta, lp(0, 8));
        c.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showPostDialog(p.id); }
        });
        return c;
    }

    private void showPostDialog(final String id) {
        final AlertDialog[] dlgHolder = new AlertDialog[1];
        CommunityStore.view(MainActivity.this, id);
        final CommunityStore.Post p = CommunityStore.get(MainActivity.this, id);
        if (p == null) { toast("\u5e16\u5b50\u4e0d\u5b58\u5728"); return; }
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(18), dp(12), dp(18), dp(8));
        TextView h = title(p.title, 17, true); h.setSingleLine(false);
        body.addView(h, lp(0, 0));
        body.addView(sub("\u3010" + p.cat + "\u3011 " + p.author + " \u00b7 "
                + CommunityStore.ago(p.at) + " \u00b7 \u8d5e " + p.likes
                + " \u00b7 \u6d4f\u89c8 " + p.views, 10), lp(0, 6));
        body.addView(hair(10));
        TextView content = sub(p.body, 13); content.setSingleLine(false);
        content.setTextColor(TEXT);
        body.addView(content, lp(0, 8));
        body.addView(hair(10));
        body.addView(title("\u56de\u590d (" + p.replies.size() + ")", 13, true), lp(0, 10));
        if (p.replies.isEmpty()) {
            TextView e = sub("\u8fd8\u6ca1\u6709\u56de\u590d\uff0c\u6765\u62a2\u4e2a\u6c99\u53d1\u3002", 11);
            body.addView(e, lp(0, 6));
        }
        for (int i = 0; i < p.replies.size(); i++) {
            CommunityStore.Reply r = p.replies.get(i);
            LinearLayout rc = new LinearLayout(this);
            rc.setOrientation(LinearLayout.VERTICAL);
            rc.setPadding(dp(11), dp(8), dp(11), dp(8));
            GradientDrawable rg = new GradientDrawable();
            rg.setColor(0xFFFFF8FA); rg.setCornerRadius(dp(11)); rg.setStroke(1, LINE);
            rc.setBackground(rg);
            rc.addView(sub((i + 1) + "\u697c  " + r.author
                    + (r.guest ? "  \u00b7 \u8bbf\u5ba2" : "")
                    + "  \u00b7 " + CommunityStore.ago(r.at), 10), lp(0, 0));
            TextView rb = sub(r.body, 12); rb.setSingleLine(false);
            rb.setTextColor(TEXT);
            rc.addView(rb, lp(0, 4));
            body.addView(rc, lp(0, 6));
        }
        final EditText reply = new EditText(this);
        reply.setHint("\u5199\u4e0b\u56de\u590d\u2026"); reply.setTextSize(13);
        reply.setTextColor(TEXT); reply.setSingleLine(false); reply.setMinLines(2);
        reply.setPadding(dp(11), dp(9), dp(11), dp(9));
        reply.setBackground(editBg());
        body.addView(reply, lp(0, 12));
        LinearLayout acts = row(null);
        acts.addView(btn("\u53d1\u8868\u56de\u590d", true, new View.OnClickListener() {
            @Override public void onClick(View v) {
                String x = reply.getText().toString().trim();
                if (x.length() == 0) { toast("\u56de\u590d\u4e0d\u80fd\u4e3a\u7a7a"); return; }
                CommunityStore.reply(MainActivity.this, id, x,
                        sp.getString("communityAuthor", "本机机主"), false);
                if (p.remote && CommunityApi.enabled(MainActivity.this)) {
                    CommunityApi.reply(MainActivity.this, CommunityStore.remoteNumber(MainActivity.this, id), x,
                            sp.getString("communityAuthor", "本机机主"), new CommunityApi.Callback() {
                    @Override public void done(final boolean good, final String m,
                                              final int cnt, final int pend) {
                        runOnUiThread(new Runnable() {
                            @Override public void run() { toast(m); renderTools(); }
                        });
                    }
                });
                }
                logEx("社区", "I", "回复帖子 · " + p.title);
                toast("\u5df2\u56de\u590d"); renderTools();
                if (dlgHolder[0] != null) dlgHolder[0].dismiss();
                showPostDialog(id);
            }
        }), lpw());
        acts.addView(btn(p.liked ? "\u5df2\u8d5e \u2665" : "\u70b9\u8d5e \u2665", false,
            new View.OnClickListener() {
            @Override public void onClick(View v) {
                CommunityStore.like(MainActivity.this, id);
                if (p.remote && CommunityApi.enabled(MainActivity.this)) {
                    CommunityApi.like(MainActivity.this, CommunityStore.remoteNumber(MainActivity.this, id), new CommunityApi.Callback() {
                    @Override public void done(final boolean good, final String m,
                                              final int cnt, final int pend) {
                        runOnUiThread(new Runnable() {
                            @Override public void run() { toast(m); renderTools(); }
                        });
                    }
                });
                }
                renderTools();
                if (dlgHolder[0] != null) dlgHolder[0].dismiss();
                showPostDialog(id);
            }
        }), lpw());
        body.addView(acts, new LinearLayout.LayoutParams(MATCH, WRAP));
        if (p.mine && !p.official) {
            LinearLayout own = row(null);
            own.addView(btn("\u7f16\u8f91", false, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (dlgHolder[0] != null) dlgHolder[0].dismiss();
                    showPostEditor(p);
                }
            }), lpw());
            own.addView(btn(p.pinned ? "\u53d6\u6d88\u7f6e\u9876" : "\u7f6e\u9876", false,
                new View.OnClickListener() {
                @Override public void onClick(View v) {
                    CommunityStore.pin(MainActivity.this, id); renderTools();
                    if (dlgHolder[0] != null) dlgHolder[0].dismiss();
                showPostDialog(id);
                }
            }), lpw());
            own.addView(btn("\u5220\u9664", false, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    new AlertDialog.Builder(MainActivity.this).setTitle("\u5220\u9664\u5e16\u5b50")
                        .setMessage("\u5c06\u5220\u9664\u300c" + p.title + "\u300d\u53ca\u5176 " + p.replies.size()
                                + " \u6761\u56de\u590d\uff0c\u4e0d\u53ef\u6062\u590d\u3002")
                        .setPositiveButton("\u5220\u9664", new DialogInterface.OnClickListener() {
                            @Override public void onClick(DialogInterface d, int w) {
                                CommunityStore.remove(MainActivity.this, id);
                                logEx("社区", "I", "删除帖子 · " + p.title);
                                if (dlgHolder[0] != null) dlgHolder[0].dismiss();
                                toast("\u5df2\u5220\u9664"); renderTools();
                            }
                        }).setNegativeButton("\u53d6\u6d88", null).show();
                }
            }), lpw());
            body.addView(own, new LinearLayout.LayoutParams(MATCH, WRAP));
        }
        View[] ft = new View[] { btn("\u5173\u95ed", true, new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (dlgHolder[0] != null) dlgHolder[0].dismiss();
            }
        }) };
        try {
            dlgHolder[0] = cardDialog("\u5e16\u5b50\u8be6\u60c5",
                    "\u3010" + p.cat + "\u3011 " + p.author + " \u00b7 "
                            + CommunityStore.ago(p.at) + " \u00b7 \u8d5e " + p.likes,
                    body, ft);
        } catch (Throwable t) { toast("\u65e0\u6cd5\u6253\u5f00\u5e16\u5b50"); }
    }

    private void showPostEditor(final CommunityStore.Post editing) {
        LinearLayout b = new LinearLayout(this);
        b.setOrientation(LinearLayout.VERTICAL);
        b.setPadding(dp(18), dp(10), dp(18), dp(6));
        b.addView(sub("\u6807\u9898", 11), lp(0, 4));
        final EditText ti = new EditText(this);
        ti.setHint("\u4e00\u53e5\u8bdd\u8bf4\u6e05\u695a"); ti.setTextSize(14);
        ti.setTextColor(TEXT); ti.setSingleLine(true);
        ti.setPadding(dp(11), dp(9), dp(11), dp(9)); ti.setBackground(editBg());
        if (editing != null) ti.setText(editing.title);
        b.addView(ti, new LinearLayout.LayoutParams(MATCH, WRAP));
        b.addView(sub("\u5206\u7c7b", 11), lp(0, 10));
        String[] cats = new String[CommunityStore.CATS.length - 1];
        for (int i = 1; i < CommunityStore.CATS.length; i++) cats[i - 1] = CommunityStore.CATS[i];
        final android.widget.Spinner spn = new android.widget.Spinner(this);
        android.widget.ArrayAdapter<String> ad = new android.widget.ArrayAdapter<String>(this,
                android.R.layout.simple_spinner_item, cats);
        ad.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spn.setAdapter(ad);
        if (editing != null) {
            for (int i = 0; i < cats.length; i++) if (cats[i].equals(editing.cat)) spn.setSelection(i);
        }
        b.addView(spn, new LinearLayout.LayoutParams(MATCH, WRAP));
        b.addView(sub("\u6b63\u6587", 11), lp(0, 10));
        final EditText bo = new EditText(this);
        bo.setHint("\u5199\u70b9\u4ec0\u4e48\u2026"); bo.setTextSize(13);
        bo.setTextColor(TEXT); bo.setSingleLine(false); bo.setMinLines(5);
        bo.setGravity(Gravity.TOP);
        bo.setPadding(dp(11), dp(9), dp(11), dp(9)); bo.setBackground(editBg());
        if (editing != null) bo.setText(editing.body);
        b.addView(bo, new LinearLayout.LayoutParams(MATCH, WRAP));
        b.addView(sub("\u6635\u79f0", 11), lp(0, 10));
        final EditText au = new EditText(this);
        au.setText(sp.getString("communityAuthor", "\u672c\u673a\u673a\u4e3b"));
        au.setTextSize(13); au.setTextColor(TEXT); au.setSingleLine(true);
        au.setPadding(dp(11), dp(9), dp(11), dp(9)); au.setBackground(editBg());
        b.addView(au, new LinearLayout.LayoutParams(MATCH, WRAP));
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.addView(b, new FrameLayout.LayoutParams(MATCH, WRAP));
        new AlertDialog.Builder(MainActivity.this)
            .setTitle(editing == null ? "\u53d1\u65b0\u5e16\u5b50" : "\u7f16\u8f91\u5e16\u5b50")
            .setView(sv)
            .setPositiveButton(editing == null ? "\u53d1\u5e16" : "\u4fdd\u5b58",
                new DialogInterface.OnClickListener() {
                @Override public void onClick(DialogInterface d, int w) {
                    String t = ti.getText().toString().trim();
                    String x = bo.getText().toString().trim();
                    String a = au.getText().toString().trim();
                    String cc = (String) spn.getSelectedItem();
                    if (t.length() == 0 || x.length() == 0) { toast("\u6807\u9898\u548c\u6b63\u6587\u4e0d\u80fd\u4e3a\u7a7a"); return; }
                    if (a.length() == 0) a = "\u672c\u673a\u673a\u4e3b";
                    sp.edit().putString("communityAuthor", a).commit();
                    if (editing == null) {
                        CommunityStore.Post p = CommunityStore.create(MainActivity.this, t, x, a, cc);
                        if (p == null) { toast("\u53d1\u5e16\u5931\u8d25"); return; }
                        logEx("社区", "I", "发布帖子 · " + t + " · 分类 " + cc);
                        toast("已发帖：" + t);
                        if (CommunityApi.enabled(MainActivity.this)) {
                            CommunityApi.pushPost(MainActivity.this, p, new CommunityApi.Callback() {
                    @Override public void done(final boolean good, final String m,
                                              final int cnt, final int pend) {
                        runOnUiThread(new Runnable() {
                            @Override public void run() { toast(m); renderTools(); }
                        });
                    }
                });
                        }
                    } else {
                        if (!CommunityStore.edit(MainActivity.this, editing.id, t, x, cc)) {
                            toast("\u4fdd\u5b58\u5931\u8d25"); return;
                        }
                        logEx("社区", "I", "编辑帖子 · " + t);
                        toast("\u5df2\u4fdd\u5b58");
                    }
                    communityTab = 0; renderTools();
                }
            }).setNegativeButton("\u53d6\u6d88", null).show();
    }

    private void renderMine(LinearLayout box) {
        int[] s = CommunityStore.stats(MainActivity.this);
        box.addView(statStrip(new int[]{CommunityStore.myCount(MainActivity.this), s[1], s[4], s[3]}), lp(0, 12));
        TextView h = title("\u6211\u53d1\u5e03\u7684", 14, true); h.setTextColor(ACCENT);
        box.addView(h, lp(0, 18));
        java.util.List<CommunityStore.Post> mine = CommunityStore.query(MainActivity.this, "\u5168\u90e8", "", 0, true);
        if (mine.isEmpty()) {
            LinearLayout e = card(null);
            TextView t = sub("\u8fd8\u6ca1\u6709\u53d1\u8fc7\u5e16\u5b50\uff0c\u53bb\u5e7f\u573a\u53d1\u7b2c\u4e00\u7bc7\u5427\u3002", 11);
            t.setGravity(Gravity.CENTER); e.addView(t, lp(0, 4));
            box.addView(e, lp(0, 8));
        } else {
            for (int i = 0; i < mine.size() && i < 20; i++) box.addView(postCard(mine.get(i)), lp(0, 8));
        }
        LinearLayout mg = card(null);
        mg.addView(title("\u6570\u636e\u7ba1\u7406", 13, true), lp(0, 0));
        mg.addView(hair(8));
        LinearLayout r1 = row(null);
        r1.addView(btn("\u5bfc\u51fa\u6570\u636e", false, new View.OnClickListener() {
            @Override public void onClick(View v) {
                copy(CommunityStore.exportJson(MainActivity.this));
                toast("\u793e\u533a JSON \u5df2\u590d\u5236\u5230\u526a\u8d34\u677f");
                logEx("社区", "I", "导出社区数据");
            }
        }), lpw());
        r1.addView(btn("\u5bfc\u5165\u6570\u636e", false, new View.OnClickListener() {
            @Override public void onClick(View v) { showImportDialog(); }
        }), lpw());
        mg.addView(r1, new LinearLayout.LayoutParams(MATCH, WRAP));
        LinearLayout r2 = row(null);
        r2.addView(btn("\u6253\u5f00\u793e\u533a\u7f51\u9875", false, new View.OnClickListener() {
            @Override public void onClick(View v) { openUrl("http://127.0.0.1:" + webPort + "/community"); }
        }), lpw());
        r2.addView(btn("\u6e05\u7a7a\u6211\u7684", false, new View.OnClickListener() {
            @Override public void onClick(View v) {
                new AlertDialog.Builder(MainActivity.this).setTitle("\u6e05\u7a7a\u6211\u7684\u5e16\u5b50")
                    .setMessage("\u5c06\u5220\u9664\u672c\u673a\u53d1\u5e03\u7684\u5e16\u5b50\uff08\u5b98\u65b9\u9884\u7f6e\u5e16\u4fdd\u7559\uff09\uff0c\u4e0d\u53ef\u6062\u590d\u3002")
                    .setPositiveButton("\u6e05\u7a7a", new DialogInterface.OnClickListener() {
                        @Override public void onClick(DialogInterface d, int w) {
                            int n = CommunityStore.clearMine(MainActivity.this);
                            toast("\u5df2\u6e05\u7a7a " + n + " \u7bc7"); logEx("社区", "I", "清空我的帖子 · " + n);
                            renderTools();
                        }
                    }).setNegativeButton("\u53d6\u6d88", null).show();
            }
        }), lpw());
        mg.addView(r2, new LinearLayout.LayoutParams(MATCH, WRAP));
        LinearLayout r4 = row(null);
        r4.addView(btn("重试待同步 (" + CommunityStore.pendingCount(MainActivity.this) + ")", false,
            new View.OnClickListener() {
                @Override public void onClick(View v) {
                    CommunityApi.retryPending(MainActivity.this, new CommunityApi.Callback() {
                    @Override public void done(final boolean good, final String m,
                                              final int cnt, final int pend) {
                        runOnUiThread(new Runnable() {
                            @Override public void run() { toast(m); renderTools(); }
                        });
                    }
                });
                }
            }), lpw());
        r4.addView(btn("云端同步", true, new View.OnClickListener() {
            @Override public void onClick(View v) {
                toast("正在同步…"); CommunityApi.sync(MainActivity.this, new CommunityApi.Callback() {
                    @Override public void done(final boolean good, final String m,
                                              final int cnt, final int pend) {
                        runOnUiThread(new Runnable() {
                            @Override public void run() { toast(m); renderTools(); }
                        });
                    }
                });
            }
        }), lpw());
        mg.addView(r4, new LinearLayout.LayoutParams(MATCH, WRAP));
        mg.addView(sub("云端帖带「云端」徽章；断网发帖会标「待同步」，网络恢复后在这里重试。", 10), lp(0, 8));
        box.addView(mg, lp(0, 10));

        LinearLayout cg = card(null);
        cg.addView(title("\u8bbf\u5ba2\u7559\u8a00", 13, true), lp(0, 0));
        cg.addView(hair(8));
        boolean on = CommunityStore.guestWrite(MainActivity.this);
        cg.addView(kv("\u5f53\u524d\u72b6\u6001", on ? "\u5df2\u5f00\u542f \u00b7 \u8bbf\u5ba2\u53ef\u53d1\u5e16/\u56de\u590d" : "\u5df2\u5173\u95ed \u00b7 \u4ec5\u6d4f\u89c8"), lp(0, 4));
        LinearLayout r3 = row(null);
        r3.addView(btn(on ? "\u5173\u95ed\u8bbf\u5ba2\u7559\u8a00" : "\u5141\u8bb8\u8bbf\u5ba2\u7559\u8a00", true,
            new View.OnClickListener() {
            @Override public void onClick(View v) {
                boolean x = !CommunityStore.guestWrite(MainActivity.this);
                CommunityStore.setGuestWrite(MainActivity.this, x);
                logEx("社区", "I", "访客留言开关 = " + x);
                toast(x ? "\u5df2\u5f00\u542f\uff1a\u522b\u4eba\u7ecf\u516c\u7f51\u53ef\u53d1\u5e16\u4e0e\u56de\u590d" : "\u5df2\u5173\u95ed\uff1a\u7f51\u7ad9\u4ec5\u53ef\u6d4f\u89c8");
                renderTools();
            }
        }), lpw());
        r3.addView(btn("\u6e05\u7a7a\u8bbf\u5ba2\u7559\u8a00", false, new View.OnClickListener() {
            @Override public void onClick(View v) {
                new AlertDialog.Builder(MainActivity.this).setTitle("\u6e05\u7a7a\u8bbf\u5ba2\u7559\u8a00")
                    .setMessage("\u53ea\u5220\u9664\u8bbf\u5ba2\u53d1\u7684\u5e16\u5b50\u4e0e\u56de\u590d\uff0c\u4f60\u548c\u5b98\u65b9\u7684\u5185\u5bb9\u4fdd\u7559\u3002")
                    .setPositiveButton("\u6e05\u7a7a", new DialogInterface.OnClickListener() {
                        @Override public void onClick(DialogInterface d, int w) {
                            int n = CommunityStore.clearGuest(MainActivity.this);
                            toast("\u5df2\u6e05\u7a7a " + n + " \u6761"); logEx("社区", "I", "清空访客留言 · " + n);
                            renderTools();
                        }
                    }).setNegativeButton("\u53d6\u6d88", null).show();
            }
        }), lpw());
        cg.addView(r3, new LinearLayout.LayoutParams(MATCH, WRAP));
        TextView d = sub("\u5f00\u542f\u540e\uff0c\u522b\u4eba\u901a\u8fc7\u516c\u7f51\u57df\u540d\u8bbf\u95ee /community \u53ef\u53d1\u5e16\u4e0e\u56de\u590d\uff0c\u5185\u5bb9\u5199\u5165\u672c\u673a\u3002"
                + "\u5df2\u505a\uff1a\u9ed8\u8ba4\u3001\u957f\u5ea6\u9650\u5236\u3001HTML \u8f6c\u4e49\u30018 \u79d2\u51b7\u5374\u3001\u6761\u6570\u4e0a\u9650\uff1b"
                + "\u5176\u4ed6\u5199\u65b9\u6cd5\u4ecd\u4e3a 405\uff0c\u6587\u4ef6\u4e0b\u8f7d\u7ad9\u4f9d\u65e7\u53ea\u8bfb\u3002", 10);
        d.setSingleLine(false); cg.addView(d, lp(0, 8));
        box.addView(cg, lp(0, 10));
    }

    private void showImportDialog() {
        final EditText e = new EditText(this);
        e.setHint("\u7c98\u8d34\u4e4b\u524d\u5bfc\u51fa\u7684\u793e\u533a JSON");
        e.setTextSize(12); e.setTextColor(TEXT); e.setSingleLine(false); e.setMinLines(5);
        e.setGravity(Gravity.TOP);
        e.setPadding(dp(11), dp(9), dp(11), dp(9)); e.setBackground(editBg());
        new AlertDialog.Builder(MainActivity.this).setTitle("\u5bfc\u5165\u793e\u533a\u6570\u636e").setView(e)
            .setPositiveButton("\u5408\u5e76\u5bfc\u5165", new DialogInterface.OnClickListener() {
                @Override public void onClick(DialogInterface d, int w) {
                    int n = CommunityStore.importJson(MainActivity.this, e.getText().toString());
                    if (n < 0) toast("JSON \u683c\u5f0f\u4e0d\u5bf9");
                    else { toast("\u5df2\u5bfc\u5165 " + n + " \u7bc7"); logEx("社区", "I", "导入帖子 · " + n); renderTools(); }
                }
            }).setNegativeButton("\u53d6\u6d88", null).show();
    }

    private void renderDiscover(LinearLayout box) {
        box.addView(communityHero(), lp(0, 12));
        box.addView(communityQuick(), lp(0, 14));
        final int pink = 0xFFB8657C, blue = 0xFF5B8DEF,
                  green = 0xFF3E9B6C, purple = 0xFF9B6CC6, orange = 0xFFD98B3A;

        View[] g1 = {
            communityRow("\u25ce", pink, "ChmlFrp 官网", "免费内网穿透 · 定价与产品介绍",
                new View.OnClickListener() { @Override public void onClick(View v) { openUrl("https://www.chmlfrp.net/"); } }),
            communityRow("\u25c8", blue, "管理面板", "创建 / 管理隧道，查看在线与流量",
                new View.OnClickListener() { @Override public void onClick(View v) { openUrl("https://panel.chmlfrp.net/"); } }),
            communityRow("\u25a4", green, "使用文档", "官网首页点「使用文档」，三步上手",
                new View.OnClickListener() { @Override public void onClick(View v) { openUrl("https://www.chmlfrp.net/"); } }),
            communityRow("\u25c9", purple, "Cpolar 控制台", "获取 authtoken / 查看在线隧道",
                new View.OnClickListener() { @Override public void onClick(View v) { openUrl("https://dashboard.cpolar.com/get-started"); } }),
            communityRow("\u2318", orange, "开源仓库", "源码与每次更新的完整说明",
                new View.OnClickListener() { @Override public void onClick(View v) { openUrl("https://github.com/lyu323/chmlfrp-launcher"); } })
        };
        communityGroup(box, "官方入口", "5 个", g1);

        View[] g2 = {
            communityRow("\u2726", pink, "QQ 交流群", "原生唤起 QQ，未安装自动回退浏览器",
                new View.OnClickListener() { @Override public void onClick(View v) { openQq(); } }),
            communityRow("\u29c9", blue, "复制群链接", "把加群落地页复制到剪贴板",
                new View.OnClickListener() { @Override public void onClick(View v) {
                    copy(QqHelper.QQ_LANDING_DEFAULT); toast("群链接已复制");
                    logEx("社区", "I", "复制 QQ 群落地页");
                } }),
            communityRow("\u25a6", green, "微信社区", "官网底部扫码加入交流群",
                new View.OnClickListener() { @Override public void onClick(View v) { openUrl("https://www.chmlfrp.net/"); } }),
            communityRow("\u2713", purple, "社区公约", "合规使用 · 不暴露敏感服务 · 不滥用节点",
                new View.OnClickListener() { @Override public void onClick(View v) {
                    simpleDialog("社区公约",
                        "1. 遵守法律法规，杜绝违法内容；\n"
                      + "2. 不要在公网暴露敏感服务，务必设置高强度密码；\n"
                      + "3. 不滥用免费节点、不扫描或攻击他人服务；\n"
                      + "4. 官网会封禁违规黑名单 IP，客户端不能替服务端解封；\n"
                      + "5. 遇到问题先导出日志，再到交流群反馈。");
                } })
        };
        communityGroup(box, "交流社区", "4 项", g2);

        View[] g3 = {
            communityRow("\u2197", blue, "复制公网地址", "复制当前隧道的 https:// 连接地址",
                new View.OnClickListener() { @Override public void onClick(View v) {
                    String l = firstPublicLink();
                    if (l.length() == 0) { toast("当前没有可用的公网域名"); return; }
                    copy(l); toast("已复制：" + l);
                } }),
            communityRow("\u29c9", pink, "复制诊断信息", "版本 / ROM / 内核 / 链路 / 登录态 一键复制",
                new View.OnClickListener() { @Override public void onClick(View v) { copyDiag(); } }),
            communityRow("\u21bb", green, "刷新官方数据", "强制回查隧道与节点状态",
                new View.OnClickListener() { @Override public void onClick(View v) { forceRefreshOfficial(); } }),
            communityRow("\u25a4", orange, "导出运行日志", "保存到本机私有目录 log-export.txt",
                new View.OnClickListener() { @Override public void onClick(View v) { exportLog(); } }),
            communityRow("\u2715", 0xFFC05A76, "清空运行日志", "含内核日志，二次确认后清除",
                new View.OnClickListener() { @Override public void onClick(View v) {
                    new AlertDialog.Builder(MainActivity.this).setTitle("清空运行日志")
                        .setMessage("将删除 runtime.log 及内核日志，用于排查问题的记录会一并清除。确定继续？")
                        .setPositiveButton("清空", new DialogInterface.OnClickListener() {
                            @Override public void onClick(DialogInterface d, int w) {
                                clearLog(); toast("运行日志已清空");
                            }
                        }).setNegativeButton("取消", null).show();
                } }),
            communityRow("\u26a1", purple, "一键放行电池", "让前台服务在后台不被系统冻结",
                new View.OnClickListener() { @Override public void onClick(View v) {
                    RomCompat.requestBattery(MainActivity.this);
                    toast("在系统弹窗里选「允许」");
                    logEx("社区", "I", "请求电池优化白名单 · " + RomCompat.rom());
                } })
        };
        communityGroup(box, "实用工具", "6 项", g3);

        View[] g4 = {
            communityRow("\u2139", pink, "当前版本", "v" + appVersion() + "  ·  " + RomCompat.rom(), null),
            communityRow("\u2699", blue, "内核适配", kernelDiag(), null),
            communityRow("\u25c9", green, "链路真相", LinkTruth.diag(this, "chmlfrp", "chmlfrp"), null),
            communityRow("\u26a0", orange, "免责声明", "本工具仅做内网穿透展示，请合规使用",
                new View.OnClickListener() { @Override public void onClick(View v) {
                    simpleDialog("免责声明",
                        "本客户端只负责同步官方隧道状态、本地探活与展示，不提供穿透服务端能力。\n\n"
                      + "隧道「在线」与是否放行由 ChmlFrp / Cpolar 服务端判定；"
                      + "官网亦说明会封禁违规黑名单 IP，客户端不能替服务端解封或改状态。\n\n"
                      + "请自行做好访问控制与数据备份，勿在公网暴露敏感服务。");
                } })
        };
        communityGroup(box, "关于", "4 项", g4);
        LinearLayout apiCard = card(null);
        apiCard.addView(title("☁  社区后端 / API", 13, true), lp(0, 0));
        apiCard.addView(hair(8));
        TextView as = sub(CommunityApi.status(MainActivity.this) + " · 远端 "
                + CommunityStore.remoteCount(MainActivity.this) + " 篇", 10);
        as.setSingleLine(false); apiCard.addView(as, lp(0, 4));
        LinearLayout ar = row(null);
        ar.addView(btn("API 文档", false, new View.OnClickListener() {
            @Override public void onClick(View v) { openUrl(CommunityApi.docsUrl(MainActivity.this)); }
        }), lpw());
        ar.addView(btn("后端设置", false, new View.OnClickListener() {
            @Override public void onClick(View v) { showPage(5, true); }
        }), lpw());
        ar.addView(btn("立即同步", true, new View.OnClickListener() {
            @Override public void onClick(View v) {
                toast("正在同步…"); CommunityApi.sync(MainActivity.this, new CommunityApi.Callback() {
                    @Override public void done(final boolean good, final String m,
                                              final int cnt, final int pend) {
                        runOnUiThread(new Runnable() {
                            @Override public void run() { toast(m); renderTools(); }
                        });
                    }
                });
            }
        }), lpw());
        apiCard.addView(ar, new LinearLayout.LayoutParams(MATCH, WRAP));
        box.addView(apiCard, lp(0, 10));
        TextView foot = sub("社区入口均为官方公开地址 · 所有动作只在本机执行，不上传任何凭据。", 10);
        foot.setSingleLine(false); foot.setGravity(Gravity.CENTER);
        box.addView(foot, lp(0, 16));
    }

    private void renderUnknown(LinearLayout box) {
        LinearLayout u = new LinearLayout(this);
        u.setOrientation(LinearLayout.VERTICAL);
        u.setGravity(Gravity.CENTER_HORIZONTAL);
        u.setPadding(dp(12), dp(34), dp(12), dp(20));
        TextView orb = new TextView(this);
        orb.setText("?"); orb.setTextSize(38); orb.setGravity(Gravity.CENTER);
        orb.setTextColor(ACCENT);
        GradientDrawable og = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xFFFFE7EF, 0xFFFFFFFF});
        og.setShape(GradientDrawable.OVAL); og.setStroke(dp(2), 0xFFE9C7D2);
        orb.setBackground(og);
        u.addView(orb, new LinearLayout.LayoutParams(dp(96), dp(96)));
        TextView h = title("未知", 22, true);
        h.setGravity(Gravity.CENTER);
        u.addView(h, lp(0, 20));
        TextView d = sub("这个功能还没做出来，先给你留个位置。\n后续版本会在这里补齐。", 12);
        d.setGravity(Gravity.CENTER); d.setSingleLine(false);
        u.addView(d, lp(0, 8));
        TextView pill = new TextView(this);
        pill.setText("\u656c\u8bf7\u671f\u5f85"); pill.setTextSize(12);
        pill.setTextColor(Color.WHITE); pill.setGravity(Gravity.CENTER);
        pill.setPadding(dp(20), dp(9), dp(20), dp(9));
        GradientDrawable pg = new GradientDrawable();
        pg.setColor(ACCENT); pg.setCornerRadius(dp(20));
        pill.setBackground(pg);
        pill.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { toast("敬请期待 · 有想法欢迎在社区里提"); }
        });
        u.addView(pill, lp(0, 16));
        int[] ws = {dp(220), dp(176), dp(200)};
        for (int i = 0; i < ws.length; i++) {
            View sk = new View(this);
            GradientDrawable sg2 = new GradientDrawable();
            sg2.setColor(0xFFF6E7EC); sg2.setCornerRadius(dp(8));
            sk.setBackground(sg2);
            LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(ws[i], dp(12));
            sp.topMargin = dp(10);
            u.addView(sk, sp);
        }
        TextView ver = sub("当前版本 v" + appVersion(), 10);
        ver.setGravity(Gravity.CENTER);
        u.addView(ver, lp(0, 22));
        box.addView(u, lp(0, 6));
    }

    private void renderTools() {
        if (toolsRootV == null) return;
        toolsRootV.removeAllViews();
        toolsRootV.addView(buildToolsNav(), lp(0, 2));
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        toolsRootV.addView(page, lp(0, 10));
        if (toolsTab == 1) { renderCommunity(page); return; }
        if (toolsTab == 2) { renderUnknown(page); return; }
        toolsBoxV = page;
        try {
            webPort = sp.getInt("webPort", 8080);
            webTitle = sp.getString("webTitle", "我的内置网站");
            String bj = sp.getString("webBound", "");
            webBound = bj.length() > 0 ? new org.json.JSONObject(bj) : null;
            if (net.lyu323.chmlfrp.BuiltinWeb.isRunning()) webPort = net.lyu323.chmlfrp.BuiltinWeb.port();
        } catch (Throwable ignored) {}
        final boolean run = net.lyu323.chmlfrp.BuiltinWeb.isRunning();
        toolsBoxV.addView(webOverview(), lp(0, 12));
        LinearLayout cent = row(null);
        cent.addView(btn("社区网页", false, new View.OnClickListener() {
            @Override public void onClick(View v) {
                openUrl("http://127.0.0.1:" + webPort + "/community");
            }
        }), lpw());
        cent.addView(btn("去发帖", true, new View.OnClickListener() {
            @Override public void onClick(View v) {
                toolsTab = 1; communityTab = 0; renderTools(); showPostEditor(null);
            }
        }), lpw());
        toolsBoxV.addView(cent, new LinearLayout.LayoutParams(MATCH, WRAP));

        TextView h1 = title("内置网站", 14, true); h1.setTextColor(ACCENT);
        toolsBoxV.addView(h1, lp(0, 16));
        LinearLayout c1 = card(null);
        LinearLayout sr = row(null); sr.setGravity(Gravity.CENTER_VERTICAL);
        webStateV = title(webTruth(), 13, true);
        String badge = probeBadge();
        webStateV.setTextColor(run ? (badge.startsWith("⚠") ? 0xFFC05A76 : 0xFF3E9B6C) : MUTED);
        webStateV.setSingleLine(false);
        sr.addView(webStateV, new LinearLayout.LayoutParams(0, WRAP, 1));
        sr.addView(sub("端口 " + webPort, 12), new LinearLayout.LayoutParams(WRAP, WRAP));
        c1.addView(sr, new LinearLayout.LayoutParams(MATCH, WRAP));
        c1.addView(hair(10));

        c1.addView(sub("自定义端口（1-65535）", 11), lp(0, 8));
        webPortV = new EditText(this);
        webPortV.setText(String.valueOf(webPort));
        webPortV.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        webPortV.setTextSize(14); webPortV.setTextColor(TEXT);
        webPortV.setPadding(dp(12), dp(9), dp(12), dp(9));
        webPortV.setBackground(editBg());
        c1.addView(webPortV, new LinearLayout.LayoutParams(MATCH, WRAP));
        c1.addView(sub("网站标题", 11), lp(0, 10));
        webTitleV = new EditText(this);
        webTitleV.setText(webTitle);
        webTitleV.setTextSize(14); webTitleV.setTextColor(TEXT);
        webTitleV.setPadding(dp(12), dp(9), dp(12), dp(9));
        webTitleV.setBackground(editBg());
        c1.addView(webTitleV, new LinearLayout.LayoutParams(MATCH, WRAP));

        LinearLayout br = row(null);
        br.addView(btn(run ? "停止" : "启动", true, new View.OnClickListener() {
            @Override public void onClick(View v) { toggleWeb(); }
        }), lpw());
        br.addView(btn("打开", false, new View.OnClickListener() {
            @Override public void onClick(View v) { openUrl("http://127.0.0.1:" + webPort); }
        }), lpw());
        br.addView(btn("复制", false, new View.OnClickListener() {
            @Override public void onClick(View v) { copy("http://127.0.0.1:" + webPort); toast("已复制"); }
        }), lpw());
        c1.addView(br, new LinearLayout.LayoutParams(MATCH, WRAP));
        LinearLayout br0 = row(null);
        br0.addView(btn("刷新状态", false, new View.OnClickListener() {
            @Override public void onClick(View v) { renderTools(); toast("已刷新"); }
        }), lpw());
        c1.addView(br0, new LinearLayout.LayoutParams(MATCH, WRAP));
        c1.addView(hair(8));
        c1.addView(kv("本机地址", "http://127.0.0.1:" + webPort));
        String lan = net.lyu323.chmlfrp.BuiltinWeb.lanIp();
        c1.addView(kv("局域网地址", lan.length() > 0 ? "http://" + lan + ":" + webPort : "未连接网络"));
        c1.addView(hair(8));
        webHitV = sub("访问 " + net.lyu323.chmlfrp.BuiltinWeb.hits() + " 次 · 最近 "
                + (net.lyu323.chmlfrp.BuiltinWeb.lastPath().length() > 0 ? net.lyu323.chmlfrp.BuiltinWeb.lastPath() : "—")
                + " " + net.lyu323.chmlfrp.BuiltinWeb.lastTime(), 11);
        c1.addView(webHitV, lp(0, 6));
        String[] tv2 = truth();
        if (tv2[2].length() > 0) {
            TextView pv = sub("探活：" + tv2[2], 10);
            pv.setTextColor(0xFFB8657C); pv.setSingleLine(false);
            c1.addView(pv, lp(0, 6));
        }
        if (tv2[3].length() > 0) {
            TextView ph = sub("建议：" + tv2[3], 10);
            ph.setTextColor(0xFF8E7D84); ph.setSingleLine(false);
            c1.addView(ph, lp(0, 4));
        }
        if (tv2[4].length() > 0) {
            TextView pn = sub(tv2[4], 10);
            pn.setTextColor(0xFF3E9B6C); pn.setSingleLine(false);
            c1.addView(pn, lp(0, 4));
        }
        c1.addView(sub("前台服务常驻；每 3 秒探本地、8 秒探公网，探活会用官方配置里所有 HTTP 域名逐个试 Host 头，"
                + "连续 2 次一致才切状态。节点返回「页面不存在」是 HTTP vhost 未命中，不是隧道未注册。", 10), lp(0, 8));
        toolsBoxV.addView(c1, lp(0, 10));

        // ---------------------------------------------------------- 网站内容：可编辑 / 可上传 / 可恢复
        TextView hc = title("网站内容", 14, true); hc.setTextColor(ACCENT);
        toolsBoxV.addView(hc, lp(0, 20));
        LinearLayout cc = card(null);
        webSourceV = title("当前：" + webSourceText(), 12, false);
        webSourceV.setSingleLine(false);
        cc.addView(webSourceV, lp(0, 0));
        cc.addView(hair(10));
        LinearLayout cr1 = row(null);
        cr1.addView(btn("编辑内容", true, new View.OnClickListener() {
            @Override public void onClick(View v) { editWebHtml(); }
        }), lpw());
        cr1.addView(btn("上传 HTML", false, new View.OnClickListener() {
            @Override public void onClick(View v) { pickWebHtml(); }
        }), lpw());
        cc.addView(cr1, new LinearLayout.LayoutParams(MATCH, WRAP));
        LinearLayout cr2 = row(null);
        cr2.addView(btn("恢复默认", false, new View.OnClickListener() {
            @Override public void onClick(View v) { resetWebHtml(); }
        }), lpw());
        cr2.addView(btn("查看源码", false, new View.OnClickListener() {
            @Override public void onClick(View v) { viewWebHtml(); }
        }), lpw());
        cc.addView(cr2, new LinearLayout.LayoutParams(MATCH, WRAP));
        cc.addView(sub("支持在线改 HTML，或从文件管理器上传自己的 .html；内容保存在本机，重启 App 不丢。\n"
                + "页面里可用 {{TITLE}} {{PORT}} {{HITS}} {{LASTPATH}} {{TIME}} {{LAN}} {{BOUND}} 占位符显示真值。", 10), lp(0, 10));
        toolsBoxV.addView(cc, lp(0, 10));
        // ---------------------------------------------------------- 第十八步：模板
        TextView ht = title("网站模板", 14, true); ht.setTextColor(ACCENT);
        toolsBoxV.addView(ht, lp(0, 20));
        LinearLayout ct = card(null);
        ct.addView(title("当前：" + net.lyu323.chmlfrp.BuiltinWeb.templateLabel(MainActivity.this)
                + (net.lyu323.chmlfrp.BuiltinWeb.hasCustom(MainActivity.this) ? "（自定义 HTML 优先）" : ""), 12, false), lp(0, 0));
        ct.addView(hair(10));
        String[] tns = net.lyu323.chmlfrp.BuiltinWeb.templateNames();
        for (int q = 0; q < tns.length; q += 2) {
            LinearLayout tr = row(null);
            for (int k = q; k < Math.min(q + 2, tns.length); k++) {
                final int ti = k;
                tr.addView(btn(tns[ti], net.lyu323.chmlfrp.BuiltinWeb.template(MainActivity.this) == ti, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        net.lyu323.chmlfrp.BuiltinWeb.setTemplate(MainActivity.this, ti);
                        logEx("网站", "I", "切换模板 · " + tns[ti]);
                        toast("已切换：" + tns[ti]);
                        renderTools();
                    }
                }), lpw());
            }
            ct.addView(tr, new LinearLayout.LayoutParams(MATCH, WRAP));
        }
        ct.addView(sub("切换模板会清除自定义 HTML；模板页仍支持 {{TITLE}} {{PORT}} {{HITS}} "
                + "{{LAN}} {{BOUND}} 占位符，下载模板另有 {{FILES}}。", 10), lp(0, 10));
        toolsBoxV.addView(ct, lp(0, 10));

        // ---------------------------------------------------------- 第十八步：只读下载站
        TextView hf = title("下载文件（访客只读）", 14, true); hf.setTextColor(ACCENT);
        toolsBoxV.addView(hf, lp(0, 20));
        LinearLayout cf = card(null);
        java.io.File[] wfs = net.lyu323.chmlfrp.BuiltinWeb.files(MainActivity.this);
        long total = 0;
        for (int q = 0; q < wfs.length; q++) total += wfs[q].length();
        cf.addView(title("已放入 " + wfs.length + " 个文件 · 共 " + net.lyu323.chmlfrp.BuiltinWeb.fileSize(total), 12, false), lp(0, 0));
        cf.addView(hair(10));
        if (wfs.length == 0) {
            cf.addView(sub("还没有文件。点「放入文件」从本机选择，访客打开网站就能下载。", 11), lp(0, 6));
        } else {
            for (int q = 0; q < wfs.length && q < 24; q++) {
                final java.io.File wf = wfs[q];
                LinearLayout fr = row(null); fr.setGravity(Gravity.CENTER_VERTICAL);
                TextView fn = sub(wf.getName() + "  ·  " + net.lyu323.chmlfrp.BuiltinWeb.fileSize(wf.length()), 11);
                fn.setSingleLine(true);
                fn.setEllipsize(android.text.TextUtils.TruncateAt.END);
                fr.addView(fn, new LinearLayout.LayoutParams(0, WRAP, 1));
                TextView del = new TextView(MainActivity.this);
                del.setText("移除"); del.setTextSize(12); del.setTextColor(ACCENT);
                del.setPadding(dp(12), dp(7), dp(4), dp(7));
                del.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        net.lyu323.chmlfrp.BuiltinWeb.removeFile(MainActivity.this, wf.getName());
                        logEx("网站", "I", "移除可下载文件 · " + wf.getName());
                        renderTools();
                    }
                });
                fr.addView(del, new LinearLayout.LayoutParams(WRAP, WRAP));
                cf.addView(fr, lp(0, 3));
            }
            if (wfs.length > 24) cf.addView(sub("…还有 " + (wfs.length - 24) + " 个", 10), lp(0, 4));
        }
        LinearLayout fr1 = row(null);
        fr1.addView(btn("放入文件", true, new View.OnClickListener() {
            @Override public void onClick(View v) { pickWebFiles(); }
        }), lpw());
        fr1.addView(btn("打开下载页", false, new View.OnClickListener() {
            @Override public void onClick(View v) { openUrl("http://127.0.0.1:" + webPort); }
        }), lpw());
        cf.addView(fr1, new LinearLayout.LayoutParams(MATCH, WRAP));
        LinearLayout fr2 = row(null);
        fr2.addView(btn("清空文件", false, new View.OnClickListener() {
            @Override public void onClick(View v) {
                int n = net.lyu323.chmlfrp.BuiltinWeb.clearFiles(MainActivity.this);
                logEx("网站", "I", "清空可下载文件 · " + n + " 个");
                toast("已清空 " + n + " 个"); renderTools();
            }
        }), lpw());
        fr2.addView(btn("复制下载地址", false, new View.OnClickListener() {
            @Override public void onClick(View v) {
                copy("http://127.0.0.1:" + webPort); toast("已复制本机地址");
            }
        }), lpw());
        cf.addView(fr2, new LinearLayout.LayoutParams(MATCH, WRAP));
        cf.addView(sub("选「文件下载站」模板后，访客打开网站就能看到文件列表并下载；"
                + "服务端只接受 GET/HEAD，POST/PUT/DELETE 一律 405，别人只能下载、不能放文件。", 10), lp(0, 10));
        toolsBoxV.addView(cf, lp(0, 10));


        // ---------------------------------------------------------- 绑定隧道（测试）
        TextView h2 = title("绑定隧道（测试）", 14, true); h2.setTextColor(ACCENT);
        toolsBoxV.addView(h2, lp(0, 20));
        LinearLayout c2 = card(null);
        bindInfoV = title(bindSummary(), 12, false);
        bindInfoV.setSingleLine(false);
        c2.addView(bindInfoV, lp(0, 0));
        c2.addView(hair(10));
        LinearLayout br2 = row(null);
        final View pick = btn("选择隧道", true, null);
        pick.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { pickBindTunnel(pick); }
        });
        br2.addView(pick, lpw());
        br2.addView(btn("解绑", false, new View.OnClickListener() {
            @Override public void onClick(View v) { unbindTunnel(); }
        }), lpw());
        c2.addView(br2, new LinearLayout.LayoutParams(MATCH, WRAP));
        LinearLayout br3 = row(null);
        br3.addView(btn("启动绑定隧道", false, new View.OnClickListener() {
            @Override public void onClick(View v) { startBoundTunnel(); }
        }), lpw());
        br3.addView(btn("查看地址", false, new View.OnClickListener() {
            @Override public void onClick(View v) { showBindAddr(); }
        }), lpw());
        c2.addView(br3, new LinearLayout.LayoutParams(MATCH, WRAP));
        c2.addView(sub("绑定后自动读取官方隧道的本地地址/端口/连接域名，并把内置网站端口改成同一端口；若网站正在运行会自动重启。", 10), lp(0, 10));
        toolsBoxV.addView(c2, lp(0, 10));
    }

    private GradientDrawable editBg() {
        GradientDrawable g = new GradientDrawable();
        g.setColor(0xFFFBF4F6); g.setCornerRadius(dp(12)); g.setStroke(1, LINE);
        return g;
    }

    // ---------------------------------------------------------------- 内置网站：交给前台服务
    private String webSourceText() {
        String t = net.lyu323.chmlfrp.BuiltinWeb.templateLabel(this);
        if (net.lyu323.chmlfrp.BuiltinWeb.hasCustom(this))
            return "自定义 HTML 优先 · " + net.lyu323.chmlfrp.BuiltinWeb.loadHtml(this).length() + " 字符（切模板可清除）";
        return "模板：" + t;
    }
    private void toggleWeb() {
        if (net.lyu323.chmlfrp.BuiltinWeb.isRunning()) { stopWeb(); }
        else { int p = readWebPort(); if (p > 0) startWeb(p, true); }
        renderTools();
    }
    private int readWebPort() {
        int p = webPort;
        try { p = Integer.parseInt(webPortV.getText().toString().trim()); } catch (Throwable ignored) {}
        if (webTitleV != null) webTitle = webTitleV.getText().toString().trim();
        if (p < 1 || p > 65535) { toast("端口需在 1-65535 之间"); return -1; }
        sp.edit().putInt("webPort", p).putString("webTitle", webTitle).commit();
        webPort = p;
        return p;
    }
    /** 不再在 Activity 里开 ServerSocket：交给已声明的前台服务，退后台也不掉。 */
    private void startWeb(int port, boolean logIt) {
        if (port < 1) return;
        sp.edit().putInt("webPort", port).putString("webTitle", webTitle).commit();
        webPort = port;
        try {
            Intent sv = new Intent(this, FrpService.class)
                .setAction(FrpService.ACTION_WEB_START)
                .putExtra("webPort", port)
                .putExtra("webTitle", webTitle)
                .putExtra("webBound", bindSummary());
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(sv); else startService(sv);
            if (logIt) logEx("网站", "I", "请求启动内置网站（前台服务常驻）· 端口 " + port
                    + " · 标题 " + webTitle + " · 内容 " + webSourceText()
                    + " · 绑定 " + bindSummary());
        } catch (Throwable t) {
            toast("启动失败：" + t.getMessage());
            logEx("网站", "E", "启动失败 · 端口 " + port + " · " + t.getMessage());
        }
        h.postDelayed(new Runnable() { @Override public void run() { renderTools(); } }, 500);
    }
    private void stopWeb() {
        int hits = net.lyu323.chmlfrp.BuiltinWeb.hits();
        try { startService(new Intent(this, FrpService.class).setAction(FrpService.ACTION_WEB_STOP)); }
        catch (Throwable t) { toast("停止失败：" + t.getMessage()); }
        logEx("网站", "I", "请求停止内置网站 · 端口 " + webPort + " · 累计访问 " + hits + " 次");
        h.postDelayed(new Runnable() { @Override public void run() { renderTools(); } }, 400);
    }
    /** 让前台服务重建通知（标题/访问数），不动 ServerSocket。 */
    private void reloadWebNotify() {
        try { startService(new Intent(this, FrpService.class).setAction(FrpService.ACTION_WEB_RELOAD)); }
        catch (Throwable ignored) {}
    }

    // ---------------------------------------------------------------- 内容编辑 / 上传 / 恢复
    private void editWebHtml() {
        final EditText et = new EditText(this);
        et.setText(net.lyu323.chmlfrp.BuiltinWeb.loadHtml(this));
        et.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        et.setTypeface(android.graphics.Typeface.MONOSPACE);
        et.setTextSize(12); et.setTextColor(TEXT);
        et.setPadding(dp(10), dp(10), dp(10), dp(10));
        et.setGravity(Gravity.TOP);
        et.setBackground(editBg());
        final AlertDialog[] holder = new AlertDialog[1];
        View save = btn("保存", true, new View.OnClickListener() {
            @Override public void onClick(View v) {
                String html = et.getText().toString();
                if (net.lyu323.chmlfrp.BuiltinWeb.saveHtml(MainActivity.this, html)) {
                    logEx("网站", "I", "编辑并保存网站内容 · " + html.length() + " 字符");
                    toast("已保存，刷新页面即可生效");
                } else toast("内容为空，未保存");
                try { if (holder[0] != null) holder[0].dismiss(); } catch (Throwable ignored) {}
                renderTools();
            }
        });
        View cancel = btn("取消", false, new View.OnClickListener() {
            @Override public void onClick(View v) {
                try { if (holder[0] != null) holder[0].dismiss(); } catch (Throwable ignored) {}
            }
        });
        holder[0] = cardDialog("编辑网站内容",
                "直接改 HTML · 可用 {{TITLE}} {{PORT}} {{HITS}} {{LAN}} {{BOUND}} 占位符",
                et, new View[]{save, cancel});
    }
    private void pickWebHtml() {
        try {
            Intent it = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            it.addCategory(Intent.CATEGORY_OPENABLE);
            it.setType("*/*");
            it.putExtra(Intent.EXTRA_MIME_TYPES,
                    new String[]{"text/html", "text/plain", "application/octet-stream"});
            startActivityForResult(it, REQ_WEB_HTML);
        } catch (Throwable t) {
            try {
                Intent it2 = new Intent(Intent.ACTION_GET_CONTENT);
                it2.addCategory(Intent.CATEGORY_OPENABLE); it2.setType("*/*");
                startActivityForResult(it2, REQ_WEB_HTML);
            } catch (Throwable e) { toast("无法打开文件管理器：" + e.getMessage()); }
        }
    }
    private void importWebHtml(Uri uri) {
        try {
            java.io.InputStream is = getContentResolver().openInputStream(uri);
            java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[4096]; int n;
            while ((n = is.read(buf)) > 0) bos.write(buf, 0, n);
            is.close();
            String html = new String(bos.toByteArray(), "UTF-8");
            String nm = uri.getLastPathSegment() == null ? "上传文件" : uri.getLastPathSegment();
            if (net.lyu323.chmlfrp.BuiltinWeb.saveHtml(this, html)) {
                logEx("网站", "I", "上传网站内容 · 文件 " + nm + " · " + html.length() + " 字符");
                toast("已导入 " + nm);
            } else toast("文件内容为空或不兼容");
        } catch (Throwable t) {
            toast("导入失败：" + t.getMessage());
            logEx("网站", "E", "导入网站内容失败 · " + t.getMessage());
        }
        renderTools();
    }
    private void resetWebHtml() {
        net.lyu323.chmlfrp.BuiltinWeb.resetHtml(this);
        logEx("网站", "I", "网站内容已恢复内置默认页 · 端口 " + webPort);
        toast("已恢复默认页");
        renderTools();
    }
    private void viewWebHtml() {
        String html = net.lyu323.chmlfrp.BuiltinWeb.loadHtml(this);
        if (html.length() > 2600) html = html.substring(0, 2600) + "\n…（仅显示前 2600 字符）";
        TextView tv = new TextView(this);
        tv.setText(html); tv.setTextSize(11); tv.setTextColor(TEXT);
        tv.setTypeface(android.graphics.Typeface.MONOSPACE);
        tv.setPadding(dp(10), dp(10), dp(10), dp(10));
        final AlertDialog[] holder = new AlertDialog[1];
        View cp = btn("复制全部", true, new View.OnClickListener() {
            @Override public void onClick(View v) { copy(net.lyu323.chmlfrp.BuiltinWeb.loadHtml(MainActivity.this)); toast("已复制"); }
        });
        View cl = btn("关闭", false, new View.OnClickListener() {
            @Override public void onClick(View v) {
                try { if (holder[0] != null) holder[0].dismiss(); } catch (Throwable ignored) {}
            }
        });
        holder[0] = cardDialog("当前网站源码",
                net.lyu323.chmlfrp.BuiltinWeb.hasCustom(this) ? "自定义 HTML · 来自本机文件" : "内置默认页",
                tv, new View[]{cp, cl});
    }

    // ---------------------------------------------------------------- 绑定隧道（测试）
    private String bindSummary() {
        if (webBound == null) return "未绑定";
        return webBound.optString("name", "?") + " · " + webBound.optString("node", "?")
             + " · " + webBound.optString("type", "?")
             + " · 本地 " + webBound.optString("local", "?")
             + " · 公网 " + webBound.optString("domain", "—");
    }

    /** 图1 那种系统方角列表换成：圆角粉白浮层 + 每项一张信息卡，可上下滑动。 */
    /** 图三：选择绑定隧道 —— 统一圆角卡片弹窗。 */
    private void pickBindTunnel(View anchor) {
        final java.util.List<Card> list = new java.util.ArrayList<Card>();
        for (int i = 0; i < cards.size(); i++)
            if (cards.get(i).name.length() > 0) list.add(cards.get(i));
        if (list.isEmpty()) { toast("暂无隧道，请先刷新"); return; }

        LinearLayout inner = new LinearLayout(this);
        inner.setOrientation(LinearLayout.VERTICAL);
        inner.setPadding(dp(2), dp(2), dp(2), dp(2));

        for (int i = 0; i < list.size(); i++) {
            final Card c = list.get(i);
            LinearLayout it = new LinearLayout(this);
            it.setOrientation(LinearLayout.VERTICAL);
            it.setPadding(dp(13), dp(11), dp(13), dp(11));
            boolean bound = webBound != null && webBound.optString("name", "").equals(c.name)
                    && webBound.optString("src", "").equals(c.src);
            GradientDrawable ig = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{bound ? 0xFFFDEFF4 : 0xFFFFFFFF, bound ? 0xFFFBE4EC : 0xFFFFF8FA});
            ig.setCornerRadius(dp(14));
            ig.setStroke(bound ? 2 : 1, bound ? ACCENT : LINE);
            it.setBackground(ig);

            LinearLayout r1 = row(null); r1.setGravity(Gravity.CENTER_VERTICAL);
            TextView nm = title(c.title() + (bound ? "  ✓ 已绑定" : ""), 13, true);
            nm.setTextColor(bound ? ACCENT : TEXT);
            nm.setSingleLine(true); nm.setEllipsize(android.text.TextUtils.TruncateAt.END);
            r1.addView(nm, new LinearLayout.LayoutParams(0, WRAP, 1));
            r1.addView(chip(c.src), new LinearLayout.LayoutParams(WRAP, WRAP));
            it.addView(r1, new LinearLayout.LayoutParams(MATCH, WRAP));

            String local = c.extra.split("  ·")[0].trim();
            it.addView(kv("节点", (c.node.length() > 0 ? c.node : "本机")
                    + "  ·  " + (c.type.length() > 0 ? c.type.toUpperCase() : "—")
                    + "  ·  " + (c.official.length() > 0 ? c.official : "状态未知")), lp(0, 5));
            it.addView(kv("本地", local.length() > 0 ? local : "—"), lp(0, 2));
            View ad = kv("公网", c.domain.length() > 0 ? c.domain : "—");
            it.addView(ad, lp(0, 2));
            try {
                TextView av = (TextView) ((LinearLayout) ad).getChildAt(1);
                if (c.domain.length() > 0) av.setTextColor(ACCENT);
            } catch (Throwable ignored) {}

            it.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    try { if (bindPopup != null) bindPopup.dismiss(); } catch (Throwable ignored) {}
                    bindPopup = null;
                    bindTunnel(c);
                }
            });
            LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(MATCH, WRAP);
            ip.topMargin = dp(8);
            inner.addView(it, ip);
        }
        inner.addView(sub("点任意一项即绑定；绑定后内置网站端口会自动对齐该隧道的本地端口。", 10), lp(0, 10));

        View cancel = btn("取消", false, new View.OnClickListener() {
            @Override public void onClick(View v) {
                try { if (bindPopup != null) bindPopup.dismiss(); } catch (Throwable ignored) {}
                bindPopup = null;
            }
        });
        try { if (bindPopup != null && bindPopup.isShowing()) bindPopup.dismiss(); } catch (Throwable ignored) {}
        bindPopup = cardDialog("选择要绑定的隧道",
                "共 " + list.size() + " 条  ·  自动获取官方的本地地址 / 端口 / 连接域名",
                inner, new View[]{cancel});
    }


    private void bindTunnel(Card c) {
        String local = c.extra.length() > 0 ? c.extra : "";
        String port = "";
        if (c.raw != null) {
            String nport = c.raw.optString("nport", "");
            String lip = c.raw.optString("localip", "");
            if (nport.length() > 0) {
                port = nport;
                local = (lip.length() > 0 ? lip : "127.0.0.1") + ":" + nport;
            }
        }
        if (port.length() == 0) {
            java.util.regex.Matcher m = java.util.regex.Pattern.compile(":(\\d+)").matcher(local);
            if (m.find()) port = m.group(1);
        }
        if (local.length() == 0) local = "127.0.0.1:" + (port.length() > 0 ? port : "?");
        int newPort = webPort;
        boolean adapted = false;
        if (port.length() > 0) {
            try {
                int p = Integer.parseInt(port.trim());
                if (p >= 1 && p <= 65535) { newPort = p; adapted = (p != webPort); }
            } catch (Throwable ignored) {}
        }
        try {
            org.json.JSONObject q = new org.json.JSONObject();
            q.put("src", c.src); q.put("id", c.id); q.put("name", c.name);
            q.put("node", c.node); q.put("type", c.type);
            q.put("local", local); q.put("domain", c.domain);
            q.put("port", newPort);
            webBound = q;
            sp.edit().putString("webBound", q.toString()).commit();
        } catch (Throwable ignored) {}
        if (adapted) {
            int old = webPort;
            webPort = newPort;
            sp.edit().putInt("webPort", newPort).commit();
            if (net.lyu323.chmlfrp.BuiltinWeb.isRunning()) startWeb(newPort, false);
            logEx("绑定", "I", "已绑定 " + c.title() + " · 自动把内置网站端口从 " + old
                    + " 改为 " + newPort + " · 本地 " + local
                    + " · 公网 " + (c.domain.length() > 0 ? c.domain : "—")
                    + (net.lyu323.chmlfrp.BuiltinWeb.isRunning() ? " · 网站已在新端口重启" : ""));
            toast("已绑定，端口自动改为 " + newPort);
        } else {
            logEx("绑定", "I", "已绑定 " + c.title() + " · 本地 " + local
                    + " · 公网 " + (c.domain.length() > 0 ? c.domain : "—") + " · 端口保持 " + webPort);
            toast("已绑定 " + c.name);
        }
        if (webTitleV != null && webTitleV.getText().toString().trim().length() > 0) {
            webTitle = webTitleV.getText().toString().trim();
        } else if (c.name.length() > 0) {
            webTitle = c.name + " · 内置网站";
            sp.edit().putString("webTitle", webTitle).commit();
        }
        reloadWebNotify();
        renderTools();
    }
    private void unbindTunnel() {
        String old = bindSummary();
        webBound = null;
        sp.edit().remove("webBound").commit();
        logEx("绑定", "I", "已解绑 · 原绑定 " + old + " · 端口保持 " + webPort);
        toast("已解绑");
        renderTools();
    }
    private void startBoundTunnel() {
        if (webBound == null) { toast("请先绑定隧道"); return; }
        String name = webBound.optString("name", ""), src = webBound.optString("src", "");
        for (int i = 0; i < cards.size(); i++) {
            Card c = cards.get(i);
            if (c.name.equals(name) && c.src.equals(src)) {
                if (c.running) { toast("该隧道已在本机运行中"); return; }
                startFor(c.src, c);
                logEx("绑定", "I", "启动绑定隧道 " + c.title() + " · 内置网站端口 " + webPort
                        + " · 本地 " + webBound.optString("local", ""));
                return;
            }
        }
        toast("未在列表中找到该隧道，请先刷新");
    }
    /** 图四：绑定隧道地址 —— 同一套圆角卡片。 */
    private void showBindAddr() {
        if (webBound == null) { toast("请先绑定隧道"); return; }
        final String d = webBound.optString("domain", "");
        String local = webBound.optString("local", "");
        String link = d.length() > 0 ? (d.contains(".") ? "http://" + d : d) : "（官方未返回连接地址）";

        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.addView(kv("隧道", webBound.optString("name", "?") + "  ["
                + webBound.optString("src", "?") + "]"), lp(0, 2));
        body.addView(kv("节点", webBound.optString("node", "?")), lp(0, 2));
        body.addView(kv("本机", local), lp(0, 2));
        body.addView(kv("公网", link), lp(0, 2));
        body.addView(kv("内置网站", "http://127.0.0.1:" + webPort), lp(0, 2));
        View hr = new View(this); hr.setBackgroundColor(LINE);
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(MATCH, 1);
        hp.topMargin = dp(9); hp.bottomMargin = dp(6);
        body.addView(hr, hp);
        body.addView(sub("来源：官方 /tunnel 的 dorp / nport / localip（CPO 为本机 cpolar.yml）", 10), lp(0, 2));

        View cp = btn("复制公网", true, new View.OnClickListener() {
            @Override public void onClick(View v) {
                copy(d); toast("已复制公网地址");
                logEx("绑定", "I", "复制绑定公网地址 · " + d);
            }
        });
        View op = btn("打开公网", false, new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (d.length() > 0) openUrl(d.contains(".") ? "http://" + d : d);
                else toast("官方未返回连接地址");
            }
        });
        final AlertDialog[] holder = new AlertDialog[1];
        View cl = btn("关闭", false, new View.OnClickListener() {
            @Override public void onClick(View v) {
                try { if (holder[0] != null) holder[0].dismiss(); } catch (Throwable ignored) {}
            }
        });
        holder[0] = cardDialog("绑定隧道地址",
                "本机地址 → 公网地址  ·  端口已自动对齐",
                body, new View[]{cp, op, cl});
    }

    private void fillLogPage(LinearLayout box) {
        box.addView(title("\u8fd0\u884c\u65e5\u5fd7", 22, true), lp(0, 0));
        box.addView(hair(12));
        eventListV = new LinearLayout(this);
        eventListV.setOrientation(LinearLayout.VERTICAL);
        box.addView(eventListV, lp(0, 12));
        renderLog();
    }

    private String readLogText() {
        StringBuilder b = new StringBuilder();
        String[] files = {"runtime.log", "runtime_chm.log", "runtime_cpo.log"};
        for (int k = 0; k < files.length; k++) {
            java.io.File f = new java.io.File(getFilesDir(), files[k]);
            if (!f.exists()) continue;
            try {
                java.io.BufferedReader r = new java.io.BufferedReader(new java.io.FileReader(f));
                String l;
                while ((l = r.readLine()) != null) if (l.trim().length() > 0) b.append(l).append('\n');
                r.close();
            } catch (Throwable ignored) {}
        }
        return b.toString();
    }
    private java.util.List<String> logLines() {
        java.util.ArrayList<String> raw = new java.util.ArrayList<String>();
        String[] files = {"runtime.log", "runtime_chm.log", "runtime_cpo.log"};
        for (int k = 0; k < files.length; k++) {
            java.io.File f = new java.io.File(getFilesDir(), files[k]);
            if (!f.exists()) continue;
            try {
                java.io.BufferedReader r = new java.io.BufferedReader(new java.io.FileReader(f));
                String l;
                while ((l = r.readLine()) != null) if (l.trim().length() > 0) raw.add(l);
                r.close();
            } catch (Throwable ignored) {}
        }
        final String today = new java.text.SimpleDateFormat("yyyy/MM/dd", java.util.Locale.getDefault())
                .format(new java.util.Date());
        java.util.Collections.sort(raw, new java.util.Comparator<String>() {
            @Override public int compare(String x, String y) { return key(x).compareTo(key(y)); }
            private String key(String s) {
                java.util.regex.Matcher m = java.util.regex.Pattern.compile(
                    "^(\\d{4}[-/]\\d{1,2}[-/]\\d{1,2}\\s+\\d{1,2}:\\d{2}(?::\\d{2})?)").matcher(s);
                if (m.find()) return m.group(1);
                java.util.regex.Matcher m2 = java.util.regex.Pattern.compile(
                    "^(\\d{1,2}:\\d{2}(?::\\d{2})?)").matcher(s);
                if (m2.find()) return today + " " + m2.group(1);
                return today + " 00:00:00";
            }
        });
        int from = Math.max(0, raw.size() - 80);
        return new java.util.ArrayList<String>(raw.subList(from, raw.size()));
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
                || l.contains("cpolar") || t.contains("\u5b88\u62a4") || t.equals("APP")
                || l.contains("chm") || l.contains("cpo") || l.contains("oauth")
                || t.contains("\u96a7\u9053") || t.contains("\u8282\u70b9")
                || t.contains("\u914d\u7f6e") || t.contains("\u5185\u6838")
                || t.contains("\u7f51\u7ad9") || t.contains("\u7ed1\u5b9a")
                || t.contains("\u7cfb\u7edf") || t.contains("\u7f51\u7edc")
                || t.contains("\u542f\u52a8\u5668");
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
                java.util.regex.Matcher m2 = java.util.regex.Pattern.compile(
                        "^(\\d{1,2}:\\d{2}(?::\\d{2})?)\\s+(.*)$").matcher(s);
                if (m2.find()) { l.time = m2.group(1); l.msg = m2.group(2).trim(); }
                else { l.msg = s.trim(); l.time = timeOf(s); }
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
        int first = Math.max(0, lines.size() - 60);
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
            body.setMaxLines(5);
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
        String[] fs = {"runtime.log", "runtime_chm.log", "runtime_cpo.log"};
        for (int i = 0; i < fs.length; i++)
            try { new java.io.File(getFilesDir(), fs[i]).delete(); } catch (Throwable ignored) {}
        logEx("系统", "I", "日志已清空（含内核日志）"); renderLog();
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
        setBoxV = box;
        renderSettings();
    }

    private void renderSettings() {
        if (setBoxV == null) return;
        setBoxV.removeAllViews();
        setBoxV.addView(title("\u8bbe\u7f6e", 22, true), lp(0, 0));
        setBoxV.addView(hair(12));
        setBoxV.addView(groupHead("\u5b88\u62a4\u8fdb\u7a0b\u4e0e\u4fdd\u6d3b"), lp(0, 16));

        setBoxV.addView(setSwitchRow("\u25b6", "\u81ea\u52a8\u542f\u52a8\u5b88\u62a4\u8fdb\u7a0b",
                "\u5e94\u7528\u542f\u52a8\u65f6\u81ea\u52a8\u62c9\u8d77\u672c\u673a\u5b88\u62a4\u8fdb\u7a0b\uff08\u9ed8\u8ba4\u5f00\u542f\uff09",
                sp.getBoolean("setAutoBoot", true), new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        boolean on = !sp.getBoolean("setAutoBoot", true);
                        sp.edit().putBoolean("setAutoBoot", on).commit();
                        renderSettings();
                        toast(on ? "\u5df2\u5f00\u542f\uff1a\u4e0b\u6b21\u51b7\u542f\u52a8\u81ea\u52a8\u62c9\u8d77" : "\u5df2\u5173\u95ed\u81ea\u52a8\u542f\u52a8");
                    }
                }), lp(0, 10));
        setBoxV.addView(setSwitchRow("\u21bb", "\u5f00\u673a\u542f\u52a8\u5b88\u62a4\u8fdb\u7a0b",
                "\u8bbe\u5907\u91cd\u542f\u5b8c\u6210\u540e\u5728\u540e\u53f0\u81ea\u52a8\u542f\u52a8\u672c\u673a\u5b88\u62a4\u8fdb\u7a0b",
                sp.getBoolean("setBoot", false), new View.OnClickListener() {
                    @Override public void onClick(View v) { toggleBoot(); }
                }), lp(0, 9));
        setBoxV.addView(setSwitchRow("\u26a1", "\u8bf7\u6c42\u8bbe\u5907\u5524\u9192\u9501",
                "\u4fdd\u6301 CPU \u8fd0\u884c\uff0c\u89e3\u51b3\u5c4f\u5e55\u5173\u95ed\u540e\u96a7\u9053\u65ad\u5f00\u7684\u95ee\u9898",
                sp.getBoolean("setWake", false), new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        boolean on = !sp.getBoolean("setWake", false);
                        sp.edit().putBoolean("setWake", on).commit();
                        applyWake(on); renderSettings();
                        toast(on ? "\u5df2\u5f00\u542f\uff1a\u524d\u53f0\u4fdd\u6301\u5524\u9192" : "\u5df2\u5173\u95ed");
                    }
                }), lp(0, 9));
        setBoxV.addView(setSwitchRow("\u2301", "\u8bf7\u6c42\u4fdd\u6301 Wi-Fi \u542f\u7528",
                "\u4fdd\u6301\u9ad8\u4f18\u5148\u7ea7 Wi-Fi \u8fde\u63a5\uff0c\u89e3\u51b3\u5207\u6362\u540e\u53f0\u540e\u96a7\u9053\u65ad\u5f00\u7684\u95ee\u9898",
                sp.getBoolean("setWifi", false), new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        boolean on = !sp.getBoolean("setWifi", false);
                        sp.edit().putBoolean("setWifi", on).commit();
                        renderSettings();
                        if (on) {
                            try { startActivity(new Intent(Settings.ACTION_WIFI_SETTINGS)); }
                            catch (Throwable t) { toast("\u65e0\u6cd5\u6253\u5f00 Wi-Fi \u8bbe\u7f6e"); }
                        }
                    }
                }), lp(0, 9));
        String bat = batteryOk() ? "\u5df2\u653e\u884c" : "\u653e\u884c";
        setBoxV.addView(setTextRow("\u26a0", "\u7535\u6c60\u4f18\u5316\u767d\u540d\u5355",
                "\u5efa\u8bae\u5ffd\u7565\u7535\u6c60\u4f18\u5316\u4ee5\u9632\u65ad\u7ebf", bat,
                new View.OnClickListener() {
                    @Override public void onClick(View v) { requestBattery(); }
                }), lp(0, 9));

        setBoxV.addView(groupHead("官方状态与启动"), lp(0, 20));
        setBoxV.addView(setSwitchRow("⟳", "启动后自动同步官方状态",
                "启动后多次回查 /tunnel，并每 12 秒轮询，避免客户端拿缓存当「在线」",
                sp.getBoolean("setAutoSyncOfficial", true), new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        boolean on = !sp.getBoolean("setAutoSyncOfficial", true);
                        sp.edit().putBoolean("setAutoSyncOfficial", on).commit();
                        logEx("设置", "I", "启动后自动同步官方状态 = " + on);
                        renderSettings(); toast(on ? "已开启自动同步" : "已关闭自动同步");
                    }
                }), lp(0, 10));
        setBoxV.addView(setSwitchRow("⚑", "单隧道优先官方参数启动",
                "实验性：用 -u 令牌 -p 隧道ID 启动；默认关闭（默认 -c 配置模式更稳），失败会自动回落",
                sp.getBoolean("setOfficialMode", false), new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        boolean on = !sp.getBoolean("setOfficialMode", false);
                        sp.edit().putBoolean("setOfficialMode", on).commit();
                        logEx("设置", "I", "单隧道官方参数启动 = " + on);
                        renderSettings(); toast(on ? "已开启，下次启动生效" : "已关闭");
                    }
                }), lp(0, 9));

        setBoxV.addView(groupHead("隐私与后台"), lp(0, 20));
        setBoxV.addView(setSwitchRow("○", "隐藏后台（最近任务不显示）",
                "从多任务卡片里移除本 App；前台服务通知仍可见，可点通知或桌面图标返回",
                sp.getBoolean("setHideRecents", false), new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        boolean on = !sp.getBoolean("setHideRecents", false);
                        sp.edit().putBoolean("setHideRecents", on).commit();
                        applyHideRecentsSetting();
                        logEx("设置", "I", "隐藏后台（最近任务不显示） = " + on);
                        renderSettings();
                        toast(on ? "已开启：最近任务不再显示本 App" : "已关闭");
                    }
                }), lp(0, 10));
        setBoxV.addView(setSwitchRow("◑", "通知最小化",
                "降低前台服务通知优先级、不染色；Android 8+ 仍会保留一条通知",
                getSharedPreferences("slim", MODE_PRIVATE).getBoolean("silentNotify", false),
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        SharedPreferences pv = getSharedPreferences("slim", MODE_PRIVATE);
                        boolean on = !pv.getBoolean("silentNotify", false);
                        pv.edit().putBoolean("silentNotify", on).commit();
                        logEx("设置", "I", "通知最小化 = " + on);
                        renderSettings(); toast(on ? "已开启通知最小化" : "已关闭");
                    }
                }), lp(0, 9));

        // ---------------------------------------------------------- 第十九步：登录态与凭据
        setBoxV.addView(groupHead("登录态与凭据"), lp(0, 20));
        setBoxV.addView(kv("当前状态", token().length() > 0
                ? "已登录 · " + mask(token()) : "未登录"), lp(0, 4));
        TextView vd = sub(CredVault.diag(this), 10);
        vd.setSingleLine(false); setBoxV.addView(vd, lp(0, 4));
        setBoxV.addView(kv("自动续期", "成功 " + CredVault.count(this, "renewOk")
                + " 次  ·  失败 " + CredVault.count(this, "renewFail") + " 次"), lp(0, 4));
        TextView vn = sub("上次：" + CredVault.lastNote(this), 10);
        vn.setSingleLine(false); setBoxV.addView(vn, lp(0, 4));
        setBoxV.addView(setSwitchRow("⟳", "保持登录（自动续期）",
                "临近过期或接口报 401 时用 refresh_token 静默续期；网络失败绝不清登录态",
                sp.getBoolean("keepLogin", true), new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        boolean on = !sp.getBoolean("keepLogin", true);
                        sp.edit().putBoolean("keepLogin", on).commit();
                        logEx("登录", "I", "保持登录 = " + on);
                        renderSettings(); toast(on ? "已开启自动续期" : "已关闭自动续期");
                    }
                }), lp(0, 10));
        LinearLayout lr = row(null);
                lr.addView(btn("立即续期", true, new View.OnClickListener() {
            @Override public void onClick(View v) { renewToken(true); }
        }), lpw());
        lr.addView(btn("重新授权", false, new View.OnClickListener() {
            @Override public void onClick(View v) { startOAuth(); }
        }), lpw());

        lr.addView(btn("重新拉数据", false, new View.OnClickListener() {
            @Override public void onClick(View v) {
                restoreCredentials(); afterLogin(); toast("已重新拉取官方数据");
            }
        }), lpw());
        setBoxV.addView(lr, new LinearLayout.LayoutParams(MATCH, WRAP));

        // ---------------------------------------------------------- 第十九步：后台保活 / ROM 适配
        setBoxV.addView(groupHead("后台保活 · ROM 适配"), lp(0, 20));
        setBoxV.addView(kv("系统", RomCompat.rom()), lp(0, 4));
        setBoxV.addView(kv("电池优化", RomCompat.batteryLine(this)), lp(0, 4));
        setBoxV.addView(kv("内核适配", kernelDiag()), lp(0, 4));
        try {
            android.content.SharedPreferences pp = getSharedPreferences("chmlfrp", MODE_PRIVATE);
            setBoxV.addView(kv("锁与恢复", net.lyu323.chmlfrp.BuiltinWeb.lockLine()
                    + "  ·  自动恢复 " + pp.getInt("autoRecover", 0) + " 次"), lp(0, 4));
            String[] lt = truth();
            setBoxV.addView(kv("链路真相", nz(lt[1], "隧道未运行")), lp(0, 4));
            TextView ld = sub(LinkTruth.diag(this, "chmlfrp", "chmlfrp"), 10);
            ld.setSingleLine(false); setBoxV.addView(ld, lp(0, 3));
            setBoxV.addView(kv("本地探活", "本机 " + nz(probeLocal(), "—")
                    + "  ·  公网 " + nz(probePublic(), "—")), lp(0, 4));
            TextView pm = sub("原始探活：" + probeMsg(), 10);
            pm.setSingleLine(false); setBoxV.addView(pm, lp(0, 3));
        } catch (Throwable ignored) {}
        TextView hint = sub(RomCompat.hint(), 10);
        hint.setSingleLine(false); setBoxV.addView(hint, lp(0, 6));
        LinearLayout br1 = row(null);
        br1.addView(btn("一键放行电池", true, new View.OnClickListener() {
            @Override public void onClick(View v) {
                RomCompat.requestBattery(MainActivity.this);
                toast("在系统弹窗里选「允许」");
                logEx("保活", "I", "已请求电池优化白名单 · " + RomCompat.rom());
            }
        }), lpw());
        br1.addView(btn("厂商自启动", false, new View.OnClickListener() {
            @Override public void onClick(View v) {
                boolean ok = RomCompat.openVendor(MainActivity.this);
                toast(ok ? "已打开厂商后台设置" : "无法打开设置");
                logEx("保活", "I", "打开厂商自启动设置 · " + (ok ? "成功" : "失败"));
            }
        }), lpw());
        setBoxV.addView(br1, new LinearLayout.LayoutParams(MATCH, WRAP));
        LinearLayout br2 = row(null);
        br2.addView(btn("重新拉起网站", false, new View.OnClickListener() {
            @Override public void onClick(View v) { restartWebNow(); }
        }), lpw());
        br2.addView(btn("刷新诊断", false, new View.OnClickListener() {
            @Override public void onClick(View v) { renderSettings(); toast("已刷新"); }
        }), lpw());
        setBoxV.addView(br2, new LinearLayout.LayoutParams(MATCH, WRAP));
        setBoxV.addView(sub("说明：前台服务 + 电池白名单 + 每 3 秒本地探活 + 连续失败自动重启；"
                + "Manifest 未新增权限，国产 ROM 仍建议按上面提示手动锁定后台。", 10), lp(0, 8));

        setBoxV.addView(groupHead("\u5e94\u7528"), lp(0, 20));
        setBoxV.addView(setTextRow("\u2193", "\u68c0\u67e5\u66f4\u65b0",
                "\u4ece GitHub Release \u83b7\u53d6\u6700\u65b0\u7248\u672c", "\u68c0\u67e5",
                new View.OnClickListener() {
                    @Override public void onClick(View v) { checkUpdate(); }
                }), lp(0, 10));
        setBoxV.addView(setTextRow("\u263b", "\u8054\u7cfb\u4f5c\u8005 \u00b7 QQ",
                "\u76f4\u8fbe\u8df3\u5230 QQ \u52a0\u597d\u53cb\u9875", "\u6253\u5f00",
                new View.OnClickListener() {
                    @Override public void onClick(View v) { openQq(); }
                }), lp(0, 9));

        // ------------------------------------------------ 第二十三步：社区后端 / API
        setBoxV.addView(groupHead("社区后端 / API"), lp(0, 20));
        setBoxV.addView(setSwitchRow("☁", "启用云端社区",
                CommunityApi.status(MainActivity.this) + " · 远端 " + CommunityStore.remoteCount(MainActivity.this)
                        + " 篇 · 待同步 " + CommunityStore.pendingCount(MainActivity.this) + " 篇",
                CommunityApi.enabled(MainActivity.this), new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        boolean x = !CommunityApi.enabled(MainActivity.this);
                        CommunityApi.setEnabled(MainActivity.this, x);
                        logEx("社区", "I", "云端社区 = " + x);
                        renderSettings();
                        toast(x ? "已启用云端社区" : "已关闭云端社区（本地数据保留）");
                    }
                }), lp(0, 10));
        LinearLayout ac = card(null);
        ac.addView(sub("当前模式：" + CommunityApi.modeLabel(MainActivity.this)
                + " · 后端源码与 API 规范在本仓库 backend/ 目录", 10), lp(0, 0));
        ac.addView(hair(10));
        LinearLayout mr = row(null);
        mr.addView(btn("Worker 代理", CommunityApi.MODE_WORKER.equals(CommunityApi.mode(MainActivity.this)),
            new View.OnClickListener() {
                @Override public void onClick(View v) {
                    CommunityApi.setMode(MainActivity.this, CommunityApi.MODE_WORKER);
                    toast("已切到 Worker 代理"); renderSettings();
                }
            }), lpw());
        mr.addView(btn("GitHub 直连", CommunityApi.MODE_GITHUB.equals(CommunityApi.mode(MainActivity.this)),
            new View.OnClickListener() {
                @Override public void onClick(View v) {
                    CommunityApi.setMode(MainActivity.this, CommunityApi.MODE_GITHUB);
                    toast("已切到 GitHub Issues 直连"); renderSettings();
                }
            }), lpw());
        ac.addView(mr, new LinearLayout.LayoutParams(MATCH, WRAP));

        final EditText eb = new EditText(MainActivity.this);
        eb.setHint("Worker Base URL · https://xxx.workers.dev");
        eb.setText(CommunityApi.base(MainActivity.this)); eb.setTextSize(12); eb.setTextColor(TEXT);
        eb.setSingleLine(true); eb.setInputType(android.text.InputType.TYPE_TEXT_VARIATION_URI);
        eb.setPadding(dp(11), dp(8), dp(11), dp(8)); eb.setBackground(editBg());
        ac.addView(sub("Base URL（Worker 模式必填，必须 https）", 10), lp(0, 10));
        ac.addView(eb, new LinearLayout.LayoutParams(MATCH, WRAP));
        final EditText er = new EditText(MainActivity.this);
        er.setHint("owner/repo"); er.setText(CommunityApi.repo(MainActivity.this));
        er.setTextSize(12); er.setTextColor(TEXT); er.setSingleLine(true);
        er.setPadding(dp(11), dp(8), dp(11), dp(8)); er.setBackground(editBg());
        ac.addView(sub("GitHub 仓库（直连模式 / Worker 的 GITHUB_REPO 对齐）", 10), lp(0, 10));
        ac.addView(er, new LinearLayout.LayoutParams(MATCH, WRAP));
        final EditText et = new EditText(MainActivity.this);
        et.setHint("PAT · 仅直连写操作需要，Worker 模式留空");
        et.setText(CommunityApi.token(MainActivity.this)); et.setTextSize(12); et.setTextColor(TEXT);
        et.setSingleLine(true);
        et.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        et.setPadding(dp(11), dp(8), dp(11), dp(8)); et.setBackground(editBg());
        ac.addView(sub("GitHub Token（只存本机私有存储，不上传）", 10), lp(0, 10));
        ac.addView(et, new LinearLayout.LayoutParams(MATCH, WRAP));
        final EditText ek = new EditText(MainActivity.this);
        ek.setHint("可选 · 与 Worker 的 COMMUNITY_KEY 一致");
        ek.setText(CommunityApi.key(MainActivity.this)); ek.setTextSize(12); ek.setTextColor(TEXT);
        ek.setSingleLine(true);
        ek.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        ek.setPadding(dp(11), dp(8), dp(11), dp(8)); ek.setBackground(editBg());
        ac.addView(sub("共享密钥 X-Community-Key（Worker 设置过才填）", 10), lp(0, 10));
        ac.addView(ek, new LinearLayout.LayoutParams(MATCH, WRAP));
        LinearLayout saveR = row(null);
        saveR.addView(btn("保存配置", true, new View.OnClickListener() {
            @Override public void onClick(View v) {
                CommunityApi.setBase(MainActivity.this, eb.getText().toString());
                CommunityApi.setRepo(MainActivity.this, er.getText().toString());
                CommunityApi.setToken(MainActivity.this, et.getText().toString());
                CommunityApi.setKey(MainActivity.this, ek.getText().toString());
                String r = CommunityApi.ready(MainActivity.this);
                toast("配置已保存" + (CommunityApi.enabled(MainActivity.this) && r.length() > 0
                        ? " · " + r : ""));
                logEx("社区", "I", "保存 API 配置 · " + CommunityApi.modeLabel(MainActivity.this));
                renderSettings();
            }
        }), lpw());
        ac.addView(saveR, new LinearLayout.LayoutParams(MATCH, WRAP));
        LinearLayout act1 = row(null);
        act1.addView(btn("测试连接", false, new View.OnClickListener() {
            @Override public void onClick(View v) {
                toast("正在测试…");
                CommunityApi.test(MainActivity.this, new CommunityApi.Callback() {
                    @Override public void done(final boolean good, final String m,
                                              final int c, final int p) {
                        runOnUiThread(new Runnable() {
                            @Override public void run() { toast(m); renderSettings(); }
                        });
                    }
                });
            }
        }), lpw());
        act1.addView(btn("立即同步", true, new View.OnClickListener() {
            @Override public void onClick(View v) {
                toast("正在同步云端帖子…");
                CommunityApi.sync(MainActivity.this, new CommunityApi.Callback() {
                    @Override public void done(final boolean good, final String m,
                                              final int c, final int p) {
                        runOnUiThread(new Runnable() {
                            @Override public void run() { toast(m); renderSettings(); }
                        });
                    }
                });
            }
        }), lpw());
        act1.addView(btn("重试待同步", false, new View.OnClickListener() {
            @Override public void onClick(View v) {
                CommunityApi.retryPending(MainActivity.this, new CommunityApi.Callback() {
                    @Override public void done(final boolean good, final String m,
                                              final int c, final int p) {
                        runOnUiThread(new Runnable() {
                            @Override public void run() { toast(m); renderSettings(); }
                        });
                    }
                });
            }
        }), lpw());
        ac.addView(act1, new LinearLayout.LayoutParams(MATCH, WRAP));
        LinearLayout act2 = row(null);
        act2.addView(btn("API 文档", false, new View.OnClickListener() {
            @Override public void onClick(View v) { openUrl(CommunityApi.docsUrl(MainActivity.this)); }
        }), lpw());
        act2.addView(btn("打开社区", false, new View.OnClickListener() {
            @Override public void onClick(View v) {
                toolsTab = 1; communityTab = 0; showPage(3, true);
            }
        }), lpw());
        ac.addView(act2, new LinearLayout.LayoutParams(MATCH, WRAP));
        TextView ad = sub("token 只放在 Worker 环境变量，不进 APK；直连模式只读无需 token，"
                + "写操作需自备 PAT。断网不影响本地发帖，失败会标「待同步」可重试。", 10);
        ad.setSingleLine(false); ac.addView(ad, lp(0, 8));
        setBoxV.addView(ac, lp(0, 10));
    }

    private TextView groupHead(String s) {
        TextView t = title(s, 14, true);
        t.setTextColor(ACCENT);
        return t;
    }

    private View setIcon(String s) {
        TextView t = new TextView(this);
        t.setText(s); t.setTextSize(15); t.setTextColor(ACCENT);
        t.setGravity(Gravity.CENTER);
        GradientDrawable g = new GradientDrawable();
        g.setColor(0xFFFBE9EF); g.setCornerRadius(dp(17));
        t.setBackground(g);
        return t;
    }

    /** 每行一张独立白色圆角卡：某一行测量异常也不会拖垮整页。 */
    private View setSwitchRow(String icon, String t, String d, final boolean on, View.OnClickListener l) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(dp(14), dp(14), dp(14), dp(14));
        GradientDrawable g = new GradientDrawable();
        g.setColor(CARD); g.setCornerRadius(dp(16)); g.setStroke(1, LINE);
        r.setBackground(g);
        r.addView(setIcon(icon), new LinearLayout.LayoutParams(dp(34), dp(34)));
        LinearLayout txt = new LinearLayout(this);
        txt.setOrientation(LinearLayout.VERTICAL);
        txt.setPadding(dp(13), 0, dp(10), 0);
        txt.addView(title(t, 15, true), lp(0, 0));
        TextView dv = sub(d, 11);
        dv.setSingleLine(false);
        txt.addView(dv, lp(0, 5));
        r.addView(txt, new LinearLayout.LayoutParams(0, WRAP, 1));
        r.addView(setToggle(on), new LinearLayout.LayoutParams(dp(48), dp(28)));
        r.setClickable(true); r.setOnClickListener(l);
        return r;
    }

    private View setTextRow(String icon, String t, String d, String right, View.OnClickListener l) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(dp(14), dp(14), dp(14), dp(14));
        GradientDrawable g = new GradientDrawable();
        g.setColor(CARD); g.setCornerRadius(dp(16)); g.setStroke(1, LINE);
        r.setBackground(g);
        r.addView(setIcon(icon), new LinearLayout.LayoutParams(dp(34), dp(34)));
        LinearLayout txt = new LinearLayout(this);
        txt.setOrientation(LinearLayout.VERTICAL);
        txt.setPadding(dp(13), 0, dp(10), 0);
        txt.addView(title(t, 15, true), lp(0, 0));
        txt.addView(sub(d, 11), lp(0, 5));
        r.addView(txt, new LinearLayout.LayoutParams(0, WRAP, 1));
        TextView rv = sub(right, 13);
        rv.setTextColor(ACCENT);
        rv.setPadding(dp(8), dp(5), dp(2), dp(5));
        r.addView(rv, new LinearLayout.LayoutParams(WRAP, WRAP));
        r.setClickable(true); r.setOnClickListener(l);
        return r;
    }

    /** 单个自绘开关：不再套 FrameLayout + MATCH_PARENT 子 View（那会把整页测量撑坏）。 */
    private View setToggle(final boolean on) {
        View v = new View(this) {
            @Override protected void onDraw(Canvas c) {
                super.onDraw(c);
                Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
                float w = getWidth(), h = getHeight(), r = h / 2f;
                p.setColor(on ? 0xFF9B4A63 : 0xFFE3D6DB);
                c.drawRoundRect(0, 0, w, h, r, r, p);
                p.setColor(0xFFFFFFFF);
                float cx = on ? w - h / 2f : h / 2f;
                c.drawCircle(cx, h / 2f, h / 2f - dp(2), p);
            }
        };
        v.setLayoutParams(new LinearLayout.LayoutParams(dp(48), dp(28)));
        return v;
    }

    private void applyWake(boolean on) {
        try {
            if (on) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        } catch (Throwable ignored) {}
    }
    private String wifiStatus() {
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
            Network n = cm.getActiveNetwork();
            android.net.NetworkCapabilities c = cm.getNetworkCapabilities(n);
            return (c != null && c.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI))
                    ? "Wi-Fi \u5df2\u8fde\u63a5" : "\u5f53\u524d\u975e Wi-Fi";
        } catch (Throwable t) { return "Wi-Fi \u72b6\u6001\u672a\u77e5"; }
    }
    private boolean batteryOk() {
        try {
            if (Build.VERSION.SDK_INT < 23) return true;
            PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
            return pm.isIgnoringBatteryOptimizations(getPackageName());
        } catch (Throwable t) { return false; }
    }
    private void requestBattery() {
        if (batteryOk()) { toast("\u5df2\u5728\u7535\u6c60\u4f18\u5316\u767d\u540d\u5355\u4e2d"); return; }
        try {
            startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:" + getPackageName())));
        } catch (Throwable t) { toast("\u65e0\u6cd5\u6253\u5f00\u7535\u6c60\u8bbe\u7f6e\uff1a" + t.getMessage()); }
    }

    /** 真开机自启：写 BootReceiver 读的 autostart 标记，并启用/禁用清单里的接收器组件。 */
    private void toggleBoot() {
        final boolean on = !sp.getBoolean("setBoot", false);
        sp.edit().putBoolean("setBoot", on).commit();
        try {
            getSharedPreferences("chmlfrp", MODE_PRIVATE).edit().putBoolean("autostart", on).commit();

            String[] cs = new String[]{"net.lyu323.chmlfrp.BootReceiver"};
            for (int i = 0; i < cs.length; i++) {
                getPackageManager().setComponentEnabledSetting(
                    new ComponentName(this, cs[i]),
                    on ? PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                       : PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    PackageManager.DONT_KILL_APP);
            }
        } catch (Throwable t) { toast("\u8bbe\u7f6e\u5931\u8d25\uff1a" + t.getMessage()); }
        renderSettings();
        toast(on ? "\u5df2\u5f00\u542f\u5f00\u673a\u81ea\u542f" : "\u5df2\u5173\u95ed\u5f00\u673a\u81ea\u542f");
    }

    /** 冷启动时按「自动启动守护进程」真实拉起一次。 */
    private final Runnable autoBootOnce = new Runnable() {
        @Override public void run() {
            if (autoBootDone) return;
            autoBootDone = true;
            if (!sp.getBoolean("setAutoBoot", true)) return;
            try { if (Config.current(MainActivity.this).exists() && Config.current(MainActivity.this).length() > 0) doStartChm("");; } catch (Throwable ignored) {}
        }
    };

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
        t.setText(s); t.setTextSize(12); t.setGravity(Gravity.CENTER);
        t.setTextColor(primary ? Color.WHITE : ACCENT);
        t.setSingleLine(true);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        t.setPadding(dp(5), dp(9), dp(5), dp(9));
        GradientDrawable g = new GradientDrawable();
        g.setColor(primary ? ACCENT : CARD);
        g.setCornerRadius(dp(12)); g.setStroke(1, primary ? ACCENT : LINE);
        t.setBackground(g); t.setOnClickListener(l);
        return t;
    }
    /** 自绘胶囊：外层固定 40dp 高、半径 20dp，内部再放图标+文字，不再被父布局裁切。 */
    private View pill(String s, View.OnClickListener l) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setPadding(dp(20), 0, dp(22), 0);
        GradientDrawable g = new GradientDrawable();
        g.setColor(0xFFF6E0E8); g.setCornerRadius(dp(20));
        box.setBackground(g);
        box.setLayoutParams(new LinearLayout.LayoutParams(WRAP, dp(40)));
        String mark = s.startsWith("\u25a0") ? "\u25a0" : "\u25b6";
        TextView ar = new TextView(this);
        ar.setText(mark); ar.setTextSize(11); ar.setTextColor(0xFF7A4052);
        ar.setIncludeFontPadding(false);
        ar.setPadding(0, 0, dp(8), 0);
        box.addView(ar, new LinearLayout.LayoutParams(WRAP, WRAP));
        TextView t = new TextView(this);
        t.setText(s.substring(2).trim()); t.setTextSize(13); t.setTextColor(0xFF7A4052);
        t.setIncludeFontPadding(false);
        t.setSingleLine(true);
        box.addView(t, new LinearLayout.LayoutParams(WRAP, WRAP));
        box.setClickable(true); box.setOnClickListener(l);
        box.setOnTouchListener(new View.OnTouchListener() {
            @Override public boolean onTouch(View v, android.view.MotionEvent e) {
                if (e.getAction() == android.view.MotionEvent.ACTION_DOWN)
                    v.animate().scaleX(0.96f).scaleY(0.96f).setDuration(80).start();
                else if (e.getAction() == android.view.MotionEvent.ACTION_UP
                        || e.getAction() == android.view.MotionEvent.ACTION_CANCEL)
                    v.animate().scaleX(1f).scaleY(1f).setDuration(90).start();
                return false;
            }
        });
        return box;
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
        long now = System.currentTimeMillis();
        if (s.equals(lastToastText) && now - lastToastAt < 1500) {
            try { appendLog(s); } catch (Throwable ignored) {}
            return;
        }
        lastToastText = s; lastToastAt = now;
        try { if (lastToast != null) lastToast.cancel(); } catch (Throwable ignored) {}
        try {
            lastToast = Toast.makeText(this, s, Toast.LENGTH_SHORT);
            lastToast.show();
        } catch (Throwable ignored) {}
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

    /** 结构化日志：时间 + 级别 + 来源 + 正文，日志页能一眼看出是哪条隧道、哪个地址。 */
    private String shortPhase(String p) {
        if (p == null) return "";
        String x = p.replace("◌", "").replace("●", "").replace("✕", "").replace("○", "").trim();
        return x.length() > 14 ? x.substring(0, 14) : x;
    }
    private String shortErr(String e) {
        if (e == null) return "";
        String x = e.replace('\n', ' ').replace('\r', ' ').trim();
        return x.length() > 46 ? x.substring(0, 46) + "…" : x;
    }
    private String shortState(String s) {
        if (s == null || s.length() == 0) return "";
        String x = s.replace("本机", "").replace("  ·  ", "·").trim();
        return x.length() > 22 ? x.substring(0, 22) + "…" : x;
    }
    /** 第十八步：前台服务探活的真实结果，客户端不再无条件显示「运行中」。 */
    private String probePublic() {
        try { return getSharedPreferences("chmlfrp", MODE_PRIVATE).getString("probePublic", ""); }
        catch (Throwable t) { return ""; }
    }
    private String probeLocal() {
        try { return getSharedPreferences("chmlfrp", MODE_PRIVATE).getString("probeLocal", ""); }
        catch (Throwable t) { return ""; }
    }
    private String probeMsg() {
        try { return getSharedPreferences("chmlfrp", MODE_PRIVATE).getString("probeMsg", ""); }
        catch (Throwable t) { return ""; }
    }
    private String probeBadge() { return LinkTruth.badge(this, "chmlfrp", "chmlfrp"); }
    private String webTruth() {
        if (!net.lyu323.chmlfrp.BuiltinWeb.isRunning()) return "○ 未运行";
        String[] t = truth();
        if (LinkTruth.OK.equals(t[0])) return "✓ 本地与公网均可访问";
        if (LinkTruth.IDLE.equals(t[0])) return "● 运行中（正在确认链路…）";
        String full = LinkTruth.full(this, "chmlfrp", "chmlfrp");
        return full.length() > 0 ? full : "● 运行中（正在探活…）";
    }

    /** 机主放入可下载文件：支持多选，文件名安全化后落到 web_files。 */
    private void pickWebFiles() {
        try {
            Intent it = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            it.addCategory(Intent.CATEGORY_OPENABLE);
            it.setType("*/*");
            it.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
            startActivityForResult(it, REQ_WEB_FILES);
        } catch (Throwable t) {
            try {
                Intent it2 = new Intent(Intent.ACTION_GET_CONTENT);
                it2.addCategory(Intent.CATEGORY_OPENABLE); it2.setType("*/*");
                it2.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                startActivityForResult(it2, REQ_WEB_FILES);
            } catch (Throwable e) { toast("无法打开文件管理器"); }
        }
    }
    private void importWebFiles(Intent data) {
        int ok = 0, fail = 0;
        try {
            java.util.ArrayList<Uri> us = new java.util.ArrayList<Uri>();
            if (data.getClipData() != null) {
                android.content.ClipData cd = data.getClipData();
                for (int i = 0; i < cd.getItemCount(); i++) us.add(cd.getItemAt(i).getUri());
            } else if (data.getData() != null) us.add(data.getData());
            for (int i = 0; i < us.size(); i++) {
                Uri u = us.get(i);
                String nm = "文件" + (i + 1);
                try {
                    android.database.Cursor cur = getContentResolver().query(u, null, null, null, null);
                    if (cur != null) {
                        int k = cur.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME);
                        if (k >= 0 && cur.moveToFirst()) {
                            String v = cur.getString(k);
                            if (v != null && v.length() > 0) nm = v;
                        }
                        cur.close();
                    }
                } catch (Throwable ignored) {
                    if (u.getLastPathSegment() != null) nm = u.getLastPathSegment();
                }
                try {
                    java.io.InputStream is = getContentResolver().openInputStream(u);
                    java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
                    byte[] buf = new byte[8192]; int n;
                    while ((n = is.read(buf)) > 0) bos.write(buf, 0, n);
                    is.close();
                    if (net.lyu323.chmlfrp.BuiltinWeb.addFile(MainActivity.this, nm, bos.toByteArray()).length() > 0) ok++;
                    else fail++;
                } catch (Throwable t) { fail++; }
            }
        } catch (Throwable ignored) {}
        logEx("网站", "I", "放入可下载文件 · 成功 " + ok + " · 失败 " + fail
                + " · 当前共 " + net.lyu323.chmlfrp.BuiltinWeb.files(MainActivity.this).length + " 个");
        toast("已放入 " + ok + " 个文件" + (fail > 0 ? "，失败 " + fail : ""));
        renderTools();
    }

    /** 停止后清掉 per-tunnel 通知元数据，避免通知栏残留旧隧道卡片。 */
    private void clearNotifyMeta() {
        try {
            getSharedPreferences("chmlfrp", MODE_PRIVATE).edit()
                    .remove("activeTunnelMeta").putString("probePublic", "skip")
                    .putString("probeMsg", "隧道未运行").commit();
        } catch (Throwable ignored) {}
    }

    private long lastEnsureLogin = 0;

    private String cpoToken() {
        try { return getSharedPreferences("cpolar", MODE_PRIVATE).getString("token", ""); }
        catch (Throwable t) { return ""; }
    }
    private long vaultLong(String s) {
        try { return Long.parseLong(s); } catch (Throwable t) { return 0; }
    }
    /** 粘贴 / 导入长期令牌：明确清掉 OAuth 的 refresh 与过期时间，避免旧续期覆盖新令牌。 */
    private void rememberLogin(String t, String src) {
        try {
            sp.edit().remove("oauthRefresh").remove("oauthExpiresAt")
                    .putBoolean("vaultClearedByUser", false)
                    .putString("loginSource", src).commit();
            String cpo = src.indexOf("cpo") >= 0 ? t : cpoToken();
            CredVault.save(this, t, "", cpo, src, 0);
            CredVault.note(this, "凭据已写入保险箱 · " + src);
            logEx("登录", "I", "凭据写入保险箱 · 来源 " + src + " · 长度 " + t.length());
        } catch (Throwable ignored) {}
    }
    private void rememberCpo(String t) {
        try {
            sp.edit().putBoolean("vaultClearedByUser", false).commit();
            CredVault.save(this, token(), sp.getString("oauthRefresh", ""), t, "cpo-authtoken",
                    sp.getLong("oauthExpiresAt", 0));
            CredVault.note(this, "Cpolar authtoken 已写入保险箱");
        } catch (Throwable ignored) {}
    }
    private void onUserLogout() {
        try {
            sp.edit().putBoolean("vaultClearedByUser", true)
                    .putLong("oauthExpiresAt", 0).putString("loginSource", "").commit();
            CredVault.clear(this);
            logEx("登录", "I", "用户主动退出登录 · 已清保险箱，不会自动恢复");
        } catch (Throwable ignored) {}
    }
    /** 第十九步：版本升级 / Direct Boot 锁屏后，从 CE / DE / 文件三处恢复凭据。 */
    private void restoreCredentials() {
        try {
            if (sp.getBoolean("vaultClearedByUser", false)) return;
            String[] v = CredVault.restore(this);
            if (v[0].length() == 0) return;
            if (token().length() == 0) {
                sp.edit().putString("token", v[0])
                        .putString("oauthRefresh", v[1])
                        .putLong("oauthExpiresAt", vaultLong(v[5]))
                        .putString("loginSource", v[3]).commit();
                getSharedPreferences("chmlfrp", MODE_PRIVATE).edit()
                        .putString("token", v[0]).commit();
                logEx("登录", "I", "已从保险箱恢复登录态 · 来源 " + v[3]
                        + " · 版本升级/锁屏不再掉登录");
                CredVault.note(this, "启动恢复登录态（保险箱）");
            } else if (sp.getString("oauthRefresh", "").length() == 0 && v[1].length() > 0) {
                // token 还在但 refresh 丢了（覆盖安装常见）：补回来
                sp.edit().putString("oauthRefresh", v[1])
                        .putLong("oauthExpiresAt", vaultLong(v[5])).commit();
                logEx("登录", "I", "已补齐 refresh_token 与过期时间（保险箱）");
            }
            if (v[2].length() > 0) {
                android.content.SharedPreferences cp = getSharedPreferences("cpolar", MODE_PRIVATE);
                if (cp.getString("token", "").length() == 0)
                    cp.edit().putString("token", v[2]).commit();
            }
        } catch (Throwable ignored) {}
    }
    /** 软校验：接口失败/超时绝不清登录态；只有临近过期才静默续期。 */
    private void ensureLogin() {
        long now = System.currentTimeMillis();
        if (now - lastEnsureLogin < 300000) return;
        lastEnsureLogin = now;
        try {
            restoreCredentials();
            if (!sp.getBoolean("keepLogin", true)) return;
                        String rt = sp.getString("oauthRefresh", "");
            long exp = sp.getLong("oauthExpiresAt", 0);
            if (rt.length() > 0 && exp == 0) {
                exp = now + 3600000L;   // 服务端没给过期时间：保守按 1 小时
                sp.edit().putLong("oauthExpiresAt", exp).commit();
            }
            if (rt.length() > 0 && now > exp - 300000L) renewToken(false);
        } catch (Throwable ignored) {}
    }
        /** 用 refresh_token 静默换 access_token；失败只记日志，绝不清本地登录态。 */
    private void renewToken(final boolean manual) {
        final String rt = sp.getString("oauthRefresh", "");
        if (rt.length() == 0) {
            if (manual) toast("没有可续期的授权令牌（可粘贴长期令牌）");
            return;
        }
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    String r = Net.refreshAccess(rt);
                    org.json.JSONObject o = new org.json.JSONObject(r);
                    final String at = o.optString("access_token", "");
                    final String rt2 = o.optString("refresh_token", rt);
                    if (at.length() == 0) throw new IllegalStateException("响应无 access_token");
                    long ei = o.optLong("expires_in", 3600);
                    final long exp = System.currentTimeMillis() + (ei > 0 ? ei : 3600) * 1000L;
                    runOnUiThread(new Runnable() { @Override public void run() {
                        sp.edit().putString("token", at).putString("oauthRefresh", rt2)
                                .putLong("oauthExpiresAt", exp)
                                .putBoolean("vaultClearedByUser", false)
                                .putString("loginSource", "oauth").commit();
                        getSharedPreferences("chmlfrp", MODE_PRIVATE).edit()
                                .putString("token", at).commit();
                        CredVault.save(MainActivity.this, at, rt2, cpoToken(), "oauth", exp);
                        CredVault.bump(MainActivity.this, "renewOk");
                        CredVault.note(MainActivity.this, "自动续期成功 · 新令牌已写入保险箱");
                        logEx("登录", "I", "OAuth 令牌静默续期成功 · 下次过期 "
                                + new java.text.SimpleDateFormat("MM-dd HH:mm",
                                        java.util.Locale.getDefault()).format(new java.util.Date(exp)));
                        refreshInfo(); afterLogin();
                        if (manual) toast("续期成功");
                    }});
                } catch (final Throwable e) {
                    CredVault.bump(MainActivity.this, "renewFail");
                    CredVault.note(MainActivity.this, "续期失败，保留本地登录态 · " + e.getMessage());
                    runOnUiThread(new Runnable() { @Override public void run() {
                        logEx("登录", "E", "续期失败但保留登录态：" + e.getMessage());
                        if (manual) toast("续期失败（登录态保留）：" + e.getMessage());
                        if (setBoxV != null && sel == 5) renderSettings();
                    }});
                }
            }
        }, "token-refresh").start();
    }
    /** 接口返回疑似未授权时触发一次静默续期，不清数据、不弹登录框。 */
    private void maybeRenewOn401(Throwable e) {
        String m = e == null ? "" : String.valueOf(e.getMessage());
        String lo = m.toLowerCase();
        if (lo.contains("401") || lo.contains("unauthorized") || lo.contains("token")
                || m.contains("未授权") || m.contains("登录")) {
            CredVault.note(this, "接口疑似未授权，触发静默续期（登录态保留）");
            renewToken(false);
        }
    }

    private String kernelDiag() {
        try {
            Kernel.Info ki = Kernel.probe(this);
            return ki.version + " · " + ki.typeLabel() + " · " + (ki.toml ? "TOML/INI" : "INI")
                    + " · " + (sp.getBoolean("setOfficialMode", false) ? "-u/-p" : "-c");
        } catch (Throwable t) { return "内核探测中…"; }
    }
    private void restartWebNow() {
        try {
            boolean ok = net.lyu323.chmlfrp.BuiltinWeb.restart(this);
            CredVault.note(this, "手动重新拉起内置网站 · " + (ok ? "成功" : "失败"));
            logEx("网站", "I", "手动重新拉起内置网站 · " + (ok ? "成功" : "失败"));
            toast(ok ? "已重新拉起内置网站" : "重新拉起失败");
            renderTools();
        } catch (Throwable t) { toast("失败：" + t.getMessage()); }
    }

    /** 第二十步：所有 UI 读同一份「链路真相」，不再各算各的。 */
    private String[] truth() { return LinkTruth.readAny(this, "chmlfrp", "chmlfrp"); }
    private boolean truthWarning() { return LinkTruth.isWarning(this, "chmlfrp", "chmlfrp"); }
    private void forceRefreshOfficial() {
        lastPull = 0;
        try { pullRemote(true); } catch (Throwable ignored) {}
        toast("已强制回查官方状态（官网可能延迟 1-2 分钟）");
        logEx("校准", "I", "强制回查官方在线状态 · 不重启隧道 · 以实时流量为准");
        renderTunnelCards();
    }
    /** 比对官方配置里的 HTTP 域名与卡片连接地址，定位「页面不存在」的真正原因。 */
    private String configDomainDiag(Card c) {
                try {
            String cfg = Config.readCurrent(this);
            String[] eps = Config.endpoints(cfg);
            StringBuilder j = new StringBuilder();
            for (int q = 0; q < eps.length; q++) {
                String h = eps[q].replaceAll("^https?://", "").replaceAll("/.*$", "");
                if (j.length() > 0) j.append(" / ");
                j.append(h);
            }
            String dom = c.domain.replaceAll("^https?://", "").replaceAll("/.*$", "");
            boolean match = j.toString().contains(dom) || dom.length() == 0;
            return "配置 HTTP 域名 [" + (j.length() > 0 ? j.toString() : "未解析到")
                    + "] · 卡片 [" + (dom.length() > 0 ? dom : "—") + "] · "
                    + (match ? "✓ 一致" : "⚠ 不一致，节点会返回「页面不存在」");
        } catch (Throwable t) { return "配置域名比对不可用：" + t.getMessage(); }
    }

    private String nowHms() {
        return new java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.getDefault())
                .format(new java.util.Date());
    }
    private boolean hasRunningCard() {
        for (int i = 0; i < cards.size(); i++) if (cards.get(i).running) return true;
        return false;
    }
    /** 手动校准：重新拉官方配置 + 重启 + 再回查官方状态。 */
    private void recalibrate(final Card c) {
        logEx("校准", "I", "手动校准 · " + cardDetail(c)
                + " · 清探活去抖、重拉官方配置并重启，随后两次回查官方状态");
        toast("正在重拉官方配置并重启…");
        try {
            // 清掉去抖计数，让校准后第一轮探活立即生效
            getSharedPreferences("chmlfrp", MODE_PRIVATE).edit()
                    .remove("probePending").remove("probePendingCnt")
                    .putString("probePublic", "").commit();
        } catch (Throwable ignored) {}
        try { stopFor(c.src, c); } catch (Throwable ignored) {}
        h.postDelayed(new Runnable() { @Override public void run() {
            try { startFor(c.src, c); } catch (Throwable ignored) {}
        } }, 1200);
        h.postDelayed(new Runnable() { @Override public void run() {
            try { lastPull = 0; pullTunnels(); renderTunnelCards(); } catch (Throwable ignored) {}
            logEx("校准", "I", "校准回查 1/2 · 同步于 " + officialSyncAt
                    + " · " + configDomainDiag(c));
        } }, 6000);
        // 官网在线状态常滞后 1-2 分钟，补一次晚回查，避免刚启动就误判「官方离线」
        h.postDelayed(new Runnable() { @Override public void run() {
            try { lastPull = 0; pullTunnels(); renderTunnelCards(); } catch (Throwable ignored) {}
            logEx("校准", "I", "校准回查 2/2（延迟补偿）· 同步于 " + officialSyncAt);
        } }, 20000);
    }

    /** 隐藏后台：写 slim 偏好并真正把本任务从最近任务里排除。 */
    private void applyHideRecentsSetting() {
        try {
            boolean on = sp.getBoolean("setHideRecents", false);
            getSharedPreferences("slim", MODE_PRIVATE).edit()
                    .putBoolean("hideRecents", on).commit();
            net.lyu323.chmlfrp.Privacy.applyRecents(MainActivity.this);
            if (on) logEx("隐私", "I", "隐藏后台已生效 · 本 App 不在最近任务列表显示");
        } catch (Throwable ignored) {}
    }

    /** 统一圆角卡片弹窗：粉白渐变 + 强调圆点标题 + 副标题 + 可滚动内容 + 页脚按钮。 */
    private AlertDialog cardDialog(String ttl, String subTxt, View body, View[] footer) {
        int sw = getResources().getDisplayMetrics().widthPixels;
        int sh = getResources().getDisplayMetrics().heightPixels;
        final int wpx = sw - dp(32);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xFFFFFFFF, 0xFFFFF6F9});
        g.setCornerRadius(dp(20)); g.setStroke(1, LINE);
        root.setBackground(g); root.setElevation(dp(14));

        LinearLayout hd = row(null); hd.setGravity(Gravity.CENTER_VERTICAL);
        hd.setPadding(dp(16), dp(14), dp(12), dp(10));
        TextView dot = new TextView(this); dot.setText("●");
        dot.setTextSize(11); dot.setTextColor(ACCENT);
        hd.addView(dot, new LinearLayout.LayoutParams(WRAP, WRAP));
        LinearLayout tx = new LinearLayout(this); tx.setOrientation(LinearLayout.VERTICAL);
        tx.setPadding(dp(9), 0, 0, 0);
        tx.addView(title(ttl, 16, true), new LinearLayout.LayoutParams(MATCH, WRAP));
        if (subTxt != null && subTxt.length() > 0)
            tx.addView(sub(subTxt, 10), lp(0, 3));
        hd.addView(tx, new LinearLayout.LayoutParams(0, WRAP, 1));
        final TextView x = new TextView(this); x.setText("✕"); x.setTextSize(16);
        x.setTextColor(MUTED); x.setPadding(dp(9), dp(4), dp(5), dp(4));
        hd.addView(x, new LinearLayout.LayoutParams(WRAP, WRAP));
        root.addView(hd, new LinearLayout.LayoutParams(MATCH, WRAP));
        View hr = new View(this); hr.setBackgroundColor(LINE);
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(MATCH, 1);
        hp.leftMargin = dp(16); hp.rightMargin = dp(16);
        root.addView(hr, hp);

        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        sv.setPadding(dp(14), dp(10), dp(14), dp(4));
        sv.addView(body, new ScrollView.LayoutParams(MATCH, WRAP));
        body.measure(View.MeasureSpec.makeMeasureSpec(wpx - dp(28), View.MeasureSpec.EXACTLY),
                     View.MeasureSpec.UNSPECIFIED);
        int maxH = (int) (sh * 0.60);
        int bh = Math.max(dp(60), Math.min(body.getMeasuredHeight(), maxH));
        root.addView(sv, new LinearLayout.LayoutParams(MATCH, bh + dp(16)));

        if (footer != null && footer.length > 0) {
            LinearLayout ft = row(null); ft.setGravity(Gravity.CENTER_VERTICAL);
            ft.setPadding(dp(14), dp(6), dp(14), dp(14));
            for (int i = 0; i < footer.length; i++) ft.addView(footer[i], lpw());
            root.addView(ft, new LinearLayout.LayoutParams(MATCH, WRAP));
        }
        final AlertDialog d = new AlertDialog.Builder(MainActivity.this).setView(root).create();
        d.setCanceledOnTouchOutside(true);
        d.show();
        try {
            android.view.Window w = d.getWindow();
            if (w != null) {
                w.setBackgroundDrawable(new ColorDrawable(0));
                w.setDimAmount(0.42f);
                android.view.WindowManager.LayoutParams lpw2 = w.getAttributes();
                lpw2.width = wpx;
                lpw2.height = android.view.WindowManager.LayoutParams.WRAP_CONTENT;
                w.setAttributes(lpw2);
            }
        } catch (Throwable ignored) {}
        x.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { try { d.dismiss(); } catch (Throwable ignored) {} }
        });
        return d;
    }

    private void logEx(String tag, String level, String msg) {
        try {
            java.io.File f = new java.io.File(getFilesDir(), "runtime.log");
            java.io.FileOutputStream os = new java.io.FileOutputStream(f, true);
            String ts = new java.text.SimpleDateFormat("yyyy/MM/dd HH:mm:ss", java.util.Locale.getDefault())
                    .format(new java.util.Date());
            os.write((ts + "  " + level + "  " + tag + "  " + msg + "\n").getBytes("UTF-8"));
            os.close();
        } catch (Throwable ignored) {}
    }

    private String readSmallFile(java.io.File f) {
        try {
            java.io.FileInputStream is = new java.io.FileInputStream(f);
            java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[4096]; int n;
            while ((n = is.read(buf)) > 0) bos.write(buf, 0, n);
            is.close();
            return new String(bos.toByteArray(), "UTF-8");
        } catch (Throwable t) { return ""; }
    }

    /** 多隧道「已启动集合」清理：持久化标记 + 附加配置全删。 */
    private void clearActiveChm() {
        sp.edit().remove("chmActiveTunnels").remove("chmExtraConfigs").commit();
        java.io.File[] fs = getFilesDir().listFiles();
        if (fs != null) for (int i = 0; i < fs.length; i++) {
            String nm = fs[i].getName();
            if (nm.startsWith("multi_") && nm.endsWith(".conf")) fs[i].delete();
        }
    }

    /** 日志/通知共用的真实隧道明细：ID、类型、节点、本地、地址、连接、面板状态。 */
    private String cardDetail(Card c) {
        return c.title() + " · " + (c.type.length() > 0 ? c.type.toUpperCase() : "?")
                + " · 节点 " + (c.node.length() > 0 ? c.node : "?")
                + " · 本地 " + (c.extra.length() > 0 ? c.extra : "?")
                + " · 地址 " + (c.domain.length() > 0 ? c.domain : "—")
                + " · 连接 " + (c.conn.length() > 0 ? c.conn : "0")
                + " · 状态 " + (c.official.length() > 0 ? c.official : "未知");
    }
    private String activeDetailLine() {
        java.util.LinkedHashSet<String> names = new java.util.LinkedHashSet<String>();
        try {
            org.json.JSONArray a = new org.json.JSONArray(sp.getString("chmActiveTunnels", "[]"));
            for (int i = 0; i < a.length(); i++) {
                String n = a.optString(i, "");
                if (n.length() > 0) names.add(n);
            }
        } catch (Throwable ignored) {}
        StringBuilder b = new StringBuilder();
        for (String n : names)
            for (int i = 0; i < cards.size(); i++) {
                Card c = cards.get(i);
                if ("CHM".equals(c.src) && c.name.equals(n)) {
                    if (b.length() > 0) b.append("  |  ");
                    b.append(cardDetail(c));
                    break;
                }
            }
        return b.length() > 0 ? b.toString() : "无";
    }
    private String cpoDetailLine() {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < cards.size(); i++) {
            Card c = cards.get(i);
            if (!"CPO".equals(c.src)) continue;
            if (b.length() > 0) b.append("  |  ");
            b.append(cardDetail(c));
        }
        return b.length() > 0 ? b.toString() : "无";
    }

    /** 把真实隧道信息写进前台服务读的 chmlfrp SharedPreferences，通知栏不再是一排 —。 */
    private void pushChmNotifyMeta(java.util.List<Card> list) {
        try {
            SharedPreferences np = getSharedPreferences("chmlfrp", MODE_PRIVATE);
            StringBuilder names = new StringBuilder(), ids = new StringBuilder(),
                    nodes = new StringBuilder(), types = new StringBuilder(),
                    conns = new StringBuilder(), states = new StringBuilder(),
                    addrs = new StringBuilder();
            String first = "";
            org.json.JSONArray metaArr = new org.json.JSONArray();
            for (int i = 0; i < list.size(); i++) {
                Card c = list.get(i);
                if (i > 0) {
                    names.append(" / "); ids.append(" / "); nodes.append(" / ");
                    types.append(" / "); conns.append(" / "); states.append(" / ");
                }
                names.append(c.name.length() > 0 ? c.name : "隧道");
                ids.append(c.id.length() > 0 ? "#" + c.id : "—");
                nodes.append(c.node.length() > 0 ? c.node : "—");
                types.append(c.type.length() > 0 ? c.type.toUpperCase() : "—");
                conns.append(c.conn.length() > 0 ? c.conn : "0");
                states.append(c.official.length() > 0 ? c.official : "未知");
                try {
                    org.json.JSONObject mo = new org.json.JSONObject();
                    mo.put("id", c.id).put("name", c.name).put("src", c.src)
                      .put("node", c.node).put("type", c.type)
                      .put("local", c.extra.split("  \u00b7")[0].trim())
                      .put("domain", c.domain).put("conns", c.conn)
                      .put("official", c.official);
                    metaArr.put(mo);
                } catch (Throwable ignored) {}
                if (c.domain.length() > 0) {
                    if (addrs.length() > 0) addrs.append(" / ");
                    addrs.append(c.domain);
                    if (first.length() == 0) first = c.domain;
                }
            }
            np.edit()
                .putBoolean("notifyFull", true)
                .putInt("notifyDensity", 2)
                .putLong("notifyFields", -1L)
                .putBoolean("notifySpeed", true)
                .putString("tunnelName", names.toString())
                .putString("tunnelId", ids.toString())
                .putString("tunnelNode", nodes.toString())
                .putString("tunnelType", types.toString())
                .putString("tunnelConn", conns.toString())
                .putString("tunnelState", states.toString())
                .putString("customEndpoint", first)
                .putString("tunnelDomain", first)
                .putString("tunnelAddrAll", addrs.toString())
                .putString("activeTunnelMeta", metaArr.toString())
                .commit();
        } catch (Throwable ignored) {}
    }
    /** Cpolar 前台服务的通知字段掩码/密度也打开真全量。 */
    private void pushCpoNotifyMeta() {
        try {
            getSharedPreferences("cpolar", MODE_PRIVATE).edit()
                .putInt("notifyDensity", 2).putLong("notifyFields", -1L)
                .putBoolean("notifySpeed", true).commit();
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
            @Override public void onClick(View x) {
                if (idx != sel) {
                    x.animate().scaleX(0.90f).scaleY(0.90f).setDuration(90)
                     .withEndAction(new Runnable() {
                         @Override public void run() {
                             x.animate().scaleX(1f).scaleY(1f).setDuration(140).start();
                         }
                     }).start();
                    showPage(idx, true);
                }
            }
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
                c.drawRoundRect(w * .18f, h * .18f, w * .47f, h * .45f, 3, 3, p);
                c.drawRoundRect(w * .53f, h * .18f, w * .82f, h * .45f, 3, 3, p);
                c.drawRoundRect(w * .18f, h * .55f, w * .47f, h * .82f, 3, 3, p);
                c.drawRoundRect(w * .53f, h * .55f, w * .82f, h * .82f, 3, 3, p);
            } else if (type == 4) {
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
        onUserLogout();
        sp.edit().remove("token").remove("oauthRefresh").remove("oauthState").remove("oauthVerifier").commit();
        getSharedPreferences("chmlfrp", MODE_PRIVATE).edit().remove("token").commit();
        getSharedPreferences("cpolar", MODE_PRIVATE).edit().remove("token").commit();
        userTitle = ""; userMail = ""; userFields.clear(); cards.clear(); nodes.clear();
        
        refreshInfo(); renderUser(); renderSecurity(); renderTunnelCards(); renderNodeCards();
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
        loginDlg = dlg;
        dlg.setOnDismissListener(new DialogInterface.OnDismissListener() {
            @Override public void onDismiss(DialogInterface d) { loginDlg = null; }
        });
    }
    /** 登录成功后（含 OAuth 浏览器回调）把「账号登录」自动关掉。 */
    private void dismissLogin() {
        try { if (loginDlg != null && loginDlg.isShowing()) loginDlg.dismiss(); }
        catch (Throwable ignored) {}
        loginDlg = null;
    }
    private void pasteTokenDialog() {
        final EditText e = new EditText(this);
        e.setHint("粘贴 Access Token"); e.setPadding(dp(14), dp(12), dp(14), dp(12));
        new AlertDialog.Builder(this).setTitle("\u7c98\u8d34\u4ee4\u724c").setView(e)
            .setPositiveButton("\u4fdd\u5b58", new DialogInterface.OnClickListener() {
                @Override public void onClick(DialogInterface d, int w) {
                    String t = e.getText().toString().trim();
                    if (t.length() < 8) { toast("\u4ee4\u724c\u592a\u77ed"); return; }
                    saveLogin(t); dismissLogin(); refreshInfo(); afterLogin(); toast("\u5df2\u4fdd\u5b58\u4ee4\u724c");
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

    /** 官方 /nodeinfo 的辅助换算：百分比 / 在线时长 / 北京时间 / 新增连接速率。 */
    private static String percentPair(org.json.JSONObject usedObj, org.json.JSONObject totalObj,
                                      String used, String total) {
        try {
            double u = Double.parseDouble(pick(usedObj, used));
            double t = Double.parseDouble(pick(totalObj, total));
            if (t <= 0) return "";
            return String.format(java.util.Locale.getDefault(), "%.1f%%", u * 100d / t);
        } catch (Throwable ignored) { return ""; }
    }
    private static String percent(org.json.JSONObject o, String used, String total) {
        try {
            double u = Double.parseDouble(pick(o, used)), t = Double.parseDouble(pick(o, total));
            if (t <= 0) return "";
            return String.format(java.util.Locale.getDefault(), "%.1f%%", u * 100d / t);
        } catch (Throwable ignored) { return ""; }
    }
    private static String uptimeText(String sec) {
        if (sec.length() == 0) return "";
        if (sec.contains("\u5929") || sec.contains("\u5c0f\u65f6") || sec.contains("h")) return sec;
        try {
            long v = (long) Double.parseDouble(sec.trim());
            if (v <= 0) return "";
            long d = v / 86400, h = (v % 86400) / 3600;
            return d > 0 ? d + " \u5929 " + h + " \u5c0f\u65f6" : h + " \u5c0f\u65f6";
        } catch (Throwable ignored) { return sec; }
    }
    private static String beijingTime(String iso) {
        if (iso.length() < 19) return "";
        try {
            String t = iso.trim().replace('T', ' ').substring(0, 19);
            java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.getDefault());
            f.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));
            java.util.Date d = f.parse(t);
            java.text.SimpleDateFormat o = new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.getDefault());
            o.setTimeZone(java.util.TimeZone.getTimeZone("GMT+08:00"));
            return o.format(d);
        } catch (Throwable ignored) { return iso; }
    }
    private static int secOfDay(String iso) {
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("(\\d{2}):(\\d{2}):(\\d{2})").matcher(iso == null ? "" : iso);
        if (!m.find()) return -1;
        try {
            return Integer.parseInt(m.group(1)) * 3600
                    + Integer.parseInt(m.group(2)) * 60 + Integer.parseInt(m.group(3));
        } catch (Throwable ignored) { return -1; }
    }
    private static String connRate(org.json.JSONObject prev, org.json.JSONObject last) {
        if (prev == null || last == null) return "";
        try {
            long a = (long) Double.parseDouble(pick(last, "active_conn", "cur_conns", "client_counts"));
            long b = (long) Double.parseDouble(pick(prev, "active_conn", "cur_conns", "client_counts"));
            int ta = secOfDay(pick(last, "timestamp")), tb = secOfDay(pick(prev, "timestamp"));
            int dt = ta - tb;
            if (dt <= 0 || dt > 600) return "";
            return String.format(java.util.Locale.getDefault(), "%.1f/s", (a - b) / (double) dt);
        } catch (Throwable ignored) { return ""; }
    }

    /** 拉取 /tunnel /userinfo /node。失败保留上次缓存，不写假值。 */
    private void pullRemote(boolean force) {
        long now = System.currentTimeMillis();
        if (!force && now - lastPull < 30000) return;
        lastPull = now;
        pullTunnels();
        pullUser();
        pullNodes();
        pullDailyFlow();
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
    /** /userinfo 的 regtime 是 ISO UTC，转成北京时间并精确到毫秒。 */
    private static String regtimeShort(String s) {
        if (s.length() == 0) return "";
        try {
            String t = s.trim().replace('T', ' ');
            String ms = "000";
            int dot = t.indexOf('.');
            if (dot > 0) {
                ms = t.substring(dot + 1).replaceAll("[^0-9]", "");
                if (ms.length() > 3) ms = ms.substring(0, 3);
                while (ms.length() < 3) ms = ms + "0";
                t = t.substring(0, dot);
            }
            if (t.endsWith("Z")) t = t.substring(0, t.length() - 1).trim();
            java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.getDefault());
            f.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));
            java.util.Date d = f.parse(t);
            java.text.SimpleDateFormat o = new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.getDefault());
            o.setTimeZone(java.util.TimeZone.getTimeZone("GMT+08:00"));
            return o.format(d) + "." + ms;
        } catch (Throwable e) {
            String t = s.trim().replace('T', ' ').replace("Z", "").trim();
            return t;
        }
    }
    /** 官方 9999-09-09 表示永久会员，直接写「永久」不浪费一行长时间。 */
    private static String expiry(String s) {
        if (s.length() == 0) return "";
        if (s.contains("9999")) return "\u6c38\u4e45";
        if (s.contains("T") || s.endsWith("Z")) {
            String q = regtimeShort(s);
            return q.length() > 10 ? q.substring(0, 10) : q;
        }
        return s;
    }
    /** 按值长度分短/长：短值 3 列，长值下移独占或与短值 2 列。 */
    private static boolean shortVal(String v) {
        return v.length() <= 8;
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
            c.raw = t.raw;
            // 官方 v2 /tunnel 里外网端口/连接域名叫 dorp，旧解析器没列这个键
            if (c.domain.length() == 0 && t.raw != null)
                c.domain = t.raw.optString("dorp", "");
            if (t.localPort.length() > 0)
                c.extra = (t.localIp.length() > 0 ? t.localIp : "127.0.0.1") + ":" + t.localPort
                        + (t.conn.length() > 0 ? "  \u00b7  \u8fde\u63a5 " + t.conn : "");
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
        putIf(f, "\u4f1a\u5458\u5230\u671f", expiry(pick(d, "term", "expire", "expiretime", "vip_expire")));
        // 官方面板口径：tunnnelCount = 当前已创建，tunnel = 允许上限（免费 4）
        String cur = pick(d, "tunnnelCount", "tunnelCount", "tunnel_count");
        String lim = pick(d, "tunnel", "tunnel_limit", "max_tunnel");
        if (cur.length() == 0) cur = String.valueOf(chmCards().size());
        try {
            if (lim.length() > 0 && Integer.parseInt(cur) > Integer.parseInt(lim)) {
                String x = cur; cur = lim; lim = x;
            }
        } catch (Throwable ignored) {}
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
            n.area = pick(o, "area");
            n.group = pick(o, "nodegroup", "group");
            n.china = pick(o, "china");
            n.web = pick(o, "web");
            n.udp = pick(o, "udp");
            n.fangyu = pick(o, "fangyu");
            n.notes = pick(o, "notes");
            n.state = officialState(pick(o, "state", "status", "online"));
            StringBuilder pr = new StringBuilder("TCP");
            if (truthy(n.web)) pr.append(" / HTTP\u00b7HTTPS");
            if (truthy(n.udp)) pr.append(" / UDP");
            n.proto = pr.toString();
            // 先吃落盘的真实缓存，再沿用本次会话里 /nodeinfo 采到的详情，刷新不清空
            applyNodeCache(n, nodeCacheAll().optJSONObject(n.name));
            for (int k = 0; k < nodes.size(); k++) {
                NodeCard prevNode = nodes.get(k);
                if (!"CHM".equals(prevNode.src) || !prevNode.name.equals(n.name)) continue;
                n.state = prevNode.state.length() > 0 ? prevNode.state : n.state;
                n.load = prevNode.load; n.load1 = prevNode.load1; n.load5 = prevNode.load5; n.load15 = prevNode.load15;
                n.bwPct = prevNode.bwPct; n.cpuPct = prevNode.cpuPct; n.memPct = prevNode.memPct; n.ioPct = prevNode.ioPct;
                n.connRate = prevNode.connRate; n.ctrlTime = prevNode.ctrlTime; n.ver = prevNode.ver; n.cores = prevNode.cores;
                n.ip = prevNode.ip; n.trafficOut = prevNode.trafficOut; n.uptime = prevNode.uptime;
                n.connCount = prevNode.connCount; n.tunnelCount = prevNode.tunnelCount;
                n.nodeIn = prevNode.nodeIn; n.nodeOut = prevNode.nodeOut; n.collectState = prevNode.collectState;
                break;
            }
            String nu = pick(o, "uptime", "runtime", "run_time", "uptime_str");
            if (n.uptime.length() == 0 && nu.length() > 0) n.uptime = uptimeText(nu);
            if (n.collectState.length() == 0) n.collectState = "\u91c7\u96c6\u8d85\u65f6";
            if (n.name.length() > 0 || n.id.length() > 0) fresh.add(n);
        }
        if (!fresh.isEmpty()) {
            java.util.ArrayList<NodeCard> old = new java.util.ArrayList<NodeCard>();
            for (int i = 0; i < nodes.size(); i++) if (!"CHM".equals(nodes.get(i).src)) old.add(nodes.get(i));
            nodes.clear(); nodes.addAll(fresh); nodes.addAll(old);
            sp.edit().putString("node_raw", body).commit();
            runOnUiThread(new Runnable() { @Override public void run() { aggregateNodeStats(); renderNodeCards(); } });
        }
    }

    private static boolean truthy(String s) {
        String q = s.toLowerCase();
        return q.equals("yes") || q.equals("true") || q.equals("1");
    }



    /** 本机进程状态只从 Service 的静态状态取，且只标到「当前配置真正加载」的隧道。 */
    private boolean syncLocalStates() {
        boolean changed = false;
        String chm = "", cpo = "";
        boolean chmBusy = false, chmFailed = false;
        String chmErr = "";
        try {
            chm = FrpService.stateLabel();
            chmBusy = FrpService.isBusy();
            chmFailed = FrpService.isFailed();
            chmErr = FrpService.lastError();
        } catch (Throwable ignored) {}
        boolean cpoBusy = false, cpoFailed = false;
        String cpoErr = "";
        boolean chmRun = chm.contains("运行中") && !chm.contains("未运行");
        boolean cpoRun = cpo.contains("运行中") && !cpo.contains("未运行");
        java.util.HashSet<String> loaded = chmLoadedNames();
        java.util.LinkedHashSet<String> wanted = activeNames();
        for (int i = 0; i < cards.size(); i++) {
            Card c = cards.get(i);
            boolean run;
            String label;
            if ("CHM".equals(c.src)) {
                boolean want = wanted.contains(c.name);
                run = chmRun && loaded.contains(c.name);
                if (run) label = "本机运行中";
                else if (chmBusy && want) { run = true; label = "本机连接中 · " + shortPhase(chm); }
                else if (chmFailed && want) label = "本机启动失败 · " + shortErr(chmErr);
                else label = chmRun ? "本机未加载" : "";
            } else {
                run = cpoRun || cpoBusy;
                if (cpoFailed) label = "本机启动失败 · " + shortErr(cpoErr);
                else if (cpoRun) label = "本机运行中";
                else if (cpoBusy) { run = true; label = "本机连接中 · " + shortPhase(cpo); }
                else label = "";
            }            boolean nr = (run != c.running) || !label.equals(c.local);
            c.running = run; c.local = label;
            changed |= nr;
        }
        return changed;
    }


    /** 主配置 + 全部 multi_*.conf 的 [段名] = 服务真正加载的隧道集合。 */
    private java.util.HashSet<String> chmLoadedNames() {
        java.util.HashSet<String> out = new java.util.HashSet<String>();
        try {
            java.util.ArrayList<String> texts = new java.util.ArrayList<String>();
            texts.add(Config.readCurrent(MainActivity.this));
            java.io.File[] fs = getFilesDir().listFiles();
            if (fs != null) for (int i = 0; i < fs.length; i++) {
                String nm = fs[i].getName();
                if (nm.startsWith("multi_") && nm.endsWith(".conf"))
                    texts.add(readSmallFile(fs[i]));
            }
            for (int k = 0; k < texts.size(); k++) {
                java.util.regex.Matcher m = java.util.regex.Pattern
                        .compile("(?m)^\\s*\\[([^\\]]+)\\]").matcher(texts.get(k));
                while (m.find()) {
                    String n = m.group(1).trim();
                    if (n.length() > 0 && !"common".equalsIgnoreCase(n)
                            && !n.toLowerCase().startsWith("plugin")) out.add(n);
                }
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
        rememberLogin(t, "paste");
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
        officialSyncAt = nowHms();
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
                        maybeRenewOn401(e);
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

    private void startFor(String src, Card c) { startChm(c); }
    private void stopFor(String src, Card c) { stopChm(c); }

    /** 第十四步：多隧道。本机维护「已启动集合」，按节点分组拉官方配置；
     *  同节点用 tunnel_names=A,B 合成一份，不同节点各一份配置由服务并行多进程加载。 */
    private java.util.LinkedHashSet<String> activeNames() {
        java.util.LinkedHashSet<String> out = new java.util.LinkedHashSet<String>();
        try {
            org.json.JSONArray a = new org.json.JSONArray(sp.getString("chmActiveTunnels", "[]"));
            for (int i = 0; i < a.length(); i++) {
                String n = a.optString(i, "");
                if (n.length() > 0) out.add(n);
            }
        } catch (Throwable ignored) {}
        return out;
    }
    private void saveActiveNames(java.util.LinkedHashSet<String> set) {
        org.json.JSONArray a = new org.json.JSONArray();
        for (String n : set) a.put(n);
        sp.edit().putString("chmActiveTunnels", a.toString()).commit();
    }
    private java.util.List<Card> activeCards(java.util.LinkedHashSet<String> set) {
        java.util.ArrayList<Card> out = new java.util.ArrayList<Card>();
        for (String n : set)
            for (int i = 0; i < cards.size(); i++)
                if ("CHM".equals(cards.get(i).src) && cards.get(i).name.equals(n)) {
                    out.add(cards.get(i)); break;
                }
        return out;
    }

    private void startChm(final Card c) {
        final String t = token();
        if (t.length() == 0) { toast("请先登录"); showPage(4, true); return; }
        java.util.LinkedHashSet<String> set = activeNames();
        if (set.contains(c.name) && c.running) { toast("隧道 " + c.title() + " 已在运行中"); return; }
        set.add(c.name);
        saveActiveNames(set);
        rebuildChm(set, c);
    }
    private void stopChm(final Card c) {
        java.util.LinkedHashSet<String> set = activeNames();
        set.remove(c.name);
        saveActiveNames(set);
        if (set.isEmpty()) { stopChmAll(); return; }
        rebuildChm(set, null);
    }

    private void rebuildChm(final java.util.LinkedHashSet<String> set, final Card focus) {
        final String t = token();
        final java.util.List<Card> list = activeCards(set);
        if (list.isEmpty()) { toast("官方隧道列表为空，请先刷新"); return; }
        darkToast("正在从官方拉取 " + list.size() + " 条隧道的配置…");
        logEx("配置", "I", "开始拉取官方配置 · " + list.size() + " 条隧道 · " + tunnelNamesLine(list));
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    java.util.LinkedHashMap<String, java.util.List<Card>> groups =
                            new java.util.LinkedHashMap<String, java.util.List<Card>>();
                    for (int i = 0; i < list.size(); i++) {
                        Card c = list.get(i);
                        String nd = c.node.length() > 0 ? c.node : "未知节点";
                        java.util.List<Card> g = groups.get(nd);
                        if (g == null) { g = new java.util.ArrayList<Card>(); groups.put(nd, g); }
                        g.add(c);
                    }
                    final java.util.ArrayList<String> paths = new java.util.ArrayList<String>();
                    int gi = 0;
                    for (java.util.Map.Entry<String, java.util.List<Card>> e : groups.entrySet()) {
                        String node = e.getKey();
                        java.util.List<Card> g = e.getValue();
                        StringBuilder names = new StringBuilder();
                        for (int q = 0; q < g.size(); q++) {
                            if (q > 0) names.append(',');
                            names.append(g.get(q).name);
                        }
                        String body = Net.request(Net.configUrl(node, names.toString()), t, null);
                        String text = extractConfig(body);
                        if (text.length() < 10)
                            throw new IllegalStateException("节点 " + node + " 未返回配置内容");
                        if (gi == 0) {
                            Config.write(MainActivity.this, "default", text);
                        } else {
                            java.io.File f = new java.io.File(getFilesDir(), "multi_" + gi + ".conf");
                            java.io.FileOutputStream fos = new java.io.FileOutputStream(f);
                            fos.write(text.getBytes("UTF-8")); fos.close();
                            paths.add(f.getAbsolutePath());
                        }
                        gi++;
                    }
                    java.io.File[] fs = getFilesDir().listFiles();
                    if (fs != null) for (int q = 0; q < fs.length; q++) {
                        String nm = fs[q].getName();
                        if (nm.startsWith("multi_") && nm.endsWith(".conf")
                                && !paths.contains(fs[q].getAbsolutePath())) fs[q].delete();
                    }
                    final StringBuilder joined = new StringBuilder();
                    for (int q = 0; q < paths.size(); q++) {
                        if (q > 0) joined.append('\n');
                        joined.append(paths.get(q));
                    }
                    sp.edit().putString("chmExtraConfigs", joined.toString()).commit();
                    final int groupN = groups.size();
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            pushChmNotifyMeta(list);
                            logEx("配置", "I", "官方配置已就绪 · 节点组 " + groupN
                                    + " · 主配置 1 份 · 附加 " + paths.size() + " 份 · 共 " + list.size() + " 条隧道 · "
                                    + tunnelNamesLine(list));
                            doStartChm(tunnelNamesLine(list));
                        }
                    });
                } catch (final Throwable e) {
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            saveActiveNames(new java.util.LinkedHashSet<String>());
                            try {
                                startService(new Intent(MainActivity.this, FrpService.class)
                                        .setAction(FrpService.ACTION_STOP));
                            } catch (Throwable ignored) {}
                            logEx("配置", "E", "拉取失败：" + e.getMessage()
                                    + " · 已复位本机启动状态并停止残留守护进程");
                            TextView tv = new TextView(MainActivity.this);
                            tv.setText("官方返回：" + e.getMessage()
                                    + "\n\n已复位本机启动状态、停止残留守护进程，可直接重试；"
                                    + "若持续失败请到日志页看内核输出，或去官方面板确认隧道是否被限制。");
                            tv.setTextSize(13); tv.setTextColor(TEXT);
                            tv.setPadding(dp(4), dp(4), dp(4), dp(4));
                            final AlertDialog[] holder = new AlertDialog[1];
                            View ok = btn("知道了", true, null);
                            ok.setOnClickListener(new View.OnClickListener() {
                                @Override public void onClick(View v) {
                                    try { if (holder[0] != null) holder[0].dismiss(); } catch (Throwable ignored) {}
                                }
                            });
                            holder[0] = cardDialog("启动失败 · 无法拉取官方配置",
                                    "已复位本机状态 · 隧道 " + list.size() + " 条",
                                    tv, new View[]{ok});
                            renderTunnelCards();
                        }
                    });
                }
            }
        }, "multi-config").start();
    }
    private String tunnelNamesLine(java.util.List<Card> list) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < list.size(); i++) {
            if (i > 0) b.append(" / ");
            Card c = list.get(i);
            b.append(c.title()).append("[").append(c.node.length() > 0 ? c.node : "?").append("]");
        }
        return b.toString();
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
            // 第十六步：单隧道优先官方客户端同款 -u <令牌> -p <隧道ID>，
            // 让 frps 把隧道登记到官方面板；内核不支持时服务自动回落 config 模式。
            java.util.List<Card> act = activeCards(activeNames());
            String mode = "config", ut = "", pid = "";
            if (sp.getBoolean("setOfficialMode", false) && act.size() == 1
                    && act.get(0).id.length() > 0) {
                mode = "official"; ut = token(); pid = act.get(0).id;
            }
            String extras = sp.getString("chmExtraConfigs", "");
            Intent sv = new Intent(this, net.lyu323.chmlfrp.FrpService.class)
                .setAction(net.lyu323.chmlfrp.FrpService.ACTION_START)
                .putExtra(net.lyu323.chmlfrp.FrpService.EXTRA_MODE, mode)
                .putExtra(net.lyu323.chmlfrp.FrpService.EXTRA_UTOKEN, ut)
                .putExtra(net.lyu323.chmlfrp.FrpService.EXTRA_PID, pid)
                .putExtra(net.lyu323.chmlfrp.FrpService.EXTRA_FORCE_RESTART, true)
                .putExtra("extraConfigs", extras);
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(sv); else startService(sv);
            darkToast("已请求启动 " + want);
            logEx("隧道", "I", "启动请求 · " + want
                    + " · 模式 " + ("official".equals(mode)
                        ? "官方参数 -u/-p (隧道ID " + pid + ")" : "配置文件 -c")
                    + " · 附加配置 " + (extras.length() > 0 ? "有" : "无")
                    + " · " + activeDetailLine());
            // 启动后多次回查官方在线状态，抓到服务端由离线转在线的瞬间
            final int[] delays = {3000, 8000, 16000, 30000};
            for (int q = 0; q < delays.length; q++) {
                final int seq = q + 1;
                h.postDelayed(new Runnable() { @Override public void run() {
                    if (!alive || !sp.getBoolean("setAutoSyncOfficial", true)) return;
                    try {
                        pullTunnels();
                        logEx("状态", "I", "启动后第 " + seq
                                + " 次回查官方在线状态 · 同步于 " + officialSyncAt);
                    } catch (Throwable ignored) {}
                } }, delays[q]);
            }
            h.postDelayed(new Runnable() {
                @Override public void run() { syncLocalStates(); renderTunnelCards(); }
            }, 1500);
        } catch (Throwable t) { toast("启动失败：" + t.getMessage()); }
    }
    /** 全部停止：停服务 + 清已启动集合 + 删附加配置 + 通知元数据复位。 */
    private void stopChmAll() {
        clearNotifyMeta();
        try {
            startService(new Intent(this, FrpService.class).setAction(FrpService.ACTION_STOP));
            darkToast("ChmlFrp 已停止");
            logEx("隧道", "I", "已请求停止全部 ChmlFrp 隧道 · " + activeDetailLine());
        } catch (Throwable t) { toast("停止失败：" + t.getMessage()); }
        clearActiveChm();
        pushChmNotifyMeta(new java.util.ArrayList<Card>());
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
                            long exp = 0;
                            try {
                                long ei = o.optLong("expires_in", 0);
                                if (ei > 0) exp = System.currentTimeMillis() + ei * 1000L;
                            } catch (Throwable ignored) {}
                            if (exp <= 0) exp = System.currentTimeMillis() + 3600000L;
                            getSharedPreferences("chmlfrp", MODE_PRIVATE).edit().putString("token", at).commit();
                            sp.edit().putString("token", at).putString("oauthRefresh", rt)
                                .putLong("oauthExpiresAt", exp).putString("loginSource", "oauth")
                                .putBoolean("vaultClearedByUser", false)
                                .remove("oauthState").remove("oauthVerifier").commit();
                            CredVault.save(MainActivity.this, at, rt, cpoToken(), "oauth", exp);
                            CredVault.note(MainActivity.this, "OAuth 登录成功 · 已写入保险箱");
                            dismissLogin(); refreshInfo(); afterLogin();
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
