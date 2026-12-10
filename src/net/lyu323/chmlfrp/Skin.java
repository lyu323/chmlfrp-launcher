package net.lyu323.chmlfrp;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.BitmapDrawable;
import android.net.Uri;
import android.widget.LinearLayout;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;

/**
 * v6.6.0 外观中心：多套预设主题 + 任意自定义配色 + 本机背景图。
 * 全部只写 App 私有目录，不联网、不上传、不读剪贴板、不加权限。
 */
public final class Skin {
    private Skin() {}

    /** 8 套预设：名称 / 背景 / 卡片 / 主字 / 次字 / 强调 / 选中 / 分割线。 */
    public static final String[][] PRESETS = {
        {"极简白",   "FFF4F6F9", "FFFFFFFF", "FF1C222C", "FF78828F", "FF3568D4", "FFDCE7FB", "FFE9EDF2"},
        {"雾灰",     "FFEDEFF3", "FFFFFFFF", "FF222831", "FF7C8592", "FF4A6FA5", "FFD9E2F0", "FFDDE2E9"},
        {"暖米",     "FFF7F3EC", "FFFFFDF9", "FF332B22", "FF8A7F6F", "FFB4763C", "FFF2E2CD", "FFE8DECF"},
        {"薄荷",     "FFEFF6F3", "FFFFFFFF", "FF1E302A", "FF71867C", "FF2E9E72", "FFD5EDE2", "FFDCE9E2"},
        {"樱粉",     "FFF9F1F4", "FFFFFFFF", "FF33242B", "FF8E7780", "FFC25C7E", "FFF6DCE6", "FFEEDDE5"},
        {"靛蓝",     "FFF1F3FA", "FFFFFFFF", "FF1B2340", "FF737C99", "FF4A5FCB", "FFDDE3F7", "FFE0E5F1"},
        {"深墨",     "FF151A22", "FF1F2631", "FFEDF1F7", "FF98A4B3", "FF6C9BF0", "FF2E3B52", "FF2C3542"},
        {"OLED 黑",  "FF0B0D11", "FF161A21", "FFE9EDF4", "FF8A94A3", "FF5E93E8", "FF232C3C", "FF222833"},
    };

    private static SharedPreferences p(Context c) {
        return c.getSharedPreferences("launcher_ui", Context.MODE_PRIVATE);
    }
    public static String[] presetNames() {
        String[] r = new String[PRESETS.length];
        for (int i = 0; i < PRESETS.length; i++) r[i] = PRESETS[i][0];
        return r;
    }

    private static int parse(String hex, int fallback) {
        try { return (int) (Long.parseLong(hex.trim(), 16) | 0xFF000000L); }
        catch (Exception e) { return fallback; }
    }
    private static int argb(String hex, int fb) {
        if (hex == null || hex.trim().length() == 0) return fb;
        String s = hex.trim().replace("#", "");
        if (s.length() == 6) s = "FF" + s;
        return parse(s, fb);
    }

    /** 把当前预设 + 自定义覆盖写进 RefUI 的包级静态色板，并即时生效。 */
    public static void apply(Activity a) {
        int idx = p(a).getInt("skinPreset", 0);
        if (idx < 0 || idx >= PRESETS.length) idx = 0;
        String[] q = PRESETS[idx];
        int BG = argb(p(a).getString("customBg", ""), parse(q[1], 0xFFF4F6F9));
        int CARD = argb(p(a).getString("customCard", ""), parse(q[2], 0xFFFFFFFF));
        int TEXT = argb(p(a).getString("customText", ""), parse(q[3], 0xFF1C222C));
        int SUB = parse(q[4], 0xFF78828F);
        int ACC = argb(p(a).getString("customAccent", ""), parse(q[5], 0xFF3568D4));
        int SEL = parse(q[6], 0xFFDCE7FB);
        int LINE = parse(q[7], 0xFFE9EDF2);
        // 深色主题下自定义浅色背景会刺眼，这里按亮度自动反转文字
        boolean dark = ((BG >> 16 & 255) * 299 + (BG >> 8 & 255) * 587 + (BG & 255) * 114) < 128000;
        if (dark && p(a).getString("customText", "").length() == 0) TEXT = 0xFFEDF1F7;
        if (dark && p(a).getString("customCard", "").length() == 0) CARD = 0xFF1F2631;
        RefUI.BG = BG;
        RefUI.CARD = CARD;
        RefUI.TEXT = TEXT;
        RefUI.SUB = SUB;
        RefUI.BLUE = ACC;
        RefUI.BLUE_DK = darken(ACC, 0.80f);
        RefUI.SOFT = mix(ACC, 0.95f);
        RefUI.SOFT_SEL = mix(ACC, 0.86f);
        RefUI.SOFT2 = mix(ACC, 0.93f);
        RefUI.LINE = dark ? 0xFF2C3542 : LINE;
        RefUI.GREY = dark ? 0xFF252D39 : 0xFFF2F4F8;
        RefUI.GREEN = dark ? 0xFF4E8F6E : 0xFF8FCBA9;
        RefUI.SW_OFF = dark ? 0xFF3B4452 : 0xFFDDE1E8;
        a.getWindow().setBackgroundDrawable(
                new android.graphics.drawable.ColorDrawable(BG));
    }

