package net.lyu323.chmlfrp;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.ActivityManager;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.view.Gravity;
import android.view.MotionEvent;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.PixelCopy;
import android.view.Window;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.OvershootInterpolator;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

/**
 * 【v4.3.0 · 液态玻璃底栏】把酷安新版 Dock 的「五件事」用 Android Canvas 等价实现。
 *
 * 参考的是用户提供的视频拆解文档（抖音短链本身只返回页面壳，取不到正文）：
 *  ① 悬浮胶囊：底栏不贴底，四周留空，半透明玻璃，下面滚动内容能透出；
 *     选中项是薄荷图标 + 浅灰小胶囊高亮。
 *  ② 按压透镜：按住从选中项冒出一颗**超出胶囊上缘的水滴玻璃透镜**，松手缩回。
 *  ③ 光学特效：透镜内放大图标；边缘红/绿/蓝三通道错位描边模拟彩边；
 *     左上高光弧 + 底部柔和阴影模拟真实玻璃。
 *  ④ 跟手吸附：完全跟随手指；快速滑动时按速度把透镜**横向拉长**；松手用
 *     带过冲的弹簧动画吸附到最近图标，同时完成页面切换。
 *  ⑤ 中间「＋」：悬浮在胶囊上缘正中，**只支持点击**（一键部署 / 启动隧道），
 *     拖拽吸附时不在候选里，会被直接跳过、吸附到两侧最近图标。
 *
 * 另附参数面板（长按底栏或设置页进入）：5 个模块独立开关 + 透镜大小 /
 * 放大倍数 / 彩边强度 / 弹簧刚度，低端机自动降级。
 *
 * v4.3.4：液态玻璃透镜升级 —— API 26+ 用 PixelCopy 抓 window 像素，
 * 在水滴裁剪区做真实局部放大 + RGB 色散 + 内边缘暗角；抓图失败才降级
 * 到字形近似。LensView 强制软件层保证 clipPath 生效。悬浮胶囊视觉再细化。
 *
 * v4.3.3：按用户要求**彻底移除长按弹参数面板**（不再挂任何计时器），
 * 参数面板只从设置页 / ＋ 菜单进；胶囊视觉参照图5 应用商店悬浮栏重做
 * （28dp 圆角、双层描边、顶部高光、底部冷光、提亮选中胶囊、＋ 渐变）。
 *
 * v4.3.2 修复：普通点击底栏不再误弹参数面板（长按计时改到
 * dispatchTouchEvent 成对收发）、不再闪一下透镜（拖拽才显示）、参数面板
 * 从系统白底改深色玻璃底（亮色文字才看得清）。
 *
 * v4.3.1 修复：LensView 从 DockFrame 移到 Activity decor 的全屏 overlay。
 * v4.3.0 把它当 MATCH_PARENT 子 View 放进 WRAP_CONTENT 的 FrameLayout，
 * 把整个底栏撑成全屏高 —— 内容区被挤空、Tab 看起来跑到顶部、透镜半径
 * 按 getHeight() 算变成贯穿屏幕的巨型水滴。现在底栏高度只由 tab 条决定，
 * 透镜用固定 58dp 基准 + decor 坐标换算。
 *
 * ⚠️ 如实边界：Android View 体系拿不到「底层已绘制像素」做实时 backdrop
 * 折射，文档里的 WebGL Shader / SVG 滤镜在这里用 Canvas 的半透明玻璃层、
 * RGB 错位描边与放大重绘**近似**；不是系统级光学折射，也不需要 LSPosed /
 * 系统 API、不引任何第三方依赖。纯 Java + Android SDK，minSdk 23 可用。
 */
public final class GlassDock {
    private GlassDock() {}

    // ---- Aurora 色板（与统一壳 Design / 各控制台 Ui 一致）----
    private static final int GLASS_BG   = 0xCC101827;   // 半透明：内容可透出
    private static final int GLASS_LINE = 0x33FFFFFF;
    private static final int MINT       = 0xFF5EE6C4;
    private static final int GREY_PILL = 0xFF3A4E68;   // v4.3.3 选中项浅灰小胶囊（参照图5 提亮）
    private static final int TEXT       = 0xFFEAF2FF;
    private static final int FAINT      = 0xFF627A96;

    private static int dp(Context c, float v) {
        return (int) (v * c.getResources().getDisplayMetrics().density + 0.5f);
    }

    // ================================================================ 参数
    /** 5 个模块开关 + 4 个可调参数；每个 App 各存自己的私有 sp。 */
    public static final class Prefs {
        private final SharedPreferences sp;
        public boolean capsule, lens, optics, spring, plus;
        public int lensScale, zoom, rainbow, stiffness;
        public final boolean lowEnd;

