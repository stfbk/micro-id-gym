package eu.fbk.msclogger;

import java.io.IOException;
import java.io.OutputStream;
import java.io.PrintStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Event sinks: the MSC Drawer web app (Phase 3, rendering) and a JSONL event log for analysis. */
public final class Sinks {
    private Sinks() { }

    /** Sends each event to the MSC Drawer web app (POST /api/message), in the format the web app expects. */
    public static Pipeline.Sink webApp(Config cfg, PrintStream err) {
        final int[] counter = {0};
        return e -> {
            if (cfg.webapp == null || cfg.webapp.isEmpty()) return;
            counter[0]++;
            List<Object> headers = new ArrayList<>();
            List<String[]> all = new ArrayList<>();
            all.add(new String[]{"(MSC Logger) HTTP", e.httpSummary});
            all.add(new String[]{"(MSC Logger) generic label", e.genericLabel});
            all.add(new String[]{"(MSC Logger) status", e.status});
            all.addAll(e.headers);
            for (String[] h : all) {
                if (h[0].equalsIgnoreCase("Authorization") || h[0].equalsIgnoreCase("Cookie") || h[0].equalsIgnoreCase("Set-Cookie")) continue;
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("name", h[0]); m.put("value", h[1]);
                headers.add(m);
            }
            List<Object> params = new ArrayList<>();
            for (String[] p : e.payload) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("type", enc(p[0])); m.put("name", enc(p[1])); m.put("value", enc(p[2]));
                params.add(m);
            }
            // short label for the arrow (the web app appends the parameter names); HTTP details stay in the message page
            String label = counter[0] + ". " + e.label + (e.anomalous ? " [anomalous: " + String.join("; ", e.anomalies) + "]" : "");            String form = "sessionId=" + enc(cfg.sessionId) + "&from=" + enc(e.src) + "&to=" + enc(e.dst)
                    + "&label=" + enc(label) + "&headers=" + enc(Json.write(headers)) + "&params=" + enc(Json.write(params))
                    + "&body=" + enc(e.body.length() > 4000 ? e.body.substring(0, 4000) + "..." : e.body);
            try {
                HttpURLConnection c = (HttpURLConnection) new URL(cfg.webapp + "/api/message").openConnection(java.net.Proxy.NO_PROXY);
                c.setRequestMethod("POST");
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
                try (OutputStream o = c.getOutputStream()) { o.write(form.getBytes(StandardCharsets.UTF_8)); }
                c.getResponseCode();
                c.disconnect();
            } catch (IOException ex) {
                err.println("MSC Logger: cannot send event to " + cfg.webapp + ": " + ex.getMessage());
            }
        };
    }

    /** Appends each enriched event as one JSON line (the event tuple, without credentials). */
    public static Pipeline.Sink eventLog(Config cfg, PrintStream err) {
        return e -> {
            if (cfg.eventLog == null || cfg.eventLog.isEmpty()) return;
            try {
                Files.write(Paths.get(cfg.eventLog), (Json.write(e.toMap()) + "\n").getBytes(StandardCharsets.UTF_8),
                        StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            } catch (IOException ex) {
                err.println("MSC Logger: cannot write event log: " + ex.getMessage());
            }
        };
    }

    private static String enc(String s) {
        try { return URLEncoder.encode(s == null ? "" : s, "UTF-8"); } catch (Exception ex) { return ""; }
    }
}
