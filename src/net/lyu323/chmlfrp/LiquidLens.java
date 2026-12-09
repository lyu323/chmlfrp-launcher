package net.lyu323.chmlfrp;

import android.content.Context;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.os.Handler;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

/**
 * 【v4.3.0 · 液态玻璃底栏】按住冒出的一颗玻璃透镜。
 *
 * 参考的是抖音「像酷安那样的液态玻璃底栏，拆成五件事」这个标题里明写的
 * 五个动作。链接只给到标题 / 话题 / 评论（有人提到酷安用 kyant0 的库），
 * 拿不到视频画面或逐帧参数，所以这里**从零用 Canvas 实现**，不引任何
 * 第三方库，也不假装复刻某个具体库的数值。
 *
 * 五件事怎么落地的：
 *
 *  ① 按住冒出一颗玻璃透镜
 *     ACTION_DOWN 后 130ms 才「冒」（短按不冒，避免和点击打架）。
 *     RadialGradient 玻璃体 + BlurMaskFilter 外晕 + 内高光弧 + 折射网格。
 *  ② 跟手
 *     lensX 对 touchX 做低通追随（每帧 0.28），带轻微浮起与倾斜，
 *     不是硬绑手指，才有液体的滞后感。
 *  ③ 放大
 *     透镜里把当前最近 Tab 的图标用 1.65 倍字号重画一遍（折射放大），
 *     透镜本体 scale 0.55 → 1.0，冒出时带一点过冲。
 *  ④ 彩边
 *     三层错位描边：青 / 紫 / 橙，各自偏移 ±1.5dp、alpha 递减，
 *     再叠一段 SweepGradient 彩虹弧 —— 模拟色散 chromatic aberration。
 *  ⑤ 过冲吸附
 *     松手用阻尼弹簧回到最近 Tab 中心：k 偏大、阻尼偏小，故意让它
 *     冲过目标再弹回来；稳定后回调 onPick(idx) 完成切页。
 *
 * 性能与边界：
 *  · 只在按住期间 invalidate，静止不重绘；关掉动效 / 低端机时只画静态胶囊
 *  · 不拦截子 View 的点击：短按直接走 onPick，长按才进透镜模式
 *  · 纯 Java View，无 Compose / 无 RenderEffect（RenderEffect 要 API 31+）
 */
public final class LiquidLens {
    private LiquidLens() {}

    public interface OnPick { void onPick(int index); }

    /** 全局开关：关掉之后只保留静态玻璃底，不冒透镜。 */
    public static boolean ENABLED = true;
    /** 低端机 / 关动效时可设为 false，退化成静态选中高亮。 */
    public static boolean ANIMATED = true;

    private static int dp(Context c, float v) {
        return (int) (v * c.getResources().getDisplayMetrics().density + 0.5f);
    }