        public static boolean isLowEnd(Context c) {
            try {
                ActivityManager am = (ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
                if (Build.VERSION.SDK_INT >= 19 && am != null && am.isLowRamDevice()) return true;
            } catch (Throwable ignored) {}
            return Runtime.getRuntime().maxMemory() < 128L * 1048576L;
        }

        public Prefs(Context c) {
            sp = c.getSharedPreferences("glass_dock", Context.MODE_PRIVATE);
            lowEnd = isLowEnd(c);
            capsule = sp.getBoolean("capsule", true);
            lens    = sp.getBoolean("lens", true);
            // 低端机默认关光学，用户仍可在参数面板手动开
            optics  = sp.getBoolean("optics", !lowEnd);
            spring  = sp.getBoolean("spring", true);
            plus    = sp.getBoolean("plus", true);
            lensScale = sp.getInt("lensScale", 118);   // 100~170，透镜大小 %
            zoom      = sp.getInt("zoom", 145);        // 110~200，放大 %
            rainbow   = sp.getInt("rainbow", 62);      // 0~100，彩边强度
            stiffness = sp.getInt("stiffness", 220);   // 120~400，过冲刚度
        }

        public void save() {
            sp.edit()
              .putBoolean("capsule", capsule).putBoolean("lens", lens)
              .putBoolean("optics", optics).putBoolean("spring", spring)
              .putBoolean("plus", plus)
              .putInt("lensScale", lensScale).putInt("zoom", zoom)
              .putInt("rainbow", rainbow).putInt("stiffness", stiffness)
              .apply();
        }
        public void reset() {
            sp.edit().clear().apply();
            capsule = true; lens = true; optics = !lowEnd; spring = true; plus = true;
            lensScale = 118; zoom = 145; rainbow = 62; stiffness = 220;
        }
        public String summary() {
            return "悬浮胶囊 " + on(capsule) + " · 按压透镜 " + on(lens)
                 + " · 光学彩边 " + on(optics) + " · 过冲吸附 " + on(spring)
                 + " · 中间＋ " + on(plus)
                 + "\n透镜 " + lensScale + "% · 放大 " + zoom + "% · 彩边 " + rainbow
                 + " · 刚度 " + stiffness
                 + (lowEnd ? "\n（检测到低内存设备，已默认关闭光学特效）" : "");
        }
        private static String on(boolean b) { return b ? "开" : "关"; }
    }

    public static Prefs prefs(Context c) { return new Prefs(c); }

    // ================================================================ ② ③ 透镜
    /**
     * 水滴玻璃透镜：铺在 Dock 上（父容器需 {@code clipChildren=false} 才能
     * 冒出胶囊上缘），自己不消费触摸，由 DockFrame 驱动。
     */
    public static final class LensView extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint txt = new Paint(Paint.ANTI_ALIAS_FLAG);
        private Prefs cfg;
        private boolean visible = false;
        private float cx = 0, cy = 0, baseRx = 0, baseRy = 0;
        private float stretch = 0f;      // 快速滑动的横向拉长 0~0.55
        private float alpha = 1f;        // 收尾渐隐
        private float scale = 1f;        // 收尾缩小
        private String icon = "";
        // v4.3.4：真·液态玻璃。抓一次 window 像素，在水滴里做局部放大 +
        // RGB 色散 + 内阴影。API 26+ 用 PixelCopy；低版本/失败降级到字形近似。
        private Bitmap backdrop = null;
        private boolean capturing = false;
        private final Paint bmp = new Paint(Paint.ANTI_ALIAS_FLAG
                | Paint.FILTER_BITMAP_FLAG);

        public LensView(Context c) {
            super(c);
            cfg = prefs(c);
            txt.setTextAlign(Paint.Align.CENTER);
            txt.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            setWillNotDraw(false);
            // clipPath(水滴) 在硬件加速下部分机型不生效，透镜强制软件层
            setLayerType(View.LAYER_TYPE_SOFTWARE, null);
        }

        /** 抓一次当前 window 内容；抓的过程中本 View 不绘制，避免自反馈。 */
        private void captureBackdrop() {
            if (Build.VERSION.SDK_INT < 26) return;
            if (!(getContext() instanceof Activity)) return;
            try {
                final Window w = ((Activity) getContext()).getWindow();
                if (w == null) return;
                View dv = w.getDecorView();
                int wpx = dv.getWidth(), hpx = dv.getHeight();
                if (wpx <= 0 || hpx <= 0) return;
                final Bitmap bm = Bitmap.createBitmap(wpx, hpx, Bitmap.Config.ARGB_8888);
                capturing = true;
                PixelCopy.request(w, new Rect(0, 0, wpx, hpx), bm,
                        new PixelCopy.OnPixelCopyFinishedListener() {
                            @Override public void onPixelCopyFinished(int result) {
                                capturing = false;
                                if (result == PixelCopy.SUCCESS) {
                                    Bitmap old = backdrop;
                                    backdrop = bm;
                                    if (old != null && !old.isRecycled()) old.recycle();
                                } else {
                                    bm.recycle();
                                }
                                postInvalidate();
                            }
                        }, new Handler(Looper.getMainLooper()));
            } catch (Throwable ignored) {
                capturing = false;
            }
        }
        public void reload(Context c) { cfg = prefs(c); }

        /** 冒出一颗透镜。x/y 是 DockFrame 局部坐标。 */
        public void show(float x, float y, String glyph, float itemH) {
            cfg = prefs(getContext());
            if (!cfg.lens) { hide(); return; }
            visible = true;
            cx = x; cy = y - dp(getContext(), 7);   // 中心略高于手指，像冒出来
            baseRx = dp(getContext(), 25) * cfg.lensScale / 100f;
            baseRy = Math.max(dp(getContext(), 30), itemH * 0.62f)
                    * cfg.lensScale / 100f;
            stretch = 0f; alpha = 1f; scale = 1f;
            icon = glyph == null ? "" : glyph;
            captureBackdrop();
            invalidate();
        }
        public void move(float x, float y, float vx) {
            if (!visible) return;
            cx = x; cy = Math.min(y - dp(getContext(), 7), cy + dp(getContext(), 14));
            // 速度越大拉得越长；同时纵向略压扁，像被拽住的一滴水
            stretch = Math.min(0.55f, Math.abs(vx) * 0.00020f);
            invalidate();
        }
        public void setAnim(float a, float s) { alpha = a; scale = s; invalidate(); }
        public void setCenterX(float x) { cx = x; invalidate(); }
        public void hide() {
            visible = false; alpha = 1f; scale = 1f; stretch = 0f;
            if (backdrop != null && !backdrop.isRecycled()) {
                backdrop.recycle(); backdrop = null;
            }
            invalidate();
        }
        public boolean isShowing() { return visible; }
        public float centerX() { return cx; }

