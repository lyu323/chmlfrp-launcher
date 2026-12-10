package net.lyu323.chmlfrp;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.widget.EditText;
import android.widget.Toast;

import java.io.File;
import java.util.ArrayList;
import java.util.List;



/**
 * v6.1.0：参考图五页框架不动，所有动作接回 v5.1.0 的真实业务。
 * UI 只画卡片；配置、Token、节点、日志、流量、内核、更新、保活都在 BIZ 段里真跑。
 */
public class MainActivity extends Activity
        implements RefUI.Actions, BizApi.UpdateUi {

    /** v6.12：UI 重构时丢掉的状态同步，补回来。Service 在后台跑，
     *  Activity 必须定时按真实进程重算，否则卡片永远停在「本机未启动」。 */
    private android.content.BroadcastReceiver stateReceiver;
    private final android.os.Handler liveHandler =
            new android.os.Handler(android.os.Looper.getMainLooper());
    private boolean liveSyncOn = false;
    private final Runnable liveTick = new Runnable() {
        public void run() {
            if (!liveSyncOn) return;
            refreshLiveState();
            liveHandler.postDelayed(this, 2000);
        }
    };

    private RefUI ui;
    private final RefUI.Data data = new RefUI.Data();
    private SharedPreferences sp;

    private final List<RefUI.Tunnel> allTunnels = new ArrayList<RefUI.Tunnel>();
    private final List<RefUI.Node> allNodes = new ArrayList<RefUI.Node>();
    private final List<RefUI.LogItem> allLogs = new ArrayList<RefUI.LogItem>();

    private static final String PREF = "launcher_v61";

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        sp = getSharedPreferences(PREF, MODE_PRIVATE);
        // v6.7：旧版明文令牌首次启动迁入 Android Keystore 加密档案
        try { Vault.migrate(this); } catch (Throwable ignored) {}
        data.dates = RefUI.last7Days();
        handleCallback(getIntent());
        loadData();
        ui = new RefUI(this, data, this);
        setContentView(ui.root());
        bizBoot();
        startLiveSync();
    }

    private void startLiveSync() {
        if (liveSyncOn) return;
        liveSyncOn = true;
        // Service 启停广播（action 用字面量，三个工程都能编译；单包靠下面的轮询）
        try {
            stateReceiver = new android.content.BroadcastReceiver() {
                @Override public void onReceive(android.content.Context c,
                                               android.content.Intent i) {
                    refreshLiveState();
                }
            };
            android.content.IntentFilter f = new android.content.IntentFilter(
                    "net.lyu323.unified.STATE");
            if (android.os.Build.VERSION.SDK_INT >= 33)
                registerReceiver(stateReceiver, f, android.content.Context.RECEIVER_EXPORTED);
            else
                registerReceiver(stateReceiver, f);
        } catch (Throwable ignored) {}
        liveHandler.postDelayed(liveTick, 2000);
    }

    private void stopLiveSync() {
        liveSyncOn = false;
        try { liveHandler.removeCallbacks(liveTick); } catch (Throwable ignored) {}
        try { if (stateReceiver != null) unregisterReceiver(stateReceiver); }
        catch (Throwable ignored) {}
        stateReceiver = null;
    }

    /** 只重算本机进程状态：不联网、不读日志、不重建列表，状态变了才重画。 */
    private void refreshLiveState() {
        try {
            boolean changed = false;
            for (RefUI.Tunnel t : allTunnels) {
                boolean now;
                try { now = FrpService.want(this0()); } catch (Throwable ignored) { continue; }
                if (now != t.running) { t.running = now; changed = true; }
            }
            // Service 判定为不可重连时写下的原因，弹一次就清掉
            String err = sp.getString("lastStartError", "");
            android.content.SharedPreferences alt =
                    getSharedPreferences("cpolar", MODE_PRIVATE);
            if (err.length() == 0) err = alt.getString("lastStartError", "");
            if (err.length() > 0) {
                sp.edit().remove("lastStartError").apply();
                alt.edit().remove("lastStartError").apply();
                toast("启动失败：" + err);
                changed = true;
            }
            if (changed && ui != null) ui.refresh();
        } catch (Throwable ignored) {}
    }

    @Override protected void onDestroy() {
        stopLiveSync();
        super.onDestroy();
    }

    @Override protected void onResume() {
        super.onResume();
        loadData();
        if (ui != null) ui.refresh();
        // v6.10：「进入 App 时自动检测」——回到前台也算进入，6h 节流防重复
        try { BizApi.autoCheckUpdate(this0()); } catch (Throwable ignored) {}
    }

    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        handleCallback(i);
    }

    // ================================================================
    // 数据装配：真实数据优先，空态用参考图同款展示数据
    // ================================================================
    private void loadData() {
        allTunnels.clear(); allNodes.clear(); allLogs.clear();
        // 账号 / 统计 / 流量 / 签到全部由 bizLoad() 从 BizApi 真实缓存填充，
        // 这里不再写任何示例值（上一版写死的邮箱、流量、时间等示例值就是这么来的）。
        try { bizLoad(); } catch (Throwable t) { t.printStackTrace(); }
        defaultTunnels();
        defaultNodes();
        loadLogs();
        defaultLogs();

        for (int i = 0; i < 5; i++) data.sw[i] = BizApi.sw(this, i);
        data.autoUpdate = BizApi.sw(this, 5);
        data.brief = sp.getBoolean("brief", true);
        data.onlyOnline = sp.getBoolean("onlyOnline", false);
        data.notOverload = sp.getBoolean("notOverload", false);
        data.dates = BizApi.last7Dates();
        data.engine = "ChmlFrp 引擎";
        applyFilters();
    }

    private void applyFilters() {
        data.nodes.clear();
        for (RefUI.Node n : allNodes) {
            if (data.onlyOnline && !"在线".equals(n.status)) continue;
            if (data.notOverload && n.load > 80) continue;
            data.nodes.add(n);
        }
        data.tunnels.clear();
        for (RefUI.Tunnel t : allTunnels) data.tunnels.add(t);
        data.logs.clear();
        for (RefUI.LogItem it : allLogs) data.logs.add(it);
    }

    /** 没有真实数据时不编示例，UI 会显示「暂无 / 先登录刷新」的空态卡。 */
    private void defaultTunnels() {}
    private void defaultNodes() {}
    private void defaultLogs() {}

    /** v6.4：真实 runtime.log + 搜索 / 只看异常 / 折叠重复过滤，末 60 行倒序。 */
    private void loadLogs() {
        File f = new File(getFilesDir(), "runtime.log");
        if (!f.exists()) return;
        StringBuilder raw = new StringBuilder();
        java.io.BufferedReader r = null;
        try {
            r = new java.io.BufferedReader(new java.io.InputStreamReader(
                    new java.io.FileInputStream(f), "UTF-8"));
            String line;
            while ((line = r.readLine()) != null) {
                if (line.trim().length() == 0) continue;
                raw.append(line).append('\n');
            }
        } catch (Exception ignored) {
        } finally {
            if (r != null) try { r.close(); } catch (Exception ignored) {}
        }
        String filtered = FeatureHub.filterLog(raw.toString(), this);
        java.util.LinkedList<String> tail = new java.util.LinkedList<String>();
        for (String l : filtered.split("\n")) {
            if (l.trim().length() == 0) continue;
            tail.addLast(l);
            if (tail.size() > 60) tail.removeFirst();
        }
        String tm = new java.text.SimpleDateFormat("HH:mm:ss",
                java.util.Locale.CHINA).format(new java.util.Date(f.lastModified()));
        for (int i = tail.size() - 1; i >= 0; i--) {
            String s = tail.get(i);
            RefUI.LogItem it = new RefUI.LogItem();
            it.title = "本机守护进程";
            it.time = tm;
            String u = s.toUpperCase(java.util.Locale.CHINA);
            it.tag = (s.contains("[错误]") || s.contains("[异常]") || u.contains("ERROR")
                    || u.contains("FAIL")) ? "ERROR"
                    : (u.contains("WARN") || s.contains("警告")) ? "WARN" : "INFO";
            it.body = s.length() > 300 ? s.substring(0, 300) : s;
            allLogs.add(it);
        }
    }

    // ================================================================
    // RefUI.Actions：全部落到真实业务
    // ================================================================
    @Override public void onStart(int idx) {
        if (idx < 0 || idx >= data.tunnels.size()) return;
        final RefUI.Tunnel t = data.tunnels.get(idx);
        // v6.11：点「启动」时如果本机还没配置，自动从官方拉一次再启动。
        // 旧版只弹一句「还没有本机配置」就结束，用户根本启动不了隧道。
        if (!t.running && Config.readCurrent(this0()).trim().length() == 0) {
                    toast("正在从官方拉取配置…");
        new Thread(new Runnable() {
            public void run() {
                String r;
                try { r = BizApi.pullConfig(this0(), t.node, t.name); }
                catch (Throwable e) { r = "拉取失败：" + e.getMessage(); }
                final String out = r;
                runOnUiThread(new Runnable() {
                    public void run() {
                        if (out.startsWith("已拉取") || out.startsWith("已生成")) {
                            toast("配置已就绪，正在启动");
                            launchTunnel(t);
                        } else {
                            confirm("无法启动", out
                                    + " 可点 ⋮ →「拉取该节点配置」，或右上角 ＋ 新建配置。", null);
                        }
                    }
                });
            }
        }).start();
            return;
        }
        launchTunnel(t);
    }

    /** 真正发启停指令；配置已就绪后才调到这里。 */
    private void launchTunnel(final RefUI.Tunnel t) {
        final boolean stopping = t.running;
        try {
            if (!bizStart(t)) return;
            toast(stopping ? "已发送停止指令" : "正在启动，稍后自动更新状态");
        } catch (Throwable ex) {
            toast("操作失败：" + ex.getMessage());
        }
        ui.refresh();
        // v6.11：两轮重画，等 Service 真正起来 / 退出后再按真实进程显示状态
        final android.os.Handler h =
                new android.os.Handler(android.os.Looper.getMainLooper());
        h.postDelayed(new Runnable() {
            public void run() {
                try { loadData(); } catch (Throwable ignored) {}
                if (ui != null) ui.refresh();
            }
        }, 1200);
        h.postDelayed(new Runnable() {
            public void run() {
                try { loadData(); } catch (Throwable ignored) {}
                if (ui != null) ui.refresh();
            }
        }, 4000);
    }

    @Override public void onRefresh() {
        bizPull(false);
    }

    @Override public void onSwitch(int which, boolean on) {
        if (which == 5) sp.edit().putBoolean("autoUpdate", on).apply();
        else sp.edit().putBoolean("sw" + which, on).apply();
        bizSwitch(which, on);
        toast(on ? "已开启" : "已关闭");
    }

    /** 用户卡右侧按钮：未登录→登录菜单；已登录未签→面板签到；已签→看状态。 */
    @Override public void onSign() { bizSign(); }

    @Override public void onAdd()          { bizAdd(); }
    @Override public void onScan()         { bizScan(); }
    @Override public void onShield()       { bizShield(); }
    @Override public void onNodeSelect(int index) { ui.showMenu(1, index); }

    @Override public void onMore(int index) { ui.showMenu(0, index); }

    @Override public void onLogTools()     { ui.showMenu(2, -1); }

    /** v6.5/v6.6：设置页 / 用户中心分组入口 → 直接打开对应功能。 */
    @Override public void onFeature(int id) {
        if (id == -1) { bizShield(); return; }
        if (id == 43 && data.account.status.length() > 0) {
            ui.showInfo("登录与刷新状态", data.account.status, new Runnable() {
                public void run() { copy("状态详情", data.account.status); toast("已复制"); }
            });
            return;
        }
        switch (id) {
            case 90: acctHome(); return;                          // v6.8：一个入口搞定登录
            case 91: acctSave(); return;                          // 兼容旧调用
            case 92: acctAdd(); return;
            case 93: acctList(true); return;
            case 94: acctDelete(); return;
            case 95: ui.showInfo("安全说明", Vault.securityText(this0()), null); return;
            case 80: bizPwdLogin(); return;                       // 官方 /login 永久登录
            case 81: detail("官方隧道详情", data.account.tunnelDetail); return;
            case 82: detail("官方节点详情", data.account.nodeDetail); return;
            case 83: detail("cpolar 配置详情", data.account.cpoDetail); return;
            case 84: skinPreset(); return;                        // 8 套主题
            case 85: skinCustom("customBg", "背景色"); return;
            case 86: skinCustom("customAccent", "强调色"); return;
            case 87: skinBgMenu(); return;
            default: featureById(id, -1);
        }
    }

    private void detail(String title, String text) {
        ui.showInfo(title, text == null || text.length() == 0
                ? "尚未刷新：点右上角 ↻ 拉取官方数据" : text, null);
    }

    /** 官方 /login：用户名或邮箱 + 密码，令牌落本机，密码不保存。 */
    private void bizPwdLogin() {
                inputLine("ChmlFrp 账号", "用户名或邮箱", "", "下一步", new TextCb() {
            public void onText(final String u) {
                if (u.trim().length() == 0) { toast("账号不能为空"); return; }
                inputPwd("密码", "只用于本次登录，不保存", new TextCb() {
                    public void onText(final String p) {
                        if (p.length() == 0) { toast("密码不能为空"); return; }
                        toast("正在登录…");
                        new Thread(new Runnable() {
                            public void run() {
                                String r;
                                try { r = Official.login(this0(), u, p); }
                                catch (Throwable t) {
                                    r = "登录失败：" + t.getMessage()
                                            + " 可改用「粘贴令牌」，不依赖登录接口。";
                                }
                                final String out = r;
                                runOnUiThread(new Runnable() {
                                    public void run() {
                                        confirm(out.startsWith("登录成功") ? "登录成功" : "登录失败",
                                                out, null);
                                        bizPull();
                                        refresh();
                                    }
                                });
                            }
                        }).start();
                    }
                });
            }
        });
    }

    private void skinPreset() {
        ui.showPick("外观主题（8 套）", Skin.presetNames(), new RefUI.PickCb() {
            public void onIndex(int i) {
                Skin.setPreset(this0(), i);
                applySkinNow("已切换：" + Skin.presetNames()[i]);
            }
        });
    }

    private void skinCustom(final String key, final String label) {
        input(label + "（6 位 HEX，留空恢复预设）", Skin.custom(this0(), key),
                new TextCb() {
            public void onText(String v) {
                Skin.setCustom(this0(), key, v);
                applySkinNow(v.trim().length() == 0 ? "已恢复预设色" : "已应用自定义色");
            }
        });
    }

    private void skinBgMenu() {
        ui.showPick("本机背景图", new String[]{"选择图片…", "清除背景图", "恢复纯色"},
                new RefUI.PickCb() {
            public void onIndex(int i) {
                if (i == 0) {
                    try { startActivityForResult(Skin.pickBg(), 6601); }
                    catch (Throwable t) { toast("无法打开图片选择器"); }
                } else if (i == 1) {
                    Skin.clearBg(this0());
                    applySkinNow("背景图已清除");
                } else {
                    Skin.clearCustom(this0());
                    Skin.clearBg(this0());
                    applySkinNow("已恢复纯色预设");
                }
            }
        });
    }

    // ================================================================
    // v6.8 登录：一个入口，登录一次自动保持，不再让用户理解「档案 / 指针」
    // ================================================================
    private void acctHome() {
        Vault.migrate(this0());
        if (Vault.count(this0()) == 0) { loginMethodMenu(); return; }
        final String cur = currentLabel();
        ui.showPickSub("账号与登录",
                new String[]{"当前：" + cur, "切换账号", "添加账号", "退出登录", "删除账号"},
                new String[]{"已保持登录，下次打开自动使用", "已保存的账号一键切换",
                             "密码登录或粘贴令牌", "清当前登录，已保存账号仍在",
                             "从本机彻底移除（需验证）"},
                new RefUI.PickCb() {
            public void onIndex(int w) {
                switch (w) {
                    case 0: toast("已保持登录，不用再输密码"); break;
                    case 1: acctSwitch(); break;
                    case 2: acctAdd(); break;
                    case 3: confirm("退出登录", "会清除当前登录状态，已保存的账号仍在，可随时切回。",
                            new Runnable() { public void run() { exitAll(); } }); break;
                    case 4: acctDelete(); break;
                }
            }
        });
    }

    private boolean hasChm() {
        for (String eng : Vault.ENGINES) if ("chm".equals(eng)) return true;
        return false;
    }

    /** 当前在用的账号名；没有就给一句引导。 */
    private String currentLabel() {
        for (String eng : Vault.ENGINES) {
            if (Vault.token(this0(), eng).length() == 0) continue;
            String l = Vault.label(this0(), eng);
            return Vault.engineName(eng) + " · " + (l.length() > 0 ? l : "已登录");
        }
        return "未选择账号";
    }

    private void acctSwitch() {
        Vault.migrate(this0());
        if (Vault.count(this0()) == 0) { acctHome(); return; }
        ui.showPickSub("切换账号", Vault.names(this0()), Vault.subs(this0()),
                new RefUI.PickCb() {
            public void onIndex(int i) {
                Vault.A a = Vault.at(this0(), i);
                if (a == null) return;
                Vault.useId(this0(), a.id);
                refresh(); toast("已切换，正在刷新");
                bizPull();
            }
        });
    }

    private void guardShowCurrent() {
        for (String eng : Vault.ENGINES) {
            Vault.A a = Vault.current(this0(), eng);
            if (a != null) { guard("show:" + a.id); return; }
        }
        toast("当前没有登录账号");
    }

    /** 退出只清「当前指针」，加密档案保留，随时切回。 */
    private void exitAll() {
        for (String eng : Vault.ENGINES) Vault.logout(this0(), eng);
        refresh();
        toast("已退出，点「登录 / 切换账号」可切回");
    }

    // ================================================================
    // v6.7 多账号：加密档案 + 锁屏凭据确认
    // ================================================================
    private void acctList(final boolean manage) {
        Vault.migrate(this0());
        if (Vault.count(this0()) == 0) {
            ui.showInfo("多账号", "还没有保存的账号。\n\n"
                    + "点「账号密码登录」或「添加账号」后，令牌会存进本机加密档案，"
                    + "之后可随时切换，不用反复登录。", null);
            return;
        }
        ui.showPickSub(manage ? "管理账号" : "切换账号",
                Vault.names(this0()), Vault.subs(this0()), new RefUI.PickCb() {
            public void onIndex(int i) {
                Vault.A a = Vault.at(this0(), i);
                if (a == null) return;
                if (manage) acctManage(a);
                else { Vault.useId(this0(), a.id); refresh(); bizPull(); toast("已切换账号"); }
            }
        });
    }

    private void acctManage(final Vault.A a) {
        ui.showPick("管理「" + a.label + "」",
                new String[]{"重命名", "查看完整令牌（需验证）", "删除账号"},
                new RefUI.PickCb() {
            public void onIndex(int w) {
                if (w == 0) {
                    input("重命名账号", a.label, new TextCb() {
                        public void onText(String v) {
                            Vault.rename(this0(), a.id, v);
                            refresh(); toast("已重命名");
                        }
                    });
                } else if (w == 1) guard("show:" + a.id);
                else guard("del:" + a.id);
            }
        });
    }

    private void acctSave() {
        Vault.migrate(this0());
        inputLine("给当前账号起个名字", "留空自动生成", "", "保存", new TextCb() {
            public void onText(String label) {
                int n = 0;
                for (String eng : Vault.ENGINES) {
                    String tok = Vault.token(this0(), eng);
                    if (tok.length() == 0) continue;
                    Vault.putCurrent(this0(), eng, tok, Vault.refresh(this0(), eng),
                            label, "", "");
                    n++;
                }
                refresh();
                toast(n == 0 ? "当前没有登录账号，先登录再保存" : "已保存 " + n + " 个账号到加密档案");
            }
        });
    }

    private void acctAdd() { loginMethodMenu(); }

    private void acctPaste() {
        final String[] engs = Vault.ENGINES;
        if (engs.length == 1) { acctPasteFor(engs[0]); return; }
        String[] names = new String[engs.length];
        for (int i = 0; i < engs.length; i++) names[i] = Vault.engineName(engs[i]);
        ui.showPick("令牌属于哪个服务？", names, new RefUI.PickCb() {
            public void onIndex(int i) { acctPasteFor(engs[i]); }
        });
    }

    private void acctPasteFor(final String eng) {
        inputLine("粘贴 " + Vault.engineName(eng) + " 令牌", "从官方面板复制后粘贴", "",
                "下一步", new TextCb() {
            public void onText(final String tok) {
                if (tok.trim().length() == 0) { toast("令牌不能为空"); return; }
                inputLine("给这个账号起个名字", "留空自动生成", "", "保存并登录",
                        new TextCb() {
                    public void onText(String label) {
                        Vault.migrate(this0());
                        Vault.putCurrent(this0(), eng, tok.trim(), "", label, "", "");
                        refresh();
                        toast("已加入加密档案并设为当前，正在拉取数据");
                        bizPull();
                    }
                });
            }
        });
    }

    private void acctDelete() {
        Vault.migrate(this0());
        if (Vault.count(this0()) == 0) { toast("没有可删除的账号"); return; }
        ui.showPickSub("删除账号", Vault.names(this0()), Vault.subs(this0()),
                new RefUI.PickCb() {
            public void onIndex(int i) {
                Vault.A a = Vault.at(this0(), i);
                if (a != null) guard("del:" + a.id);
            }
        });
    }

    /** 敏感操作先过系统锁屏凭据；没锁屏时明确告知并降级为「仅本机加密」。 */
    private void guard(String action) {
        if (Vault.guard(this0(), 6602, action)) {
            toast("请验证本机锁屏凭据");
        } else {
            toast("设备未设锁屏：令牌仍是加密的，但没做二次身份验证");
            applyGuard(action);
        }
    }

    private void applyGuard(String p) {
        if (p == null || p.length() == 0) return;
        if (p.startsWith("use:")) {
            boolean ok = Vault.useId(this0(), p.substring(4));
            refresh();
            toast(ok ? "已切换账号，正在拉取数据" : "切换失败：档案不存在");
            if (ok) bizPull(true);
        } else if (p.startsWith("del:")) {
            Vault.remove(this0(), p.substring(4));
            refresh(); toast("账号已从加密档案删除（令牌密文一并移除）");
        } else if (p.startsWith("show:")) {
            String t = Vault.reveal(this0(), p.substring(5));
            ui.showInfo("完整令牌（仅本次显示）",
                    t.length() == 0 ? "—" : t + "\n\n不会写入日志或剪贴板，关闭即消失。", null);
        }
    }

    @Override protected void onActivityResult(int req, int res, Intent data2) {
        super.onActivityResult(req, res, data2);
        if (req == 6601 && res == RESULT_OK && data2 != null && data2.getData() != null) {
            String r = Skin.saveBg(this0(), data2.getData());
            applySkinNow(r);
        } else if (req == 6602) {
            String p = Vault.takePending(this0());
            if (res != RESULT_OK) { toast("已取消（未验证身份）"); return; }
            applyGuard(p);
        }
    }

    @Override public void onCopyLog() {
        StringBuilder s = new StringBuilder();
        for (RefUI.LogItem it : data.logs)
            s.append(it.time).append("  ").append(it.tag).append("  ").append(it.body).append('\n');
        copy("运行日志", s.toString());
        toast("日志已复制");
    }

    @Override public void onBrief(boolean brief) {
        sp.edit().putBoolean("brief", brief).apply();
        bizBrief(brief);
        toast(brief ? "简略" : "详细");
        ui.refresh();
    }

    @Override public void onFilter(boolean onlyOnline, boolean notOverload) {
        sp.edit().putBoolean("onlyOnline", onlyOnline)
                 .putBoolean("notOverload", notOverload).apply();
        data.onlyOnline = onlyOnline; data.notOverload = notOverload;
        applyFilters();
        ui.refresh();
    }

    @Override public void onBattery() { bizBattery(); }

    @Override public void onSearch(String q, int page) {
        String k = q == null ? "" : q.trim().toLowerCase();
        if (page == 0) {
            data.tunnels.clear();
            for (RefUI.Tunnel t : allTunnels)
                if (k.length() == 0 || (t.id + t.name + t.node + t.domain)
                        .toLowerCase().contains(k)) data.tunnels.add(t);
        } else if (page == 1) {
            data.nodes.clear();
            for (RefUI.Node n : allNodes) {
                if (data.onlyOnline && !"在线".equals(n.status)) continue;
                if (data.notOverload && n.load > 80) continue;
                if (k.length() == 0 || (n.id + n.name).toLowerCase().contains(k))
                    data.nodes.add(n);
            }
        } else if (page == 2) {
            data.logs.clear();
            for (RefUI.LogItem it : allLogs)
                if (k.length() == 0 || (it.title + it.body).toLowerCase().contains(k))
                    data.logs.add(it);
        }
        ui.refresh();
    }

    @Override public String[] menuFor(int page, int index) {
        try { return bizMenu(page, index); }
        catch (Throwable t) { return null; }
    }

    @Override public void onMenu(int page, int index, int item) {
        if (item == -2) { bizOpen(index); return; }   // 点域名
        try { bizAction(page, index, item); }
        catch (Throwable t) { toast("操作失败：" + t.getMessage()); }
        loadData();
        if (ui != null) ui.refresh();
    }

    // ================================================================
    // 通用小工具
    // ================================================================
    protected interface TextCb { void onText(String s); }

    /** v6.9：登录专用单行 / 密码输入，按钮文案写清动作。
     *  旧版登录走 input()（5 行文本框 + 按钮叫「保存」），用户不知道该输密码。 */
    protected void inputLine(String title, String hint, String prefill,
                             String okLabel, final TextCb cb) {
        ui.showSingle(title, hint, prefill, okLabel, false, new RefUI.InputCb() {
            public void onText(String s) { cb.onText(s); }
        });
    }
    protected void inputPwd(String title, String hint, final TextCb cb) {
        ui.showSingle(title, hint, "", "登录", true, new RefUI.InputCb() {
            public void onText(String s) { cb.onText(s); }
        });
    }

    /** v6.9：配色 / 背景改动后整页重建。
     *  旧版只调 Skin.apply() + ui.refresh()：静态色板更新了，但顶栏、底栏、窗口背景
     *  都是构造时按旧色建好的 View，所以「点了没反应 / 要退到后台再进来才变」。
     *  recreate() 会重跑 onCreate -> new RefUI -> Skin.apply -> applyBg，一次全刷新。 */
    private void applySkinNow(String msg) {
        Skin.apply(this0());
        toast(msg);
        recreate();
    }

    /** v6.9：登录方式统一菜单 —— 粘贴令牌 / 浏览器授权 / 账号密码，只留底部一个取消。 */
    private void loginMethodMenu() {
        java.util.ArrayList<String> names = new java.util.ArrayList<String>();
        java.util.ArrayList<String> subs = new java.util.ArrayList<String>();
        final java.util.ArrayList<Integer> acts = new java.util.ArrayList<Integer>();
        names.add("粘贴令牌 / authtoken（推荐）");
        subs.add("从官方面板复制，粘贴即保持登录"); acts.add(1);
        if (hasChm()) {
            names.add("浏览器授权登录（OAuth）");
            subs.add("跳转官方授权页，回调后自动保持登录"); acts.add(2);
            names.add("账号密码登录（官方 /login）");
            subs.add("密码只用于本次，不保存"); acts.add(0);
        } else {
            names.add("官方面板登录（浏览器）");
            subs.add("打开面板，登录后复制 authtoken 回来粘贴"); acts.add(2);
        }
        final int[] map = new int[acts.size()];
        for (int q = 0; q < map.length; q++) map[q] = acts.get(q);
        ui.showPickSub("登录（一次保持）",
                names.toArray(new String[0]), subs.toArray(new String[0]),
                new RefUI.PickCb() {
            public void onIndex(int w) {
                if (w < 0 || w >= map.length) return;
                if (map[w] == 0) bizPwdLogin();
                else if (map[w] == 1) acctPaste();
                else oauthLogin();
            }
        });
    }

    /** v6.9：OAuth 跳转浏览器登录回归（用户要求加回来）。
     *  ChmlFrp 走 PKCE 授权页 + chmlerp://oauth/callback；Cpolar 打开官方面板。 */
    private void oauthLogin() {
        try {
            BizApi.startOAuth(this0());
            toast(hasChm() ? "已打开浏览器，授权完成后会自动返回 App"
                           : "已打开 Cpolar 官方面板，登录后复制 authtoken 回来粘贴");
        } catch (Throwable t) {
            toast("无法打开浏览器：" + t.getMessage());
        }
    }

    protected void input(String title, String prefill, final TextCb cb) {
        ui.showInput(title, prefill, new RefUI.InputCb() {
            public void onText(String s) { cb.onText(s); }
        });
    }

    protected void pick(String title, final String[] items, final TextCb cb) {
        ui.showPick(title, items, new RefUI.PickCb() {
            public void onIndex(int i) { cb.onText(String.valueOf(i)); }
        });
    }

    protected void copy(String label, String s) {
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) cm.setPrimaryClip(ClipData.newPlainText(label, s));
        toast("已复制");
    }

    protected void openUrl(String u) {
        try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(u))); }
        catch (Throwable t) { toast("无法打开：" + u); }
    }

    protected void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }

    protected void refresh() { loadData(); if (ui != null) ui.refresh(); }

    private void handleCallback(Intent i) {
        try {
            Uri u = i == null ? null : i.getData();
            if (u != null && "chmlerp".equals(u.getScheme())) {
                final String code = u.getQueryParameter("code");
                final String state = u.getQueryParameter("state");
                if (code == null) return;
                i.setData(null);   // v6.9：recreate 后不再重复消费同一次回调
                new Thread(new Runnable() {
                    public void run() {
                        final boolean ok = BizApi.onCallback(this0(), code, state);
                        final String err = BizApi.lastOAuthError;
                        runOnUiThread(new Runnable() {
                            public void run() {
                                if (ok) { toast("登录成功，正在拉取账号信息"); bizPull(); }
                                else confirm("浏览器登录未完成",
                                        (err != null && err.length() > 0 ? err : "授权回调校验失败")
                                        + "\n\n可改用「粘贴令牌」或「账号密码登录」。", null);
                                refresh();
                            }
                        });
                    }
                }).start();
            }
        } catch (Throwable ignored) {}
    }

    // ================================================================
    // BIZ：每个工程的真实业务实现（由生成脚本注入）
    // ================================================================

    private void bizBoot() {
        try { Config.migrate(this0()); } catch (Throwable ignored) {}
        // 默认绝不「一打开就启动」。只有用户开启自动恢复且上次确实在运行才恢复。
        if (sp.getBoolean("sw0", false) && (FrpService.want(this0()))) {
            try { if (Config.current(this0()).exists() && Config.current(this0()).length() > 0) { Intent s = new Intent(this0(), FrpService.class)
                    .setAction(FrpService.ACTION_START)
                    .putExtra(FrpService.EXTRA_MODE, "config");
                if (android.os.Build.VERSION.SDK_INT >= 26) startForegroundService(s); else startService(s); } } catch (Throwable ignored) {}
        }
        bizPull(true);                    // 静默拉真实数据，不弹任何提示
        BizApi.autoCheckUpdate(this0());  // 自动检查更新（6h 节流）
    }

    private void bizLoad() {
        
        try {
            for (TunnelStore.T x : TunnelStore.load(this0())) {
                RefUI.Tunnel t = new RefUI.Tunnel();
                t.id = x.id; t.name = x.name; t.node = x.node;
                t.type = x.type.length() > 0 ? x.type : "HTTP";
                t.domain = x.domain;
                // v6.11：字段没解析出域名时，从原始响应里再找一次
                if (t.domain.length() == 0) {
                    try {
                        org.json.JSONObject o = x.raw;
                        if (o != null) {
                            java.util.Iterator<String> it = o.keys();
                            while (it.hasNext()) {
                                String v = o.optString(it.next(), "");
                                if (v != null && v.length() > 5 && v.length() < 160
                                        && v.indexOf('.') > 0 && v.indexOf(' ') < 0
                                        && v.indexOf('{') < 0 && v.indexOf('/') < 0
                                        && !v.matches("[0-9.]+")) {
                                    t.domain = v; break;
                                }
                            }
                        }
                    } catch (Throwable ignored) {}
                }
                // v6.10：t.running 只表示「本机 frpc 进程」，与官方在线状态无关
                try { t.running = FrpService.want(this0()); } catch (Throwable ignored) {}
                t.status = x.onlineText();
                t.engine = "chm"; allTunnels.add(t);
            }
        } catch (Throwable ignored) {}
        
        java.util.LinkedHashMap<String, RefUI.Node> map =
                new java.util.LinkedHashMap<String, RefUI.Node>();
        for (RefUI.Tunnel t : allTunnels) {
            String k = t.node.length() > 0 ? t.node : "默认节点";
            RefUI.Node n = map.get(k);
            if (n == null) {
                n = new RefUI.Node();
                n.id = String.valueOf(map.size() + 1); n.name = k; n.status = "在线";
                map.put(k, n);
            }
            n.tunnels++; n.conns += t.running ? 1 : 0;
        }
        allNodes.addAll(map.values());
        data.onlineNodes = map.size(); data.totalNodes = map.size();
        data.onlineTunnels = 0;
        for (RefUI.Tunnel t : allTunnels) if (t.running) data.onlineTunnels++;

        RefUI.Account ac = data.account;
        ac.loggedIn = BizApi.loggedIn(this0());
        ac.name = BizApi.field(this0(), "uname");
        if (ac.name.length() == 0) ac.name = ac.loggedIn ? "已登录" : "未登录";
        // v6.5：用户组只放官方字段；整段登录/刷新状态改存 ac.status（单行省略显示）
        ac.group = BizApi.field(this0(), "ugroup");
        ac.status = BizApi.loginStatus(this0()).replace('\n', ' ').trim();
        // v6.6：官方文档全字段详情（由 BizApi.pullAll -> Official.refresh 落盘）
        ac.officialDetail = BizApi.field(this0(), "officialAccount");
        ac.tunnelDetail   = BizApi.field(this0(), "officialTunnel");
        ac.nodeDetail     = BizApi.field(this0(), "officialNode");
        ac.cpoDetail      = BizApi.field(this0(), "officialCpo");
        ac.uid = BizApi.field(this0(), "uid");
        ac.points = BizApi.field(this0(), "upoints");
        ac.tunnel = BizApi.field(this0(), "utunnel");
        ac.conns = BizApi.field(this0(), "uconns");
        ac.up = BizApi.field(this0(), "uup");
        ac.down = BizApi.field(this0(), "udown");
        ac.signed = BizApi.signToday(this0());
        ac.signText = !ac.loggedIn ? "登录" : (ac.signed ? "已签到" : "去签到");
        data.accountCount = BizApi.accountCount(this0());
        long[] g = Traffic.grandTotal();
        data.inTraffic = BizApi.fmt(g[0]);
        data.outTraffic = BizApi.fmt(g[1]);
        data.daily = BizApi.last7(this0());
        data.kernel = (Kernel.cached() == null ? "内置核心" : Kernel.cached().typeLabel());
        if (data.kernel == null || data.kernel.length() == 0) data.kernel = "已安装 (内置核心)";
    }

    private boolean bizStart(RefUI.Tunnel t) {
        // v6.10：只有「启动」才需要本机配置。旧版停止也走守卫，
        // 配置为空时 toast + ui.showMenu(0,-1) 弹出一整张「隧道操作」菜单（图2）。
        if (!t.running) {         if (Config.readCurrent(this0()).trim().length() == 0) {
            toast("本机配置为空：正在自动从官方拉取，或点 ＋ 新建");
            return false;
        } }
        Intent s;
        if (t.running) {
            try { FrpService.want(this0(), false); } catch (Throwable ignored) {}
            s = new Intent(this0(), FrpService.class).setAction(FrpService.ACTION_STOP);
            // v6.5：停止一律用 startService，避免 5 秒前台契约崩溃
            try { startService(s); } catch (Throwable e) {
                toast("停止失败：" + e.getMessage()); return false; }
        } else {
            try { FrpService.want(this0(), true); } catch (Throwable ignored) {}
            s = new Intent(this0(), FrpService.class).setAction(FrpService.ACTION_START);
            // v6.7：官方参数启动开关真正落地（官方文档 -u <token> -p <隧道ID>）
            boolean official = getSharedPreferences("chmlfrp", MODE_PRIVATE)
                    .getBoolean("officialStart", false);
            s.putExtra(FrpService.EXTRA_MODE, official ? "official" : "config");
            s.putExtra(FrpService.EXTRA_UTOKEN, Session.token(this0()));
            s.putExtra(FrpService.EXTRA_PID, t.id);
            try {
                if (android.os.Build.VERSION.SDK_INT >= 26) startForegroundService(s);
                else startService(s);
            } catch (Throwable e) {
                toast("启动失败：" + e.getMessage()); return false; }
        }
    
        return true;
    }

    private String[] bizMenu(int page, int index) {
        if (page == 0) return addMore(0, new String[]{
            "编辑当前配置", "复制连接地址", "打开连接地址", "新建配置",
            "导入配置（粘贴）", "导出配置（复制）", "INI ⇄ TOML 转换", "删除当前配置",
            "启动前预检", "测试节点", "拉取该节点配置", "刷新隧道列表（真实 API）",
            "选择隧道并拉取配置", "登录与账号"});
        if (page == 1) return addMore(1, new String[]{
            "设为当前节点", "测速该节点", "复制节点名", "查看该节点隧道", "拉取该节点配置"});
        if (page == 2) return addMore(2, new String[]{
            "复制全部日志", "清空日志", "分享日志", "查看内核版本"});
        if (page == 3) return addMore(3, new String[]{"登录 / 切换账号", "添加账号（含浏览器授权）", "刷新账号信息", "签到信息与签到"});
        if (page == 4) return addMore(4, new String[]{
            "检查内核版本", "重新探测内核", "检查 App 更新", "通知栏字段设置", "权限与保活体检"});
        return null;
    }

    /** v6.9：精简版 —— ⋮ 菜单只保留基础项，不再追加 73 项历史功能。 */
    private String[] addMore(int page, String[] base) { return base; }

    private void bizAction(final int page, final int index, final int item) {
        if (item == 1000) { emptyAction(page); return; }
        final int[] base = {14, 5, 4, 4, 5};
        if (page >= 0 && page < base.length && item >= base[page]) {
            featureAction(page, item - base[page], index);
            return;
        }
        if (page == 0) {
            final RefUI.Tunnel t = index >= 0 && index < data.tunnels.size()
                    ? data.tunnels.get(index) : null;
            final String node = t == null ? "" : t.node;
            switch (item) {
                case 0:
                    input("编辑当前配置", Config.readCurrent(this0()), new TextCb() {
                        public void onText(String s) { try { Config.write(this0(), Config.DEFAULT, s); } catch (Exception e) { toast("保存失败：" + e.getMessage()); } toast("配置已保存"); refresh(); }
                    });
                    break;
                case 1: copy("连接地址", t == null ? "" : addrOf(t)); break;
                case 2: bizOpen(index); break;
                case 3: bizAdd(); break;
                case 4:
                    input("粘贴配置内容", "", new TextCb() {
                        public void onText(String s) { try { Config.write(this0(), Config.DEFAULT, s); } catch (Exception e) { toast("导入失败：" + e.getMessage()); } toast("已导入"); refresh(); }
                    });
                    break;
                case 5: copy("当前配置", Config.readCurrent(this0())); break;
                case 6: 
                    final String cur = Config.readCurrent(this0());
                    if (Ini2Toml.looksLikeIni(cur)) {
                        String[] r = Ini2Toml.convert(cur);
                        input("转换结果（TOML）", r[0], new TextCb() {
                            public void onText(String s) {
                                try { Config.write(this0(), Config.DEFAULT, s); } catch (Exception e) {}
                                toast("已转为 TOML"); refresh();
                            }
                        });
                    } else toast("当前已是 TOML 或无法识别"); break;
                case 7:
                    confirm("删除当前配置", "确定删除？此操作不可撤销。", new Runnable() {
                        public void run() { Config.delete(this0(), Config.DEFAULT); toast("已删除"); refresh(); }
                    });
                    break;
                case 8:
                    toast("正在预检…");
                    new Thread(new Runnable() {
                        public void run() {
                            final String r = BizApi.preflight(this0());
                            runOnUiThread(new Runnable() {
                                public void run() { confirm("启动前预检", r, null); }
                            });
                        }
                    }).start();
                    break;
                case 9:
                    toast("正在测速…");
                    new Thread(new Runnable() {
                        public void run() {
                            final String r = BizApi.probeNode(this0());
                            runOnUiThread(new Runnable() { public void run() { toast(r); } });
                        }
                    }).start();
                    break;
                case 10: pullConfigFor(node, ""); break;
                case 11: bizPull(false); break;
                case 12: chooseTunnels(node); break;
                case 13: ui.showMenu(3, -1); break;
            }
            return;
        }
        if (page == 1) {
            final RefUI.Node n = index >= 0 && index < data.nodes.size() ? data.nodes.get(index) : null;
            if (n == null) return;
            switch (item) {
                case 0:
                    sp.edit().putString("curNode", n.name).apply();
                    sp.edit().putString("curNode", n.name).apply();
                    toast("已设为当前节点：" + n.name);
                    break;
                case 1:
                    toast("正在测速…");
                    new Thread(new Runnable() {
                        public void run() {
                            final String r = BizApi.probeNode(this0());
                            runOnUiThread(new Runnable() { public void run() { toast(r); } });
                        }
                    }).start();
                    break;
                case 2: copy("节点名", n.name); break;
                case 3:
                    StringBuilder s = new StringBuilder();
                    for (RefUI.Tunnel x : allTunnels)
                        if (n.name.equals(x.node))
                            s.append("#").append(x.id).append(" ").append(x.name).append('\n');
                    toast(s.length() == 0 ? "该节点下暂无隧道" : s.toString().trim());
                    break;
                case 4: pullConfigFor(n.name, ""); break;
            }
            return;
        }
        if (page == 2) {
            switch (item) {
                case 0: onCopyLog(); break;
                case 1:
                    try { new File(getFilesDir(), "runtime.log").delete(); }
                    catch (Throwable ignored) {}
                    toast("日志已清空"); refresh(); break;
                case 2:
                    StringBuilder s = new StringBuilder();
                    for (RefUI.LogItem it : data.logs)
                        s.append(it.time).append(" ").append(it.tag)
                         .append(" ").append(it.body).append('\n');
                    Intent i = new Intent(Intent.ACTION_SEND);
                    i.setType("text/plain"); i.putExtra(Intent.EXTRA_TEXT, s.toString());
                    try { startActivity(Intent.createChooser(i, "分享日志")); }
                    catch (Throwable ignored) { toast("没有可分享的应用"); }
                    break;
                case 3: toast("内核：" + (Kernel.cached() == null ? "内置核心" : Kernel.cached().typeLabel())); break;
            }
            return;
        }
        if (page == 3) { switch (item) {
                case 0: onFeature(90); break;
                case 1: onFeature(92); break;
                case 2: bizPull(false); break;
                case 3:
                    confirm("签到信息", BizApi.signSummary(this0())
                            + " 官方面板签到需点选验证码，App 不绕过验证。", null);
                    break;
            } return; }
        if (page == 4) {
            switch (item) {
                case 0: toast("内核：" + (Kernel.cached() == null ? "内置核心" : Kernel.cached().typeLabel())); break;
                case 1:
                    toast("正在探测…");
                    new Thread(new Runnable() {
                        public void run() {
                            Kernel.probe(this0());
                            runOnUiThread(new Runnable() {
                                public void run() { toast("探测完成：" + (Kernel.cached() == null ? "内置核心" : Kernel.cached().typeLabel())); refresh(); }
                            });
                        }
                    }).start();
                    break;
                case 2:
                    toast("正在检查更新…");
                    UpdateChecker.checkAsync(new UpdateChecker.Callback() {
                        public void done(final UpdateChecker.Info info) {
                            runOnUiThread(new Runnable() { public void run() {
                                toast(info == null ? "检查失败" : info.status());
                                if (info != null && info.newer && info.htmlUrl.length() > 0)
                                    openUrl(info.htmlUrl);
                            }});
                        }
                    });
                    break;
                case 3: final String[] nf = NotifyFields.LABELS;
                    final boolean[] sel = new boolean[nf.length];
                    final SharedPreferences nsp = getSharedPreferences("chmlfrp", MODE_PRIVATE);
                    long mask = NotifyFields.read(nsp);
                    for (int q = 0; q < nf.length; q++) sel[q] = NotifyFields.has(mask, q);
                    ui.showCheckMenu("通知栏显示字段", nf, sel, new RefUI.CheckCb() {
                        public void onDone(boolean[] v) {
                            nsp.edit().putLong("notifyFields", NotifyFields.from(v)).apply();
                            toast("已保存，通知刷新后生效");
                        }
                    }); break;
                case 4: bizShield(); break;
            }
        }
    }

    private void bizOpen(int index) {
        if (index < 0 || index >= data.tunnels.size()) return;
        String u = addrOf(data.tunnels.get(index));
        if (u.length() == 0) { toast("该隧道暂无连接地址，先拉取配置"); return; }
        if (!u.startsWith("http")) u = "http://" + u;
        openUrl(u);
    }

    private String addrOf(RefUI.Tunnel t) {
        if (t.domain != null && t.domain.length() > 0) return t.domain;
        try { String[] e = Config.endpoints(Config.readCurrent(this0())); if (e.length > 0) return e[0]; } catch (Throwable ignored) {}
        return "";
    }

    private void pullConfigFor(final String node, final String names) {
        if (node == null || node.length() == 0) { toast("请先选一个节点"); return; }
        toast("正在拉取配置…");
        new Thread(new Runnable() {
            public void run() {
                String r;
                try { r = BizApi.pullConfig(this0(), node, names); }
                catch (Throwable e) { r = "拉取失败：" + e.getMessage(); }
                final String out = r;
                runOnUiThread(new Runnable() { public void run() { toast(out); refresh(); } });
            }
        }).start();
    }

    private void chooseTunnels(final String node) {
        final java.util.List<String> names = new java.util.ArrayList<String>();
        try { for (TunnelStore.T x : TunnelStore.load(this0())) if (x.name.length() > 0) names.add(x.name); } catch (Throwable ignored) {}
        if (names.isEmpty()) { toast("暂无可选隧道，先刷新列表"); return; }
        final String[] arr = names.toArray(new String[0]);
        final boolean[] picked = new boolean[arr.length];
        picked[0] = true;
        ui.showCheckMenu("选择要拉取的隧道", arr, picked, new RefUI.CheckCb() {
            public void onDone(boolean[] sel) {
                StringBuilder b = new StringBuilder();
                for (int i = 0; i < arr.length; i++)
                    if (sel[i]) { if (b.length() > 0) b.append(','); b.append(arr[i]); }
                if (b.length() == 0) { toast("未选择隧道"); return; }
                pullConfigFor(node, b.toString());
            }
        });
    }

    // =================================================================
    // v6.4：历史完整版功能（FeatureHub）统一分发
    // =================================================================
    private void emptyAction(int page) {
        if (page == 2) { showFeature(35, FeatureHub.run(this0(), 35, "")); return; }
        onFeature(90);
        bizPull(false);
    }

    private void featureAction(int page, int i, int index) {
        featureById(FeatureHub.idFor(page, i), index);
    }

    private void featureById(final int id, final int index) {
        FeatureHub.touch(this0());
        final int k = FeatureHub.kind(id);
        if (id == 0 || id == 28) { emptyAction(id == 0 ? 0 : 1); return; }
        if (id == 2) {
            final String[] names = FeatureHub.tunnelNames(this0());
            if (names.length == 0) { toast("暂无可选隧道，先刷新列表"); return; }
            final boolean[] picked = new boolean[names.length];
            picked[0] = true;
            ui.showCheckMenu("批量启动（可多选）", names, picked, new RefUI.CheckCb() {
                public void onDone(final boolean[] sel) {
                    toast("正在生成合并配置…");
                    new Thread(new Runnable() {
                        public void run() {
                            final String r = FeatureHub.batchStart(this0(), sel, names);
                            runOnUiThread(new Runnable() {
                                public void run() { toast(r); refresh(); }
                            });
                        }
                    }).start();
                }
            });
            return;
        }
        if (k == FeatureHub.K_OPTIONS) {
            final String[] o = FeatureHub.options(id);
            if (o == null) { toast("该功能暂无可选项"); return; }
            ui.showPickSub(FeatureHub.title(id), o, FeatureHub.optionSubs(id),
                    new RefUI.PickCb() {
                        public void onIndex(int w) {
                            afterSet(id, FeatureHub.set(this0(), id, w, ""));
                        }
                    });
            return;
        }
        if (k == FeatureHub.K_TEXT) {
            ui.showText(FeatureHub.title(id), FeatureHub.hint(id),
                    FeatureHub.value(this0(), id), new RefUI.InputCb() {
                        public void onText(String t) {
                            afterSet(id, FeatureHub.set(this0(), id, -1, t));
                        }
                    });
            return;
        }
        if (k == FeatureHub.K_CONFIRM) {
            confirm(FeatureHub.title(id), FeatureHub.confirmMsg(id), new Runnable() {
                public void run() { afterSet(id, FeatureHub.set(this0(), id, -1, "")); }
            });
            return;
        }
        // 网络探测类放后台，其余直接出报告白卡
        if (id == 30 || id == 20 || id == 31 || id == 9 || id == 62) {
            toast("正在处理…");
            new Thread(new Runnable() {
                public void run() {
                    final String r = FeatureHub.run(this0(), id, "");
                    runOnUiThread(new Runnable() {
                        public void run() { showFeature(id, r); }
                    });
                }
            }).start();
        } else {
            showFeature(id, FeatureHub.run(this0(), id, ""));
        }
    }

    private void afterSet(final int id, final String r) {
        if (r == null) return;
        if (r.startsWith(FeatureHub.NEED_TEXT)) {
            String hint = r.substring(r.indexOf('|') + 1);
            ui.showText(FeatureHub.title(id), hint, "", new RefUI.InputCb() {
                public void onText(String t) {
                    showFeature(id, FeatureHub.finishText(this0(), t));
                }
            });
            return;
        }
        if (id == 57) {
            // v6.9：主题切换要整页重建；若继续 showFeature，报告卡会挂在已销毁的 Activity 上
            toast(r);
            recreate();
            return;
        }
        showFeature(id, r);
    }

    private void showFeature(final int id, final String r) {
        if (r == null) return;
        ui.showInfo(FeatureHub.title(id), r, new Runnable() {
            public void run() { copy("功能报告", r); toast("已复制"); }
        });
        refresh();
    }

    private void bizPull() { bizPull(true); }

    private void bizPull(final boolean silent) {
        new Thread(new Runnable() {
            public void run() {
                String r;
                try { r = BizApi.pullAll(this0()); }
                catch (Throwable e) { r = "刷新失败：" + e.getMessage(); }
                final String out = r;
                runOnUiThread(new Runnable() {
                    public void run() { refresh(); if (!silent) toast(out); }
                });
            }
        }).start();
    }

    /** 五个开关全部落到真实生效点，不再写没人读的 key。 */
    private void bizSwitch(int which, boolean on) {
        SharedPreferences real = getSharedPreferences("chmlfrp", MODE_PRIVATE);
        if (which == 0) {
            real.edit().putBoolean("autoResume", on).apply();
            toast(on ? "已开启：下次打开时恢复上次运行的隧道" : "已关闭自动恢复");
        } else if (which == 1) {
            real.edit().putBoolean("autostart", on).apply();
            toast(on ? "已开启开机自启" : "已关闭开机自启");
        } else if (which == 2) {
            real.edit().putBoolean("wakeLock", on).apply();
            try { startService(new Intent(this0(), FrpService.class)
                    .setAction(FrpService.ACTION_APPLY_PREFS)); } catch (Throwable ignored) {}
            toast(on ? "唤醒锁已申请（隧道运行时保持 CPU）" : "唤醒锁已释放");
        } else if (which == 3) {
            real.edit().putBoolean("wifiLock", on).apply();
            try { startService(new Intent(this0(), FrpService.class)
                    .setAction(FrpService.ACTION_APPLY_PREFS)); } catch (Throwable ignored) {}
            toast(on ? "Wi-Fi 高性能锁已申请" : "Wi-Fi 锁已释放");
        } else if (which == 5) {
            real.edit().putBoolean("autoUpdate", on).apply();
            if (on) BizApi.autoCheckUpdate(this0());
            toast(on ? "已开启：启动时自动检查更新" : "已关闭自动检查更新");
        }
    }

    private void bizSign() {
        if (!BizApi.loggedIn(this0())) { ui.showMenu(3, -1); return; }
        if (BizApi.signToday(this0())) {
            confirm("签到状态", BizApi.signSummary(this0()), null);
        } else {
            confirm("去面板签到", BizApi.signSummary(this0())
                    + "\n\n官方面板签到需点选验证码，App 不绕过验证。",
                    new Runnable() { public void run() { BizApi.openSign(this0()); } });
        }
    }

    private void bizBrief(boolean brief) { sp.edit().putBoolean("brief", brief).apply(); }

    private void bizBattery() {
        try { Perm.requestBatteryWhitelist(this0()); } catch (Throwable t) {
            try { startActivity(new Intent(
                    android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)); }
            catch (Throwable ignored) { toast("请到系统设置里关闭电池优化"); }
        }
    }

    private void bizAdd() {
                String[] a = Templates.names(false);
        String[] b = Templates.names(true);
        final String[] names = new String[a.length + b.length];
        System.arraycopy(a, 0, names, 0, a.length);
        System.arraycopy(b, 0, names, a.length, b.length);
        final String[] subs = new String[names.length];
        for (int q = 0; q < names.length; q++)
            subs[q] = q < a.length ? "INI · 当前内核（ChmlFrp 0.51.2）" : "TOML · 标准 frp 0.6x（需内核支持）";
        ui.showPickSub("选择配置模板（" + names.length + " 套）", names, subs,
                new RefUI.PickCb() {
            public void onIndex(int i) {
                final String txt = body(i);
                input("新配置内容（改占位符后保存）", txt, new TextCb() {
                    public void onText(String body) {
                        try { Config.create(this0(), "新建-" + System.currentTimeMillis() % 10000, body); } catch (Exception e) { toast("新建失败：" + e.getMessage()); }
                        toast("已新建配置"); refresh();
                    }
                });
            }
        });
    }

    private String body(int i) {         int n = Templates.names(false).length;
        return i < n ? Templates.get(false, i) : Templates.get(true, i - n); }

    private void bizScan() {
        ui.showPick("导入配置", new String[]{"粘贴文本导入", "从剪贴板读取"},
                new RefUI.PickCb() {
                    public void onIndex(int i) {
                        if (i == 1) {
                            android.content.ClipboardManager cm =
                                    (android.content.ClipboardManager) getSystemService(
                                            Context.CLIPBOARD_SERVICE);
                            String s = (cm != null && cm.getPrimaryClip() != null
                                    && cm.getPrimaryClip().getItemCount() > 0)
                                    ? String.valueOf(cm.getPrimaryClip()
                                            .getItemAt(0).getText()) : "";
                            if (s.trim().length() == 0) { toast("剪贴板没有内容"); return; }
                            try { Config.write(this0(), Config.DEFAULT, s); } catch (Exception e) { toast("导入失败：" + e.getMessage()); }
                            toast("已从剪贴板导入"); refresh();
                        } else {
                            input("粘贴配置内容", "", new TextCb() {
                                public void onText(String s) {
                                    if (s.trim().length() == 0) return;
                                    try { Config.write(this0(), Config.DEFAULT, s); } catch (Exception e) { toast("导入失败：" + e.getMessage()); }
                                    toast("已导入"); refresh();
                                }
                            });
                        }
                    }
                });
    }

    /** v6.9：功能中心已整体移除，只保留基础功能。 */
    /** v6.9：功能中心 5 类 → 每类一小页；入口收到「设置 → 其他」，顶栏不再堆图标。 */
    private void bizShield() {
        FeatureHub.touch(this0());
        ui.showPickSub("功能中心", FeatureHub.hubGroupNames(), FeatureHub.hubGroupSubs(),
                new RefUI.PickCb() {
            public void onIndex(final int g) {
                final int[] ids = FeatureHub.hubGroupIds(g);
                if (ids.length == 0) { toast("该分类暂无可用功能"); return; }
                ui.showPickSub(FeatureHub.hubGroupNames()[g],
                        FeatureHub.hubItemNames(g), FeatureHub.hubItemSubs(g),
                        new RefUI.PickCb() {
                    public void onIndex(int i) {
                        if (i >= 0 && i < ids.length) featureById(ids[i], -1);
                    }
                });
            }
        });
    }

    private Activity this0() { return this; }

    private void confirm(String title, String msg, final Runnable ok) {
        ui.showConfirm(title, msg, ok);
    }

    /** v6.10：有新版本时弹「去下载」白卡，而不是一个只叫「确定」的确认框。 */
    public void showUpdate(String title, String msg, final String url) {
        ui.showUpdate(title, msg, new Runnable() {
            public void run() { if (url != null && url.length() > 0) openUrl(url); }
        });
    }

}