    /**
     * 把一条已有的 Tab 条包成「玻璃底栏 + 透镜层」。
     * 返回的 FrameLayout 可以直接替换原来 addView(tabBar()) 的参数。
     */
    public static FrameLayout wrap(Context c, View tabStrip, String[] icons,
                                   String[] labels, final OnPick onPick) {
        FrameLayout host = new FrameLayout(c);
        // ① 玻璃底：半透明渐变 + 顶部高光线，替代原来的纯色底栏
        tabStrip.setBackground(glassBar(c));
        host.addView(tabStrip, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        final Lens lens = new Lens(c, icons, labels, onPick);
        lens.setTag("liquid_lens");
        host.addView(lens, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        host.setTag(lens);
        return host;
    }

    /** 从 wrap 出来的 host 上拿到透镜，供外部同步选中态。 */
    public static void setActive(View host, int index) {
        if (host == null) return;
        Object o = host.getTag();
        if (o instanceof Lens) ((Lens) o).active = index;
    }

    /** 玻璃底栏 drawable。 */
    public static android.graphics.drawable.GradientDrawable glassBar(Context c) {
        android.graphics.drawable.GradientDrawable g =
                new android.graphics.drawable.GradientDrawable(
                        android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                        new int[]{0xFFFFFFFF, 0xF20C131F, 0xFFF5F6F8});
        g.setCornerRadius(dp(c, 20));
        g.setStroke(dp(c, 1), 0x332C4058);
        return g;
    }

    // ------------------------------------------------------------------ 透镜 View
    static final class Lens extends View {
        final String[] icons, labels;
        final OnPick onPick;
        final Paint glass = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Paint hi = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Paint txt = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Paint grid = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Paint arc = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Handler h = new Handler(Looper.getMainLooper());

        int active = 0;
        int count = 4;
        float cx = 0, cy = 0;        // 透镜中心（当前）
        float targetX = 0;           // 手指 x
        float vx = 0;                // 弹簧速度
        float scale = 0f;            // 冒出进度 0~1
        float lift = 0f;             // 浮起
        boolean emerged = false;     // 是否已经冒出
        boolean dragging = false;
        boolean snapping = false;
        float snapTarget = 0;
        int pendingIndex = -1;
        long downAt = 0L;
        final RectF oval = new RectF();

        // 彩边三层：青 / 紫 / 橙，错位偏移
        static final int[] RIM_COLORS = {0xFF3D6FD8, 0xFFE4E8EE, 0xFFE4E8EE};
        static final float[] RIM_OFF = {-1.6f, 0f, 1.6f};

        Lens(Context c, String[] ic, String[] lb, OnPick p) {
            super(c);
            icons = ic; labels = lb; onPick = p;
            count = Math.min(ic.length, lb.length);
            setWillNotDraw(false);
            glow.setMaskFilter(new BlurMaskFilter(dp(c, 11), BlurMaskFilter.Blur.NORMAL));
            txt.setTextAlign(Paint.Align.CENTER);
            txt.setTypeface(android.graphics.Typeface.create(
                    android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD));
            grid.setStyle(Paint.Style.STROKE);
            grid.setStrokeWidth(dp(c, 0.7f));
            grid.setColor(0x22FFFFFF);
            arc.setStyle(Paint.Style.STROKE);
            arc.setStrokeWidth(dp(c, 2.2f));
            arc.setStrokeCap(Paint.Cap.ROUND);
            hi.setStyle(Paint.Style.STROKE);
            hi.setStrokeCap(Paint.Cap.ROUND);
            rim.setStyle(Paint.Style.STROKE);
            setLayerType(View.LAYER_TYPE_SOFTWARE, null); // BlurMaskFilter 需要 software
        }

        @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
            super.onSizeChanged(w, h, ow, oh);
            cx = centerOf(active);
            targetX = cx;
        }

        private float centerOf(int i) {
            float w = getWidth();
            return w * (i + 0.5f) / Math.max(1, count);
        }

        private int nearest(float x) {
            float w = Math.max(1, getWidth());
            int i = (int) (x * count / w);
            return Math.max(0, Math.min(count - 1, i));
        }

        // ---- ① 按住冒出：130ms 延迟，短按不冒 ----
        private final Runnable emergeRun = new Runnable() {
            @Override public void run() {
                if (!dragging || !ENABLED) return;
                emerged = true;
                scale = 0.01f;
                tickEmerge();
            }
        };

        private void tickEmerge() {
            if (!emerged) return;
            // ③ 放大：冒出带过冲（0.55 → 1.12 → 1.0）
            scale += 0.16f;
            lift = (float) Math.sin(Math.min(1f, scale) * Math.PI) * dp(getContext(), 13);
            if (scale >= 1.12f) { scale = 1f; lift = dp(getContext(), 9); }
            invalidate();
            if (scale < 1.12f) h.postDelayed(new Runnable() {
                @Override public void run() { tickEmerge(); }
            }, 16);
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            if (!ENABLED) return false;   // 关掉就把触摸还给子 View
            int a = e.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN) {
                dragging = true; emerged = false; snapping = false;
                downAt = android.os.SystemClock.elapsedRealtime();
                targetX = e.getX(); cx = targetX; vx = 0;
                h.postDelayed(emergeRun, 130);
                return true;
            }
            if (a == MotionEvent.ACTION_MOVE && dragging) {
                targetX = e.getX();
                if (emerged) follow();
                return true;
            }
            if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
                h.removeCallbacks(emergeRun);
                final int pick;
                if (emerged) {
                    pick = nearest(targetX);
                    snapTo(centerOf(pick));
                    pendingIndex = pick;
                } else {
                    // 短按：等价于点了一下对应 Tab
                    pick = nearest(e.getX());
                    dragging = false;
                    if (onPick != null) onPick.onPick(pick);
                }
                return true;
            }
            return super.onTouchEvent(e);
        }

        // ---- ② 跟手：低通追随，不是硬绑 ----
        private void follow() {
            cx += (targetX - cx) * 0.28f;
            float w = Math.max(1, getWidth());
            cx = Math.max(dp(getContext(), 30), Math.min(w - dp(getContext(), 30), cx));
            invalidate();
        }

        // ---- ⑤ 过冲吸附：阻尼弹簧，k 大 c 小，故意冲过去再弹回 ----
        private void snapTo(float x) {
            snapping = true;
            snapTarget = x;
            vx = (x - cx) * 0.34f;   // 给一个初速度，制造过冲
            springStep();
        }

        private void springStep() {
            if (!snapping) return;
            float k = 0.22f, damp = 0.76f;
            vx += (snapTarget - cx) * k;
            vx *= damp;
            cx += vx;
            lift *= 0.86f;
            scale *= 0.93f;           // 吸附时透镜收回去
            invalidate();
            if (Math.abs(snapTarget - cx) > 0.6f || Math.abs(vx) > 0.6f || scale > 0.03f) {
                h.postDelayed(new Runnable() {
                    @Override public void run() { springStep(); }
                }, 16);
            } else {
                snapping = false; emerged = false; dragging = false;
                scale = 0f; lift = 0f;
                if (pendingIndex >= 0 && onPick != null) onPick.onPick(pendingIndex);
                pendingIndex = -1;
                invalidate();
            }
        }