        @Override protected void onDraw(Canvas cv) {
            super.onDraw(cv);
            if (capturing) return;          // 抓底层像素这一帧不画自己
            if (!visible || alpha <= 0f) return;
            float rx = baseRx * scale * (1f + stretch);
            float ry = baseRy * scale * (1f - stretch * 0.28f);
            if (rx < 2 || ry < 2) return;
            int a = (int) (255 * Math.max(0f, Math.min(1f, alpha)));
            float top = cy - ry;
            float bot = cy + ry;

            // 水滴 Path：顶部收成尖，底部圆润（贝塞尔近似）
            Path drop = new Path();
            float tipY = top - dp(getContext(), 9) * scale;
            drop.moveTo(cx, tipY);
            drop.cubicTo(cx - rx * 0.34f, top + ry * 0.14f,
                         cx - rx, top + ry * 0.34f,
                         cx - rx, cy);
            drop.cubicTo(cx - rx, bot - ry * 0.18f,
                         cx - rx * 0.52f, bot, cx, bot);
            drop.cubicTo(cx + rx * 0.52f, bot,
                         cx + rx, bot - ry * 0.18f,
                         cx + rx, cy);
            drop.cubicTo(cx + rx, top + ry * 0.34f,
                         cx + rx * 0.34f, top + ry * 0.14f,
                         cx, tipY);
            drop.close();

            // ③ 柔和阴影（玻璃浮起来的重量感）
            p.setStyle(Paint.Style.FILL);
            p.setShader(new RadialGradient(cx, cy, Math.max(rx, ry) * 1.25f,
                    0x00000000, 0x66000000, Shader.TileMode.CLAMP));
            p.setAlpha((int) (a * 0.42f));
            cv.drawPath(drop, p);
            p.setShader(null); p.setAlpha(a);

            // ③ 玻璃主体：中心近乎透明、边缘微白
            p.setShader(new RadialGradient(cx - rx * 0.2f, cy - ry * 0.25f,
                    Math.max(rx, ry) * 1.1f,
                    Color.argb(28, 255, 255, 255), Color.argb(92, 190, 225, 255),
                    Shader.TileMode.CLAMP));
            cv.drawPath(drop, p);
            p.setShader(null);

            // ③ v4.3.4 真·液态玻璃：把抓到的 window 底层像素按 zoom 倍
            // 局部放大画进水滴裁剪区，再做 RGB 通道错位 —— 这是真放大，
            // 不再是「把图标用大字重画一遍」的近似。抓图失败时自动降级。
            boolean realGlass = false;
            if (cfg.optics && backdrop != null && !backdrop.isRecycled()) {
                try {
                    float zoom = Math.max(1.1f, cfg.zoom / 100f);
                    float srcW = rx * 2f / zoom, srcH = ry * 2f / zoom;
                    int bw = backdrop.getWidth(), bh = backdrop.getHeight();
                    int l = Math.max(0, Math.min(bw - 1, (int) (cx - srcW / 2f)));
                    int t = Math.max(0, Math.min(bh - 1, (int) (cy - srcH / 2f)));
                    int r = Math.min(bw, Math.max(l + 1, (int) (cx + srcW / 2f)));
                    int b = Math.min(bh, Math.max(t + 1, (int) (cy + srcH / 2f)));
                    Rect src = new Rect(l, t, r, b);
                    RectF dst = new RectF(cx - rx, cy - ry, cx + rx, cy + ry);
                    int save = cv.save();
                    cv.clipPath(drop);
                    // 底层内容
                    bmp.setAlpha((int) (a * 0.62f));
                    bmp.setColorFilter(null);
                    cv.drawBitmap(backdrop, src, dst, bmp);
                    // 红/蓝通道轻微错位 → 色散（只在有彩边参数时）
                    if (cfg.rainbow > 0) {
                        float off = dp(getContext(), 1.6f) * cfg.rainbow / 100f;
                        RectF dr = new RectF(dst); dr.offset(-off, 0);
                        RectF db = new RectF(dst); db.offset(off, 0);
                        android.graphics.ColorMatrix cmR = new android.graphics.ColorMatrix(
                                new float[]{1,0,0,0,0, 0,0,0,0,0, 0,0,0,0,0, 0,0,0,1,0});
                        android.graphics.ColorMatrix cmB = new android.graphics.ColorMatrix(
                                new float[]{0,0,0,0,0, 0,0,0,0,0, 0,0,1,0,0, 0,0,0,1,0});
                        bmp.setAlpha((int) (a * 0.16f * cfg.rainbow / 100f));
                        bmp.setColorFilter(new android.graphics.ColorMatrixColorFilter(cmR));
                        cv.drawBitmap(backdrop, src, dr, bmp);
                        bmp.setColorFilter(new android.graphics.ColorMatrixColorFilter(cmB));
                        cv.drawBitmap(backdrop, src, db, bmp);
                    }
                    bmp.setColorFilter(null);
                    // 内边缘暗角：玻璃厚边
                    p.setStyle(Paint.Style.FILL);
                    p.setShader(new RadialGradient(cx, cy, Math.max(rx, ry),
                            0x00000000, 0x44081426, Shader.TileMode.CLAMP));
                    p.setAlpha(a);
                    cv.drawPath(drop, p);
                    p.setShader(null);
                    cv.restoreToCount(save);
                    realGlass = true;
                } catch (Throwable ignored) {
                    realGlass = false;
                }
            }

            // ③ 彩边：红/绿/蓝三通道错位描边模拟色散
            if (cfg.optics && cfg.rainbow > 0) {
                int rb = (int) (a * cfg.rainbow / 100f * 0.55f);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(dp(getContext(), 2.2f));
                Path r = new Path(drop);
                android.graphics.Matrix mR = new android.graphics.Matrix();
                mR.setTranslate(-dp(getContext(), 1.8f), 0); r.transform(mR);
                p.setColor(Color.argb(rb, 255, 96, 96)); cv.drawPath(r, p);
                p.setColor(Color.argb(rb, 96, 255, 150)); cv.drawPath(drop, p);
                Path b = new Path(drop);
                android.graphics.Matrix mB = new android.graphics.Matrix();
                mB.setTranslate(dp(getContext(), 1.8f), 0); b.transform(mB);
                p.setColor(Color.argb(rb, 110, 150, 255)); cv.drawPath(b, p);
            } else {
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(dp(getContext(), 1.2f));
                p.setColor(Color.argb((int) (a * 0.45f), 255, 255, 255));
                cv.drawPath(drop, p);
            }

            // ③ 左上高光弧
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(dp(getContext(), 2.4f));
            p.setColor(Color.argb((int) (a * 0.72f), 255, 255, 255));
            Path hl = new Path();
            hl.moveTo(cx - rx * 0.72f, cy - ry * 0.12f);
            hl.cubicTo(cx - rx * 0.62f, cy - ry * 0.66f,
                       cx - rx * 0.12f, cy - ry * 0.82f,
                       cx + rx * 0.18f, cy - ry * 0.76f);
            cv.drawPath(hl, p);

            // ③ 降级路径：抓不到底层像素时，把图标以更大字号重绘在透镜内
            if (!realGlass && icon.length() > 0) {
                float sz = dp(getContext(), 18) * cfg.zoom / 100f * scale;
                txt.setTextSize(sz);
                txt.setColor(Color.argb((int) (a * 0.35f), 255, 120, 120));
                cv.drawText(icon, cx - dp(getContext(), 1.2f), cy + sz * 0.34f, txt);
                txt.setColor(Color.argb((int) (a * 0.35f), 120, 150, 255));
                cv.drawText(icon, cx + dp(getContext(), 1.2f), cy + sz * 0.34f, txt);
                txt.setColor(Color.argb(a, 255, 255, 255));
                cv.drawText(icon, cx, cy + sz * 0.34f, txt);
            }
            p.setStyle(Paint.Style.FILL); p.setAlpha(255);
        }
    }

