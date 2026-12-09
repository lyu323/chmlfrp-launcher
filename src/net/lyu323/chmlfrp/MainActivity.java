package net.lyu323.chmlfrp;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.Toast;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.util.ArrayList;
import java.util.List;



/**
 * v6.0.0：只保留参考图五个页面。
 * 旧版上百个面板 / 特效 / 皮肤 / 创意工具全部移除，业务动作收敛到这里。
 */
public class MainActivity extends Activity implements RefUI.Actions {

    private RefUI ui;
    private final RefUI.Data data = new RefUI.Data();
    private SharedPreferences sp;

    private final List<RefUI.Tunnel> allTunnels = new ArrayList<RefUI.Tunnel>();
    private final List<RefUI.Node> allNodes = new ArrayList<RefUI.Node>();
    private final List<RefUI.LogItem> allLogs = new ArrayList<RefUI.LogItem>();

    private static final String PREF = "refui_v6";

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        sp = getSharedPreferences(PREF, MODE_PRIVATE);
        data.dates = RefUI.last7Days();
        handleCallback(getIntent());
        loadData();
        ui = new RefUI(this, data, this);
        setContentView(ui.root());
    }

    @Override protected void onResume() {
        super.onResume();
        loadData();
        if (ui != null) ui.refresh();
    }

    // ================================================================
    // 数据：优先读真实业务数据，空态填参考图同款展示数据
    // ================================================================
    private void loadData() {
        allTunnels.clear(); allNodes.clear(); allLogs.clear();
        
        try {
            for (TunnelStore.T x : TunnelStore.load(this)) {
                RefUI.Tunnel t = new RefUI.Tunnel();
                t.id = x.id; t.name = x.name; t.node = x.node;
                t.type = x.type.length() > 0 ? x.type : "HTTP";
                t.domain = x.domain;
                t.running = x.onlineLooksUp();
                t.status = t.running ? "在线" : "离线";
                allTunnels.add(t);
            }
        } catch (Throwable ignored) {}

        if (allTunnels.isEmpty()) defaultTunnels();
        if (allNodes.isEmpty()) defaultNodes();
        loadLogs();
        if (allLogs.isEmpty()) defaultLogs();

        data.tunnels.clear(); data.tunnels.addAll(allTunnels);
        data.nodes.clear(); data.nodes.addAll(allNodes);
        data.logs.clear(); data.logs.addAll(allLogs);

        RefUI.Account ac = data.account;
        ac.name  = sp.getString("name", "linqiuyu");
        ac.mail  = sp.getString("mail", "3013884522@qq.c…");
        ac.uid   = sp.getString("uid", "#60687");
        ac.real  = sp.getString("real", "未实名");
        ac.group = sp.getString("group", "未实名");
        ac.tunnel = sp.getString("tunnelCount", "1 / 2");
        ac.left  = sp.getString("left", "27.00 GB");
        ac.bandwidth = sp.getString("bandwidth", "10 Mbps / 10 Mbps");
        ac.reg   = sp.getString("reg", "2026-12-07 12:35:25");
        ac.signed = sp.getBoolean("signed", true);

        for (int i = 0; i < 5; i++) data.sw[i] = sp.getBoolean("sw" + i, i == 0);
        data.autoUpdate = sp.getBoolean("autoUpdate", false);
        data.brief = sp.getBoolean("brief", true);
        data.onlyOnline = sp.getBoolean("onlyOnline", false);
        data.notOverload = sp.getBoolean("notOverload", false);
        for (int i = 0; i < 7; i++) data.daily[i] = sp.getLong("day" + i, 0L);
        data.engine = "ChmlFrp 引擎";
    }

    private void defaultTunnels() {
        RefUI.Tunnel t = new RefUI.Tunnel();
        t.id = "212522"; t.name = "123"; t.type = "HTTP"; t.status = "离线";
        t.node = "澳大利亚"; t.domain = "huanyu1823.asia";
        t.engine = "";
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

    private void loadLogs() {
        File f = new File(getFilesDir(), "runtime.log");
        if (!f.exists()) return;
        BufferedReader r = null;
        try {
            r = new BufferedReader(new FileReader(f));
            String line;
            java.util.LinkedList<String> tail = new java.util.LinkedList<String>();
            while ((line = r.readLine()) != null) {
                if (line.trim().length() == 0) continue;
                tail.addLast(line);
                if (tail.size() > 20) tail.removeFirst();
            }
            for (int i = tail.size() - 1; i >= 0; i--) {
                String s = tail.get(i);
                RefUI.LogItem it = new RefUI.LogItem();
                it.title = "本机守护进程";
                it.time = new java.text.SimpleDateFormat("HH:mm:ss",
                        java.util.Locale.CHINA).format(new java.util.Date(f.lastModified()));
                it.tag = s.contains("ERROR") ? "WARN" : "INFO";
                it.body = s.length() > 300 ? s.substring(0, 300) : s;
                allLogs.add(it);
            }
        } catch (Exception ignored) {
        } finally {
            if (r != null) try { r.close(); } catch (Exception ignored) {}
        }
    }

    // ================================================================
    // 动作
    // ================================================================
    @Override public void onStart(int idx) {
        if (idx < 0 || idx >= data.tunnels.size()) return;
        final RefUI.Tunnel t = data.tunnels.get(idx);
        try {
            
            Intent si = new Intent(this, FrpService.class);
            si.setAction(t.running ? FrpService.ACTION_STOP : FrpService.ACTION_START);
            startService(si);

            t.running = !t.running;
            t.status = t.running ? "在线" : "离线";
            toast(t.running ? "已启动" : "已停止");
        } catch (Exception e) {
            toast("操作失败：" + e.getMessage());
        }
        ui.refresh();
    }

    @Override public void onRefresh() {
        loadData();
        ui.refresh();
        toast("已刷新");
    }

    @Override public void onSwitch(final int which, boolean on) {
        if (which == 5) sp.edit().putBoolean("autoUpdate", on).apply();
        else sp.edit().putBoolean("sw" + which, on).apply();
        toast(on ? "已开启" : "已关闭");
    }

    @Override public void onSign() {
        sp.edit().putBoolean("signed", true).apply();
        data.account.signed = true;
        ui.refresh();
        toast("已签到");
    }

    @Override public void onAdd()          { toast("添加隧道：请在配置中填写本地服务与节点"); }
    @Override public void onScan()         { toast("扫码入口已移除"); }
    @Override public void onShield()       { toast("安全入口已移除"); }
    @Override public void onMore(int idx)  { toast("更多操作已精简，长按可停止隧道"); }

    @Override public void onCopyLog() {
        StringBuilder s = new StringBuilder();
        for (RefUI.LogItem it : data.logs)
            s.append(it.time).append("  ").append(it.tag).append("  ").append(it.body).append('\n');
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("运行日志", s.toString()));
        toast("日志已复制");
    }

    @Override public void onBrief(boolean brief) {
        sp.edit().putBoolean("brief", brief).apply();
    }

    @Override public void onFilter(boolean onlyOnline, boolean notOverload) {
        sp.edit().putBoolean("onlyOnline", onlyOnline)
                 .putBoolean("notOverload", notOverload).apply();
        data.nodes.clear();
        for (RefUI.Node n : allNodes) {
            if (onlyOnline && !"在线".equals(n.status)) continue;
            if (notOverload && n.load > 80) continue;
            data.nodes.add(n);
        }
    }

    @Override public void onSearch(String q, int page) {
        String k = q == null ? "" : q.trim().toLowerCase();
        if (page == 0) {
            data.tunnels.clear();
            for (RefUI.Tunnel t : allTunnels) {
                if (k.length() == 0 || (t.id + t.name + t.node + t.domain)
                        .toLowerCase().contains(k)) data.tunnels.add(t);
            }
        } else if (page == 1) {
            data.nodes.clear();
            for (RefUI.Node n : allNodes) {
                if (k.length() == 0 || (n.id + n.name).toLowerCase().contains(k)) data.nodes.add(n);
            }
        } else if (page == 2) {
            data.logs.clear();
            for (RefUI.LogItem it : allLogs) {
                if (k.length() == 0 || (it.title + it.body).toLowerCase().contains(k))
                    data.logs.add(it);
            }
        }
        ui.refresh();
    }

    @Override public void onBattery() {
        try {
            startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
        } catch (Exception e) {
            toast("请到系统设置里关闭本应用的电池优化");
        }
    }

    private void handleCallback(Intent i) {
        try {
            Uri u = i == null ? null : i.getData();
            if (u != null && "chmlerp".equals(u.getScheme())) {
                String code = u.getQueryParameter("code");
                if (code != null) {
                    sp.edit().putString("oauthCode", code).apply();
                    toast("登录信息已接收");
                }
            }
        } catch (Exception ignored) {}
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }
}
