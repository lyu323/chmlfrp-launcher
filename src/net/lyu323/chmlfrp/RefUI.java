package net.lyu323.chmlfrp;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.SpannableString;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * v6.0.0：对齐参考图的系统原生五页界面。
 * 纯代码绘制，不依赖任何 XML 布局、不引用任何特效/主题/皮肤类。
 * 五个页面：隧道管理 / 节点监控 / 运行日志 / 用户中心 / 设置。
 */
public final class RefUI {

    // ===== v6.5 色板：收敛饱和度、去掉渐变感；可在构造时按主题/强调色重算 =====
    static int BG      = 0xFFF4F6F9;
    static int CARD    = 0xFFFFFFFF;
    static int TEXT     = 0xFF1C222C;
    static int SUB      = 0xFF78828F;
    static int BLUE     = 0xFF3568D4;   // 默认强调色（更克制的蓝）
    static int BLUE_DK  = 0xFF2A55B4;
    static int SOFT     = 0xFFF3F7FE;   // 用户卡底：近白，不再整块艳蓝
    static int SOFT_SEL = 0xFFDCE7FB;   // 选中胶囊 / 启动按钮
    static int SOFT2    = 0xFFEEF3FC;   // 徽章 / 浅条
    static int GREY     = 0xFFF2F4F8;
    static int LINE     = 0xFFE9EDF2;
    static int GREEN    = 0xFF8FCBA9;
    static int SW_OFF   = 0xFFDCE1E8;

    static final int[] ACCENTS = {
        0xFF3568D4, 0xFF2E9E6B, 0xFF1E97A6, 0xFF4A5FCB,
        0xFF7A55D0, 0xFFD2832C, 0xFFCC4A5A, 0xFFBE4488
    };

