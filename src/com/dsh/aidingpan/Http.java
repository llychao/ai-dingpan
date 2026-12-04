package com.dsh.aidingpan;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URL;
import java.util.Collections;
import java.util.Locale;
import java.util.zip.GZIPInputStream;
import javax.net.ssl.SNIHostName;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

/** 轻量 HTTP 客户端，避免引入第三方依赖。支持 gzip / chunked / POST 表单。 */
final class Http {

    static final String UA_ANDROID = "Dalvik/2.1.0 (Linux; U; Android 13; MZJ)";
    static final String UA_WEB = "Mozilla/5.0 (Linux; Android 13; Mobile) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36";

    static String get(String url, int timeoutMs) throws IOException {
        return get(url, timeoutMs, UA_WEB, null);
    }

    static String get(String url, int timeoutMs, String ua, String referer) throws IOException {
        IOException last = null;
        for (int i = 0; i < 2; i++) {
            try {
                return new String(rawBytes(url, null, timeoutMs, ua, referer), "UTF-8");
            } catch (IOException e) {
                last = e;
                sleep(180);
            }
        }
        throw last == null ? new IOException("unknown") : last;
    }

    static String postOnce(String url, String body, int timeoutMs, String ua, String referer) throws IOException {
        return new String(rawBytes(url, body, timeoutMs, ua, referer), "UTF-8");
    }

    static String getOnceRaw(String url, int timeoutMs, String ua, String referer) throws IOException {
        return new String(rawBytes(url, null, timeoutMs, ua, referer), "UTF-8");
    }

    static String post(String url, String body, int timeoutMs, String ua, String referer) throws IOException {
        IOException last = null;
        for (int i = 0; i < 2; i++) {
            try {
                return new String(rawBytes(url, body, timeoutMs, ua, referer), "UTF-8");
            } catch (IOException e) {
                last = e;
                sleep(180);
            }
        }
        throw last == null ? new IOException("unknown") : last;
    }

    static byte[] rawBytes(String url, String body, int timeoutMs, String ua, String referer) throws IOException {
        URL u = new URL(url);
        boolean tls = "https".equalsIgnoreCase(u.getProtocol());
        String host = u.getHost();
        int port = u.getPort() > 0 ? u.getPort() : (tls ? 443 : 80);
        String path = (u.getPath() == null || u.getPath().isEmpty() ? "/" : u.getPath())
                + (u.getQuery() == null ? "" : "?" + u.getQuery());

        Socket sock;
        if (tls) {
            SSLSocket ss = (SSLSocket) SSLSocketFactory.getDefault().createSocket();
            ss.connect(new InetSocketAddress(host, port), timeoutMs);
            ss.setSoTimeout(timeoutMs);
            try {
                SSLParameters p = ss.getSSLParameters();
                p.setServerNames(Collections.singletonList(new SNIHostName(host)));
                p.setEndpointIdentificationAlgorithm("HTTPS");
                ss.setSSLParameters(p);
            } catch (Throwable ignored) {
            }
            ss.startHandshake();
            sock = ss;
        } else {
            sock = new Socket();
            sock.connect(new InetSocketAddress(host, port), timeoutMs);
            sock.setSoTimeout(timeoutMs);
        }

        try {
            byte[] payload = body == null ? null : body.getBytes("UTF-8");
            StringBuilder h = new StringBuilder();
            h.append(body == null ? "GET " : "POST ").append(path).append(" HTTP/1.1\r\n");
            h.append("Host: ").append(host).append("\r\n");
            h.append("User-Agent: ").append(ua == null ? UA_WEB : ua).append("\r\n");
            if (referer != null && !referer.isEmpty()) h.append("Referer: ").append(referer).append("\r\n");
            if (payload != null) {
                h.append("Content-Type: application/x-www-form-urlencoded; charset=UTF-8\r\n");
                h.append("Content-Length: ").append(payload.length).append("\r\n");
            }
            h.append("Accept: */*\r\n");
            h.append("Accept-Encoding: gzip\r\n");
            h.append("Connection: close\r\n\r\n");

            OutputStream os = sock.getOutputStream();
            os.write(h.toString().getBytes("UTF-8"));
            if (payload != null) os.write(payload);
            os.flush();

            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            InputStream in = sock.getInputStream();
            while (true) {
                int n;
                try {
                    n = in.read(buf);
                } catch (java.net.SocketTimeoutException te) {
                    break;
                }
                if (n <= 0) break;
                bo.write(buf, 0, n);
            }
            return decodeBytes(bo.toByteArray());
        } finally {
            try { sock.close(); } catch (IOException ignored) { }
        }
    }

