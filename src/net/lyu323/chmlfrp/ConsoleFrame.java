package net.lyu323.chmlfrp;

/*
 * ConsoleFrame · v4.3.6 新 UI 架构
 * ============================================================================
 * 给新手的一句话：这个类就是「页面的骨架」，和统一启动器的 UiFrame 是同一套
 * 设计 —— 顶部标题栏 + 4 个页面（切页只切显示/隐藏，不重建 View）+ 底部
 * 悬浮玻璃 Dock。以前每个控制台各自在 Activity 里手搓 LinearLayout /
 * ScrollView / header / bottomBar，四份代码长得不一样、状态栏处理也各写各的；
 * 现在全部收拢到这里，四个控制台（内嵌 chm/cpo + 独立 chm/cpo）共用同一份。
 *
 * 视觉与统一壳完全对齐（Aurora 2 色板）：
 *   · 深色背景、深蓝玻璃卡、薄荷强调色、渐变竖条分组标题
 *   · 底部导航由 GlassDock.wrap 提供悬浮胶囊（五个 APK 同一份模板）
 *   · 启动/停止操作条放在胶囊上方的一张玻璃卡里，不再贴底硬条
 *
 * 关键约束：切页**不重建 View**。状态卡、输入框、日志、计时器都在各自的
 * ScrollView 里，切回来内容还在。
 *
 * 业务功能 100% 不动：各 Activity 仍调用自己原来的 statusCard() / configCard()
 * / buildPage() / bottomBar() / tabBar()，只是把结果挂进本骨架的槽位。
 */

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

public final class ConsoleFrame {
    private ConsoleFrame() {}

    // ---- Aurora 2 色板：与统一壳 Design / GlassDock 完全一致 ----
    public static final int BG      = 0xFF080C13;
    public static final int CARD    = 0xE6162436;
    public static final int CARD_HI = 0xE62A3C52;
    public static final int TEXT    = 0xFFEAF2FF;
    public static final int MUTED   = 0xFF94AAC4;
    public static final int ACCENT  = 0xFF5EE6C4;
    public static final int FAINT   = 0xFF627A96;
    public static final int LINE    = 0x335EE6C4;

    public static int dp(Context c, float v) {
        return (int) (v * c.getResources().getDisplayMetrics().density + 0.5f);
    }

    /** 页面骨架的句柄。Activity 持有它，把内容挂进各个槽位。 */
    public static final class Frame {
        public final FrameLayout root;            // setContentView 用
        public final FrameLayout backdrop;        // 最底层：玻璃光斑 / 主题背景
        public final LinearLayout column;         // 竖列：appBar / content / action / nav
        public final LinearLayout appBarSlot;     // 顶部标题栏（Activity 的 header）
        public final FrameLayout content;         // 4 个 ScrollView 叠放
        public final ScrollView[] scrolls = new ScrollView[4];
        public final LinearLayout[] pages = new LinearLayout[4];
        public final LinearLayout actionSlot;     // 启动/停止操作条（玻璃卡）
        public final LinearLayout navSlot;        // GlassDock.wrap 的返回 View
        private int current = 0;

        Frame(FrameLayout r, FrameLayout b, LinearLayout col, LinearLayout a,
              FrameLayout ct, LinearLayout act, LinearLayout n) {
            root = r; backdrop = b; column = col; appBarSlot = a;
            content = ct; actionSlot = act; navSlot = n;
        }
        /** 切页只切 visibility，绝不 removeAllViews / 重建。 */
        public void select(int i) {
            if (i < 0 || i > 3) return;
            current = i;
            for (int k = 0; k < 4; k++)
                scrolls[k].setVisibility(k == i ? View.VISIBLE : View.GONE);
        }
        public int current() { return current; }
    }

