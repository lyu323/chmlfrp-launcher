package net.lyu323.chmlfrp;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

/** 纯代码绘制的轻量 UI 组件 + 多主题色板。零第三方依赖。 */
public final class Ui {
    public static boolean DARK = false;
    public static boolean GLASS = false;
    public static int THEME_ID = 0;

    // ===== v4.1.0 Aurora：控制台与统一壳共用同一套色板（推倒重来）=====
    public static int BLUE       = 0xFF3D6FD8;  // 主强调：薄荷
    public static int BLUE_DARK  = 0xFF2A55B8;
    public static int BLUE_LIGHT = 0xFFE9EFFB;
    public static int BG         = 0xFFF5F6F8;
    public static int CARD       = 0xFFFFFFFF;
    public static int LINE       = 0xFFE4E8EE;
    public static int TEXT       = 0xFF151A21;
    public static int MUTED      = 0xFF6B7482;
    public static int GREEN      = 0xFF2E9E63;
    public static int RED        = 0xFFD24B4B;
    public static int LOG_BG     = 0xFFFFFFFF;
    public static int LOG_FG     = 0xFF2A3038;
    public static int INPUT_BG   = 0xFFF7F8FA;
    public static int PREVIEW_BG = 0xFFF7F8FA;
    public static int BAR_BG     = 0xFFFFFFFF;
    public static int WARN       = 0xFFC08A22;
    public static int HEADER_START = 0xFFFFFFFF;
    public static int HEADER_END   = 0xFFFFFFFF;
    public static boolean AURORA = true;

    private static int GLASS_CARD = 0;
    private static int GLASS_STROKE = 0;

    private Ui() {}

    /** v4.1.0：Aurora 主强调色（与统一壳 Design.ACCENT 同值）。 */
    public static int ACCENT() { return 0xFF3D6FD8; }

    /** 兼容旧调用。 */
    public static void apply(boolean dark) { apply(dark ? 1 : 0); }

    /** 把主题色板刷到静态色值；所有组件在 recreate 后自动跟随。 */
    public static void apply(int themeId) {
        THEME_ID = Theme.clamp(themeId);
        Theme.Def d = Theme.of(THEME_ID);
        DARK = d.dark;
        GLASS = d.glass;
        BG = d.bg;
        CARD = d.card;
        LINE = d.line;
        TEXT = d.text;
        MUTED = d.muted;
        BLUE = d.blue;
        BLUE_DARK = d.blueDark;
        BLUE_LIGHT = d.blueLight;
        GREEN = d.green;
        RED = d.red;
        LOG_BG = d.logBg;
        LOG_FG = d.logFg;
        INPUT_BG = d.inputBg;
        PREVIEW_BG = d.previewBg;
        BAR_BG = d.barBg;
        WARN = d.warn;
        HEADER_START = d.headerStart;
        HEADER_END = d.headerEnd;
        GLASS_CARD = d.glassCard;
        GLASS_STROKE = d.glassStroke;
        // v5.1.0：三仓库统一渲染，历史主题保留可选但一律浅色、非玻璃。
        DARK = false;
        GLASS = false;
        BG = 0xFFF5F6F8;
        CARD = 0xFFFFFFFF;
        LINE = 0xFFE4E8EE;
        TEXT = 0xFF151A21;
        MUTED = 0xFF6B7482;
        BLUE = 0xFF3D6FD8;
        BLUE_DARK = 0xFF2A55B8;
        BLUE_LIGHT = 0xFFE9EFFB;
        GREEN = 0xFF2E9E63;
        RED = 0xFFD24B4B;
        WARN = 0xFFC08A22;
        LOG_BG = 0xFFFFFFFF;
        LOG_FG = 0xFF2A3038;
        INPUT_BG = 0xFFF7F8FA;
        PREVIEW_BG = 0xFFF7F8FA;
        BAR_BG = 0xFFFFFFFF;
        HEADER_START = 0xFFFFFFFF;
        HEADER_END = 0xFFFFFFFF;
        GLASS_CARD = 0;
        GLASS_STROKE = 0;
    }

    public static int dp(Context c, float v) {
        return (int) (v * c.getResources().getDisplayMetrics().density + 0.5f);
    }