    private static byte[] decodeBytes(byte[] all) throws IOException {
        String s = new String(all, "ISO-8859-1");
        int idx = s.indexOf("\r\n\r\n");
        if (idx < 0) throw new IOException("响应不完整");
        String head = s.substring(0, idx);
        String[] lines = head.split("\r\n");
        int code;
        try {
            code = Integer.parseInt(lines[0].split(" ")[1]);
        } catch (Exception e) {
            throw new IOException("响应状态异常");
        }
        boolean chunked = false, gzip = false;
        for (int i = 1; i < lines.length; i++) {
            String l = lines[i].toLowerCase(Locale.US);
            if (l.startsWith("transfer-encoding:") && l.contains("chunked")) chunked = true;
            if (l.startsWith("content-encoding:") && l.contains("gzip")) gzip = true;
        }
        byte[] body = new byte[all.length - idx - 4];
        System.arraycopy(all, idx + 4, body, 0, body.length);
        if (chunked) body = dechunk(body);
        if (gzip && body.length > 1) {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            GZIPInputStream g = new GZIPInputStream(new ByteArrayInputStream(body));
            byte[] buf = new byte[8192];
            int n;
            while ((n = g.read(buf)) > 0) bo.write(buf, 0, n);
            g.close();
            body = bo.toByteArray();
        }
        if (code >= 400) throw new IOException("HTTP " + code);
        return body;
    }

    private static byte[] dechunk(byte[] in) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int i = 0;
        while (i < in.length) {
            int j = i;
            while (j < in.length && in[j] != '\r') j++;
            if (j >= in.length) break;
            String sizeLine = new String(in, i, j - i, java.nio.charset.StandardCharsets.ISO_8859_1).trim();
            int semi = sizeLine.indexOf(';');
            if (semi >= 0) sizeLine = sizeLine.substring(0, semi);
            int size;
            try {
                size = Integer.parseInt(sizeLine.trim(), 16);
            } catch (NumberFormatException e) {
                break;
            }
            i = j + 2;
            if (size == 0) break;
            if (i + size > in.length) size = in.length - i;
            out.write(in, i, size);
            i += size + 2;
        }
        return out.toByteArray();
    }

    /** HttpURLConnection 兜底，处理部分服务器对裸 socket 不友好的情况。 */
    static String getOnce(String url, int timeoutMs, String ua, String referer) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(timeoutMs);
        c.setReadTimeout(timeoutMs);
        c.setRequestProperty("User-Agent", ua == null ? UA_WEB : ua);
        if (referer != null) c.setRequestProperty("Referer", referer);
        c.setRequestProperty("Accept", "*/*");
        c.setRequestProperty("Connection", "close");
        c.setUseCaches(false);
        int code = c.getResponseCode();
        InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
        if (in == null) throw new IOException("HTTP " + code);
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
        in.close();
        if (code >= 400) throw new IOException("HTTP " + code);
        return new String(bo.toByteArray(), "UTF-8");
    }

    private static void sleep(long ms) {
        try { Thread.sleep(ms); } catch (InterruptedException ignored) { }
    }
}

/** 极简 JSON 解析器。 */
final class Json {
    private final String s;
    private int i = 0;

    private Json(String s) { this.s = s; }

    static Object parse(String s) {
        try {
            return new Json(s).readValue();
        } catch (RuntimeException e) {
            return null;
        }
    }

    private void ws() {
        while (i < s.length() && Character.isWhitespace(s.charAt(i))) i++;
    }

    private Object readValue() {
        ws();
        if (i >= s.length()) return null;
        char c = s.charAt(i);
        if (c == '{') return readObject();
        if (c == '[') return readArray();
        if (c == '"') return readString();
        if (c == 't') { i += 4; return Boolean.TRUE; }
        if (c == 'f') { i += 5; return Boolean.FALSE; }
        if (c == 'n') { i += 4; return null; }
        return readNumber();
    }

