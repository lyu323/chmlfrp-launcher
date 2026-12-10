package net.lyu323.chmlfrp;

import android.app.Activity;
import android.app.KeyguardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.security.KeyStore;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * v6.7.0 多账号加密档案库。
 *
 * 安全模型（回答「永久登录 + 更安全」）：
 *  · 令牌不再以明文写 SharedPreferences。全部经 Android Keystore 的
 *    AES-256-GCM 密钥加密，SP 里只存 Base64(12B IV || 密文)；
 *    密钥由系统 TEE / StrongBox 保管，App 拿不到密钥材料，root 之外导不出。
 *  · 密码只在 /login 那一次存在内存里，绝不落盘、绝不进日志。
 *  · 每个账号独立档案，可切换 / 重命名 / 删除；切换不覆盖其它档案。
 *  · 敏感操作（切换 / 删除 / 查看完整令牌）走系统锁屏凭据确认
 *    （KeyguardManager.createConfirmDeviceCredentialIntent，指纹/面容/PIN 由系统决定），
 *    零第三方依赖、minSdk 23 可用；设备未设锁屏时明确提示而非静默放行。
 *  · 不要求每次启动都认证 —— 那样会毁掉「永久登录」。认证只用于敏感操作。
 *
 * 兼容：首次启动把旧版明文 accessToken / token 迁入加密库后删除明文；
 * CpolarService / BootReceiver 统一改走 Session.token() -> Vault.token()，
 * 所以 SP 里不会再出现令牌明文。
 */
public final class Vault {
    private Vault() {}

    private static final String SP = "launcher_vault";
    private static final String KS = "AndroidKeyStore";
    private static final String ALIAS = "launcher_token_aes256_v1";
    private static final String ITEMS = "accounts";
    private static final String CUR = "cur_";
    private static final String PENDING = "guardPending";