    // ================================================================ ④ 跟手 + 过冲吸附
    /** 触摸调度：DOWN 不拦截（保住普通点击），MOVE 超阈值才接管拖拽。 */
    public static final class DockFrame extends FrameLayout {
        private final LensView lens;
        private final View[] items;
        private final View.OnClickListener[] acts;
        private final Runnable onSwitch;
        private Prefs cfg;
        private float downX = 0, downY = 0, lastX = 0;
        private long lastT = 0;
        private boolean dragging = false, settling = false;
        private int activeIdx = 0;
        private String[] glyphs;
        /** 参数面板保存后由外层刷新胶囊颜色。 */
        public Runnable onPrefsChanged;
        // v4.3.3：按用户要求**移除长按弹参数面板**这个交互。
        // 参数面板仍可从「工具 → 外观与偏好」或底栏「＋」菜单进入，
        // 但底栏本身只保留「点击切页 / 拖拽吸附」，不再挂任何计时器。

        public DockFrame(Context c, LensView lv, View[] it,
                         View.OnClickListener[] ac, Runnable sw, String[] gl) {
            super(c);
            lens = lv; items = it; acts = ac; onSwitch = sw; glyphs = gl;
            cfg = prefs(c);
            setClipChildren(false);
            setClickable(true);   // 否则 onTouchEvent 收不到 MOVE/UP
        }
        public void setActive(int i) { activeIdx = i; }
        public void reload(Context c) { cfg = prefs(c); lens.reload(c); }

        /** items[] 已由 snapRoots() 映射成 inner 的直接子项，left 即相对 DockFrame 的 x。 */
        private float centerX(int i) {
            if (items == null || i < 0 || i >= items.length || items[i] == null) return getWidth() / 2f;
            return items[i].getLeft() + items[i].getWidth() / 2f;
        }

        /**
         * v4.3.1：LensView 不在 DockFrame 里，而是挂在 Activity decor 的全屏
         * overlay 上。所有触摸点必须先从「DockFrame 局部坐标」换成
         * 「decor 坐标」，否则透镜会画到屏幕左上角去。
         *
         * 为什么不放在 DockFrame 内：FrameLayout 里一个 MATCH_PARENT 子 View
         * 在父为 WRAP_CONTENT 时会把父撑满整屏 —— 这正是 v4.3.0 里
         * 「底栏跑到顶部 / 内容区全空 / 水滴拉到全屏高」的根因。
         */
        private float[] origin() {
            int[] w = new int[2], d = new int[2];
            try { getLocationInWindow(w); } catch (Throwable ignored) {}
            try {
                View dv = ((Activity) getContext()).getWindow().getDecorView();
                dv.getLocationInWindow(d);
            } catch (Throwable ignored) {}
            return new float[]{w[0] - d[0], w[1] - d[1]};
        }
        private float[] decorXY(float x, float y) {
            float[] o = origin(); return new float[]{x + o[0], y + o[1]};
        }
        private float decorX(float x) {
            float[] o = origin(); return x + o[0];
        }