    @SuppressWarnings("unchecked")
    private java.util.Map<String, Object> readObject() {
        java.util.Map<String, Object> m = new java.util.LinkedHashMap<>();
        i++;
        ws();
        if (i < s.length() && s.charAt(i) == '}') { i++; return m; }
        while (i < s.length()) {
            ws();
            String k = readString();
            ws();
            if (i >= s.length() || s.charAt(i) != ':') throw new RuntimeException("bad object");
            i++;
            m.put(k, readValue());
            ws();
            if (i >= s.length()) break;
            char c = s.charAt(i++);
            if (c == '}') break;
            if (c != ',') throw new RuntimeException("bad object");
        }
        return m;
    }

    private java.util.List<Object> readArray() {
        java.util.List<Object> a = new java.util.ArrayList<>();
        i++;
        ws();
        if (i < s.length() && s.charAt(i) == ']') { i++; return a; }
        while (i < s.length()) {
            a.add(readValue());
            ws();
            if (i >= s.length()) break;
            char c = s.charAt(i++);
            if (c == ']') break;
            if (c != ',') throw new RuntimeException("bad array");
        }
        return a;
    }

    private String readString() {
        if (s.charAt(i) != '"') throw new RuntimeException("bad string");
        i++;
        StringBuilder b = new StringBuilder();
        while (i < s.length()) {
            char c = s.charAt(i++);
            if (c == '"') break;
            if (c == '\\') {
                if (i >= s.length()) break;
                char e = s.charAt(i++);
                switch (e) {
                    case '"': b.append('"'); break;
                    case '\\': b.append('\\'); break;
                    case '/': b.append('/'); break;
                    case 'b': b.append('\b'); break;
                    case 'f': b.append('\f'); break;
                    case 'n': b.append('\n'); break;
                    case 'r': b.append('\r'); break;
                    case 't': b.append('\t'); break;
                    case 'u':
                        if (i + 4 <= s.length()) {
                            try {
                                b.append((char) Integer.parseInt(s.substring(i, i + 4), 16));
                            } catch (NumberFormatException ignored) { }
                            i += 4;
                        }
                        break;
                    default: b.append(e);
                }
            } else {
                b.append(c);
            }
        }
        return b.toString();
    }

    private Object readNumber() {
        int st = i;
        while (i < s.length()) {
            char c = s.charAt(i);
            if ((c >= '0' && c <= '9') || c == '-' || c == '+' || c == '.' || c == 'e' || c == 'E') i++;
            else break;
        }
        String n = s.substring(st, i);
        try {
            if (n.contains(".") || n.contains("e") || n.contains("E")) return Double.parseDouble(n);
            long v = Long.parseLong(n);
            return v;
        } catch (Exception e) {
            return 0L;
        }
    }

    @SuppressWarnings("unchecked")
    static java.util.Map<String, Object> map(Object o) {
        return o instanceof java.util.Map ? (java.util.Map<String, Object>) o : null;
    }

    @SuppressWarnings("unchecked")
    static java.util.List<Object> list(Object o) {
        return o instanceof java.util.List ? (java.util.List<Object>) o : null;
    }

    static String str(Object o, String key) {
        java.util.Map<String, Object> m = map(o);
        if (m == null) return "";
        Object v = m.get(key);
        return v == null ? "" : String.valueOf(v);
    }

    static String str(Object o, int index) {
        java.util.List<Object> a = list(o);
        if (a == null || index < 0 || index >= a.size()) return "";
        Object v = a.get(index);
        return v == null ? "" : String.valueOf(v);
    }

    static double num(Object o, String key) {
        java.util.Map<String, Object> m = map(o);
        if (m == null) return Double.NaN;
        return toDouble(m.get(key));
    }

    static double num(Object o, int index) {
        java.util.List<Object> a = list(o);
        if (a == null || index < 0 || index >= a.size()) return Double.NaN;
        return toDouble(a.get(index));
    }

    static double toDouble(Object v) {
        if (v == null) return Double.NaN;
        if (v instanceof Number) return ((Number) v).doubleValue();
        try {
            return Double.parseDouble(String.valueOf(v));
        } catch (Exception e) {
            return Double.NaN;
        }
    }

    static int toInt(Object v) {
        double d = toDouble(v);
        return Double.isNaN(d) ? 0 : (int) d;
    }
}