    public static GradientDrawable round(int fill, int radiusDp, Context c) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(c, radiusDp));
        return g;
    }

    public static GradientDrawable roundStroke(int fill, int stroke, int w, int radiusDp, Context c) {
        GradientDrawable g = round(fill, radiusDp, c);
        g.setStroke(GLASS ? Math.max(w, dp(c, 1)) : w, stroke);
        return g;
    }


    /* ==================== v4.0.8 UI 优化（三个仓库同步） ==================== */

    /**
     * hero 渐变卡：把「本轮新东西」提到设置页第一眼。
     * 用主题色 HEADER_START / HEADER_END，浅色与深色主题都清晰。
     */
        public static LinearLayout heroCard(Context c, String title, String sub) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setBackground(roundStroke(0xFFFFFFFF, 0xFFE4E8EE, 1, 18, c));
        l.setPadding(dp(c, 18), dp(c, 16), dp(c, 18), dp(c, 16));
        TextView t = new TextView(c);
        t.setText(title);
        t.setTextSize(18);
        t.setTextColor(0xFF151A21);
        t.setTypeface(null, Typeface.BOLD);
        l.addView(t);
        TextView s = new TextView(c);
        s.setText(sub);
        s.setTextSize(13);
        s.setTextColor(0xFF6B7482);
        s.setPadding(0, dp(c, 6), 0, 0);
        l.addView(s);
        return l;
    }

    /** 圆角徽章：版本号 / 状态标签，替代一行灰字。 */
        public static TextView chip(Context c, String s) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(12);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setTextColor(0xFF2A55B8);
        t.setBackground(round(0xFFE9EFFB, 8, c));
        t.setPadding(dp(c, 10), dp(c, 5), dp(c, 10), dp(c, 5));
        return t;
    }

    /** 带左侧色条的分区标题，层级比原来的 section() 更清楚。 */
        public static TextView sectionBar(Context c, String s) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(15);
        t.setTextColor(0xFF3D6FD8);
        t.setTypeface(null, Typeface.BOLD);
        return t;
    }

    /** 弹窗内容区最大高度：屏高 58%，夹在 180~430dp（对齐统一壳 v4.0.7 的修法）。 */
    public static int bodyHeight(Context c) {
        int h = (int) (c.getResources().getDisplayMetrics().heightPixels * 0.58f);
        int lo = dp(c, 180), hi = dp(c, 430);
        return h < lo ? lo : (h > hi ? hi : h);
    }

    /** 卡片：玻璃主题用半透明填充 + 高光描边 + 阴影，模拟液态玻璃折射。 */
        public static LinearLayout card(Context c) {
        // v5.1.0：白卡、细线、大圆角、足留白，无渐变无投影。
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setBackground(roundStroke(0xFFFFFFFF, 0xFFE4E8EE, 1, 18, c));
        l.setElevation(0);
        int p = dp(c, 18);
        l.setPadding(p, p, p, p);
        return l;
    }

    private static int tint(int c, int add) {
        int a = c >>> 24;
        int r = Math.min(255, ((c >> 16) & 255) + ((add >> 16) & 255));
        int g = Math.min(255, ((c >> 8) & 255) + ((add >> 8) & 255));
        int b = Math.min(255, (c & 255) + (add & 255));
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    /** 玻璃主题下的小面板（域名块、预览块）。 */
    public static GradientDrawable panel(Context c, int radiusDp) {
        if (GLASS) {
            GradientDrawable g = new GradientDrawable();
            g.setColor(GLASS_CARD);
            g.setCornerRadius(dp(c, radiusDp));
            g.setStroke(dp(c, 1), GLASS_STROKE);
            return g;
        }
        return round(PREVIEW_BG, radiusDp, c);
    }

        public static TextView section(Context c, String s) {
        // v5.1.0：分组标题改纯文字，去掉竖条与符号。
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(15);
        t.setTypeface(null, Typeface.BOLD);
        t.setTextColor(0xFF3D6FD8);
        t.setPadding(dp(c, 2), dp(c, 16), 0, dp(c, 8));
        return t;
    }

    // ---------------------------------------------------------- OriginOS 风组件

    /** 大标题 + 右上角胶囊标签（对齐系统「高级功能」页头）。 */
    public static LinearLayout osTitle(Context c, String title, String chip) {
        LinearLayout r = new LinearLayout(c);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(android.view.Gravity.CENTER_VERTICAL);
        TextView t = new TextView(c);
        t.setText(title);
        t.setTextSize(24);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setTextColor(TEXT);
        r.addView(t, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        if (chip != null && chip.length() > 0) r.addView(osChip(c, chip));
        return r;
    }

    /** 右上角小胶囊（紫底白字）。 */
    public static TextView osChip(Context c, String s) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(11);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setTextColor(0xFFFFFFFF);
        t.setBackground(round(alpha(BLUE, 0xCC), 12, c));
        int p = dp(c, 10);
        t.setPadding(p, dp(c, 5), p, dp(c, 5));
        return t;
    }

    /** 💡 / ⚠️ 提示条：浅灰圆角底 + 灰蓝说明文字。kind 0=提示 1=警告 2=说明 */
        public static TextView osTip(Context c, String s, int kind) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(13);
        t.setTextColor(kind == 1 ? 0xFFC08A22 : 0xFF3A424C);
        t.setLineSpacing(dp(c, 3), 1f);
        t.setBackground(round(0xFFF7F8FA, 10, c));
        int p = dp(c, 14);
        t.setPadding(p, p, p, p);
        return t;
    }

    /** 分组行：主标题 + 副标题 + 右侧灰字 / 开关，底部细分割线。 */
        public static LinearLayout osRow(Context c, String title, String sub,
                                     String right, boolean showDivider) {
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        int p = dp(c, 16);
        row.setPadding(p, p, p, p);

        LinearLayout tx = new LinearLayout(c);
        tx.setOrientation(LinearLayout.VERTICAL);
        TextView n = new TextView(c);
        n.setText(title);
        n.setTextSize(16);
        n.setTextColor(0xFF151A21);
        tx.addView(n);
        if (sub != null && sub.length() > 0) {
            TextView d = new TextView(c);
            d.setText(sub);
            d.setTextSize(13);
            d.setTextColor(0xFF6B7482);
            d.setPadding(0, dp(c, 4), 0, 0);
            tx.addView(d);
        }
        row.addView(tx, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        if (right != null && right.length() > 0) {
            TextView v = new TextView(c);
            v.setText(right);
            v.setTextSize(14);
            v.setTextColor(0xFF6B7482);
            row.addView(v);
        }
        if (showDivider) {
            View div = new View(c);
            div.setBackgroundColor(0xFFE4E8EE);
            LinearLayout wrap = new LinearLayout(c);
            wrap.setOrientation(LinearLayout.VERTICAL);
            wrap.addView(row, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT));
            wrap.addView(div, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, Math.max(1, dp(c, 1))));
            return wrap;
        }
        return row;
    }

    /** 胶囊开关：空心圆 / 实心圆，点击切换。 */
    public static TextView osSwitch(Context c, boolean on) {
        TextView t = new TextView(c);
        t.setText(on ? "●" : "○");
        t.setTextSize(22);
        t.setTextColor(on ? BLUE : MUTED);
        t.setPadding(dp(c, 8), dp(c, 2), dp(c, 2), dp(c, 2));
        t.setTag(Boolean.valueOf(on));
        t.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                boolean now = !Boolean.TRUE.equals(v.getTag());
                v.setTag(Boolean.valueOf(now));
                ((TextView) v).setText(now ? "●" : "○");
                ((TextView) v).setTextColor(now ? BLUE : MUTED);
            }
        });
        return t;
    }

        public static TextView label(Context c, String s) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(14);
        t.setTextColor(0xFF6B7482);
        return t;
    }

        public static EditText edit(Context c, String hint, int minLines, boolean mono, boolean secret) {
        EditText e = new EditText(c);
        e.setHint(hint);
        e.setTextSize(15);
        e.setTextColor(0xFF151A21);
        e.setHintTextColor(0xFF9AA2AE);
        e.setBackground(roundStroke(0xFFFFFFFF, 0xFFE4E8EE, 1, 10, c));
        int p = dp(c, 14);
        e.setPadding(p, p, p, p);
        e.setSingleLine(minLines <= 1);
        if (minLines > 1) e.setMinLines(minLines);
        if (mono) e.setTypeface(Typeface.MONOSPACE);
        if (secret) e.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        return e;
    }

    public static StateListDrawable btnBg(Context c, int fill, int pressed, int disabled, int radius) {
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{-android.R.attr.state_enabled}, round(disabled, radius, c));
        s.addState(new int[]{android.R.attr.state_pressed}, round(pressed, radius, c));
        s.addState(new int[]{}, round(fill, radius, c));
        return s;
    }

    /** style: 0=主按钮(蓝底白字) 1=次按钮(描边蓝字) 2=中性(描边灰字) 3=危险(描边红字) */
        public static Button button(Context c, String text, int style, View.OnClickListener l) {
        // v5.1.0：统一按钮。主操作蓝底白字，其余白底细线深字，不再有彩色描边。
        Button b = new Button(c);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(15f);
        b.setMaxLines(2);
        b.setLineSpacing(dp(c, 2), 1f);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setMinHeight(dp(c, 48));
        b.setPadding(dp(c, 14), dp(c, 10), dp(c, 14), dp(c, 10));
        b.setOnClickListener(l);
        b.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        int fill = style == 0 ? 0xFF3D6FD8 : 0xFFFFFFFF;
        int stroke = style == 0 ? 0xFF3D6FD8 : 0xFFE4E8EE;
        int txt = style == 0 ? 0xFFFFFFFF : 0xFF151A21;
        int sw = style == 0 ? 0 : 1;
        int radius = 12;
        GradientDrawable n = roundStroke(fill, stroke, sw, radius, c);
        GradientDrawable p = roundStroke(style == 0 ? 0xFF2A55B8 : 0xFFE9EFFB,
                stroke, sw, radius, c);
        GradientDrawable d = roundStroke(0xFFF2F3F5, 0xFFE4E8EE, 1, radius, c);
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{-android.R.attr.state_enabled}, d);
        s.addState(new int[]{android.R.attr.state_pressed}, p);
        s.addState(new int[]{}, n);
        b.setBackground(s);
        b.setTextColor(new ColorStateList(
                new int[][]{new int[]{-android.R.attr.state_enabled}, new int[]{}},
                new int[]{0xFF9AA2AE, txt}));
        return b;
    }

    public static LinearLayout row(Context c, View... vs) {
        LinearLayout r = new LinearLayout(c);
        r.setOrientation(LinearLayout.HORIZONTAL);
        for (View v : vs) {
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            p.setMargins(dp(c, 3), dp(c, 3), dp(c, 3), dp(c, 3));
            r.addView(v, p);
        }
        return r;
    }

    public static LinearLayout.LayoutParams match() {
        return new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
    }

    public static LinearLayout.LayoutParams gap(Context c, int dp) {
        LinearLayout.LayoutParams p = match();
        p.setMargins(0, 0, 0, dp(c, dp));
        return p;
    }

    /** 底部 Tab 按钮。 */
        public static Button tab(Context c, String icon, String text,
                             boolean active, View.OnClickListener l) {
        Button b = new Button(c);
        b.setText(icon + "\n" + text);
        b.setAllCaps(false);
        b.setSingleLine(false);
        b.setMaxLines(2);
        b.setTextSize(12f);
        b.setLineSpacing(dp(c, 2), 1f);
        b.setTypeface(Typeface.DEFAULT);
        b.setBackground(round(active ? 0xFFE9EFFB : 0x00000000, 12, c));
        b.setTextColor(active ? 0xFF3D6FD8 : 0xFF6B7482);
        b.setMinHeight(dp(c, 56));
        b.setPadding(dp(c, 4), dp(c, 6), dp(c, 4), dp(c, 6));
        b.setOnClickListener(l);
        b.setLayoutParams(new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        return b;
    }

        public static TextView badge(Context c, String s, int color) {
        // v5.1.0：状态统一浅蓝底深蓝字，不再用彩色描边。
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(12);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setTextColor(0xFF2A55B8);
        t.setBackground(round(0xFFE9EFFB, 8, c));
        t.setPadding(dp(c, 10), dp(c, 4), dp(c, 10), dp(c, 4));
        return t;
    }

    /** 主题预览用的小色块。 */
    public static GradientDrawable swatch(Context c, int color, int radiusDp) {
        GradientDrawable g = round(color, radiusDp, c);
        g.setStroke(dp(c, 1), 0x33000000);
        return g;
    }

    public static int alpha(int color, int a) {
        return (a << 24) | (color & 0x00FFFFFF);
    }
}