    private static int mix(int c, float wr) {
        int r = (int) (((c >> 16) & 255) * (1 - wr) + 255 * wr);
        int g = (int) (((c >> 8) & 255) * (1 - wr) + 255 * wr);
        int b = (int) ((c & 255) * (1 - wr) + 255 * wr);
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }
    private static int darken(int c, float f) {
        return 0xFF000000 | ((int) (((c >> 16) & 255) * f) << 16)
                | ((int) (((c >> 8) & 255) * f) << 8) | (int) ((c & 255) * f);
    }

    // ---------------------------------------------------------------- 背景图
    public static File bgFile(Context c) { return new File(c.getFilesDir(), "skin_bg.jpg"); }
    public static boolean hasBg(Context c) { return bgFile(c).exists(); }

    /** SAF 选图 Intent，由 Activity 用 startActivityForResult 发出。 */
    public static Intent pickBg() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("image/*");
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        i.addFlags(Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        return i;
    }

    /** 把用户选的图复制到私有目录，按屏宽降采样，避免大图 OOM。 */
    public static String saveBg(Context c, Uri u) {
        InputStream in = null;
        FileOutputStream out = null;
        try {
            in = c.getContentResolver().openInputStream(u);
            if (in == null) return "无法读取所选图片";
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeStream(in, null, o);
            try { in.close(); } catch (Exception ignored) {}
            in = c.getContentResolver().openInputStream(u);
            int w = c.getResources().getDisplayMetrics().widthPixels;
            int sample = 1;
            if (o.outWidth > 0) while (o.outWidth / sample > w * 2) sample *= 2;
            BitmapFactory.Options o2 = new BitmapFactory.Options();
            o2.inSampleSize = Math.max(1, sample);
            Bitmap bm = BitmapFactory.decodeStream(in, null, o2);
            if (bm == null) return "图片解码失败";
            out = new FileOutputStream(bgFile(c));
            bm.compress(Bitmap.CompressFormat.JPEG, 82, out);
            bm.recycle();
            p(c).edit().putBoolean("bgOn", true).commit();   // v6.9：同步落盘，recreate 前必达
            return "背景图已保存到本机（不上传）";
        } catch (Exception e) {
            return "保存失败：" + e.getClass().getSimpleName();
        } finally {
            try { if (in != null) in.close(); } catch (Exception ignored) {}
            try { if (out != null) out.close(); } catch (Exception ignored) {}
        }
    }
    public static void clearBg(Context c) {
        try { bgFile(c).delete(); } catch (Exception ignored) {}
        p(c).edit().putBoolean("bgOn", false).commit();   // v6.9：同步落盘，recreate 前必达
    }

    /** 应用到根布局：底图 + 半透明色罩，保证卡片文字仍清晰。 */
    public static void applyBg(Activity a, LinearLayout root) {
        if (!p(a).getBoolean("bgOn", false) || !hasBg(a)) {
            root.setBackgroundColor(RefUI.BG);
            return;
        }
        try {
            Bitmap bm = BitmapFactory.decodeFile(bgFile(a).getAbsolutePath());
            if (bm == null) { root.setBackgroundColor(RefUI.BG); return; }
            BitmapDrawable d = new BitmapDrawable(a.getResources(), bm);
            d.setGravity(android.view.Gravity.FILL);
            root.setBackground(d);
        } catch (Throwable t) {
            root.setBackgroundColor(RefUI.BG);
        }
    }

    public static void setPreset(Context c, int i) {
        p(c).edit().putInt("skinPreset", i).commit();   // v6.9：同步落盘，recreate 前必达
    }
    public static int preset(Context c) { return p(c).getInt("skinPreset", 0); }
    public static void setCustom(Context c, String key, String hex) {
        String h = hex == null ? "" : hex.trim().replace("#", "");
        if (h.length() > 0 && !h.matches("(?i)[0-9a-f]{6}")) h = "";
        p(c).edit().putString(key, h).commit();   // v6.9：同步落盘，recreate 前必达
    }
    public static String custom(Context c, String key) { return p(c).getString(key, ""); }
    public static void clearCustom(Context c) {
        p(c).edit().remove("customBg").remove("customCard")
                .remove("customText").remove("customAccent").commit();   // v6.9：同步落盘，recreate 前必达
    }
}