        /**
         * v4.3.3：底栏不再有任何长按计时器，自然也不需要成对收发。
         * 保留 dispatchTouchEvent 只为注释说明事件流，直接交给 super。
         */
        @Override public boolean dispatchTouchEvent(MotionEvent ev) {
            return super.dispatchTouchEvent(ev);
        }

        @Override public boolean onInterceptTouchEvent(MotionEvent ev) {
            int a = ev.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN) {
                downX = lastX = ev.getX(); downY = ev.getY();
                lastT = System.currentTimeMillis();
                dragging = false; settling = false;
                // v4.3.2：普通点击不再闪一下透镜；只有真正开始拖拽才冒出。
                lens.hide();
                return false;                    // 让子 View 正常点击
            }
            if (a == MotionEvent.ACTION_MOVE && !dragging
                    && Math.abs(ev.getX() - downX) > dp(getContext(), 12)) {
                dragging = true;
                // ② 按住并拖动才冒出水滴透镜（固定 58dp 基准）
                float[] g = decorXY(ev.getX(), ev.getY());
                lens.show(g[0], g[1], glyph(nearest(ev.getX())), dp(getContext(), 58));
                return true;                     // 接管：跟手 + 吸附
            }
            return false;
        }

        @Override public boolean onTouchEvent(MotionEvent ev) {
            int a = ev.getActionMasked();
            if (a == MotionEvent.ACTION_MOVE) {
                long now = System.currentTimeMillis();
                float dt = Math.max(8f, (float) (now - lastT));
                float vx = (ev.getX() - lastX) / dt * 1000f;
                float[] g = decorXY(ev.getX(), ev.getY());
                lens.move(g[0], g[1], vx);
                lastX = ev.getX(); lastT = now;
                return true;
            }
            if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
                if (dragging && !settling) {
                    settling = true;
                    // ⑤ 候选只有 tab 项，中间「＋」不在 items 里，天然跳过
                    int to = nearest(ev.getX());
                    springTo(to);
                    return true;
                }
                lens.hide();
                dragging = false;
                return false;
            }
            return true;
        }

        private int nearest(float x) {
            int best = 0; float bd = Float.MAX_VALUE;
            for (int i = 0; i < items.length; i++) {
                if (items[i] == null) continue;
                float d = Math.abs(x - centerX(i));
                if (d < bd) { bd = d; best = i; }
            }
            return best;
        }
        private String glyph(int i) {
            if (glyphs != null && i >= 0 && i < glyphs.length) return glyphs[i];
            return "◆";
        }

        /** 过冲弹簧：ValueAnimator + OvershootInterpolator 近似 SpringAnimation。 */
        private void springTo(final int target) {
            cfg = prefs(getContext());
            final float from = lens.centerX();
            final float to = decorX(centerX(target));
            if (!cfg.spring) {
                lens.hide(); settling = false; dragging = false;
                fire(target); return;
            }
            ValueAnimator va = ValueAnimator.ofFloat(0f, 1f);
            va.setInterpolator(new OvershootInterpolator(1.55f));
            va.setDuration(Math.max(220, 520 - cfg.stiffness / 2));
            va.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override public void onAnimationUpdate(ValueAnimator an) {
                    float v = (Float) an.getAnimatedValue();
                    float x = from + (to - from) * v;
                    lens.setCenterX(x);
                    lens.setAnim(1f - Math.min(1f, Math.max(0f, v)), 1f - 0.22f * v);
                }
            });
            va.addListener(new android.animation.AnimatorListenerAdapter() {
                @Override public void onAnimationEnd(android.animation.Animator an) {
                    lens.hide(); settling = false; dragging = false;
                    fire(target);
                }
            });
            va.start();
        }
        private void fire(int idx) {
            if (acts != null && idx >= 0 && idx < acts.length && acts[idx] != null)
                try { acts[idx].onClick(items[idx]); } catch (Throwable ignored) {}
            if (onSwitch != null) try { onSwitch.run(); } catch (Throwable ignored) {}
        }
    }

    // ================================================================ ① 悬浮胶囊 + ⑤ ＋
    /**
     * 把任意「横向 tab 条」包成液态玻璃 Dock。
     *
     * @param inner  原 tabBar（背景会被清成透明，由玻璃胶囊接管）
     * @param items  每个 tab 的根 View（用于算吸附中心）
     * @param acts   每个 tab 的点击回调（拖拽吸附后也会触发）
     * @param onPlus 中间「＋」点击；传 null 则不显示
     */
    public static LinearLayout wrap(final Context c, View inner, final View[] items,
                                    final View.OnClickListener[] acts,
                                    final View.OnClickListener onPlus,
                                    final Runnable onSwitch) {
        final Prefs cfg = prefs(c);

        // ① 悬浮胶囊：四周留空 + 半透明玻璃（下面滚动内容能透出）
        final LinearLayout shell = new LinearLayout(c);
        shell.setOrientation(LinearLayout.VERTICAL);
        shell.setClipChildren(false);
        shell.setClipToPadding(false);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        // 悬浮胶囊四周留空：注意这个 margin 必须挂在「外层容器 -> shell」
        // 这一层。调用处 root.addView(...) 不带 LayoutParams 时会用默认
        // params 覆盖 shell 自己，所以 shell 直接持有 margin 会失效。
        slp.setMargins(dp(c, 14), dp(c, 6), dp(c, 14), dp(c, 12));
        shell.setPadding(dp(c, 7), dp(c, 6), dp(c, 7), dp(c, 6));

        // v4.3.3：参照图5 应用商店的悬浮胶囊 —— 更大圆角、更亮的玻璃、
        // 双层描边 + 顶部高光 + 底部柔光，四周留白更明显，像「浮」在内容上。
        final GradientDrawable glass = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{cfg.capsule ? 0xE62A3C52 : 0xFF101827,
                          cfg.capsule ? 0xE6162436 : 0xFF0B1220});
        glass.setCornerRadius(dp(c, 28));
        glass.setStroke(dp(c, 1), cfg.capsule ? 0x66B9E8FF : GLASS_LINE);
        shell.setBackground(glass);
        // 外层再套一圈极淡的光晕，纯 Canvas 近似，不依赖 RenderEffect
        shell.setElevation(dp(c, 10));

        if (inner != null) {
            inner.setBackground(null);           // 原顶部分隔线/实底去掉
            if (inner instanceof LinearLayout) ((LinearLayout) inner).setClipChildren(false);
        }

        // 直接构造真正的 DockFrame（LensView 挂 decor overlay）
        LinearLayout built = buildReal(c, shell, glass, inner, items, acts, onPlus, onSwitch, cfg);
        // v4.3.1：外层透明容器。调用处 addView 覆盖的是 outer 的 params，
        // shell 的 14dp 留白因此不会被吃掉；clipChildren 一路放开。
        final LinearLayout outer = new LinearLayout(c);
        outer.setOrientation(LinearLayout.VERTICAL);
        outer.setClipChildren(false);
        outer.setClipToPadding(false);
        outer.addView(built, slp);
        return outer;
    }

    private static LinearLayout buildReal(final Context c, final LinearLayout shell,
            final GradientDrawable glass, View inner, final View[] items,
            final View.OnClickListener[] acts, final View.OnClickListener onPlus,
            final Runnable onSwitch, final Prefs cfg) {

        final LensView lens = new LensView(c);
        lens.setClickable(false);
        lens.setFocusable(false);
        // v4.3.1：挂到 Activity decor 全屏 overlay。这样透镜可以冒出胶囊
        // 上缘、跟手画到任意位置，却完全不参与底栏的测量。
        if (c instanceof Activity) {
            ViewGroup decor = (ViewGroup) ((Activity) c).getWindow().getDecorView();
            decor.addView(lens, new ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));
            lens.bringToFront();
        }
        final String[] glyphs = new String[items == null ? 0 : items.length];
        if (items != null) for (int i = 0; i < items.length; i++) {
            glyphs[i] = glyphOf(items[i]);
        }

        // 吸附用「inner 的直接子项」，图标字形仍用原来的 Button/TextView
        final View[] snap = snapRoots(inner, items);
        final DockFrame dock = new DockFrame(c, lens, snap, acts, onSwitch, glyphs);
        dock.onPrefsChanged = new Runnable() {
            @Override public void run() {
                Prefs n = prefs(c);
                glass.setColors(n.capsule
                        ? new int[]{0xE62A3C52, 0xE6162436}
                        : new int[]{0xFF101827, 0xFF0B1220});
                glass.setStroke(dp(c, 1), n.capsule ? 0x66B9E8FF : GLASS_LINE);
                glass.invalidateSelf();
                shell.invalidate();
            }
        };
        dock.setClipChildren(false);
        dock.setClipToPadding(false);

        if (inner != null) {
            // 从原父容器摘下再塞进 DockFrame
            if (inner.getParent() instanceof ViewGroup)
                ((ViewGroup) inner.getParent()).removeView(inner);
            dock.addView(inner, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        // ① 顶部高光（玻璃胶囊的上沿反光）
        final View hi = new View(c);
        final GradientDrawable hg = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x3AFFFFFF, 0x0AFFFFFF, 0x00000000});
        hg.setCornerRadii(new float[]{dp(c,28),dp(c,28),dp(c,28),dp(c,28),0,0,0,0});
        hi.setBackground(hg);
        dock.addView(hi, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(c, 18), Gravity.TOP));
        // 底部一条极淡的冷光，让胶囊下沿不「沉」进背景
        final View lo = new View(c);
        final GradientDrawable lg = new GradientDrawable(
                GradientDrawable.Orientation.BOTTOM_TOP,
                new int[]{0x1A6EE6FF, 0x00000000});
        lo.setBackground(lg);
        dock.addView(lo, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(c, 10), Gravity.BOTTOM));
        // ② 透镜在 decor overlay（上面已 addView），这里不再放任何
        //    MATCH_PARENT 子项 —— DockFrame 高度只由 inner tab 条决定。

        shell.addView(dock, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        // ⑤ 中间「＋」：只点击，不参与拖拽吸附（不在 items 里）
        if (cfg.plus && onPlus != null) {
            final Button plus = new Button(c);
            plus.setText("＋");
            plus.setTextSize(17);
            plus.setTextColor(0xFF08131C);
            plus.setAllCaps(false);
            GradientDrawable pg = new GradientDrawable(
                    GradientDrawable.Orientation.TL_BR,
                    new int[]{0xFF7CF3D6, MINT});
            pg.setCornerRadius(dp(c, 22));
            pg.setStroke(dp(c, 2), 0x99FFFFFF);
            plus.setBackground(pg);
            plus.setPadding(0, 0, 0, dp(c, 2));
            FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(
                    dp(c, 40), dp(c, 40), Gravity.CENTER_HORIZONTAL | Gravity.TOP);
            plp.topMargin = -dp(c, 20);       // 冒出胶囊上缘
            // shell 是 LinearLayout，用外层 FrameLayout 才能负 margin；改为叠加在 dock 上
            dock.addView(plus, new FrameLayout.LayoutParams(
                    dp(c, 40), dp(c, 40), Gravity.CENTER_HORIZONTAL | Gravity.TOP));
            FrameLayout.LayoutParams fix = (FrameLayout.LayoutParams) plus.getLayoutParams();
            fix.topMargin = -dp(c, 20);
            plus.setLayoutParams(fix);
            plus.setOnClickListener(onPlus);
            plus.bringToFront();       // ＋ 在最上，透镜不绘制时不挡它
            plus.setElevation(dp(c, 8));
        }

        // v4.3.3：长按弹窗已移除，底栏只做「点击切页 / 拖拽吸附」。
        // 旧注释：
        // onLongClick 不可靠），这里只保留一个状态标记。
        // 顶部 1dp 分隔线去掉：悬浮胶囊不需要贴底硬线
        shell.setTag("glass_dock");
        return shell;
    }

    /**
     * 把 items[]（可能是 Button / TextView，藏在 tab 列内部）映射成
     * {@code inner} 的直接子 View。否则 {@code getLeft()} 是相对列容器，
     * 吸附中心会整体偏到左边 —— 这是「④ 吸附到最近图标」算错位置的根因。
     */
    private static View[] snapRoots(View inner, View[] items) {
        View[] out = new View[items == null ? 0 : items.length];
        if (items == null) return out;
        for (int i = 0; i < items.length; i++) {
            View v = items[i];
            if (v == null) continue;
            View cur = v;
            int guard = 0;
            while (cur != null && cur.getParent() != inner && guard++ < 6) {
                android.view.ViewParent pp = cur.getParent();
                cur = (pp instanceof View) ? (View) pp : null;
            }
            out[i] = (cur != null && cur.getParent() == inner) ? cur : v;
        }
        return out;
    }

    private static String glyphOf(View v) {
        if (v instanceof TextView) {
            String s = ((TextView) v).getText().toString().trim();
            if (s.length() > 0) return s.substring(0, 1);
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                String s = glyphOf(g.getChildAt(i));
                if (!s.equals("◆")) return s;
            }
        }
        return "◆";
    }

    // ================================================================ 参数面板
    /** 5 个模块独立开关 + 4 个参数；原生 AlertDialog，零依赖，5 个 APK 通用。 */
    public static void showSettings(final Context c, final Runnable onChanged) {
        final Prefs p = prefs(c);
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(c, 20), dp(c, 18), dp(c, 20), dp(c, 10));
        // v4.3.2：之前是系统 AlertDialog 白底 + Aurora 亮色文字，浅灰/薄荷
        // 字全糊在白底上看不清。整块自定义 View 改深蓝玻璃底，文字配色才成立。
        GradientDialogBg(box, c);

        TextView title = new TextView(c);
        title.setText("液态玻璃 Dock  ·  参数面板");
        title.setTextSize(17); title.setTextColor(TEXT);
        title.setTypeface(null, Typeface.BOLD);
        title.setPadding(0, 0, 0, dp(c, 2));
        box.addView(title);

        TextView tip = new TextView(c);
        tip.setText("拆解自酷安新版 Dock：悬浮胶囊 / 按压透镜 / 光学彩边 / "
                + "跟手过冲吸附 / 中间＋仅点击。长按底栏也能打开本面板。\n"
                + "⚠️ 放大与彩边是 Canvas 近似，不是系统级 backdrop 折射。");
        tip.setTextSize(11); tip.setTextColor(FAINT);
        tip.setPadding(0, dp(c, 6), 0, dp(c, 10));
        box.addView(tip);

        final CheckBox[] cbs = new CheckBox[5];
        final boolean[] vals = {p.capsule, p.lens, p.optics, p.spring, p.plus};
        String[] names = {"① 悬浮胶囊（四周留空 / 半透明透出）",
                          "② 按压水滴透镜（冒出胶囊上缘）",
                          "③ 光学特效（放大 + RGB 彩边 + 高光）",
                          "④ 跟手拉长 + 过冲弹簧吸附",
                          "⑤ 中间＋（仅点击，拖拽跳过）"};
        for (int i = 0; i < 5; i++) {
            final int k = i;
            cbs[i] = new CheckBox(c);
            cbs[i].setText(names[i]);
            cbs[i].setChecked(vals[i]);
            cbs[i].setTextColor(TEXT);
            cbs[i].setTextSize(12);
            cbs[i].setPadding(0, dp(c, 5), 0, dp(c, 5));
            box.addView(cbs[i]);
        }

        final SeekBar[] sbs = new SeekBar[4];
        final TextView[] labs = new TextView[4];
        String[] pn = {"透镜大小", "放大倍数", "彩边强度", "弹簧刚度"};
        int[] cur = {p.lensScale, p.zoom, p.rainbow, p.stiffness};
        int[] min = {100, 110, 0, 120};
        int[] max = {170, 200, 100, 400};
        for (int i = 0; i < 4; i++) {
            final int k = i;
            labs[i] = new TextView(c);
            labs[i].setText("  " + pn[i] + "：" + cur[i] + (i < 2 ? "%" : ""));
            labs[i].setTextColor(MINT); labs[i].setTextSize(11.5f);
            labs[i].setPadding(0, dp(c, 8), 0, 0);
            box.addView(labs[i]);
            sbs[i] = new SeekBar(c);
            sbs[i].setMax(max[i] - min[i]);
            sbs[i].setProgress(cur[i] - min[i]);
            box.addView(sbs[i], new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(c, 34)));
            sbs[i].setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override public void onProgressChanged(SeekBar s, int v, boolean fromUser) {
                    labs[k].setText("  " + pn[k] + "：" + (v + min[k]) + (k < 2 ? "%" : ""));
                }
                @Override public void onStartTrackingTouch(SeekBar s) {}
                @Override public void onStopTrackingTouch(SeekBar s) {}
            });
        }

        TextView info = new TextView(c);
        info.setText(p.summary());
        info.setTextSize(10.5f); info.setTextColor(FAINT);
        info.setPadding(0, dp(c, 10), 0, 0);
        box.addView(info);

        ScrollView sv = new ScrollView(c);
        sv.addView(box);
        AlertDialog.Builder b = new AlertDialog.Builder(c);
        // 不设系统 title：标题已画在深色自定义 View 里，避免白标题栏割裂
        b.setView(sv);
        b.setPositiveButton("保存并生效", new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int w) {
                p.capsule = cbs[0].isChecked(); p.lens = cbs[1].isChecked();
                p.optics = cbs[2].isChecked(); p.spring = cbs[3].isChecked();
                p.plus = cbs[4].isChecked();
                p.lensScale = sbs[0].getProgress() + min[0];
                p.zoom = sbs[1].getProgress() + min[1];
                p.rainbow = sbs[2].getProgress() + min[2];
                p.stiffness = sbs[3].getProgress() + min[3];
                p.save();
                if (onChanged != null) onChanged.run();
            }
        });
        b.setNeutralButton("恢复默认", new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int w) {
                p.reset(); p.save();
                if (onChanged != null) onChanged.run();
            }
        });
        b.setNegativeButton("关闭", null);
        final AlertDialog dlg = b.show();
        styleDialog(dlg, c);
    }

    /** 统一给弹窗铺深色玻璃底 + 染按钮文字（浅色系统主题下也清晰）。 */
    private static void GradientDialogBg(View box, Context c) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(0xFF0E1622);
        g.setCornerRadius(dp(c, 20));
        g.setStroke(dp(c, 1), 0x335EE6C4);
        box.setBackground(g);
    }
    private static void styleDialog(final AlertDialog dlg, Context c) {
        if (dlg == null || dlg.getWindow() == null) return;
        dlg.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0xFF0E1622));
        dlg.getWindow().setDimAmount(0.72f);
        // 按钮在 show() 之后才实例化，post 到队列末尾再染色
        dlg.getWindow().getDecorView().post(new Runnable() {
            @Override public void run() {
                try {
                    tint(dlg.getButton(DialogInterface.BUTTON_POSITIVE));
                    tint(dlg.getButton(DialogInterface.BUTTON_NEUTRAL));
                    tint(dlg.getButton(DialogInterface.BUTTON_NEGATIVE));
                } catch (Throwable ignored) {}
            }
        });
    }
    private static void tint(android.widget.Button b) {
        if (b != null) { b.setTextColor(MINT); b.setAllCaps(false); b.setTextSize(13); }
    }

    /** 给「选中项浅灰小胶囊」用的背景，供各控制台 switchPage 调用。 */
    public static GradientDrawable selectedPill(Context c) {
        GradientDrawable g = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xFF4A6180, 0xFF2E4159});
        g.setCornerRadius(dp(c, 14));
        g.setStroke(dp(c, 1), 0x55B9E8FF);
        return g;
    }
    /**
     * ⑤ 中间「＋」的通用点击菜单：仅点击触发，拖拽时不在吸附候选里。
     * 返回一个可直接传给 {@link #wrap} 的 OnClickListener。
     */
    public static View.OnClickListener quickPlus(final Context c,
            final String[] names, final Runnable[] actions) {
        return new View.OnClickListener() {
            @Override public void onClick(View v) {
                LinearLayout menu = new LinearLayout(c);
                menu.setOrientation(LinearLayout.VERTICAL);
                menu.setPadding(dp(c, 12), dp(c, 14), dp(c, 12), dp(c, 8));
                GradientDialogBg(menu, c);
                for (int i = 0; i < names.length; i++) {
                    final int w = i;
                    TextView it = new TextView(c);
                    it.setText("   " + names[i]);
                    it.setTextSize(14);
                    it.setTextColor(TEXT);
                    it.setPadding(dp(c, 10), dp(c, 13), dp(c, 10), dp(c, 13));
                    GradientDrawable row = new GradientDrawable();
                    row.setColor(0x00182638); row.setCornerRadius(dp(c, 12));
                    it.setBackground(row);
                    it.setOnClickListener(new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            if (actions != null && w < actions.length && actions[w] != null)
                                try { actions[w].run(); } catch (Throwable ignored) {}
                            // 用 tag 把 dialog 传进来关闭
                            Object tag = menu.getTag();
                            if (tag instanceof AlertDialog) ((AlertDialog) tag).dismiss();
                        }
                    });
                    menu.addView(it, new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT));
                }
                ScrollView sv = new ScrollView(c);
                sv.addView(menu);
                AlertDialog.Builder b = new AlertDialog.Builder(c);
                b.setView(sv);
                b.setNegativeButton("关闭", null);
                final AlertDialog dlg = b.show();
                menu.setTag(dlg);
                styleDialog(dlg, c);
            }
        };
    }

    public static int mint() { return MINT; }
    public static int faint() { return FAINT; }
}
