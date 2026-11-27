package eu.fbk.msclogger;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * One intercepted HTTP request/response pair, independent of the capture back-end (Burp or the standalone proxy).
 * {@code listener} identifies the proxy listener that received the request (e.g. its port), from which the
 * network sender of the request is derived.
 */
public final class HttpExchange {
    public final String listener;
    public final long timestamp;
    public final String host;           // host[:port] the request is directed to
    public final String method;
    public final String path;           // path without query
    public final String query;          // raw query, may be empty
    public final List<String[]> requestHeaders;
    public final String requestBody;
    public final int status;            // 0 if no response
    public final List<String[]> responseHeaders;
    public final String responseBody;

    public HttpExchange(String listener, long timestamp, byte[] rawRequest, byte[] rawResponse, String defaultHost) {
        this.listener = listener;
        this.timestamp = timestamp;
        String[] req = split(rawRequest);
        String[] line = req[0].split(" ", 3);
        this.method = line.length > 0 ? line[0] : "";
        String target = line.length > 1 ? line[1] : "/";
        this.requestHeaders = headers(req[1]);
        this.requestBody = decodeBody(requestHeaders, req[2]);
        String h = header(requestHeaders, "Host");
        if (target.startsWith("http://") || target.startsWith("https://")) {   // absolute-form (proxy requests)
            String rest = target.substring(target.indexOf("://") + 3);
            int slash = rest.indexOf('/');
            if (h == null) h = slash < 0 ? rest : rest.substring(0, slash);
            target = slash < 0 ? "/" : rest.substring(slash);
        }
        this.host = h != null ? h.trim() : defaultHost;
        int q = target.indexOf('?');
        this.path = q < 0 ? target : target.substring(0, q);
        this.query = q < 0 ? "" : target.substring(q + 1);
        if (rawResponse != null && rawResponse.length > 0) {
            String[] res = split(rawResponse);
            String[] sl = res[0].split(" ", 3);
            int st = 0;
            try { st = Integer.parseInt(sl[1].trim()); } catch (RuntimeException ignored) { }
            this.status = st;
            this.responseHeaders = headers(res[1]);
            this.responseBody = decodeBody(responseHeaders, res[2]);
        } else {
            this.status = 0;
            this.responseHeaders = new ArrayList<>();
            this.responseBody = "";
        }
    }

    /** Splits a raw HTTP message into start line, header block, and body. */
    private static String[] split(byte[] raw) {
        String m = new String(raw, StandardCharsets.ISO_8859_1);
        int end = m.indexOf("\r\n\r\n");
        int sep = 4;
        if (end < 0) { end = m.indexOf("\n\n"); sep = 2; }
        String head = end < 0 ? m : m.substring(0, end);
        String body = end < 0 ? "" : m.substring(end + sep);
        int nl = head.indexOf('\n');
        String start = (nl < 0 ? head : head.substring(0, nl)).trim();
        String hdrs = nl < 0 ? "" : head.substring(nl + 1);
        return new String[]{start, hdrs, body};   // body still as ISO-8859-1 (raw bytes), see decodeBody
    }

    /** Removes chunked transfer coding and gzip/deflate content coding, then decodes the body as UTF-8. */
    private static String decodeBody(List<String[]> hs, String rawLatin1) {
        byte[] b = rawLatin1.getBytes(StandardCharsets.ISO_8859_1);
        try {
            String te = header(hs, "Transfer-Encoding");
            if (te != null && te.toLowerCase().contains("chunked")) b = dechunk(b);
            String ce = header(hs, "Content-Encoding");
            if (ce != null && ce.toLowerCase().contains("gzip"))
                b = new java.util.zip.GZIPInputStream(new java.io.ByteArrayInputStream(b)).readAllBytes();
            else if (ce != null && ce.toLowerCase().contains("deflate"))
                b = new java.util.zip.InflaterInputStream(new java.io.ByteArrayInputStream(b)).readAllBytes();
        } catch (java.io.IOException | RuntimeException ignored) {
            // leave the body as it is
        }
        return new String(b, StandardCharsets.UTF_8);
    }

    private static byte[] dechunk(byte[] b) {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        int i = 0;
        while (i < b.length) {
            int eol = i;
            while (eol + 1 < b.length && !(b[eol] == '\r' && b[eol + 1] == '\n')) eol++;
            String sizeLine = new String(b, i, eol - i, StandardCharsets.ISO_8859_1).split(";")[0].trim();
            int size = sizeLine.isEmpty() ? 0 : Integer.parseInt(sizeLine, 16);
            if (size == 0) break;
            int start = eol + 2;
            out.write(b, start, Math.min(size, b.length - start));
            i = start + size + 2;
        }
        return out.toByteArray();
    }

    private static List<String[]> headers(String block) {
        List<String[]> l = new ArrayList<>();
        for (String line : block.split("\r?\n")) {
            int c = line.indexOf(':');
            if (c > 0) l.add(new String[]{line.substring(0, c).trim(), line.substring(c + 1).trim()});
        }
        return l;
    }

    public static String header(List<String[]> hs, String name) {
        for (String[] h : hs) if (h[0].equalsIgnoreCase(name)) return h[1];
        return null;
    }

    public String requestContentType() {
        String ct = header(requestHeaders, "Content-Type");
        return ct == null ? "" : ct.split(";")[0].trim().toLowerCase();
    }

    public String responseContentType() {
        String ct = header(responseHeaders, "Content-Type");
        return ct == null ? "" : ct.split(";")[0].trim().toLowerCase();
    }

    public static Map<String, String> parseForm(String s) {
        Map<String, String> m = new LinkedHashMap<>();
        if (s == null || s.isEmpty()) return m;
        for (String kv : s.split("&")) {
            if (kv.isEmpty()) continue;
            int e = kv.indexOf('=');
            String k = e < 0 ? kv : kv.substring(0, e);
            String v = e < 0 ? "" : kv.substring(e + 1);
            try {
                m.put(URLDecoder.decode(k, "UTF-8"), URLDecoder.decode(v, "UTF-8"));
            } catch (Exception ex) {
                m.put(k, v);
            }
        }
        return m;
    }
}
