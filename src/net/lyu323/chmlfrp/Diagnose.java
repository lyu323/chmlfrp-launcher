package net.lyu323.chmlfrp;

import android.os.Build;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URL;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.List;

import javax.net.ssl.SSLHandshakeException;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSession;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

/**
 * 连接诊断：从客户端复现浏览器访问失败的原因。
 *
 * 重点识别 ERR_SSL_UNRECOGNIZED_NAME_ALERT（TLS alert 112）：
 * 服务端没有为 ClientHello 里的 SNI 名字配置站点，握手在发证书之前就断了。
 * 这属于节点/面板侧配置，客户端无法"修好"，但能给出可执行的排查方向。
 */
public final class Diagnose {
    private Diagnose() {}

    public static final class Result {
        public boolean ok;
        public boolean unrecognizedName;
        public String report = "";
        public String advice = "";
    }

    public static Result check(String endpoint, String nodeAddr) { return new Result(); }

    private static boolean trySni(String ip, int port, String sni) { return false; }

    private static String shortDn(String dn) { return ""; }

    private static String unrecognizedAdvice(String host, String nodeAddr, List<String> ips) { return ""; }
}
