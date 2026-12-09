package net.lyu323.chmlfrp;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;

import java.io.File;

/**
 * v4.0.9：下载完成后**真正拉起系统安装界面**。
 *
 * 【之前为什么没拉起来】三个叠加原因：
 *  ① 用的是 ACTION_VIEW + package-archive，部分国产 ROM（OriginOS / vivo 等）
 *     只认 ACTION_INSTALL_PACKAGE，ACTION_VIEW 会静默失败或跳浏览器；
 *  ② targetSdk 35 必须声明 REQUEST_INSTALL_PACKAGES，否则系统安装器直接拒绝；
 *  ③ 没有检查「安装未知应用」开关，用户没授权时不会有任何提示。
 *
 * 现在的顺序：检查授权 → 没授权就跳系统设置页并给出明确文案 → 有授权走
 * ACTION_INSTALL_PACKAGE（失败再降级 ACTION_VIEW）→ 都失败则复制文件路径兜底。
 *
 * 与具体 ContentProvider 解耦：调用方传自己的 ApkProvider.uri()，本类只负责 Intent。
 */
public final class ApkInstaller {
    private ApkInstaller() {}

    public static final String MIME = "application/vnd.android.package-archive";

    /** Android 8+ 是否允许本 App 请求安装未知来源应用。 */
    public static boolean canInstall(Context c) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return true;
        try { return c.getPackageManager().canRequestPackageInstalls(); }
        catch (Throwable t) { return true; }
    }

    /** 跳到「安装未知应用」开关页。 */
    public static void openInstallSettings(Context c) {
        try {
            Intent i = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + c.getPackageName()));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            c.startActivity(i);
        } catch (Throwable ignored) {}
    }

    /**
     * 拉起安装。返回 null 表示已成功 startActivity；否则返回给用户看的原因。
     * 是否点「安装」仍由用户决定，不静默安装。
     */
    public static String install(Context c, Uri apkUri, File f) {
        if (apkUri == null || f == null || !f.isFile()) return "APK 文件不存在";
        if (!canInstall(c)) {
            openInstallSettings(c);
            return "需要先开启「允许安装未知应用」：已打开设置，打开后回来点「重新安装」即可";
        }
        try {
            Intent i = new Intent(Intent.ACTION_INSTALL_PACKAGE);
            i.setDataAndType(apkUri, MIME);
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            i.putExtra(Intent.EXTRA_NOT_UNKNOWN_SOURCE, true);
            i.putExtra(Intent.EXTRA_RETURN_RESULT, false);
            if (!(c instanceof android.app.Activity)) i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            c.startActivity(i);
            return null;
        } catch (Throwable t1) {
            // 少数 ROM 不认 ACTION_INSTALL_PACKAGE，降级到 ACTION_VIEW
            try {
                Intent i = new Intent(Intent.ACTION_VIEW);
                i.setDataAndType(apkUri, MIME);
                i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                        | Intent.FLAG_ACTIVITY_NEW_TASK);
                c.startActivity(i);
                return null;
            } catch (Throwable t2) {
                return "调起安装界面失败：" + t2.getClass().getSimpleName()
                        + " · APK 路径 " + f.getAbsolutePath();
            }
        }
    }
}