    /** 建骨架。四个页面默认只显示第 0 页。 */
    public static Frame build(Context c) {
        FrameLayout root = new FrameLayout(c);
        root.setBackgroundColor(BG);
        root.setClipChildren(false);       // 让中间＋能冒出胶囊上缘

        // 最底层背景槽：chm 的 GlassBackground 放这里，不与内容争层级
        FrameLayout backdrop = new FrameLayout(c);
        root.addView(backdrop, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout column = new LinearLayout(c);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setFitsSystemWindows(true);
        // Android 15+ 强制 edge-to-edge：把系统栏安全区转成 padding，
        // 标题不会压到挖孔 / 状态栏，底栏不会被手势条盖住。
        if (Build.VERSION.SDK_INT >= 35) {
            column.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
                @Override public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                    v.setPadding(0, insets.getSystemWindowInsetTop(),
                            0, insets.getSystemWindowInsetBottom());
                    return insets;
                }
            });
        }
        root.addView(column, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        // ---- 顶部 AppBar 槽 ----
        LinearLayout appBar = new LinearLayout(c);
        appBar.setOrientation(LinearLayout.VERTICAL);
        column.addView(appBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        // ---- 内容区：4 个 ScrollView 叠放 ----
        FrameLayout content = new FrameLayout(c);
        column.addView(content, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // ---- 操作条槽：启动/停止放进一张 Aurora 玻璃卡，悬在 Dock 上方 ----
        LinearLayout action = new LinearLayout(c);
        action.setOrientation(LinearLayout.HORIZONTAL);
        GradientDrawable ag = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{CARD_HI, CARD});
        ag.setCornerRadius(dp(c, 20));
        ag.setStroke(dp(c, 1), LINE);
        action.setBackground(ag);
        action.setPadding(dp(c, 10), dp(c, 8), dp(c, 10), dp(c, 8));
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        alp.setMargins(dp(c, 14), dp(c, 4), dp(c, 14), dp(c, 4));
        column.addView(action, alp);

        // ---- 导航槽：由 Activity 放 GlassDock.wrap(...) ----
        LinearLayout nav = new LinearLayout(c);
        nav.setOrientation(LinearLayout.VERTICAL);
        nav.setClipChildren(false);
        column.addView(nav, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        Frame f = new Frame(root, backdrop, column, appBar, content, action, nav);
        for (int i = 0; i < 4; i++) {
            ScrollView sv = new ScrollView(c);
            sv.setFillViewport(true);
            sv.setVisibility(i == 0 ? View.VISIBLE : View.GONE);
            LinearLayout page = new LinearLayout(c);
            page.setOrientation(LinearLayout.VERTICAL);
            // 底部留 92dp：滚动内容能从半透明玻璃胶囊下面透出来
            page.setPadding(dp(c, 16), dp(c, 14), dp(c, 16), dp(c, 92));
            sv.addView(page, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));
            content.addView(sv, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));
            f.scrolls[i] = sv; f.pages[i] = page;
        }
        return f;
    }

    // ================================================================ 统一视觉组件
    // 旧页面继续走 Ui.*，但 Ui 的色板与 section()/card() 已在 v4.3.6 对齐到
    // 同一套 Aurora 值，所以新架构与旧页面视觉一致。下面给新写的页面用。

    /** 玻璃卡片：与统一壳 card() 同款。 */
    public static LinearLayout card(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable g = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{CARD_HI, CARD});
        g.setCornerRadius(dp(c, 20));
        g.setStroke(dp(c, 1), LINE);
        l.setBackground(g);
        l.setPadding(dp(c, 16), dp(c, 14), dp(c, 16), dp(c, 14));
        return l;
    }

    /** 分组标题：左侧 3dp 薄荷竖条（与统一 UiFrame.groupTitle 一致）。 */
    public static LinearLayout section(Context c, String s) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        View bar = new View(c);
        GradientDrawable g = new GradientDrawable();
        g.setColor(ACCENT); g.setCornerRadius(dp(c, 2));
        bar.setBackground(g);
        l.addView(bar, new LinearLayout.LayoutParams(dp(c, 3), dp(c, 15)));
        TextView t = new TextView(c);
        t.setText("  " + s); t.setTextSize(13); t.setTextColor(TEXT);
        t.setTypeface(null, Typeface.BOLD);
        l.addView(t);
        return l;
    }

    /** 行式菜单：代替满屏等高按钮。 */
    public static TextView row(Context c, String label, View.OnClickListener a) {
        TextView t = new TextView(c);
        t.setText("  " + label + "   ›");
        t.setTextSize(13.5f); t.setTextColor(TEXT);
        t.setPadding(dp(c, 10), dp(c, 13), dp(c, 10), dp(c, 13));
        GradientDrawable g = new GradientDrawable();
        g.setColor(0x00182638); g.setCornerRadius(dp(c, 12));
        t.setBackground(g);
        t.setOnClickListener(a);
        return t;
    }

    /** 页面大标题。 */
    public static TextView pageTitle(Context c, String s) {
        TextView t = new TextView(c);
        t.setText(s); t.setTextSize(21); t.setTextColor(TEXT);
        t.setTypeface(null, Typeface.BOLD);
        return t;
    }

    /** 页面副标题。 */
    public static TextView pageSub(Context c, String s) {
        TextView t = new TextView(c);
        t.setText(s); t.setTextSize(11.5f); t.setTextColor(MUTED);
        t.setLineSpacing(dp(c, 2), 1f);
        return t;
    }

    /** 浅色说明块。 */
    public static TextView tip(Context c, String s) {
        TextView t = new TextView(c);
        t.setText(s); t.setTextSize(11); t.setTextColor(FAINT);
        t.setLineSpacing(dp(c, 2), 1f);
        t.setPadding(dp(c, 4), dp(c, 8), dp(c, 4), dp(c, 8));
        return t;
    }
}