    private static int mixWhite(int c, float wr) {
        int r = (int) (((c >> 16) & 255) * (1 - wr) + 255 * wr);
        int g = (int) (((c >> 8) & 255) * (1 - wr) + 255 * wr);
        int b = (int) ((c & 255) * (1 - wr) + 255 * wr);
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }
    private static int darken(int c, float f) {
        int r = (int) (((c >> 16) & 255) * f);
        int g = (int) (((c >> 8) & 255) * f);
        int b = (int) ((c & 255) * f);
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    /** 主题模式 0=跟随系统 1=浅色 2=深色；强调色 0..7。设置页改动后立即重画。 */
    static void applyTheme(Activity a) {
        // v6.6：外观统一由 Skin 管理（8 套预设 + 自定义色 + 背景图）
        Skin.apply(a);
    }

    static int dp(Context c, float v) {
        return (int) (v * c.getResources().getDisplayMetrics().density + 0.5f);
    }

    // ===== 数据模型（Activity 填好，UI 只负责画） =====
    public static final class Tunnel {
        public String id = "", name = "", type = "HTTP", node = "", domain = "", status = "离线";
        public String engine = "";   // 统一壳用来区分 ChmlFrp / Cpolar
        public boolean running = false;
    }
    public static final class Node {
        public String id = "", name = "", status = "在线", proto = "";
        public String uptime = "", traffic = "";
        public int tunnels = 0, conns = 0, load = 0;
    }
    public static final class LogItem {
        public String title = "", time = "", tag = "INFO", body = "";
    }
    public static final class Account {
        public String name = "", mail = "", uid = "", real = "", group = "";
        public String tunnel = "", left = "", bandwidth = "", reg = "";
        public boolean signed = false;
        // v6.2.0：只展示官方 /userinfo 真实返回的字段，没有数据源的不编
        public boolean loggedIn = false;
        public String signText = "登录";
        /** v6.5：登录/刷新/签到状态摘要（单行），不再混进「用户组」字段。 */
        public String status = "";
        /** v6.6：官方 /userinfo、/tunnel、/node 的真实详情文本。 */
        public String officialDetail = "", tunnelDetail = "", nodeDetail = "", cpoDetail = "";
        public String points = "", conns = "", up = "", down = "";
    }
    public static final class Data {
        public final List<Tunnel> tunnels = new ArrayList<Tunnel>();
        public final List<Node> nodes = new ArrayList<Node>();
        public final List<LogItem> logs = new ArrayList<LogItem>();
        public final Account account = new Account();
        public boolean[] sw = new boolean[]{true, false, false, false, false};
        public boolean autoUpdate = false;
        public boolean brief = true;
        public boolean onlyOnline = false, notOverload = false;
        public int onlineNodes = 0, totalNodes = 0, onlineTunnels = 0, accountCount = 0;
        public String inTraffic = "0 B", outTraffic = "0 B";
        public long[] daily = new long[7];
        public String[] dates = new String[7];
        public String kernel = "已安装 (内置核心)";
        public String engine = "";
    }

    /** UI 上的动作全部回调给 Activity，RefUI 不碰业务逻辑。 */
    public interface Actions {
        void onStart(int idx);
        void onMore(int idx);
        void onRefresh();
        void onSwitch(int which, boolean on);
        void onSign();
        void onAdd();
        void onScan();
        void onShield();
        void onCopyLog();
        void onBrief(boolean brief);
        void onFilter(boolean onlyOnline, boolean notOverload);
        void onBattery();
        void onSearch(String q, int page);
        /** 业务层提供菜单项；返回 null / 空数组则不弹。 */
        String[] menuFor(int page, int index);
        void onMenu(int page, int index, int item);
        void onNodeSelect(int index);
        void onLogTools();
        /** v6.5：从设置/用户中心的分组入口直接打开历史功能（FeatureHub id）。 */
        void onFeature(int id);
    }

    /** 统一白卡弹窗回调，避免再出现系统默认方块弹窗。 */
    public interface InputCb { void onText(String s); }
    public interface PickCb { void onIndex(int i); }
    public interface CheckCb { void onDone(boolean[] picked); }

    private final Activity a;
    private final Data d;
    private final Actions act;
    private final LinearLayout root;
    private final TextView title;
    private final LinearLayout topActions;
    private final FrameLayout pagesHost;
    private final ScrollView[] scrolls = new ScrollView[5];
    private final LinearLayout[] bodies = new LinearLayout[5];
    private final LinearLayout[] tabs = new LinearLayout[5];
    private final IconView[] tabIcons = new IconView[5];
    private final TextView[] tabLabels = new TextView[5];
    private final String[] queries = new String[5];
    private final boolean[] focusing = new boolean[5];
    private boolean suppress = false;
    private int page = 0;

    private static final String[] TITLES = {"隧道管理", "节点监控", "运行日志", "用户中心", "设置"};
    private static final String[] LABELS = {"隧道", "节点", "日志", "我的", "设置"};

    public RefUI(Activity activity, Data data, Actions actions) {
        a = activity; d = data; act = actions;
        applyTheme(a);
        a.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(BG));

        root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        Skin.applyBg(a, root);

        // ---- 顶栏：让开状态栏 / 灵动岛，避免标题与右上角图标被压住 ----
        LinearLayout top = new LinearLayout(a);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        int sb = 0;
        try {
            int rid = a.getResources().getIdentifier("status_bar_height", "dimen", "android");
            if (rid > 0) sb = a.getResources().getDimensionPixelSize(rid);
        } catch (Throwable ignored) {}
        top.setPadding(dp(a, 20), dp(a, 14) + sb, dp(a, 16), dp(a, 10));
        title = tv(TITLES[0], 25, TEXT, true);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        top.addView(title, tlp);
        topActions = new LinearLayout(a);
        topActions.setOrientation(LinearLayout.HORIZONTAL);
        topActions.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(topActions);
        root.addView(top);

        // ---- 五个页面 ----
        pagesHost = new FrameLayout(a);
        for (int i = 0; i < 5; i++) {
            ScrollView s = new ScrollView(a);
            s.setFillViewport(true);
            s.setVerticalScrollBarEnabled(false);
            s.setHorizontalScrollBarEnabled(false);
            LinearLayout b = new LinearLayout(a);
            b.setOrientation(LinearLayout.VERTICAL);
            b.setPadding(dp(a, 16), dp(a, 6), dp(a, 16), dp(a, 150));
            s.addView(b, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            pagesHost.addView(s, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));
            scrolls[i] = s; bodies[i] = b;
        }
        root.addView(pagesHost, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // ---- 底部胶囊 Dock ----
        root.addView(buildDock());

        switchTo(0);
    }

    public View root() { return root; }

    public int page() { return page; }

    public void switchTo(int p) {
        page = p;
        title.setText(TITLES[p]);
        buildTopActions();
        for (int i = 0; i < 5; i++) {
            scrolls[i].setVisibility(i == p ? View.VISIBLE : View.GONE);
            boolean on = i == p;
            tabs[i].setBackground(on ? round(SOFT, 16) : null);
            tabIcons[i].setColor(on ? BLUE : 0xFF4B515B);
            tabLabels[i].setTextColor(on ? BLUE : 0xFF4B515B);
            tabLabels[i].setTypeface(null, on ? Typeface.BOLD : Typeface.NORMAL);
        }
        refresh();
    }

    /** 数据变化后重画当前页（切换页也会调）。 */
    public void refresh() {
        LinearLayout b = bodies[page];
        b.removeAllViews();
        switch (page) {
            case 0: buildTunnels(b); break;
            case 1: buildNodes(b); break;
            case 2: buildLogs(b); break;
            case 3: buildAccount(b); break;
            default: buildSettings(b); break;
        }
        restoreSearch(b);
        scrolls[page].scrollTo(0, 0);
    }

    /** 重画后把搜索词和焦点还回去，避免打字时键盘收起、文字被清空。 */
    private void restoreSearch(LinearLayout b) {
        String q = queries[page];
        if (q == null || q.length() == 0) return;
        EditText e = findEdit(b);
        if (e == null) return;
        suppress = true;
        e.setText(q);
        e.setSelection(q.length());
        suppress = false;
        if (focusing[page]) e.requestFocus();
    }

    private EditText findEdit(View v) {
        if (v instanceof EditText) return (EditText) v;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                EditText r = findEdit(g.getChildAt(i));
                if (r != null) return r;
            }
        }
        return null;
    }

    // =================================================================
    // 顶栏动作
    // =================================================================
    private void buildTopActions() {
        topActions.removeAllViews();
        if (page == 0) {
            addAct(6, new View.OnClickListener() { public void onClick(View v) { act.onAdd(); } });      // ＋
            addAct(7, new View.OnClickListener() { public void onClick(View v) { act.onScan(); } });     // 扫码框
            // v6.9：盾牌（功能中心）已整体移除，只保留基础功能
        } else if (page == 2) {
            addAct(9, new View.OnClickListener() { public void onClick(View v) { act.onLogTools(); } });  // 日志工具
            addAct(10, new View.OnClickListener() { public void onClick(View v) { act.onCopyLog(); } });  // 复制
        }
        if (page != 4) {
            addAct(11, new View.OnClickListener() { public void onClick(View v) { act.onRefresh(); } });  // 刷新
        }
    }

    private void addAct(int kind, View.OnClickListener l) {
        IconView iv = new IconView(a, kind);
        iv.setColor(TEXT);
        LinearLayout box = new LinearLayout(a);
        box.setGravity(Gravity.CENTER);
        box.setMinimumWidth(dp(a, 40));
        box.setPadding(dp(a, 6), dp(a, 2), dp(a, 6), dp(a, 2));
        box.addView(iv, new LinearLayout.LayoutParams(dp(a, 23), dp(a, 23)));
        box.setOnClickListener(l);
        topActions.addView(box);
    }

    // =================================================================
    // 页 0：隧道管理
    // =================================================================
    private void buildTunnels(LinearLayout b) {
        b.addView(searchBox("搜索隧道名称、域名或 ID...", 0), lp(0, 16));
        if (d.tunnels.isEmpty()) {
            b.addView(emptyCard("暂无隧道", "登录后刷新，或点 ＋ 新建一条配置",
                    "去登录 / 刷新", new View.OnClickListener() {
                        public void onClick(View v) { act.onMenu(0, -1, 1000); }
                    }), lp(0, 12));
            return;
        }
        for (int i = 0; i < d.tunnels.size(); i++) {
            b.addView(tunnelCard(d.tunnels.get(i), i), lp(0, 12));
        }
    }

    private View tunnelCard(final Tunnel t, final int idx) {
        LinearLayout c = card();
        c.setPadding(dp(a, 16), dp(a, 16), dp(a, 16), dp(a, 14));

        LinearLayout head = new LinearLayout(a);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        // 左侧灰方块 + 线性地球
        LinearLayout globeBox = new LinearLayout(a);
        globeBox.setGravity(Gravity.CENTER);
        globeBox.setBackground(round(GREY, 12));
        IconView globe = new IconView(a, 12);
        globe.setColor(0xFF5B6472);
        globeBox.addView(globe, new LinearLayout.LayoutParams(dp(a, 26), dp(a, 26)));
        head.addView(globeBox, new LinearLayout.LayoutParams(dp(a, 48), dp(a, 48)));

        LinearLayout tx = new LinearLayout(a);
        tx.setOrientation(LinearLayout.VERTICAL);
        tx.setPadding(dp(a, 14), 0, 0, 0);
        TextView id = tv("#" + t.id + "  " + t.name, 17, TEXT, true);
        // 编号用蓝色（Spannable）
        SpannableString ss = new SpannableString("#" + t.id + "  " + t.name);
        ss.setSpan(new android.text.style.ForegroundColorSpan(BLUE), 0,
                ("#" + t.id).length(), SpannableString.SPAN_EXCLUSIVE_EXCLUSIVE);
        id.setText(ss);
        tx.addView(id);
        // v6.10：官方在线/离线 与 本机进程状态分开，不再让「在线」冒充「运行中」
        TextView sub = tv(t.type + " · " + t.status
                + (t.running ? " · 本机运行中" : " · 本机未启动"), 15, BLUE, false);
        sub.setPadding(0, dp(a, 3), 0, 0);
        tx.addView(sub);
        head.addView(tx, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        c.addView(head);

        TextView node = tv("节点：" + (t.node.length() > 0 ? t.node : "—"), 16, TEXT, false);
        node.setPadding(0, dp(a, 16), 0, 0);
        c.addView(node);

        final TextView link = tv(t.domain.length() > 0
                        ? "⧉  " + t.domain : "⧉  连接地址：—（点此刷新或拉取配置）",
                15, t.domain.length() > 0 ? 0xFF3A4A66 : 0xFF8A93A0, false);
        if (t.domain.length() > 0)
            link.setPaintFlags(link.getPaintFlags() | Paint.UNDERLINE_TEXT_FLAG);
        link.setPadding(0, dp(a, 8), 0, 0);
        link.setSingleLine(true);
        link.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        link.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { act.onMenu(0, idx, -2); }
        });
        c.addView(link);

        // 底部：启动/停止按钮 + 三点（业务菜单）
        LinearLayout bottom = new LinearLayout(a);
        bottom.setOrientation(LinearLayout.HORIZONTAL);
        bottom.setGravity(Gravity.CENTER_VERTICAL);
        bottom.setPadding(0, dp(a, 16), 0, 0);
        TextView go = tv((t.running ? "■" : "▶") + "   " + (t.running ? "停止" : "启动"),
                17, 0xFF2559C9, true);
        go.setBackground(round(SOFT_SEL, 12));
        go.setPadding(dp(a, 22), dp(a, 11), dp(a, 22), dp(a, 11));
        go.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { act.onStart(idx); }
        });
        press(go);
        bottom.addView(go);
        View fill = new View(a);
        bottom.addView(fill, new LinearLayout.LayoutParams(0, 1, 1f));
        TextView more = tv("⋮", 22, 0xFF4B515B, false);
        more.setPadding(dp(a, 16), dp(a, 6), dp(a, 4), dp(a, 6));
        more.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { showMenu(0, idx); }
        });
        bottom.addView(more);
        c.addView(bottom);
        return c;
    }

    /** ⋮ / 节点卡 / 日志工具：菜单项由业务层提供；弹窗改成框架同款圆角白卡。 */
    /** 通用白卡弹窗容器：圆角、纯白、无系统标题栏。 */
    private AlertDialogHolder card(String title) {
        final android.app.AlertDialog dlg =
                new android.app.AlertDialog.Builder(a).create();
        // v6.8：外层白卡 = 固定标题 + 独立滚动内容 + 固定底部按钮。
        // 旧版标题和「取消」都在 ScrollView 里，长列表一滚就找不到头尾。
        LinearLayout outer = new LinearLayout(a);
        outer.setOrientation(LinearLayout.VERTICAL);
        outer.setBackground(cardBg());
        outer.setPadding(dp(a, 18), dp(a, 16), dp(a, 18), dp(a, 10));
        if (title != null && title.length() > 0) {
            TextView h = tv(title, 16, TEXT, true);
            h.setPadding(0, 0, 0, dp(a, 9));
            outer.addView(h);
            View ln = new View(a);
            ln.setBackgroundColor(LINE);
            outer.addView(ln, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(a, 1))));
        }
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        ScrollView sc = new ScrollView(a);
        sc.setVerticalScrollBarEnabled(false);
        sc.addView(box);
        outer.addView(sc, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        LinearLayout footBox = new LinearLayout(a);
        footBox.setOrientation(LinearLayout.VERTICAL);
        outer.addView(footBox);
        dlg.setView(outer, 0, 0, 0, 0);
        if (dlg.getWindow() != null) {
            dlg.getWindow().setBackgroundDrawable(
                    new android.graphics.drawable.ColorDrawable(0x00000000));
            dlg.getWindow().setDimAmount(0.18f);
        }
        dlg.setOnShowListener(new android.content.DialogInterface.OnShowListener() {
            public void onShow(android.content.DialogInterface di) {
                final android.view.Window w = dlg.getWindow();
                if (w == null) return;
                final int sw = a.getResources().getDisplayMetrics().widthPixels;
                final int sh = a.getResources().getDisplayMetrics().heightPixels;
                w.setLayout((int) (sw * 0.90f),
                        android.view.ViewGroup.LayoutParams.WRAP_CONTENT);
                // 超过 78% 屏高就钉死高度，让 ScrollView 真正接管滚动
                outer.post(new Runnable() {
                    public void run() {
                        int max = (int) (sh * 0.78f);
                        if (outer.getMeasuredHeight() > max)
                            w.setLayout((int) (sw * 0.90f), max);
                    }
                });
                try {
                    final android.view.View cv = w.getDecorView();
                    cv.setAlpha(0f);
                    cv.setScaleX(0.94f);
                    cv.setScaleY(0.94f);
                    cv.animate().alpha(1f).scaleX(1f).scaleY(1f)
                            .setDuration(180)
                            .setInterpolator(new android.view.animation.DecelerateInterpolator(1.6f))
                            .start();
                } catch (Throwable ignored) {}
            }
        });
        return new AlertDialogHolder(dlg, box, footBox);
    }

    private static final class AlertDialogHolder {
        final android.app.AlertDialog dlg;
        final LinearLayout box;
        final LinearLayout foot;
        AlertDialogHolder(android.app.AlertDialog d, LinearLayout b, LinearLayout f) {
            dlg = d; box = b; foot = f;
        }
    }

    private TextView cardAction(String label, View.OnClickListener l) {
        TextView t = tv(label, 14, BLUE_DK, true);
        t.setGravity(Gravity.RIGHT);
        t.setPadding(dp(a, 18), dp(a, 14), dp(a, 4), dp(a, 8));
        t.setOnClickListener(l);
        return t;
    }

    private void addFoot(AlertDialogHolder h, String cancelLabel, String okLabel,
                         View.OnClickListener ok) {
        LinearLayout foot = new LinearLayout(a);
        foot.setOrientation(LinearLayout.HORIZONTAL);
        foot.setGravity(Gravity.CENTER_VERTICAL);
        TextView cancel = tv(cancelLabel, 14, SUB, false);
        cancel.setPadding(dp(a, 4), dp(a, 12), dp(a, 20), dp(a, 8));
        cancel.setTag(h.dlg);
        cancel.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { ((android.app.AlertDialog) v.getTag()).dismiss(); }
        });
        foot.addView(cancel, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView okv = cardAction(okLabel, ok);
        foot.addView(okv);
        h.foot.addView(foot);
    }

    public void showInput(final String title, String prefill, final InputCb cb) {
        final AlertDialogHolder h = card(title);
        final EditText e = new EditText(a);
        e.setText(prefill == null ? "" : prefill);
        e.setSelection(e.getText().length());
        e.setTextSize(13);
        e.setTextColor(TEXT);
        e.setHintTextColor(0xFF8A93A0);
        e.setBackground(roundStroke(GREY, LINE, 1, 10));
        e.setPadding(dp(a, 12), dp(a, 10), dp(a, 12), dp(a, 10));
        e.setMinLines(5);
        e.setGravity(Gravity.TOP);
        h.box.addView(e, lp(0, 4));
        addFoot(h, "取消", "保存", new View.OnClickListener() {
            public void onClick(View v) { h.dlg.dismiss(); cb.onText(e.getText().toString()); }
        });
        h.dlg.show();
    }

    public void showPick(String title, final String[] items, final PickCb cb) {
        final AlertDialogHolder h = card(title);
        for (int i = 0; i < items.length; i++) {
            final int w = i;
            TextView it = tv(items[i], 15, TEXT, false);
            it.setPadding(dp(a, 6), dp(a, 10), dp(a, 6), dp(a, 10));
            it.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { h.dlg.dismiss(); cb.onIndex(w); }
            });
            h.box.addView(it);
        }
        addFoot(h, "取消", "", new View.OnClickListener() {
            public void onClick(View v) { h.dlg.dismiss(); }
        });
        // 「确定」为空时隐藏右侧按钮
        LinearLayout foot = (LinearLayout) h.foot.getChildAt(h.foot.getChildCount() - 1);
        foot.getChildAt(1).setVisibility(View.GONE);
        h.dlg.show();
    }

    /** v6.4：带副标题的紧凑列表（模板选择、功能中心）。主 15 / 副 12，右下取消。 */
    public void showPickSub(String title, final String[] names,
                            final String[] subs, final PickCb cb) {
        final AlertDialogHolder h = card(title);
        for (int i = 0; i < names.length; i++) {
            final int w = i;
            LinearLayout row = new LinearLayout(a);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(dp(a, 6), dp(a, 9), dp(a, 6), dp(a, 9));
            row.addView(tv(names[i], 15, TEXT, true));
            if (subs != null && i < subs.length && subs[i].length() > 0) {
                TextView sub = tv(subs[i], 12, SUB, false);
                sub.setPadding(0, dp(a, 3), 0, 0);
                sub.setLineSpacing(dp(a, 1), 1f);
                row.addView(sub);
            }
            row.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { h.dlg.dismiss(); cb.onIndex(w); }
            });
            press(row);
            h.box.addView(row);
            if (i != names.length - 1) {
                View ln = new View(a);
                ln.setBackgroundColor(LINE);
                h.box.addView(ln, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(a, 1))));
            }
        }
        addFoot(h, "取消", "", new View.OnClickListener() {
            public void onClick(View v) { h.dlg.dismiss(); }
        });
        LinearLayout foot = (LinearLayout) h.foot.getChildAt(h.foot.getChildCount() - 1);
        foot.getChildAt(1).setVisibility(View.GONE);
        h.dlg.show();
    }

    /** v6.4：长报告白卡（自检 / 设备 / 文档 / 日志诊断），可滚动、可复制。 */
    public void showInfo(String title, final String text, final Runnable onCopy) {
        final AlertDialogHolder h = card(title);
        TextView m = tv(text, 13, TEXT, false);
        m.setPadding(0, 0, 0, dp(a, 8));
        m.setLineSpacing(dp(a, 3), 1f);
        h.box.addView(m);
        addFoot(h, "关闭", onCopy == null ? "" : "复制", new View.OnClickListener() {
            public void onClick(View v) { h.dlg.dismiss(); if (onCopy != null) onCopy.run(); }
        });
        if (onCopy == null) {
            LinearLayout foot = (LinearLayout) h.foot.getChildAt(h.foot.getChildCount() - 1);
            foot.getChildAt(1).setVisibility(View.GONE);
        }
        h.dlg.show();
    }

    /** v6.9：登录专用输入 —— 单行、密码可隐藏、确认按钮文案可定制。
     *  旧版登录走 showInput()：5 行文本框 + 按钮叫「保存」，用户根本不知道要输密码。 */
    public void showSingle(String title, String hint, String prefill, String okLabel,
                           final boolean password, final InputCb cb) {
        final AlertDialogHolder h = card(title);
        final EditText e = new EditText(a);
        e.setHint(hint);
        e.setText(prefill == null ? "" : prefill);
        e.setSelection(e.getText().length());
        e.setTextSize(14);
        e.setTextColor(TEXT);
        e.setHintTextColor(0xFF8A93A0);
        e.setBackground(roundStroke(GREY, LINE, 1, 10));
        e.setPadding(dp(a, 12), dp(a, 10), dp(a, 12), dp(a, 10));
        e.setSingleLine(true);
        if (password) e.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        h.box.addView(e, lp(0, 4));
        addFoot(h, "取消", okLabel, new View.OnClickListener() {
            public void onClick(View v) { h.dlg.dismiss(); cb.onText(e.getText().toString()); }
        });
        h.dlg.show();
    }

    /** v6.4：简单输入（搜索 / 自定义地址 / 单行设置）。 */
    public void showText(String title, String hint, String prefill, final InputCb cb) {
        final AlertDialogHolder h = card(title);
        final EditText e = new EditText(a);
        e.setHint(hint);
        e.setText(prefill == null ? "" : prefill);
        e.setSelection(e.getText().length());
        e.setTextSize(14);
        e.setTextColor(TEXT);
        e.setHintTextColor(0xFF8A93A0);
        e.setBackground(roundStroke(GREY, LINE, 1, 10));
        e.setPadding(dp(a, 12), dp(a, 10), dp(a, 12), dp(a, 10));
        e.setSingleLine(true);
        h.box.addView(e, lp(0, 4));
        addFoot(h, "取消", "确定", new View.OnClickListener() {
            public void onClick(View v) { h.dlg.dismiss(); cb.onText(e.getText().toString()); }
        });
        h.dlg.show();
    }

    public void showCheckMenu(String title, final String[] items,
                              final boolean[] picked, final CheckCb cb) {
        final AlertDialogHolder h = card(title);
        for (int i = 0; i < items.length; i++) {
            final int w = i;
            final android.widget.CheckBox cbx = new android.widget.CheckBox(a);
            cbx.setText(items[i]);
            cbx.setTextSize(14);
            cbx.setTextColor(TEXT);
            cbx.setChecked(picked[i]);
            cbx.setPadding(dp(a, 10), dp(a, 10), dp(a, 4), dp(a, 10));
            cbx.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
                public void onCheckedChanged(android.widget.CompoundButton b, boolean on) {
                    picked[w] = on;
                }
            });
            h.box.addView(cbx);
        }
        addFoot(h, "取消", "确定", new View.OnClickListener() {
            public void onClick(View v) { h.dlg.dismiss(); cb.onDone(picked); }
        });
        h.dlg.show();
    }

    /** v6.10：版本更新专用卡，按钮直接写「去下载」。 */
    public void showUpdate(String title, String msg, final Runnable onDownload) {
        final AlertDialogHolder h = card(title);
        TextView m = tv(msg, 13, TEXT, false);
        m.setPadding(0, 0, 0, dp(a, 8));
        m.setLineSpacing(dp(a, 3), 1f);
        h.box.addView(m);
        addFoot(h, "稍后", "去下载", new View.OnClickListener() {
            public void onClick(View v) {
                h.dlg.dismiss();
                if (onDownload != null) onDownload.run();
            }
        });
        h.dlg.show();
    }

    public void showConfirm(String title, String msg, final Runnable ok) {
        final AlertDialogHolder h = card(title);
        TextView m = tv(msg, 13, SUB, false);
        m.setPadding(0, 0, 0, dp(a, 8));
        m.setLineSpacing(dp(a, 3), 1f);
        h.box.addView(m);
        addFoot(h, "取消", "确定", new View.OnClickListener() {
            public void onClick(View v) { h.dlg.dismiss(); if (ok != null) ok.run(); }
        });
        h.dlg.show();
    }

    public void showMenu(final int page, final int index) {
        String[] items = null;
        try { items = act.menuFor(page, index); } catch (Throwable ignored) {}
        if (items == null || items.length == 0) return;
        final android.app.AlertDialog dlg =
                new android.app.AlertDialog.Builder(a).create();

        LinearLayout wrap = new LinearLayout(a);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setBackground(cardBg());
        // v6.8：长菜单也有固定标题，滚到中段不再不知道自己在哪
        String[] mt = {"隧道操作", "节点操作", "日志工具", "账号操作", "设置操作"};
        TextView mh = tv(mt[page], 15, TEXT, true);
        mh.setPadding(dp(a, 16), dp(a, 14), dp(a, 16), dp(a, 9));
        wrap.addView(mh);
        View mln = new View(a);
        mln.setBackgroundColor(LINE);
        wrap.addView(mln, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(a, 1))));

        LinearLayout list = new LinearLayout(a);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(dp(a, 6), dp(a, 8), dp(a, 6), dp(a, 4));
        for (int i = 0; i < items.length; i++) {
            final int w = i;
            TextView it = tv(items[i], 15, TEXT, false);
            it.setPadding(dp(a, 16), dp(a, 10), dp(a, 16), dp(a, 10));
            it.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { dlg.dismiss(); act.onMenu(page, index, w); }
            });
            press(it);
            list.addView(it);
            if (i != items.length - 1) {
                View line = new View(a);
                line.setBackgroundColor(LINE);
                list.addView(line, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, dp(a, 1)));
            }
        }
        ScrollView sc = new ScrollView(a);
        sc.setVerticalScrollBarEnabled(false);
        sc.addView(list);
        wrap.addView(sc, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // 取消固定在底部，不再被长列表挤出屏幕
        LinearLayout foot = new LinearLayout(a);
        foot.setOrientation(LinearLayout.HORIZONTAL);
        foot.setGravity(Gravity.CENTER_VERTICAL);
        foot.setPadding(dp(a, 16), dp(a, 8), dp(a, 20), dp(a, 12));
        View lineTop = new View(a);
        lineTop.setBackgroundColor(LINE);
        wrap.addView(lineTop, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(a, 1)));
        TextView cancel = tv("取消", 16, BLUE, true);
        cancel.setGravity(Gravity.RIGHT);
        foot.addView(cancel, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        cancel.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { dlg.dismiss(); }
        });
        wrap.addView(foot);

        dlg.setView(wrap, dp(a, 14), dp(a, 10), dp(a, 14), dp(a, 14));
        if (dlg.getWindow() != null) {
            dlg.getWindow().setBackgroundDrawable(
                    new android.graphics.drawable.ColorDrawable(0x00000000));
        }
        dlg.show();
        // 高度上限 78% 屏，宽度 90% 屏；短菜单按内容自适应
        if (dlg.getWindow() != null) {
            android.graphics.Point sz = new android.graphics.Point();
            a.getWindowManager().getDefaultDisplay().getSize(sz);
            int wantH = dp(a, 48) * items.length + dp(a, 76);
            int maxH = (int) (sz.y * 0.78f);
            dlg.getWindow().setLayout((int) (sz.x * 0.90f),
                    wantH < maxH ? ViewGroup.LayoutParams.WRAP_CONTENT : maxH);
        }
    }

    // =================================================================
    // 页 1：节点监控
    // =================================================================
    private void buildNodes(LinearLayout b) {
        // 上面 2x2 + 左侧大卡：用两层横向布局精确还原
        LinearLayout grid = new LinearLayout(a);
        grid.setOrientation(LinearLayout.HORIZONTAL);
        grid.setGravity(Gravity.TOP);

        LinearLayout left = statBig();
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        grid.addView(left, llp);

        LinearLayout right = new LinearLayout(a);
        right.setOrientation(LinearLayout.VERTICAL);
        right.setPadding(dp(a, 10), 0, 0, 0);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        right.addView(statSmall("本机账号", String.valueOf(d.accountCount), 13), lp(0, 0));
        right.addView(statSmall("在线隧道", String.valueOf(d.onlineTunnels), 0), lp(0, 10));
        grid.addView(right, rlp);
        b.addView(grid, lp(0, 12));

        LinearLayout row2 = new LinearLayout(a);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams half = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        LinearLayout in = statTraffic("今日入站流量", d.inTraffic, "↓");
        LinearLayout out = statTraffic("今日出站流量", d.outTraffic, "↑");
        row2.addView(in, half);
        View gap = new View(a);
        row2.addView(gap, new LinearLayout.LayoutParams(dp(a, 10), 1));
        row2.addView(out, half);
        b.addView(row2, lp(0, 10));

        // 筛选卡
        LinearLayout f = card();
        f.setPadding(dp(a, 14), dp(a, 14), dp(a, 14), dp(a, 14));
        f.addView(searchBox("搜索节点名称或 ID...", 1), lp(0, 0));
        LinearLayout opts = new LinearLayout(a);
        opts.setOrientation(LinearLayout.HORIZONTAL);
        opts.setGravity(Gravity.CENTER_VERTICAL);
        opts.setPadding(0, dp(a, 14), 0, 0);
        opts.addView(check("仅在线", d.onlyOnline, 0));
        opts.addView(check("未过载", d.notOverload, 1));
        View fill = new View(a);
        opts.addView(fill, new LinearLayout.LayoutParams(0, 1, 1f));
        opts.addView(segment());
        f.addView(opts);
        b.addView(f, lp(0, 12));

        TextView listTitle = tv("节点列表 (" + d.nodes.size() + ")", 16, BLUE, true);
        listTitle.setPadding(dp(a, 2), dp(a, 16), 0, dp(a, 8));
        b.addView(listTitle);

        if (d.nodes.isEmpty()) {
            b.addView(emptyCard("暂无节点", "登录并刷新后，节点与在线隧道会显示在这里",
                    "去登录 / 刷新", new View.OnClickListener() {
                        public void onClick(View v) { act.onMenu(1, -1, 1000); }
                    }));
            return;
        }
        for (int i = 0; i < d.nodes.size(); i++) {
            final int ni = i;
            View card = nodeCard(d.nodes.get(i));
            card.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { showMenu(1, ni); }
            });
            b.addView(card, lp(0, 10));
        }
    }

    private LinearLayout statBig() {
        LinearLayout c = new LinearLayout(a);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(round(SOFT_SEL, 16));
        int p = dp(a, 16);
        c.setPadding(p, p, p, dp(a, 22));
        TextView tick = new TextView(a);
        tick.setText("✓");
        tick.setTextSize(17);
        tick.setTextColor(0xFFFFFFFF);
        tick.setGravity(Gravity.CENTER);
        tick.setBackground(circle(0xFF4B5B72));
        c.addView(tick, new LinearLayout.LayoutParams(dp(a, 30), dp(a, 30)));
        TextView lb = tv("在线节点", 15, 0xFF4B5B72, false);
        lb.setPadding(0, dp(a, 24), 0, 0);
        c.addView(lb);
        TextView num = tv(d.onlineNodes + " / " + d.totalNodes, 26, TEXT, true);
        num.setPadding(0, dp(a, 4), 0, 0);
        c.addView(num);
        if (d.totalNodes == 0) {
            TextView tip = tv("登录后刷新可获取节点与隧道", 12, 0xFF6B7A90, false);
            tip.setPadding(0, dp(a, 10), 0, 0);
            tip.setLineSpacing(dp(a, 2), 1f);
            c.addView(tip);
        }
        return c;
    }

    private LinearLayout statSmall(String label, String value, int icon) {
        LinearLayout c = new LinearLayout(a);
        c.setOrientation(LinearLayout.HORIZONTAL);
        c.setGravity(Gravity.CENTER_VERTICAL);
        c.setBackground(round(CARD, 16));
        c.setPadding(dp(a, 14), dp(a, 14), dp(a, 14), dp(a, 14));
        LinearLayout tx = new LinearLayout(a);
        tx.setOrientation(LinearLayout.VERTICAL);
        TextView l = tv(label, 13, SUB, false);
        tx.addView(l);
        TextView v = tv(value, 22, TEXT, true);
        v.setPadding(0, dp(a, 3), 0, 0);
        tx.addView(v);
        c.addView(tx, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        IconView ic = new IconView(a, icon);
        ic.setColor(0xFF4B5B72);
        c.addView(ic, new LinearLayout.LayoutParams(dp(a, 20), dp(a, 20)));
        return c;
    }

    private LinearLayout statTraffic(String label, String value, String arrow) {
        LinearLayout c = new LinearLayout(a);
        c.setOrientation(LinearLayout.HORIZONTAL);
        c.setGravity(Gravity.CENTER_VERTICAL);
        c.setBackground(round(CARD, 16));
        c.setPadding(dp(a, 14), dp(a, 16), dp(a, 14), dp(a, 16));
        TextView ar = tv(arrow, 20, 0xFF4B5B72, false);
        c.addView(ar);
        LinearLayout tx = new LinearLayout(a);
        tx.setOrientation(LinearLayout.VERTICAL);
        tx.setPadding(dp(a, 12), 0, 0, 0);
        tx.addView(tv(label, 14, SUB, false));
        TextView v = tv(value, 21, TEXT, true);
        v.setPadding(0, dp(a, 4), 0, 0);
        tx.addView(v);
        c.addView(tx);
        return c;
    }

    private View check(String label, final boolean on, final int which) {
        LinearLayout r = new LinearLayout(a);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(0, 0, dp(a, 14), 0);
        final TextView box = new TextView(a);
        box.setText(on ? "✓" : "");
        box.setTextSize(13);
        box.setTextColor(0xFFFFFFFF);
        box.setGravity(Gravity.CENTER);
        box.setBackground(on ? roundStroke(BLUE, BLUE, 1, 4) : roundStroke(CARD, 0xFFBFC6D0, 2, 4));
        r.addView(box, new LinearLayout.LayoutParams(dp(a, 20), dp(a, 20)));
        TextView t = tv(label, 15, TEXT, false);
        t.setPadding(dp(a, 8), 0, 0, 0);
        r.addView(t);
        r.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (which == 0) d.onlyOnline = !on; else d.notOverload = !on;
                act.onFilter(d.onlyOnline, d.notOverload);
                refresh();
            }
        });
        return r;
    }

    private View segment() {
        LinearLayout s = new LinearLayout(a);
        s.setOrientation(LinearLayout.HORIZONTAL);
        s.setBackground(roundStroke(CARD, 0xFFBFC6D0, 1, 9));
        TextView b1 = tv("简略", 14, d.brief ? BLUE : TEXT, d.brief);
        b1.setBackground(d.brief ? round(SOFT, 8) : null);
        b1.setPadding(dp(a, 13), dp(a, 7), dp(a, 13), dp(a, 7));
        TextView b2 = tv("详细", 14, !d.brief ? BLUE : TEXT, !d.brief);
        b2.setBackground(!d.brief ? round(SOFT, 8) : null);
        b2.setPadding(dp(a, 13), dp(a, 7), dp(a, 13), dp(a, 7));
        final TextView f1 = b1, f2 = b2;
        View.OnClickListener l = new View.OnClickListener() {
            public void onClick(View v) {
                d.brief = (v == f1);
                act.onBrief(d.brief);
                refresh();
            }
        };
        b1.setOnClickListener(l); b2.setOnClickListener(l);
        s.addView(b1); s.addView(b2);
        return s;
    }

    private View nodeCard(Node n) {
        LinearLayout c = card();
        c.setPadding(dp(a, 16), dp(a, 16), dp(a, 16), dp(a, 16));
        LinearLayout h = new LinearLayout(a);
        h.setOrientation(LinearLayout.HORIZONTAL);
        h.setGravity(Gravity.CENTER_VERTICAL);
        SpannableString ss = new SpannableString("#" + n.id + "  " + n.name);
        ss.setSpan(new android.text.style.ForegroundColorSpan(BLUE), 0,
                ("#" + n.id).length(), SpannableString.SPAN_EXCLUSIVE_EXCLUSIVE);
        TextView t = tv("", 17, TEXT, true);
        t.setText(ss);
        h.addView(t, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        h.addView(tv(n.status, 15, BLUE, false));
        c.addView(h);

        TextView meta = tv("隧道 " + n.tunnels + " · 连接 " + n.conns
                + (n.load > 0 ? " · " + n.load + "% 负载" : ""), 13, SUB, false);
        meta.setPadding(0, dp(a, 10), 0, 0);
        c.addView(meta);

        // 进度条：左右两段按权重实现百分比
        View bar = new View(a);
        bar.setBackground(round(GREEN, 4));
        float w = Math.max(6f, Math.min(100f, n.load));
        LinearLayout wrap = new LinearLayout(a);
        wrap.setOrientation(LinearLayout.HORIZONTAL);
        wrap.setBackground(round(0xFFEFF3EF, 4));
        wrap.addView(bar, new LinearLayout.LayoutParams(0, dp(a, 5), w));
        View rest = new View(a);
        wrap.addView(rest, new LinearLayout.LayoutParams(0, dp(a, 5), 100f - w));
        c.addView(wrap, lp(0, 10));

        View div = new View(a);
        div.setBackgroundColor(LINE);
        c.addView(div, lp(0, 14));
        if (!d.brief) {
            c.addView(kvRow("支持协议", dash(n.proto)), lp(0, 12));
            c.addView(kvRow("运行时长", dash(n.uptime)), lp(0, 8));
            c.addView(kvRow("今日流量", dash(n.traffic)), lp(0, 8));
        }
        return c;
    }

    private View kvRow(String k, String v) {
        LinearLayout r = new LinearLayout(a);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.addView(tv(k, 15, SUB, false), new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        r.addView(tv(v, 16, TEXT, false));
        return r;
    }

    // =================================================================
    // 页 2：运行日志
    // =================================================================
    private void buildLogs(LinearLayout b) {
        if (d.logs.isEmpty()) {
            b.addView(emptyCard("暂无日志", "启动隧道后这里会显示运行日志",
                    "查看内核信息", new View.OnClickListener() {
                        public void onClick(View v) { act.onMenu(2, -1, 1000); }
                    }), lp(0, 10));
            return;
        }
        for (int i = 0; i < d.logs.size(); i++) {
            LogItem it = d.logs.get(i);
            LinearLayout c = card();
            c.setPadding(dp(a, 16), dp(a, 14), dp(a, 16), dp(a, 16));
            LinearLayout h = new LinearLayout(a);
            h.setOrientation(LinearLayout.HORIZONTAL);
            h.setGravity(Gravity.CENTER_VERTICAL);
            h.addView(tv(it.title, 16, TEXT, true));
            TextView time = tv(it.time, 13, SUB, false);
            time.setPadding(dp(a, 10), 0, 0, 0);
            h.addView(time);
            h.addView(new View(a), new LinearLayout.LayoutParams(0, 1, 1f));
            int tagColor = BLUE;
            String u = it.tag.toUpperCase(java.util.Locale.CHINA);
            if (u.contains("ERR") || u.contains("FAIL") || u.contains("错误")) tagColor = 0xFFD45555;
            else if (u.contains("WARN") || u.contains("警告")) tagColor = 0xFFD89532;
            else if (u.contains("OK") || u.contains("成功")) tagColor = 0xFF3E9E6B;
            TextView tag = tv(it.tag, 12, tagColor, true);
            tag.setBackground(round(SOFT2, 8));
            tag.setPadding(dp(a, 11), dp(a, 5), dp(a, 11), dp(a, 5));
            h.addView(tag);
            c.addView(h);
            TextView body = tv(it.body, 14, TEXT, false);
            body.setPadding(0, dp(a, 12), 0, 0);
            c.addView(body);
            b.addView(c, lp(0, 10));
        }
    }

    // =================================================================
    // 页 3：用户中心
    // =================================================================
    private void buildAccount(LinearLayout b) {
        // ---- 顶部账号卡：一眼看清登录态 ----
        LinearLayout c = card();
        c.setPadding(dp(a, 18), dp(a, 18), dp(a, 18), dp(a, 16));
        LinearLayout h = new LinearLayout(a);
        h.setOrientation(LinearLayout.HORIZONTAL);
        h.setGravity(Gravity.CENTER_VERTICAL);
        TextView av = tv(initial(d.account.name), 23, 0xFFFFFFFF, true);
        av.setGravity(Gravity.CENTER);
        av.setBackground(circle(d.account.loggedIn ? BLUE : 0xFF8FA8DC));
        h.addView(av, new LinearLayout.LayoutParams(dp(a, 56), dp(a, 56)));
        LinearLayout tx = new LinearLayout(a);
        tx.setOrientation(LinearLayout.VERTICAL);
        tx.setPadding(dp(a, 13), 0, 0, 0);
        tx.addView(tv(d.account.name.length() > 0 ? d.account.name : "未登录",
                20, TEXT, true));
        TextView mail = tv(d.account.loggedIn
                        ? (d.account.status.length() > 0 ? d.account.status : "已登录，下次打开自动保持")
                        : "登录一次，之后自动保持", 12, SUB, false);
        mail.setSingleLine(true);
        mail.setEllipsize(TextUtils.TruncateAt.END);
        tx.addView(mail);
        h.addView(tx, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        // v6.9：右上「登录」小按钮删除 —— 未登录时它和大按钮显示两个「登录」，
        // 而且它其实是签到按钮（官方面板签到带验证码，App 本来也做不了）。
        c.addView(h);

        if (d.account.loggedIn) {
            // 已登录：2×2 紧凑资料，全是官方 /userinfo 真实字段
            String[][] rows = {
                {"用户名", dash(d.account.name), "用户 ID", dash(d.account.uid)},
                {"用户组", shortVal(d.account.group), "积分", dash(d.account.points)},
                {"隧道数量", dash(d.account.tunnel), "当前连接", dash(d.account.conns)},
                {"累计上行", dash(d.account.up), "累计下行", dash(d.account.down)},
            };
            for (int i = 0; i < rows.length; i++) {
                LinearLayout rr = new LinearLayout(a);
                rr.setOrientation(LinearLayout.HORIZONTAL);
                rr.setPadding(0, dp(a, 14), 0, 0);
                rr.addView(infoCell(rows[i][0], rows[i][1]),
                        new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
                rr.addView(infoCell(rows[i][2], rows[i][3]),
                        new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
                c.addView(rr);
            }
        } else {
            // 未登录：一句话 + 一个主按钮，不再铺 8 格「—」
            TextView tip = tv("令牌只存本机并加密；不保存密码，不上传。", 12, SUB, false);
            tip.setPadding(0, dp(a, 14), 0, 0);
            c.addView(tip);
            TextView go = tv("登录 / 切换账号", 15, 0xFFFFFFFF, true);
            go.setGravity(Gravity.CENTER);
            go.setBackground(round(BLUE, 12));
            go.setPadding(dp(a, 12), dp(a, 11), dp(a, 12), dp(a, 11));
            go.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { act.onFeature(90); }
            });
            press(go);
            LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            gp.topMargin = dp(a, 14);
            c.addView(go, gp);
        }
        b.addView(c, lp(0, 10));

        // ---- 流量趋势（保留真实数据，视觉收紧） ----
        b.addView(section("流量统计"), lp(0, 16));
        LinearLayout t = card();
        t.setPadding(dp(a, 16), dp(a, 16), dp(a, 16), dp(a, 16));
        LinearLayout th = new LinearLayout(a);
        th.setOrientation(LinearLayout.HORIZONTAL);
        th.setGravity(Gravity.CENTER_VERTICAL);
        th.addView(tv("每日用量趋势", 16, TEXT, true), new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        th.addView(tv("最近 7 天", 13, SUB, false));
        t.addView(th);
        long sum = 0;
        for (long x : d.daily) sum += x;
        TextView total = tv("近 7 天累计：" + fmtBytes(sum), 14, SUB, false);
        total.setPadding(0, dp(a, 16), 0, dp(a, 6));
        t.addView(total);
        long max = 1;
        for (long x : d.daily) max = Math.max(max, x);
        for (int i = 0; i < 7; i++) {
            LinearLayout rr = new LinearLayout(a);
            rr.setOrientation(LinearLayout.HORIZONTAL);
            rr.setGravity(Gravity.CENTER_VERTICAL);
            rr.setPadding(0, dp(a, 7), 0, 0);
            rr.addView(tv(d.dates[i], 13, TEXT, false),
                    new LinearLayout.LayoutParams(dp(a, 104),
                            LinearLayout.LayoutParams.WRAP_CONTENT));
            LinearLayout barWrap = new LinearLayout(a);
            barWrap.setOrientation(LinearLayout.HORIZONTAL);
            float w = d.daily[i] == 0 ? 0f : Math.max(6f, d.daily[i] * 100f / max);
            View bar = new View(a);
            bar.setBackground(round(BLUE, 5));
            barWrap.addView(bar, new LinearLayout.LayoutParams(0, dp(a, 7), w));
            View rest = new View(a);
            rest.setBackgroundColor(LINE);
            barWrap.addView(rest, new LinearLayout.LayoutParams(0, dp(a, 1), 100f - w));
            rr.addView(barWrap, new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            TextView val = tv(fmtBytes(d.daily[i]), 12, TEXT, false);
            val.setGravity(Gravity.RIGHT);
            val.setSingleLine(true);
            rr.addView(val, new LinearLayout.LayoutParams(dp(a, 80),
                    LinearLayout.LayoutParams.WRAP_CONTENT));
            t.addView(rr);
        }
        b.addView(t, lp(0, 10));

        // ---- 官方资料：没数据就不摆一屏「—」 ----
        // v6.9：未登录不摆破折号墙；官方详情由 Official.accountText() 在全空时返回 ""，
        // 这里再做一次登录态判定，双保险。
        if (d.account.loggedIn && d.account.officialDetail != null
                && d.account.officialDetail.trim().length() > 0) {
            b.addView(section("官方账号资料"), lp(0, 16));
            b.addView(detailCard(d.account.officialDetail), lp(0, 4));
        }

        // ---- v6.9：精简到只留一个登录入口 ----
        b.addView(section("账号与登录"), lp(0, 16));
        b.addView(featureGroup("",
            new int[]{14},
            new String[]{"登录 / 切换账号"},
            new String[]{"登录一次自动保持，可存多个账号随时切换"},
            new int[]{90}), lp(0, 8));
    }

    /** 多行等宽感详情卡：13sp、单行不折、细分割线，纯文本不装饰。 */
    private View detailCard(String text) {
        LinearLayout c = card();
        c.setPadding(dp(a, 16), dp(a, 14), dp(a, 16), dp(a, 14));
        TextView t = tv(text == null || text.length() == 0 ? "尚未刷新，点右上角刷新后显示" : text,
                12, SUB, false);
        t.setLineSpacing(dp(a, 3), 1f);
        c.addView(t);
        return c;
    }

    /** 长状态文本不铺满格子：单行省略，点「状态详情」看全文。 */
    private static String shortVal(String v) {
        if (v == null) return "—";
        String t = v.replace('\n', ' ').trim();
        return t.length() > 16 ? t.substring(0, 16) + "…" : (t.length() == 0 ? "—" : t);
    }

    private View infoCell(String k, String v) {
        LinearLayout c = new LinearLayout(a);
        c.setOrientation(LinearLayout.VERTICAL);
        c.addView(tv(k, 14, SUB, false));
        TextView val = tv(v, 18, TEXT, true);
        val.setPadding(0, dp(a, 4), 0, 0);
        c.addView(val);
        return c;
    }

    // =================================================================
    // 页 4：设置
    // =================================================================
    private void buildSettings(LinearLayout b) {
        // ---- 内核状态 ----
        b.addView(section("内核状态"), lp(0, 6));
        b.addView(featureGroup("",
            new int[]{14},
            new String[]{"内核状态与版本"},
            new String[]{d.kernel},
            new int[]{10}), lp(0, 4));

        // ---- 外观设置：主题模式分段 + 强调色圆点（真实写偏好并即时重画） ----
        b.addView(section("外观设置"), lp(0, 14));
        b.addView(themeCard(), lp(0, 4));
        b.addView(accentCard(), lp(0, 8));
        b.addView(featureGroup("",
            new int[]{14, 15, 11, 16},
            new String[]{"外观中心（8 套主题）", "自定义背景 / 卡片 / 文字色", "自定义强调色", "选择本机背景图 / 清除"},
            new String[]{"极简白 / 雾灰 / 暖米 / 薄荷 / 樱粉 / 靛蓝 / 深墨 / OLED",
                         "填 6 位 HEX，留空恢复预设", "填 6 位 HEX，留空恢复预设", "只存 App 私有目录，不上传"},
            new int[]{84, 85, 86, 87}), lp(0, 8));

        // ---- v6.9：外观/通知归位 + 上一轮迁入设置的信息类全部保留 ----
        b.addView(featureGroup("",
            new int[]{15},
            new String[]{"通知栏设置"},
            new String[]{"折叠 / 密度 / 快捷操作 / 系统通知"},
            new int[]{60}), lp(0, 8));

        b.addView(section("设备与关于"), lp(0, 16));
        b.addView(featureGroup("",
            new int[]{14, 15, 11, 16, 14, 15, 11, 16},
            new String[]{"设备详情", "架构说明", "ROM 信息", "关于与文档",
                         "MIT 许可证", "GitHub / CHANGELOG", "隐私声明", "免责声明全文"},
            new String[]{"Build.* 与内存 / 存储实时读取", "ROM / 内核 / 启动器三层分清楚",
                         "厂商、指纹、安全补丁", "使用说明、功能一览、事实边界",
                         "源码许可与内核二进制例外", "打开仓库与更新记录",
                         "权限清单与数据流向", "第三方客户端与公网暴露风险"},
            new int[]{47, 48, 49, 52, 54, 55, 50, 51}), lp(0, 4));

        b.addView(section("令牌与签到"), lp(0, 16));
        b.addView(featureGroup("",
            new int[]{11, 15, 16},
            new String[]{"令牌状态", "令牌为何过期", "签到设置"},
            new String[]{"脱敏显示、有效期与续期状态", "有效期 / 续期 / invalid_grant 说明",
                         "v1 地址 / 端点 / 用户 ID"},
            new int[]{44, 45, 46}), lp(0, 4));

        b.addView(section("其他"), lp(0, 16));
        b.addView(featureGroup("",
            new int[]{14},
            new String[]{"其他功能（分类浏览）"},
            new String[]{"5 类互不重复的功能，每项都有实际动作"},
            new int[]{-1}), lp(0, 8));

        // ---- 应用更新 ----
        b.addView(section("应用更新"), lp(0, 14));
        b.addView(featureGroup("",
            new int[]{16},
            new String[]{"检查 App 更新"},
            new String[]{"沿用原签名，可直接覆盖升级"},
            new int[]{23}), lp(0, 4));

        // ---- 守护进程与保活 ----
        b.addView(section("守护进程与保活"), lp(0, 14));
        int[] optIcons = {14, 11, 15, 16};
        String[][] opts = {
            {"", "自动启动守护进程", "恢复上次正在运行的隧道（默认关闭，不会一打开就启动）"},
            {"", "开机启动守护进程", "设备重启完成后在后台自动启动本机守护进程"},
            {"", "请求设备唤醒锁", "保持 CPU 运行，解决屏幕关闭后隧道断开的问题"},
            {"", "请求保持 Wi-Fi 启用", "保持高优先级 Wi-Fi 连接，解决切换后台后隧道断开的问题"},
        };
        LinearLayout c = card();
        c.setPadding(0, 0, 0, 0);
        for (int i = 0; i < opts.length; i++) {
            final int idx = i;
            c.addView(settingRow(optIcons[i], opts[i][1], opts[i][2], d.sw[i],
                    new View.OnClickListener() {
                        public void onClick(View v) {
                            d.sw[idx] = !d.sw[idx];
                            act.onSwitch(idx, d.sw[idx]);
                            refresh();
                        }
                    }));
            if (i != opts.length - 1) c.addView(divider());
        }
        // 电池优化白名单（右侧蓝字「放行」）
        LinearLayout bat = new LinearLayout(a);
        bat.setOrientation(LinearLayout.HORIZONTAL);
        bat.setGravity(Gravity.CENTER_VERTICAL);
        bat.setPadding(dp(a, 16), dp(a, 16), dp(a, 16), dp(a, 16));
        IconView batIc = new IconView(a, 17);
        batIc.setColor(0xFF4B515B);
        bat.addView(batIc, new LinearLayout.LayoutParams(dp(a, 26), dp(a, 26)));
        LinearLayout tx = new LinearLayout(a);
        tx.setOrientation(LinearLayout.VERTICAL);
        tx.addView(tv("电池优化白名单", 17, TEXT, true));
        TextView s = tv("建议忽略电池优化以防断线", 14, SUB, false);
        s.setPadding(0, dp(a, 4), 0, 0);
        tx.addView(s);
        bat.addView(tx, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView go = tv("放行", 16, BLUE, true);
        go.setPadding(dp(a, 10), dp(a, 6), 0, dp(a, 6));
        go.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { act.onBattery(); }
        });
        bat.addView(go);
        bat.setBackground(round(CARD, 0));
        c.addView(bat);
        b.addView(c, lp(0, 10));

        b.addView(section("内核与运行状态"), lp(0, 22));
        LinearLayout k = card();
        k.setPadding(dp(a, 16), dp(a, 18), dp(a, 16), dp(a, 18));
        // v6.10：安装状态已在上方「内核状态与版本」展示，这里不再重复一遍
        LinearLayout au = new LinearLayout(a);
        au.setOrientation(LinearLayout.HORIZONTAL);
        au.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout auTx = new LinearLayout(a);
        auTx.setOrientation(LinearLayout.VERTICAL);
        auTx.addView(tv("自动检测更新", 17, TEXT, true));
        TextView auSub = tv("进入 App 时自动检测是否有新版本，有就弹出下载界面", 12, SUB, false);
        auSub.setPadding(0, dp(a, 4), 0, 0);
        auTx.addView(auSub);
        au.addView(auTx, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        SwitchView sw = new SwitchView(a, d.autoUpdate);
        sw.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                d.autoUpdate = !d.autoUpdate;
                act.onSwitch(5, d.autoUpdate);
                refresh();
            }
        });
        au.addView(sw);
        k.addView(au);
        k.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { showMenu(4, -1); }
        });
        b.addView(k, lp(0, 10));

        if (d.engine.length() > 0) {
            TextView eng = tv(d.engine, 13, SUB, false);
            eng.setGravity(Gravity.CENTER);
            eng.setPadding(0, dp(a, 22), 0, 0);
            b.addView(eng);
        }
    }

    private View settingRow(int iconKind, String label, String sub, boolean on,
                            View.OnClickListener l) {
        LinearLayout r = new LinearLayout(a);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(dp(a, 16), dp(a, 18), dp(a, 16), dp(a, 18));
        IconView ic = new IconView(a, iconKind);
        ic.setColor(0xFF4B515B);
        r.addView(ic, new LinearLayout.LayoutParams(dp(a, 26), dp(a, 26)));
        LinearLayout tx = new LinearLayout(a);
        tx.setOrientation(LinearLayout.VERTICAL);
        tx.setPadding(dp(a, 6), 0, dp(a, 10), 0);
        tx.addView(tv(label, 17, TEXT, true));
        TextView s = tv(sub, 14, SUB, false);
        s.setPadding(0, dp(a, 5), 0, 0);
        s.setLineSpacing(dp(a, 2), 1f);
        tx.addView(s);
        r.addView(tx, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        SwitchView sw = new SwitchView(a, on);
        sw.setOnClickListener(l);
        r.addView(sw);
        return r;
    }

    // =================================================================
    // 通用控件
    // =================================================================
    private LinearLayout card() {
        LinearLayout l = new LinearLayout(a);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setBackground(cardBg());   // v6.8：1px 细描边
        int p = dp(a, 16);
        l.setPadding(p, p, p, p);
        return l;
    }

    private View searchBox(final String hint, final int p) {
        LinearLayout s = new LinearLayout(a);
        s.setOrientation(LinearLayout.HORIZONTAL);
        s.setGravity(Gravity.CENTER_VERTICAL);
        s.setBackground(round(GREY, 14));
        s.setPadding(dp(a, 14), dp(a, 12), dp(a, 14), dp(a, 12));
        TextView ic = tv("⌕", 20, 0xFF6C7480, false);
        s.addView(ic);
        final EditText e = new EditText(a);
        e.setHint(hint);
        e.setTextSize(16);
        e.setTextColor(TEXT);
        e.setHintTextColor(0xFF8A93A0);
        e.setBackground(null);
        e.setSingleLine(true);
        e.setPadding(dp(a, 10), 0, 0, 0);
        e.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s, int st, int c, int af) {}
            public void onTextChanged(CharSequence s, int st, int b, int c) {
                if (suppress) return;
                queries[p] = s.toString();
                act.onSearch(s.toString(), p);
            }
            public void afterTextChanged(android.text.Editable s) {}
        });
        e.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            public void onFocusChange(View v, boolean hasFocus) { focusing[p] = hasFocus; }
        });
        s.addView(e, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        return s;
    }

    private View emptyCard(String t, String sub) {
        return emptyCard(t, sub, null, null);
    }

    /** v6.4：空态带一个可点的动作按钮（去登录 / 刷新 / 拉取配置）。 */
    private View emptyCard(String t, String sub, String action,
                           final View.OnClickListener l) {
        LinearLayout c = card();
        c.setPadding(dp(a, 18), dp(a, 24), dp(a, 18), dp(a, 22));
        c.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView a1 = tv(t, 16, TEXT, true);
        a1.setGravity(Gravity.CENTER);
        c.addView(a1);
        TextView a2 = tv(sub, 13, SUB, false);
        a2.setGravity(Gravity.CENTER);
        a2.setPadding(0, dp(a, 8), 0, 0);
        c.addView(a2);
        if (action != null && l != null) {
            TextView go = tv(action, 14, BLUE, true);
            go.setPadding(dp(a, 18), dp(a, 8), dp(a, 18), dp(a, 8));
            go.setBackground(round(SOFT2, 12));
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            p.topMargin = dp(a, 16);
            go.setOnClickListener(l);
            c.addView(go, p);
        }
        return c;
    }

    private View section(String s) {
        TextView t = tv(s, 13, BLUE_DK, false);
        t.setPadding(dp(a, 4), dp(a, 13), 0, dp(a, 6));
        t.setLetterSpacing(0.03f);
        return t;
    }

    /** 参考架构里的「行入口」：线性图标 + 主标题 + 副标题 + 右侧箭头。 */
    private View featureRow(int iconKind, String label, String sub, final int fid) {
        LinearLayout r = new LinearLayout(a);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(dp(a, 16), dp(a, 14), dp(a, 14), dp(a, 14));
        IconView ic = new IconView(a, iconKind);
        ic.setColor(SUB);
        r.addView(ic, new LinearLayout.LayoutParams(dp(a, 22), dp(a, 22)));
        LinearLayout tx = new LinearLayout(a);
        tx.setOrientation(LinearLayout.VERTICAL);
        tx.setPadding(dp(a, 12), 0, dp(a, 8), 0);
        tx.addView(tv(label, 15, TEXT, true));
        if (sub != null && sub.length() > 0) {
            TextView sb2 = tv(sub, 12, SUB, false);
            sb2.setPadding(0, dp(a, 3), 0, 0);
            sb2.setSingleLine(true);
            sb2.setEllipsize(TextUtils.TruncateAt.END);
            tx.addView(sb2);
        }
        r.addView(tx, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView arrow = tv("›", 17, SUB, false);
        arrow.setAlpha(0.6f);
        r.addView(arrow);
        r.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { act.onFeature(fid); }
        });
        press(r);
        return r;
    }

    /** 分组卡：若干行 + 细分割线，贴近系统原生设置观感。 */
    private View featureGroup(String title, int[] icons, String[] labels,
                              String[] subs, final int[] fids) {
        LinearLayout c = card();
        c.setPadding(0, 0, 0, 0);
        for (int i = 0; i < labels.length; i++) {
            c.addView(featureRow(icons[i], labels[i], subs[i], fids[i]));
            if (i != labels.length - 1) c.addView(divider());
        }
        return c;
    }

    /** v6.6：极细描边 + 轻阴影，白卡与浅灰底分开，不用渐变 / 玻璃。 */
    private android.graphics.drawable.GradientDrawable cardBg() {
        android.graphics.drawable.GradientDrawable g = round(CARD, 16);
        g.setStroke(Math.max(1, dp(a, 1)), LINE);
        return g;
    }

    /** v6.7：统一按压反馈，替掉系统默认高亮方块。 */
    private void press(View v) {
        v.setOnTouchListener(new View.OnTouchListener() {
            public boolean onTouch(View x, android.view.MotionEvent e) {
                if (e.getAction() == android.view.MotionEvent.ACTION_DOWN) {
                    x.setAlpha(0.55f);
                    x.setScaleX(0.985f); x.setScaleY(0.985f);
                } else if (e.getAction() == android.view.MotionEvent.ACTION_UP
                        || e.getAction() == android.view.MotionEvent.ACTION_CANCEL) {
                    x.setAlpha(1f);
                    x.setScaleX(1f); x.setScaleY(1f);
                }
                return false;
            }
        });
    }

    private View divider() {
        View v = new View(a);
        v.setBackgroundColor(LINE);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(a, 1)));
        p.leftMargin = dp(a, 16); p.rightMargin = dp(a, 16);
        v.setLayoutParams(p);
        return v;
    }

    private LinearLayout.LayoutParams lp(int top, int extra) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        p.topMargin = dp(a, top + extra);
        return p;
    }

    /** 取用户名首字做头像；未登录用中点，不用 emoji。 */
    private static String initial(String s) {
        if (s == null) return "·";
        String t = s.trim();
        if (t.length() == 0 || t.startsWith("未登录")) return "·";
        return t.substring(0, 1).toUpperCase(java.util.Locale.CHINA);
    }

    /** 真实数据为空时统一显示 —，绝不填示例数字。 */
    private static String dash(String s) {
        return (s == null || s.trim().length() == 0) ? "—" : s;
    }

    private TextView tv(String s, int size, int color, boolean bold) {
        TextView t = new TextView(a);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        if (bold) t.setTypeface(null, Typeface.BOLD);
        t.setLineSpacing(dp(a, 2), 1f);
        return t;
    }

    private GradientDrawable round(int fill, int r) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(a, r));
        return g;
    }
    private GradientDrawable roundStroke(int fill, int stroke, int w, int r) {
        GradientDrawable g = round(fill, r);
        g.setStroke(Math.max(1, dp(a, w)), stroke);
        return g;
    }
    private GradientDrawable circle(int fill) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setShape(GradientDrawable.OVAL);
        return g;
    }

    /** 主题模式：跟随系统 / 浅色 / 深色，写偏好后即时重画。 */
    private View themeCard() {
        LinearLayout c = card();
        c.setPadding(dp(a, 16), dp(a, 14), dp(a, 16), dp(a, 16));
        c.addView(tv("主题模式", 15, TEXT, true));
        final android.content.SharedPreferences p =
                a.getSharedPreferences("launcher_ui", Context.MODE_PRIVATE);
        final int cur = Skin.preset(a) >= 6 ? (Skin.preset(a) == 7 ? 2 : 1) : 0;
        final String[] names = {"浅色", "深色", "OLED"};
        LinearLayout seg = new LinearLayout(a);
        seg.setOrientation(LinearLayout.HORIZONTAL);
        seg.setPadding(0, dp(a, 12), 0, 0);
        for (int i = 0; i < 3; i++) {
            final int w = i;
            TextView t = tv(names[i], 14, cur == i ? BLUE_DK : SUB, cur == i);
            t.setGravity(Gravity.CENTER);
            t.setPadding(dp(a, 6), dp(a, 9), dp(a, 6), dp(a, 9));
            t.setBackground(round(cur == i ? SOFT_SEL : GREY, 10));
            t.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    Skin.setPreset(a, w == 0 ? 0 : (w == 1 ? 6 : 7));
                    Skin.apply(a);
                    Skin.applyBg(a, root);
                    a.recreate();   // v6.9：整页重建，静态色板 + 顶栏 + 底栏一次生效
                }
            });
            LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) pp.leftMargin = dp(a, 6);
            seg.addView(t, pp);
        }
        c.addView(seg);
        return c;
    }

    /** 8 个强调色，点选后色板整体重算（不是装饰）。 */
    private View accentCard() {
        LinearLayout c = card();
        c.setPadding(dp(a, 16), dp(a, 14), dp(a, 16), dp(a, 16));
        c.addView(tv("强调色", 15, TEXT, true));
        final android.content.SharedPreferences p =
                a.getSharedPreferences("launcher_ui", Context.MODE_PRIVATE);
        final String custom = Skin.custom(a, "customAccent");
        int cur = -1;
        for (int q = 0; q < ACCENTS.length; q++) {
            String hx = String.format("%06X", ACCENTS[q] & 0xFFFFFF);
            if (hx.equalsIgnoreCase(custom.replace("#", ""))) cur = q;
        }
        for (int row = 0; row < 2; row++) {
            LinearLayout lr = new LinearLayout(a);
            lr.setOrientation(LinearLayout.HORIZONTAL);
            lr.setPadding(0, dp(a, 10), 0, 0);
            for (int col = 0; col < 4; col++) {
                final int idx = row * 4 + col;
                if (idx >= ACCENTS.length) continue;
                View dot = new View(a);
                dot.setBackground(circle(ACCENTS[idx]));
                if (idx == cur) {
                    android.graphics.drawable.GradientDrawable ring =
                            new android.graphics.drawable.GradientDrawable();
                    ring.setColor(0x00000000);
                    ring.setShape(android.graphics.drawable.GradientDrawable.OVAL);
                    ring.setStroke(Math.max(2, dp(a, 2)), BLUE_DK);
                    dot.setBackground(ring);
                    View inner = new View(a);
                    inner.setBackground(circle(ACCENTS[idx]));
                    android.widget.FrameLayout fl = new android.widget.FrameLayout(a);
                    fl.addView(inner, new android.widget.FrameLayout.LayoutParams(
                            dp(a, 28), dp(a, 28), Gravity.CENTER));
                    fl.setBackground(ring);
                    dot = fl;
                }
                dot.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        Skin.setCustom(a, "customAccent",
                                String.format("%06X", ACCENTS[idx] & 0xFFFFFF));
                        Skin.apply(a);
                        Skin.applyBg(a, root);
                        a.recreate();   // v6.9：整页重建，静态色板 + 顶栏 + 底栏一次生效
                    }
                });
                LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(
                        dp(a, 34), dp(a, 34));
                pp.leftMargin = dp(a, 10);
                lr.addView(dot, pp);
            }
            c.addView(lr);
        }
        return c;
    }

    private static String fmtBytes(long b) {
        if (b <= 0) return "0 B";
        if (b < 1024) return b + " B";
        if (b < 1048576) return String.format(Locale.CHINA, "%.2f KB", b / 1024.0);
        if (b < 1073741824L) return String.format(Locale.CHINA, "%.2f MB", b / 1048576.0);
        return String.format(Locale.CHINA, "%.2f GB", b / 1073741824.0);
    }

    /** 参考图里的圆角轨道开关（自绘，蓝色/灰色，白色圆钮）。 */
    private static final class SwitchView extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private boolean on;
        private final int w, h;
        SwitchView(Context c, boolean on) {
            super(c);
            this.on = on;
            w = dp(c, 50); h = dp(c, 30);
            setLayoutParams(new LinearLayout.LayoutParams(w, h));
        }
        @Override protected void onDraw(Canvas cv) {
            super.onDraw(cv);
            float r = h / 2f;
            p.setColor(on ? BLUE : SW_OFF);
            cv.drawRoundRect(new RectF(0, 0, w, h), r, r, p);
            p.setColor(0xFFFFFFFF);
            float cx = on ? w - r : r;
            cv.drawCircle(cx, r, r - dp(getContext(), 2.5f), p);
        }
    }

    /**
     * 线性描边图标：不用 emoji / 不用字体符号，避免不同 ROM 字形不一致。
     * kind 0..4 = 底栏五 Tab；6..13 = 顶栏动作与卡片图标。
     */
    private static final class IconView extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int kind;
        private int color = 0xFF4B515B;
        IconView(Context c, int kind) {
            super(c);
            this.kind = kind;
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(dp(c, 1.7f));
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
        }
        void setColor(int c) { color = c; invalidate(); }

        @Override protected void onDraw(Canvas cv) {
            super.onDraw(cv);
            float w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            p.setColor(color);
            float s = Math.min(w, h);
            float l = w * 0.14f, r = w * 0.86f, t = h * 0.14f, b = h * 0.86f;
            Path path = new Path();
            switch (kind) {
                case 0: // 隧道：圆角方框 + 两行窗口
                    float rad = s * 0.16f;
                    cv.drawRoundRect(new RectF(l, t, r, b), rad, rad, p);
                    cv.drawLine(l, t + (b - t) * 0.36f, r, t + (b - t) * 0.36f, p);
                    cv.drawLine(w * 0.5f, t + (b - t) * 0.36f, w * 0.5f, b, p);
                    break;
                case 1: // 节点：脉冲折线
                    path.moveTo(l, h * 0.55f);
                    path.lineTo(w * 0.32f, h * 0.55f);
                    path.lineTo(w * 0.42f, h * 0.28f);
                    path.lineTo(w * 0.57f, h * 0.78f);
                    path.lineTo(w * 0.68f, h * 0.48f);
                    path.lineTo(r, h * 0.48f);
                    cv.drawPath(path, p);
                    break;
                case 2: // 日志：文档 + 三行
                    cv.drawRoundRect(new RectF(l, t, r, b), s * 0.10f, s * 0.10f, p);
                    for (int i = 0; i < 3; i++) {
                        float y = t + (b - t) * (0.30f + i * 0.22f);
                        cv.drawLine(l + s * 0.14f, y, r - s * 0.14f, y, p);
                    }
                    break;
                case 3: // 我的：头 + 肩
                    cv.drawCircle(w * 0.5f, h * 0.36f, s * 0.14f, p);
                    path.moveTo(l + s * 0.06f, b);
                    path.quadTo(w * 0.5f, h * 0.48f, r - s * 0.06f, b);
                    cv.drawPath(path, p);
                    break;
                case 4: // 设置：齿轮（圆环 + 8 齿）
                    cv.drawCircle(w * 0.5f, h * 0.5f, s * 0.20f, p);
                    cv.drawCircle(w * 0.5f, h * 0.5f, s * 0.085f, p);
                    for (int i = 0; i < 8; i++) {
                        double ang = i * Math.PI / 4.0;
                        float x1 = (float) (w * 0.5f + Math.cos(ang) * s * 0.26f);
                        float y1 = (float) (h * 0.5f + Math.sin(ang) * s * 0.26f);
                        float x2 = (float) (w * 0.5f + Math.cos(ang) * s * 0.38f);
                        float y2 = (float) (h * 0.5f + Math.sin(ang) * s * 0.38f);
                        cv.drawLine(x1, y1, x2, y2, p);
                    }
                    break;
                case 6: // ＋
                    cv.drawLine(w * 0.5f, t, w * 0.5f, b, p);
                    cv.drawLine(l, h * 0.5f, r, h * 0.5f, p);
                    break;
                case 7: // 扫码四角
                    float q = s * 0.24f;
                    cv.drawLine(l, t + q, l, t, p); cv.drawLine(l, t, l + q, t, p);
                    cv.drawLine(r - q, t, r, t, p); cv.drawLine(r, t, r, t + q, p);
                    cv.drawLine(l, b - q, l, b, p); cv.drawLine(l, b, l + q, b, p);
                    cv.drawLine(r - q, b, r, b, p); cv.drawLine(r, b, r, b - q, p);
                    break;
                case 8: // 盾
                    path.moveTo(w * 0.5f, t);
                    path.lineTo(r, t + s * 0.14f);
                    path.lineTo(r, h * 0.55f);
                    path.quadTo(r, b, w * 0.5f, b);
                    path.quadTo(l, b, l, h * 0.55f);
                    path.lineTo(l, t + s * 0.14f);
                    path.close();
                    cv.drawPath(path, p);
                    break;
                case 9: // 日志工具：三条横线 + 圆点
                    for (int i = 0; i < 3; i++) {
                        float y = t + (b - t) * (0.24f + i * 0.26f);
                        cv.drawCircle(l + s * 0.10f, y, s * 0.045f, p);
                        cv.drawLine(l + s * 0.26f, y, r, y, p);
                    }
                    break;
                case 10: // 复制：两张叠纸
                    cv.drawRoundRect(new RectF(l, t, r - s * 0.14f, b - s * 0.14f),
                            s * 0.08f, s * 0.08f, p);
                    cv.drawRoundRect(new RectF(l + s * 0.16f, t + s * 0.16f, r, b),
                            s * 0.08f, s * 0.08f, p);
                    break;
                case 11: // 刷新：圆弧 + 箭头
                    cv.drawArc(new RectF(l, t, r, b), -50, 280, false, p);
                    path.moveTo(r - s * 0.04f, t - s * 0.02f);
                    path.lineTo(r + s * 0.04f, t - s * 0.06f);
                    path.lineTo(r + s * 0.01f, t + s * 0.10f);
                    cv.drawPath(path, p);
                    break;
                case 12: // 地球：圆 + 经纬线
                    cv.drawCircle(w * 0.5f, h * 0.5f, s * 0.36f, p);
                    cv.drawOval(new RectF(w * 0.5f - s * 0.15f, t + s * 0.04f,
                            w * 0.5f + s * 0.15f, b - s * 0.04f), p);
                    cv.drawLine(l + s * 0.06f, h * 0.5f, r - s * 0.06f, h * 0.5f, p);
                    break;
                case 14: // 电源 / 启动：圆弧 + 竖线
                    cv.drawArc(new RectF(l, t, r, b), 35, 290, false, p);
                    cv.drawLine(w * 0.5f, t - s * 0.04f, w * 0.5f, h * 0.48f, p);
                    break;
                case 15: // 闪电（线性，不用 emoji）
                    path.moveTo(w * 0.56f, t);
                    path.lineTo(w * 0.30f, h * 0.54f);
                    path.lineTo(w * 0.48f, h * 0.54f);
                    path.lineTo(w * 0.42f, b);
                    path.lineTo(w * 0.70f, h * 0.44f);
                    path.lineTo(w * 0.52f, h * 0.44f);
                    path.close();
                    cv.drawPath(path, p);
                    break;
                case 16: // Wi-Fi
                    cv.drawArc(new RectF(l, t + s * 0.10f, r, b), 215, 110, false, p);
                    cv.drawArc(new RectF(l + s * 0.14f, t + s * 0.28f,
                            r - s * 0.14f, b - s * 0.04f), 225, 90, false, p);
                    cv.drawCircle(w * 0.5f, b - s * 0.12f, s * 0.055f, p);
                    break;
                case 17: // 电池
                    cv.drawRoundRect(new RectF(l, t + s * 0.20f,
                            r - s * 0.08f, b - s * 0.20f), s * 0.06f, s * 0.06f, p);
                    cv.drawRoundRect(new RectF(r - s * 0.06f, h * 0.42f,
                            r, h * 0.58f), s * 0.02f, s * 0.02f, p);
                    cv.drawLine(l + s * 0.10f, h * 0.5f, l + s * 0.26f, h * 0.5f, p);
                    cv.drawLine(l + s * 0.17f, h * 0.38f, l + s * 0.17f, h * 0.62f, p);
                    break;
                default: // 13 在线用户：双人
                    cv.drawCircle(w * 0.38f, h * 0.36f, s * 0.12f, p);
                    path.moveTo(l, b); path.quadTo(w * 0.38f, h * 0.55f, w * 0.72f, b);
                    cv.drawPath(path, p);
                    cv.drawCircle(w * 0.72f, h * 0.32f, s * 0.09f, p);
                    break;
            }
        }
    }

    // =================================================================
    // 底部胶囊 Dock：5 个 Tab
    // =================================================================
    private View buildDock() {
        LinearLayout outer = new LinearLayout(a);
        outer.setOrientation(LinearLayout.VERTICAL);
        outer.setPadding(dp(a, 16), dp(a, 8), dp(a, 16), dp(a, 10));
        LinearLayout dock = new LinearLayout(a);
        dock.setOrientation(LinearLayout.HORIZONTAL);
        dock.setGravity(Gravity.CENTER_VERTICAL);
        dock.setBackground(round(CARD, 28));
        dock.setPadding(dp(a, 8), dp(a, 8), dp(a, 8), dp(a, 8));
        for (int i = 0; i < 5; i++) {
            final int idx = i;
            LinearLayout t = new LinearLayout(a);
            t.setOrientation(LinearLayout.VERTICAL);
            t.setGravity(Gravity.CENTER);
            t.setPadding(dp(a, 4), dp(a, 8), dp(a, 4), dp(a, 8));
            t.setClickable(true);
            IconView ic = new IconView(a, i);
            ic.setColor(0xFF4B515B);
            TextView lb = tv(LABELS[i], 12, 0xFF4B515B, false);
            lb.setGravity(Gravity.CENTER);
            lb.setPadding(0, dp(a, 3), 0, 0);
            t.addView(ic, new LinearLayout.LayoutParams(dp(a, 22), dp(a, 22)));
            t.addView(lb);
            t.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { switchTo(idx); }
            });
            press(t);
            dock.addView(t, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            tabs[i] = t; tabIcons[i] = ic; tabLabels[i] = lb;
        }
        outer.addView(dock);
        return outer;
    }

    /** 给 Activity 用的便捷方法：生成 7 天日期。 */
    public static String[] last7Days() {
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd", Locale.CHINA);
        String[] out = new String[7];
        long day = 86400000L;
        for (int i = 0; i < 7; i++) out[i] = f.format(new Date(System.currentTimeMillis() - (6 - i) * day));
        return out;
    }
}
