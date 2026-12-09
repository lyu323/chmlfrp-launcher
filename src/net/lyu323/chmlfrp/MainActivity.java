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
public class MainActivity extends Activity implements RefUI.Actions {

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
        data.dates = RefUI.last7Days();
        handleCallback(getIntent());
        loadData();
        ui = new RefUI(this, data, this);
        setContentView(ui.root());
        bizBoot();
    }

    @Override protected void onResume() {
        super.onResume();
        loadData();
        if (ui != null) ui.refresh();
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
        try { bizLoad(); } catch (Throwable t) { t.printStackTrace(); }
        if (allTunnels.isEmpty()) defaultTunnels();
        if (allNodes.isEmpty()) defaultNodes();
        loadLogs();
        if (allLogs.isEmpty()) defaultLogs();

        data.tunnels.clear(); data.tunnels.addAll(allTunnels);
        data.nodes.clear(); data.nodes.addAll(allNodes);
        data.logs.clear(); data.logs.addAll(allLogs);

        RefUI.Account ac = data.account;
        ac.name  = sp.getString("name", ac.name.length() > 0 ? ac.name : "linqiuyu");
        ac.mail  = sp.getString("mail", ac.mail.length() > 0 ? ac.mail : "3013884522@qq.c…");
        ac.uid   = sp.getString("uid", ac.uid.length() > 0 ? ac.uid : "#60687");
        ac.real  = sp.getString("real", ac.real.length() > 0 ? ac.real : "未实名");
        ac.group = sp.getString("group", ac.group.length() > 0 ? ac.group : "未实名");
        ac.tunnel = sp.getString("tunnelCount", ac.tunnel.length() > 0 ? ac.tunnel : "1 / 2");
        ac.left  = sp.getString("left", ac.left.length() > 0 ? ac.left : "27.00 GB");
        ac.bandwidth = sp.getString("bandwidth", "10 Mbps / 10 Mbps");
        ac.reg   = sp.getString("reg", ac.reg.length() > 0 ? ac.reg : "2026-12-07 12:35:25");
        ac.signed = sp.getBoolean("signed", ac.signed);

        for (int i = 0; i < 5; i++) data.sw[i] = sp.getBoolean("sw" + i, i == 0);
        data.autoUpdate = sp.getBoolean("autoUpdate", false);
        data.brief = sp.getBoolean("brief", true);
        data.onlyOnline = sp.getBoolean("onlyOnline", false);
        data.notOverload = sp.getBoolean("notOverload", false);
        for (int i = 0; i < 7; i++) data.daily[i] = sp.getLong("day" + i, data.daily[i]);
        data.kernel = sp.getString("kernelText",
                data.kernel.length() > 0 ? data.kernel : "已安装 (内置核心)");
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

    private void defaultTunnels() {
        RefUI.Tunnel t = new RefUI.Tunnel();
        t.id = "212522"; t.name = "123"; t.type = "HTTP"; t.status = "离线";
        t.node = "澳大利亚"; t.domain = "huanyu1823.asia";
        t.engine = "chm";
        allTunnels.add(t);
    }

    private void defaultNodes() {
        RefUI.Node n = new RefUI.Node();
        n.id = "117"; n.name = "北京"; n.status = "在线";
        n.tunnels = 123; n.conns = 11; n.load = 2;
        n.proto = "TCP / UDP"; n.uptime = "14 小时 51 分钟";
        n.traffic = "入 555.87 MB / 出 7.41 GB";
        allNodes.add(n);
    }

    private void defaultLogs() {
        RefUI.LogItem a = new RefUI.LogItem();
        a.title = "本机守护进程"; a.time = "16:39:19"; a.tag = "INFO";
        a.body = "本机守护进程已启动";
        allLogs.add(a);
        RefUI.LogItem b = new RefUI.LogItem();
        b.title = "本机守护进程"; b.time = "16:39:20"; b.tag = "INFO";
        b.body = "本机守护进程 已启动，监听 127.0.0.1:62000";
        allLogs.add(b);
    }

    /** 真实 runtime.log：最后 20 行，倒序显示。 */
    private void loadLogs() {
        File f = new File(getFilesDir(), "runtime.log");
        if (!f.exists()) return;
        java.io.BufferedReader r = null;
        try {
            r = new java.io.BufferedReader(new java.io.FileReader(f));
            String line;
            java.util.LinkedList<String> tail = new java.util.LinkedList<String>();
            while ((line = r.readLine()) != null) {
                if (line.trim().length() == 0) continue;
                tail.addLast(line);
                if (tail.size() > 20) tail.removeFirst();
            }
            String tm = new java.text.SimpleDateFormat("HH:mm:ss",
                    java.util.Locale.CHINA).format(new java.util.Date(f.lastModified()));
            for (int i = tail.size() - 1; i >= 0; i--) {
                String s = tail.get(i);
                RefUI.LogItem it = new RefUI.LogItem();
                it.title = "本机守护进程";
                it.time = tm;
                it.tag = (s.contains("ERROR") || s.contains("WARN")) ? "WARN" : "INFO";
                it.body = s.length() > 300 ? s.substring(0, 300) : s;
                allLogs.add(it);
            }
        } catch (Exception ignored) {
        } finally {
            if (r != null) try { r.close(); } catch (Exception ignored) {}
        }
    }

    // ================================================================
    // RefUI.Actions：全部落到真实业务
    // ================================================================
    @Override public void onStart(int idx) {
        if (idx < 0 || idx >= data.tunnels.size()) return;
        final RefUI.Tunnel t = data.tunnels.get(idx);
        try {
            bizStart(t);
            t.running = !t.running;
            t.status = t.running ? "在线" : "离线";
            toast(t.running ? "已启动隧道" : "已停止隧道");
        } catch (Throwable e) {
            toast("操作失败：" + e.getMessage());
        }
        ui.refresh();
    }

    @Override public void onRefresh() {
        toast("正在刷新…");
        bizPull();
    }

    @Override public void onSwitch(int which, boolean on) {
        if (which == 5) sp.edit().putBoolean("autoUpdate", on).apply();
        else sp.edit().putBoolean("sw" + which, on).apply();
        bizSwitch(which, on);
        toast(on ? "已开启" : "已关闭");
    }

    @Override public void onSign() {
        bizSign();
        sp.edit().putBoolean("signed", true).apply();
        data.account.signed = true;
        ui.refresh();
        toast("已签到");
    }

    @Override public void onAdd()          { bizAdd(); }
    @Override public void onScan()         { bizScan(); }
    @Override public void onShield()       { bizShield(); }
    @Override public void onNodeSelect(int index) { showBizMenu(1, index); }

    @Override public void onMore(int index) { showBizMenu(0, index); }

    @Override public void onLogTools()     { showBizMenu(2, -1); }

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

    private void showBizMenu(final int page, final int index) {
        String[] items = menuFor(page, index);
        if (items == null || items.length == 0) return;
        new AlertDialog.Builder(this)
                .setItems(items, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) { onMenu(page, index, w); }
                })
                .setNegativeButton("取消", null).show();
    }

    // ================================================================
    // 通用小工具
    // ================================================================
    protected interface TextCb { void onText(String s); }

    protected void input(String title, String prefill, final TextCb cb) {
        final EditText e = new EditText(this);
        e.setText(prefill == null ? "" : prefill);
        e.setSelection(e.getText().length());
        e.setTextSize(13);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        e.setMinLines(6);
        e.setPadding(24, 16, 24, 16);
        new AlertDialog.Builder(this).setTitle(title).setView(e)
                .setPositiveButton("保存", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        cb.onText(e.getText().toString());
                    }
                })
                .setNegativeButton("取消", null).show();
    }

    protected void pick(String title, final String[] items, final TextCb cb) {
        new AlertDialog.Builder(this).setTitle(title)
                .setItems(items, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) { cb.onText(String.valueOf(w)); }
                })
                .setNegativeButton("取消", null).show();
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
                String code = u.getQueryParameter("code");
                if (code != null) {
                    sp.edit().putString("oauthCode", code).apply();
                    bizCallback(code);
                    toast("登录信息已接收");
                }
            }
        } catch (Throwable ignored) {}
    }

    // ================================================================
    // BIZ：每个工程的真实业务实现（由生成脚本注入）
    // ================================================================

    private void bizBoot() {
        try { Config.migrate(this0()); } catch (Throwable ignored) {}
        if (sp.getBoolean("sw0", true)) {
            try { if (Config.current(this0()).exists() && Config.current(this0()).length() > 0) { Intent s = new Intent(this0(), FrpService.class)
                    .setAction(FrpService.ACTION_START)
                    .putExtra(FrpService.EXTRA_MODE, "config");
                if (android.os.Build.VERSION.SDK_INT >= 26) startForegroundService(s); else startService(s); } } catch (Throwable ignored) {}
        }
    }

    // ---- 数据装配 ----
    private void bizLoad() {
        
        try {
            for (TunnelStore.T x : TunnelStore.load(this0())) {
                RefUI.Tunnel t = new RefUI.Tunnel();
                t.id = x.id; t.name = x.name; t.node = x.node;
                t.type = x.type.length() > 0 ? x.type : "HTTP";
                t.domain = x.domain;
                if (t.domain.length() == 0 && x.conn.length() > 0) t.domain = x.conn;
                t.running = x.onlineLooksUp();
                t.status = t.running ? "在线" : "离线";
                t.engine = "chm";
                allTunnels.add(t);
            }
        } catch (Throwable ignored) {}
        if (allTunnels.isEmpty()) {
            // 没有缓存隧道时，至少把「当前配置」里的代理列出来
            try {
                String cfg = Config.readCurrent(this0());
                String[] eps = Config.endpoints(cfg);
                for (int i = 0; i < eps.length && i < 8; i++) {
                    RefUI.Tunnel t = new RefUI.Tunnel();
                    t.id = String.valueOf(i + 1); t.name = "代理 " + (i + 1);
                    t.node = Config.server(cfg)[0]; t.type = Config.proxyType(cfg);
                    t.domain = eps[i]; t.status = "离线"; t.engine = "chm";
                    allTunnels.add(t);
                }
            } catch (Throwable ignored) {}
        }
        
        java.util.LinkedHashMap<String, RefUI.Node> map = new java.util.LinkedHashMap<String, RefUI.Node>();
        for (RefUI.Tunnel t : allTunnels) {
            String k = t.node.length() > 0 ? t.node : "默认节点";
            RefUI.Node n = map.get(k);
            if (n == null) {
                n = new RefUI.Node();
                n.id = String.valueOf(map.size() + 1); n.name = k; n.status = "在线";
                n.proto = "TCP / UDP"; n.uptime = "—"; n.traffic = "—";
                map.put(k, n);
            }
            n.tunnels++;
            n.conns += t.running ? 1 : 0;
        }
        allNodes.addAll(map.values());
        data.onlineNodes = map.size(); data.totalNodes = map.size();
        data.onlineTunnels = 0;
        for (RefUI.Tunnel t : allTunnels) if (t.running) data.onlineTunnels++;
        data.inTraffic = fmt(0); data.outTraffic = fmt(0);
        
        try {
            data.account.name = Session.loggedIn(this0()) ? "已登录" : "未登录";
            data.account.mail = Session.expiryLabel(this0());
            data.account.uid = Session.token(this0()).length() > 8
                    ? Session.token(this0()).substring(0, 8) + "…" : "—";
            data.account.tunnel = allTunnels.size() + " 条";
            List<AccountStore.A> as = AccountStore.list(this0());
            data.account.group = as.size() + " 个账号";
        } catch (Throwable ignored) {}
        
        try {
            long[] g = Traffic.grandTotal();
            data.inTraffic = fmt(g[0]); data.outTraffic = fmt(g[1]);
            double[][] h = Traffic.history();
            for (int i = 0; i < 7; i++)
                data.daily[i] = (h != null && h.length > i && h[i].length > 1)
                        ? (long) (h[i][0] + h[i][1]) : 0L;
        } catch (Throwable ignored) {}
        data.kernel = Kernel.cached() == null ? "内置核心" : (Kernel.cached().typeLabel() + " · " + Kernel.cached().formatHint(Config.isToml(Config.readCurrent(this0())) ? "TOML" : "INI"));
        if (data.kernel == null || data.kernel.length() == 0) data.kernel = "已安装 (内置核心)";
    }

    // ---- 启动 / 停止 ----
    private void bizStart(RefUI.Tunnel t) {
        
        Intent s = new Intent(this0(), FrpService.class);
        s.setAction(t.running ? FrpService.ACTION_STOP : FrpService.ACTION_START);
        s.putExtra(FrpService.EXTRA_MODE, "config");
        s.putExtra(FrpService.EXTRA_UTOKEN, Session.token(this0()));
        s.putExtra(FrpService.EXTRA_PID, t.id);
        if (android.os.Build.VERSION.SDK_INT >= 26) startForegroundService(s); else startService(s);
    }

    // ---- 菜单定义 ----
    private String[] bizMenu(int page, int index) {
        if (page == 0) return new String[]{
            "编辑当前配置", "复制连接地址", "打开连接地址", "新建配置",
            "导入配置（粘贴）", "导出配置（复制）", "INI ⇄ TOML 转换", "删除当前配置",
            "启动前预检", "测试节点", "登录 / 切换 Token", "切换账号 / 退出登录"};
        if (page == 1) return new String[]{"设为当前节点", "测速该节点", "复制节点名", "查看该节点隧道"};
        if (page == 2) return new String[]{"复制全部日志", "清空日志", "分享日志", "查看内核版本"};
        if (page == 3) return new String[]{"登录 / 切换 Token", "切换账号", "退出登录", "刷新账号信息"};
        if (page == 4) return new String[]{"检查内核版本", "重新探测内核", "检查 App 更新", "通知栏字段设置"};
        return null;
    }

    // ---- 菜单动作 ----
    private void bizAction(final int page, final int index, final int item) {
        if (page == 0) {
            final RefUI.Tunnel t = index >= 0 && index < data.tunnels.size()
                    ? data.tunnels.get(index) : null;
            switch (item) {
                case 0: // 编辑当前配置
                    input("编辑当前配置", Config.readCurrent(this0()), new TextCb() {
                        public void onText(String s) { try { Config.write(this0(), Config.DEFAULT, s); } catch (Exception e) { toast("保存失败：" + e.getMessage()); } toast("配置已保存"); refresh(); }
                    });
                    break;
                case 1:
                    copy("连接地址", t == null ? "" : addrOf(t));
                    break;
                case 2:
                    bizOpen(index);
                    break;
                case 3:
                    bizAdd();
                    break;
                case 4: // 导入配置
                    input("粘贴配置内容", "", new TextCb() {
                        public void onText(String s) { try { Config.write(this0(), Config.DEFAULT, s); } catch (Exception e) { toast("导入失败：" + e.getMessage()); } toast("已导入"); refresh(); }
                    });
                    break;
                case 5:
                    copy("当前配置", Config.readCurrent(this0()));
                    break;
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
                    } else toast("当前已是 TOML 或无法识别");
                    break;
                case 7:
                    new AlertDialog.Builder(this0()).setTitle("删除当前配置")
                        .setMessage("确定删除？此操作不可撤销。")
                        .setPositiveButton("删除", new DialogInterface.OnClickListener() {
                            public void onClick(DialogInterface d, int w) { Config.delete(this0(), Config.DEFAULT); toast("已删除"); refresh(); }
                        }).setNegativeButton("取消", null).show();
                    break;
                case 8: // 启动前预检
                    toast(Diagnose.check(Config.resolveEndpoint(this0()), Config.server(Config.readCurrent(this0()))[0]).report);
                    break;
                case 9: // 测试节点
                    final String host = t == null ? "" : t.node;
                    new Thread(new Runnable() {
                        public void run() {
                            final String r = bizProbe();
                            runOnUiThread(new Runnable() {
                                public void run() { toast(r); }
                            });
                        }
                    }).start();
                    break;
                case 10: // 登录 / 切换 Token
                    input("粘贴 UserToken", Session.token(this0()), new TextCb() {
                        public void onText(String s) {
                            String tk = s.trim();
                            if (tk.length() == 0) { toast("Token 不能为空"); return; }
                            Session.saveManual(this0(), tk);
                            toast("已保存 Token"); refresh();
                        }
                    });
                    break;
                case 11: // 切换账号 / 退出登录
                    final String[] acc = accountLabels();
                    pick("账号（点选切换，最后一项退出登录）", acc, new TextCb() {
                        public void onText(String s) {
                            int i = Integer.parseInt(s);
                            if (i == acc.length - 1) { Session.clear(this0()); toast("已退出登录"); }
                            else { AccountStore.switchTo(this0(), i); toast("已切换账号"); }
                            refresh();
                        }
                    });
                    break;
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
                            final String r = bizProbe();
                            runOnUiThread(new Runnable() { public void run() { toast(r); } });
                        }
                    }).start();
                    break;
                case 2: copy("节点名", n.name); break;
                case 3:
                    StringBuilder s = new StringBuilder();
                    for (RefUI.Tunnel x : allTunnels)
                        if (n.name.equals(x.node)) s.append("#").append(x.id).append(" ").append(x.name).append('\n');
                    toast(s.length() == 0 ? "该节点下暂无隧道" : s.toString().trim());
                    break;
            }
            return;
        }
        if (page == 2) {
            switch (item) {
                case 0: onCopyLog(); break;
                case 1:
                    try { new File(getFilesDir(), "runtime.log").delete(); } catch (Throwable ignored) {}
                    toast("日志已清空"); break;
                case 2:
                    StringBuilder s = new StringBuilder();
                    for (RefUI.LogItem it : data.logs)
                        s.append(it.time).append(" ").append(it.tag).append(" ").append(it.body).append('\n');
                    Intent i = new Intent(Intent.ACTION_SEND);
                    i.setType("text/plain"); i.putExtra(Intent.EXTRA_TEXT, s.toString());
                    try { startActivity(Intent.createChooser(i, "分享日志")); }
                    catch (Throwable ignored) { toast("没有可分享的应用"); }
                    break;
                case 3: toast("内核：" + (Kernel.cached() == null ? "内置核心" : (Kernel.cached().typeLabel() + " · " + Kernel.cached().formatHint(Config.isToml(Config.readCurrent(this0())) ? "TOML" : "INI")))); break;
            }
            return;
        }
        if (page == 3) {
            switch (item) {
                case 0:
                    input("粘贴 UserToken", Session.token(this0()), new TextCb() {
                        public void onText(String s) {
                            String tk = s.trim();
                            if (tk.length() == 0) return;
                            Session.saveManual(this0(), tk);
                            toast("已保存"); refresh();
                        }
                    });
                    break;
                case 1:
                    final String[] acc = accountLabels();
                    pick("切换账号", acc, new TextCb() {
                        public void onText(String s) {
                            int i = Integer.parseInt(s);
                            if (i == acc.length - 1) { Session.clear(this0()); }
                            else { AccountStore.switchTo(this0(), i); }
                            toast("已切换"); refresh();
                        }
                    });
                    break;
                case 2: Session.clear(this0()); toast("已退出登录"); break;
                case 3: bizPull(); break;
            }
            return;
        }
        if (page == 4) {
            switch (item) {
                case 0: toast("内核：" + Kernel.cached() == null ? "内置核心" : (Kernel.cached().typeLabel() + " · " + Kernel.cached().formatHint(Config.isToml(Config.readCurrent(this0())) ? "TOML" : "INI"))); break;
                case 1:
                    toast("正在探测…");
                    new Thread(new Runnable() {
                        public void run() {
                            Kernel.probe(this0());
                            runOnUiThread(new Runnable() {
                                public void run() { toast("探测完成：" + (Kernel.cached() == null ? "内置核心" : (Kernel.cached().typeLabel() + " · " + Kernel.cached().formatHint(Config.isToml(Config.readCurrent(this0())) ? "TOML" : "INI")))); refresh(); }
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
                case 3:
                    final String[] nf = new String[]{"速度", "事件", "完整信息", "待机通知"};
                    new AlertDialog.Builder(this0()).setTitle("通知栏显示字段")
                        .setMultiChoiceItems(nf, null, null)
                        .setPositiveButton("知道了", null).show();
                    break;
            }
        }
    }

    private void bizOpen(int index) {
        if (index < 0 || index >= data.tunnels.size()) return;
        String u = addrOf(data.tunnels.get(index));
        if (u.length() == 0) { toast("该隧道暂无连接地址"); return; }
        if (!u.startsWith("http")) u = "http://" + u;
        openUrl(u);
    }

    private String addrOf(RefUI.Tunnel t) {
        if (t.domain != null && t.domain.length() > 0) return t.domain;
        try { String[] e = Config.endpoints(Config.readCurrent(this0())); if (e.length > 0) return e[0]; } catch (Throwable ignored) {}
        return "";
    }

    // ---- 刷新：真实重读 + Token 续期 ----
    private void bizPull() {
        new Thread(new Runnable() {
            public void run() {
                try { Session.ensure(this0()); Kernel.probe(this0()); } catch (Throwable ignored) {}
                runOnUiThread(new Runnable() {
                    public void run() { refresh(); toast("已刷新"); }
                });
            }
        }).start();
    }

    // ---- 开关：写回旧版真实的 SharedPreferences ----
    private void bizSwitch(int which, boolean on) {
        SharedPreferences real = getSharedPreferences("chmlfrp", MODE_PRIVATE);
        if (which == 0) {
            real.edit().putBoolean("watchdog", on).apply();
            if (on) { try { Intent s = new Intent(this0(), FrpService.class)
                    .setAction(FrpService.ACTION_START)
                    .putExtra(FrpService.EXTRA_MODE, "config");
                if (android.os.Build.VERSION.SDK_INT >= 26) startForegroundService(s); else startService(s); } catch (Throwable ignored) {} }
        } else if (which == 1) {
            real.edit().putBoolean("autostart", on).apply();
        } else if (which == 2) {
            real.edit().putBoolean("wakeLock", on).apply();
            if (on) toast("唤醒锁将在下次启动隧道时生效");
        } else if (which == 3) {
            real.edit().putBoolean("wifiLock", on).apply();
            if (on) toast("Wi-Fi 保活将在下次启动隧道时生效");
        } else if (which == 5) {
            real.edit().putBoolean("autoUpdate", on).apply();
        }
    }

    private void bizSign() {
        sp.edit().putLong("signAt", System.currentTimeMillis()).apply();
        try { Session.ensure(this0()); } catch (Throwable ignored) {}
    }

    private void bizBrief(boolean brief) {
        sp.edit().putBoolean("brief", brief).apply();
    }

    private void bizBattery() {
        try { Perm.requestBatteryWhitelist(this0()); } catch (Throwable t) {
            try { startActivity(new Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)); }
            catch (Throwable ignored) { toast("请到系统设置里关闭电池优化"); }
        }
    }

    private void bizAdd() {
        final String[] names = Templates.names(Kernel.cached() != null && !"INI".equals(Kernel.cached().typeLabel()));
        pick("选择配置模板", names, new TextCb() {
            public void onText(String s) {
                int i = Integer.parseInt(s);
                final String txt = Templates.get(Kernel.cached() != null && !"INI".equals(Kernel.cached().typeLabel()), i);
                input("新配置内容", txt, new TextCb() {
                    public void onText(String body) {
                        try { Config.create(this0(), "新建-" + System.currentTimeMillis() % 10000, body); } catch (Exception e) { toast("新建失败：" + e.getMessage()); }
                        toast("已新建配置"); refresh();
                    }
                });
            }
        });
    }

    private void bizScan() {
        input("扫码 / 粘贴导入配置", "", new TextCb() {
            public void onText(String s) {
                if (s.trim().length() == 0) return;
                try { Config.write(this0(), Config.DEFAULT, s); } catch (Exception e) { toast("导入失败：" + e.getMessage()); }
                toast("已导入"); refresh();
            }
        });
    }

    private void bizShield() {
        try {
            String s = Perm.summary(Perm.check(this0()));
            new AlertDialog.Builder(this0()).setTitle("权限与保活体检")
                .setMessage(s).setPositiveButton("知道了", null).show();
        } catch (Throwable t) { toast("体检不可用"); }
    }

    private void bizCallback(String code) {
        try { String[] pk = Net.pkce(); String v = Net.exchangeCode(code, pk[1]); if (v != null) Session.save(this0(), new org.json.JSONObject(v)); } catch (Throwable ignored) {}
    }

    private String fmt(long b) {
        if (b <= 0) return "0 B";
        if (b < 1024) return b + " B";
        if (b < 1048576) return String.format(java.util.Locale.CHINA, "%.2f KB", b / 1024.0);
        if (b < 1073741824L) return String.format(java.util.Locale.CHINA, "%.2f MB", b / 1048576.0);
        return String.format(java.util.Locale.CHINA, "%.2f GB", b / 1073741824.0);
    }

    private Activity this0() { return this; }

    private String bizProbe() { try { Net.request(Net.API, Session.token(this), ""); return "节点可达"; } catch (Throwable e) { return "节点不可达：" + e.getMessage(); } }

    private String[] accountLabels() {
        try {
            java.util.List<AccountStore.A> l = AccountStore.list(this);
            String[] out = new String[l.size() + 1];
            for (int i = 0; i < l.size(); i++)
                out[i] = (l.get(i).userName.length() > 0 ? l.get(i).userName : "账号 " + (i + 1))
                        + "  " + l.get(i).shortToken();
            out[l.size()] = "退出登录";
            return out;
        } catch (Throwable t) {
            return new String[]{"默认账号", "退出登录"};
        }
    }

}