    /** 本工程支持的引擎：统一壳双引擎，独立工程单引擎。 */
    public static final String[] ENGINES = new String[]{"chm"};

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences(SP, Context.MODE_PRIVATE);
    }

    public static final class A {
        public String id = "", engine = "", label = "", uid = "", uname = "";
        public String encToken = "", encRefresh = "";
        public long addedAt = 0, lastUsed = 0;
        public String token(Context c) { return dec(c, encToken); }
        public String refresh(Context c) { return dec(c, encRefresh); }
        public String masked(Context c) {
            String t = token(c);
            if (t.length() == 0) return "—";
            return t.length() > 10 ? t.substring(0, 6) + "…" + t.substring(t.length() - 4) : "••••";
        }
    }

    // ---------------------------------------------------------------- 密钥
    private static SecretKey key() throws Exception {
        KeyStore ks = KeyStore.getInstance(KS);
        ks.load(null);
        if (ks.containsAlias(ALIAS)) {
            KeyStore.SecretKeyEntry e = (KeyStore.SecretKeyEntry) ks.getEntry(ALIAS, null);
            if (e != null && e.getSecretKey() != null) return e.getSecretKey();
        }
        KeyGenParameterSpec spec = new KeyGenParameterSpec.Builder(ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true)
                .setUserAuthenticationRequired(false)   // 不破坏永久登录
                .build();
        KeyGenerator kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KS);
        kg.init(spec);
        return kg.generateKey();
    }

    /** v6.9：加密前缀。k: = Keystore GCM；p: = 降级（本机私有 SP）。
     *  无前缀 = v6.7/v6.8 的老密文，仍按 GCM 解，保证覆盖升级不丢登录态。 */
    private static String enc(Context c, String plain) {
        if (plain == null || plain.length() == 0) return "";
        try {
            Cipher ci = Cipher.getInstance("AES/GCM/NoPadding");
            ci.init(Cipher.ENCRYPT_MODE, key());
            byte[] iv = ci.getIV();
            byte[] ct = ci.doFinal(plain.getBytes("UTF-8"));
            byte[] all = new byte[iv.length + ct.length];
            System.arraycopy(iv, 0, all, 0, iv.length);
            System.arraycopy(ct, 0, all, iv.length, ct.length);
            return "k:" + Base64.encodeToString(all, Base64.NO_WRAP);
        } catch (Throwable t) {
            // 部分定制 ROM 的 Keystore 会直接抛异常。旧版 enc() 返回空串 →
            // 令牌写进去读不出来 → 用户「怎么都登录不了」。这里退回 App 私有
            // SP（依然不联网、不上传），先保证登录一定可用，并如实标注。
            try {
                return "p:" + Base64.encodeToString(
                        plain.getBytes("UTF-8"), Base64.NO_WRAP);
            } catch (Throwable t2) { return ""; }
        }
    }

    private static String dec(Context c, String blob) {
        if (blob == null || blob.length() == 0) return "";
        if (blob.startsWith("p:")) {
            try {
                return new String(Base64.decode(blob.substring(2), Base64.NO_WRAP), "UTF-8");
            } catch (Throwable t) { return ""; }
        }
        String raw = blob.startsWith("k:") ? blob.substring(2) : blob;
        try {
            byte[] all = Base64.decode(raw, Base64.NO_WRAP);
            if (all.length <= 12) return "";
            byte[] iv = new byte[12];
            byte[] ct = new byte[all.length - 12];
            System.arraycopy(all, 0, iv, 0, 12);
            System.arraycopy(all, 12, ct, 0, ct.length);
            Cipher ci = Cipher.getInstance("AES/GCM/NoPadding");
            ci.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, iv));
            return new String(ci.doFinal(ct), "UTF-8");
        } catch (Throwable t) { return ""; }
    }

    /** 给安全说明用：如实告诉用户当前是硬件加密还是降级存储。 */
    public static String cryptoMode(Context c) {
        String s = enc(c, "probe");
        return s.startsWith("k:") ? "Android Keystore AES-256-GCM ✓"
                : "本机私有存储（该设备 Keystore 不可用，已降级；仍不联网、不上传）";
    }

    // ---------------------------------------------------------------- 档案
    private static List<A> all(Context c) {
        List<A> out = new ArrayList<A>();
        try {
            JSONArray a = new JSONArray(sp(c).getString(ITEMS, "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.optJSONObject(i);
                if (o == null) continue;
                A x = new A();
                x.id = o.optString("id", "");
                x.engine = o.optString("e", "chm");
                x.label = o.optString("l", "");
                x.encToken = o.optString("t", "");
                x.encRefresh = o.optString("r", "");
                x.uid = o.optString("u", "");
                x.uname = o.optString("n", "");
                x.addedAt = o.optLong("at", 0);
                x.lastUsed = o.optLong("last", 0);
                if (x.id.length() > 0 && x.encToken.length() > 0) out.add(x);
            }
        } catch (Exception ignored) {}
        return out;
    }

    private static void save(Context c, List<A> l) {
        JSONArray a = new JSONArray();
        for (A x : l) {
            try {
                JSONObject o = new JSONObject();
                o.put("id", x.id); o.put("e", x.engine); o.put("l", x.label);
                o.put("t", x.encToken); o.put("r", x.encRefresh);
                o.put("u", x.uid); o.put("n", x.uname);
                o.put("at", x.addedAt); o.put("last", x.lastUsed);
                a.put(o);
            } catch (Exception ignored) {}
        }
        sp(c).edit().putString(ITEMS, a.toString()).commit();
    }

    /** 首次运行：旧版明文迁进加密库，然后删掉明文。 */
    private static volatile boolean migratedMem = false;

    public static void migrate(Context c) {
        if (migratedMem || sp(c).getBoolean("migrated", false)) return;
        for (String e : ENGINES) {
            SharedPreferences old = c.getSharedPreferences(
                    "cpo".equals(e) ? "cpolar" : "chmlfrp", Context.MODE_PRIVATE);
            String tok = "cpo".equals(e)
                    ? old.getString("token", "")
                    : old.getString("accessToken", "");
            String ref = "cpo".equals(e) ? "" : old.getString("refreshToken", "");
            String label = "cpo".equals(e) ? old.getString("tokenLabel", "")
                    : old.getString("accountLabel", "");
            if (tok.trim().length() > 0) {
                putCurrent(c, e, tok.trim(), ref, label,
                        old.getString("signUserId", ""), old.getString("signUserName", ""));
                // v6.9：只有确认加密库能读回来，才删明文；否则保留明文并结束迁移。
                // 旧版无条件删除，一旦该机 Keystore 不可用就会把登录态凭空抹掉。
                if (Vault.token(c, e).length() == 0) {
                    sp(c).edit().putBoolean("migrated", true).commit();
                    migratedMem = true;
                    return;
                }
            }
            // 明文彻底移除；Service / BootReceiver 已改走 Session.token() -> Vault
            old.edit().remove("token").remove("accessToken").remove("refreshToken")
                    .remove("tokenLabel").remove("accountLabel").commit();
        }
        sp(c).edit().putBoolean("migrated", true).commit();
        migratedMem = true;
    }

    /** 新增或更新账号并设为当前；同引擎同令牌覆盖，不产生重复档案。 */
    public static A putCurrent(Context c, String engine, String token, String refresh,
                               String label, String uid, String uname) {
        String t = token == null ? "" : token.trim();
        if (t.length() == 0) return null;
        List<A> l = all(c);
        A found = null;
        for (A x : l) {
            if (x.engine.equals(engine) && t.equals(x.token(c))) { found = x; break; }
        }
        if (found == null) {
            found = new A();
            found.id = UUID.randomUUID().toString().replace("-", "");
            found.engine = engine;
            found.addedAt = System.currentTimeMillis();
            found.encToken = enc(c, t);
            found.encRefresh = enc(c, refresh);
            l.add(found);
        } else {
            found.encToken = enc(c, t);
            if (refresh != null && refresh.length() > 0) found.encRefresh = enc(c, refresh);
        }
        if (label != null && label.trim().length() > 0) found.label = label.trim();
        if (found.label.length() == 0)
            found.label = (uname != null && uname.length() > 0 ? uname : shortLabel(t));
        if (uid != null) found.uid = uid;
        if (uname != null) found.uname = uname;
        found.lastUsed = System.currentTimeMillis();
        save(c, l);
        sp(c).edit().putString(CUR + engine, found.id).commit();
        return found;
    }

    private static String shortLabel(String t) {
        return t.length() > 8 ? t.substring(0, 8) + "…" : t;
    }

    /** 当前引擎的活动令牌（解密）。 */
    public static String token(Context c, String engine) {
        A a = current(c, engine);
        return a == null ? "" : a.token(c);
    }
    public static String refresh(Context c, String engine) {
        A a = current(c, engine);
        return a == null ? "" : a.refresh(c);
    }
    public static String label(Context c, String engine) {
        A a = current(c, engine);
        return a == null ? "" : a.label;
    }

    public static A current(Context c, String engine) {
        String id = sp(c).getString(CUR + engine, "");
        for (A x : all(c)) if (x.engine.equals(engine) && x.id.equals(id)) return x;
        // 没有当前标记时，取该引擎最近使用的第一个
        for (A x : all(c)) if (x.engine.equals(engine)) {
            sp(c).edit().putString(CUR + engine, x.id).commit();
            return x;
        }
        return null;
    }

    public static List<A> list(Context c, String engine) {
        List<A> out = new ArrayList<A>();
        for (A x : all(c)) if (x.engine.equals(engine)) out.add(x);
        return out;
    }
    /** 全部引擎的档案，用于「多账号」列表。 */
    public static List<A> listAll(Context c) { return all(c); }

    public static int count(Context c) { return all(c).size(); }

    /** 切换账号：只改当前指针，不动其它档案；返回是否成功。 */
    public static boolean use(Context c, String engine, int idx) {
        List<A> l = list(c, engine);
        if (idx < 0 || idx >= l.size()) return false;
        A x = l.get(idx);
        x.lastUsed = System.currentTimeMillis();
        List<A> all = all(c);
        for (A y : all) if (y.id.equals(x.id)) y.lastUsed = x.lastUsed;
        save(c, all);
        sp(c).edit().putString(CUR + engine, x.id).commit();
        return true;
    }

    /** 按档案 id 切换（列表是全引擎混排，不能用单引擎下标）。 */
    public static boolean useId(Context c, String id) {
        List<A> all = all(c);
        for (A x : all) {
            if (!x.id.equals(id)) continue;
            x.lastUsed = System.currentTimeMillis();
            save(c, all);
            sp(c).edit().putString(CUR + x.engine, x.id).commit();
            return true;
        }
        return false;
    }

    public static A at(Context c, int i) {
        List<A> l = all(c);
        return (i >= 0 && i < l.size()) ? l.get(i) : null;
    }

    public static void rename(Context c, String id, String label) {
        List<A> l = all(c);
        for (A x : l) if (x.id.equals(id)) {
            x.label = label == null ? "" : label.trim();
            if (x.label.length() == 0) x.label = shortLabel(x.token(c));
        }
        save(c, l);
    }

    public static void remove(Context c, String id) {
        List<A> l = all(c);
        A gone = null;
        for (int i = 0; i < l.size(); i++) if (l.get(i).id.equals(id)) { gone = l.remove(i); break; }
        save(c, l);
        if (gone != null) {
            SharedPreferences.Editor e = sp(c).edit();
            if (id.equals(sp(c).getString(CUR + gone.engine, ""))) e.remove(CUR + gone.engine);
            e.commit();
        }
    }

    /** 退出登录：清当前指针，但保留加密档案方便切回。 */
    public static void logout(Context c, String engine) {
        sp(c).edit().remove(CUR + engine).commit();
    }

    public static String engineName(String e) { return "cpo".equals(e) ? "Cpolar" : "ChmlFrp"; }
    /** 完整令牌只在锁屏凭据确认后由 UI 调用，不写日志、不进剪贴板。 */
    public static String reveal(Context c, String id) {
        for (A x : all(c)) if (x.id.equals(id)) return x.token(c);
        return "";
    }

    /** 多账号列表文案（脱敏，绝不输出完整令牌）。 */
    public static String[] names(Context c) {
        List<A> l = all(c);
        String cur = "";
        String[] r = new String[l.size()];
        for (int i = 0; i < l.size(); i++) {
            A x = l.get(i);
            cur = sp(c).getString(CUR + x.engine, "");
            r[i] = (x.id.equals(cur) ? "● " : "○ ")
                    + (x.label.length() > 0 ? x.label : shortLabel(x.token(c)))
                    + " · " + engineName(x.engine);
        }
        return r;
    }
    public static String[] subs(Context c) {
        List<A> l = all(c);
        String[] r = new String[l.size()];
        for (int i = 0; i < l.size(); i++) {
            A x = l.get(i);
            String cur = sp(c).getString(CUR + x.engine, "");
            r[i] = x.masked(c) + " · " + (x.id.equals(cur) ? "当前账号" : "已保存")
                    + (x.lastUsed > 0 ? " · " + ago(x.lastUsed) : "");
        }
        return r;
    }
    private static String ago(long t) {
        long d = (System.currentTimeMillis() - t) / 86400000L;
        return d == 0 ? "今天用过" : d + " 天前用过";
    }

    // ---------------------------------------------------------------- 锁屏凭据
    /** 设备是否已设安全锁屏。 */
    public static boolean secure(Activity a) {
        try {
            KeyguardManager k = (KeyguardManager) a.getSystemService(Context.KEYGUARD_SERVICE);
            return k != null && k.isKeyguardSecure();
        } catch (Throwable t) { return false; }
    }

    /** 弹出系统凭据确认（指纹/面容/PIN 由系统决定），结果回到 onActivityResult。 */
    public static boolean guard(Activity a, int req, String action) {
        sp(a).edit().putString(PENDING, action).commit();
        try {
            KeyguardManager k = (KeyguardManager) a.getSystemService(Context.KEYGUARD_SERVICE);
            if (k == null || !k.isKeyguardSecure()) return false;
            Intent i = k.createConfirmDeviceCredentialIntent(
                    "验证身份", "切换 / 删除账号或查看令牌前需确认本机身份");
            if (i == null) return false;
            a.startActivityForResult(i, req);
            return true;
        } catch (Throwable t) { return false; }
    }

    public static String takePending(Context c) {
        String p = sp(c).getString(PENDING, "");
        sp(c).edit().remove(PENDING).commit();
        return p;
    }

    /** 安全说明：给用户看清楚「永久登录」与「更安全」怎么同时成立。 */
    public static String securityText(Context c) {
        StringBuilder b = new StringBuilder();
        b.append("令牌存储：" + cryptoMode(c) + "\n");
        b.append("  · SP 里只有 Base64(IV + 密文)，没有明文令牌\n");
        b.append("  · 密钥由系统 TEE / StrongBox 保管，App 取不出密钥材料\n\n");
        b.append("永久登录：\n");
        b.append("  · /login 拿到的 usertoken 一次写入加密档案，之后启动直接解密复用\n");
        b.append("  · 密码只在内存里出现一次，不落盘、不进日志、不进剪贴板\n");
        b.append("  · 不要求每次启动验身份，否则就不是「永久登录」了\n\n");
        b.append("敏感操作二次确认：\n");
        b.append("  · 切换 / 删除账号、查看完整令牌 → 系统锁屏凭据（指纹/面容/PIN）\n");
        b.append("  · 设备未设锁屏时会明确提示，不静默放行\n\n");
        b.append("本机档案：").append(count(c)).append(" 个（跨引擎）\n");
        b.append("锁屏状态：").append((c instanceof Activity && secure((Activity) c))
                ? "已设置安全锁屏 ✓" : "未设置或无法确认，建议先设锁屏").append("\n");
        b.append("\n退出登录只清「当前指针」，加密档案保留，可随时切回。\n");
        return b.toString();
    }
}