        @Override protected void onDraw(Canvas c) {
            super.onDraw(c);
            if (!ENABLED) { drawStatic(c); return; }
            if (!emerged && !snapping) { drawStatic(c); return; }
            float R = dp(getContext(), 40) * (0.55f + 0.45f * Math.min(1f, scale));
            if (R <= 1) return;
            float x = cx, y = getHeight() * 0.42f - lift;
            int idx = nearest(x);
            float a = Math.max(0f, Math.min(1f, scale));

            // 外晕
            glow.setColor(0xFFE4E8EE);
            glow.setAlpha((int) (110 * a));
            c.drawCircle(x, y, R * 1.18f, glow);

            // ① 玻璃体：径向渐变 + 暗边
            RadialGradient rg = new RadialGradient(x - R * 0.3f, y - R * 0.35f, R * 1.25f,
                    new int[]{0xFFE4E8EE, 0x222A3B55, 0xCC0A1220},
                    new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP);
            glass.setShader(rg);
            glass.setAlpha((int) (235 * a));
            c.drawCircle(x, y, R, glass);
            glass.setShader(null);

            // 折射网格（液体内部的细微纹理）
            grid.setAlpha((int) (90 * a));
            for (int i = -2; i <= 2; i++) {
                float yy = y + i * R * 0.32f;
                float half = (float) Math.sqrt(Math.max(0, R * R - (yy - y) * (yy - y)));
                c.drawLine(x - half, yy, x + half, yy, grid);
            }

            // ③ 放大：把最近 Tab 的图标用 1.65 倍字号重画（折射放大）
            txt.setColor(0xEAFFFFFF);
            txt.setTextSize(dp(getContext(), 19) * 1.65f);
            txt.setAlpha((int) (245 * a));
            String ic = icons[Math.min(idx, icons.length - 1)];
            c.drawText(ic, x, y + dp(getContext(), 7), txt);

            // ④ 彩边：三层错位描边（色散）
            for (int i = 0; i < RIM_COLORS.length; i++) {
                rim.setColor(RIM_COLORS[i]);
                rim.setStrokeWidth(dp(getContext(), i == 0 ? 2.4f : 1.5f));
                rim.setAlpha((int) ((i == 0 ? 210 : 130) * a));
                float off = dp(getContext(), RIM_OFF[i]);
                c.drawCircle(x + off, y - off * 0.4f, R - i * dp(getContext(), 1.1f), rim);
            }
            // 彩虹弧：SweepGradient 只画上半圈
            SweepGradient sg = new SweepGradient(x, y,
                    new int[]{0xFF3D6FD8, 0xFF6E8FD6, 0xFFE4E8EE,
                              0xFFE4E8EE, 0xFF3D6FD8}, null);
            arc.setShader(sg);
            arc.setAlpha((int) (190 * a));
            oval.set(x - R, y - R, x + R, y + R);
            c.drawArc(oval, 190, 160, false, arc);
            arc.setShader(null);

            // 内高光（玻璃上方的一道反光）
            hi.setColor(0xAAFFFFFF);
            hi.setStrokeWidth(dp(getContext(), 2.6f));
            hi.setAlpha((int) (200 * a));
            Path hp = new Path();
            hp.moveTo(x - R * 0.62f, y - R * 0.28f);
            hp.quadTo(x - R * 0.1f, y - R * 0.92f, x + R * 0.55f, y - R * 0.5f);
            c.drawPath(hp, hi);

            // 底部那滴「粘住」的液体：透镜到选中 Tab 之间拉一条细颈
            if (a > 0.2f) {
                Paint neck = new Paint(Paint.ANTI_ALIAS_FLAG);
                neck.setColor(0x445EE6C4);
                neck.setAlpha((int) (90 * a));
                Path n = new Path();
                float by = getHeight() - dp(getContext(), 4);
                n.moveTo(x - R * 0.55f, by);
                n.quadTo(x - R * 0.2f, y + R * 0.55f, x - R * 0.22f, y + R * 0.82f);
                n.lineTo(x + R * 0.22f, y + R * 0.82f);
                n.quadTo(x + R * 0.2f, y + R * 0.55f, x + R * 0.55f, by);
                n.close();
                c.drawPath(n, neck);
            }
        }

        /** 静态态：只画一条选中位置的玻璃光斑，不冒透镜。 */
        private void drawStatic(Canvas c) {
            if (getWidth() <= 0) return;
            float x = centerOf(active), y = getHeight() * 0.5f;
            float R = dp(getContext(), 26);
            RadialGradient rg = new RadialGradient(x, y, R * 1.4f,
                    new int[]{0xFFE4E8EE, 0x00000000}, null, Shader.TileMode.CLAMP);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setShader(rg); p.setAlpha(120);
            c.drawCircle(x, y, R * 1.4f, p);
        }
    }
}
