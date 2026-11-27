package eu.fbk.msclogger;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Configuration of the logger, read from a JSON file. It holds the inputs the security expert provides:
 * the Endpoint List (Phase 1), the Field Relevance Configuration (Phase 2), the protocol-specific label
 * refinements, and the parameters to extract as metadata.
 */
public final class Config {

    /** An endpoint of the Endpoint List, together with its Field Relevance Configuration. */
    public static final class Endpoint {
        public String actor;                 // actor exposing the endpoint (e.g. "AS", "Client")
        public String host;                  // host[:port] of that actor
        public String path;                  // exact path, or prefix if it ends with '*'
        public List<String> methods = new ArrayList<>();         // expected HTTP methods (empty = any)
        public List<String> contentTypes = new ArrayList<>();    // expected request media types (empty = any)
        public List<String> requiredHeaders = new ArrayList<>(); // request headers that must be present
        public boolean notification;         // requests to this endpoint expect no protocol reply

        public boolean matches(String h, String p) {
            if (!host.equalsIgnoreCase(h)) return false;
            return path.endsWith("*") ? p.startsWith(path.substring(0, path.length() - 1)) : path.equals(p);
        }
    }

    /** A protocol-specific refinement of the generic semantic labels. */
    public static final class LabelRule {
        public String label;                 // e.g. "AuthRequest"
        public String generic;               // generic label it refines: Request, Response, Notification, Error
        public String path;                  // endpoint path (exact, or prefix with '*'); null = any
        public List<String> requiredParams = new ArrayList<>(); // metadata keys that must be present
    }

    public String protocol = "HTTP";
    public String sessionId = "default";
    public String webapp = "";               // e.g. http://localhost:5000 (empty = do not send)
    public String eventLog = "";             // JSONL file where enriched events are appended (empty = none)
    public boolean keepAnomalous = true;     // retain messages that fail Phase 2 as Unclassified events
    public String defaultSource = "User-Agent";
    public Map<String, String> listeners = new LinkedHashMap<>(); // proxy listener -> actor sending through it
    public List<Endpoint> endpoints = new ArrayList<>();
    public List<LabelRule> labels = new ArrayList<>();
    public List<String> metadata = new ArrayList<>();

    @SuppressWarnings("unchecked")
    public static Config load(Path file) throws java.io.IOException {
        Map<String, Object> j = (Map<String, Object>) Json.parse(new String(Files.readAllBytes(file), StandardCharsets.UTF_8));
        Config c = new Config();
        c.protocol = str(j, "protocol", c.protocol);
        c.sessionId = str(j, "sessionId", c.sessionId);
        c.webapp = str(j, "webapp", c.webapp);
        c.eventLog = str(j, "eventLog", c.eventLog);
        c.defaultSource = str(j, "defaultSource", c.defaultSource);
        if (j.get("keepAnomalous") instanceof Boolean) c.keepAnomalous = (Boolean) j.get("keepAnomalous");
        if (j.get("listeners") instanceof Map)
            for (Map.Entry<String, Object> e : ((Map<String, Object>) j.get("listeners")).entrySet())
                c.listeners.put(e.getKey(), String.valueOf(e.getValue()));
        for (Object o : list(j, "endpoints")) {
            Map<String, Object> m = (Map<String, Object>) o;
            Endpoint e = new Endpoint();
            e.actor = str(m, "actor", "");
            e.host = str(m, "host", "");
            e.path = str(m, "path", "/");
            e.methods = strings(m, "methods");
            e.contentTypes = strings(m, "contentTypes");
            e.requiredHeaders = strings(m, "requiredHeaders");
            e.notification = Boolean.TRUE.equals(m.get("notification"));
            c.endpoints.add(e);
        }
        for (Object o : list(j, "labels")) {
            Map<String, Object> m = (Map<String, Object>) o;
            LabelRule r = new LabelRule();
            r.label = str(m, "label", "");
            r.generic = str(m, "generic", "Request");
            r.path = (String) m.get("path");
            r.requiredParams = strings(m, "requiredParams");
            c.labels.add(r);
        }
        c.metadata = strings(j, "metadata");
        return c;
    }

    private static String str(Map<String, Object> m, String k, String d) {
        Object v = m.get(k);
        return v == null ? d : String.valueOf(v);
    }

    @SuppressWarnings("unchecked")
    private static List<Object> list(Map<String, Object> m, String k) {
        Object v = m.get(k);
        return v instanceof List ? (List<Object>) v : new ArrayList<>();
    }

    private static List<String> strings(Map<String, Object> m, String k) {
        List<String> l = new ArrayList<>();
        for (Object o : list(m, k)) l.add(String.valueOf(o));
        return l;
    }

    /** The actor exposing a host, if the host appears in the Endpoint List. */
    public String actorOfHost(String host) {
        for (Endpoint e : endpoints) if (e.host.equalsIgnoreCase(host)) return e.actor;
        return null;
    }
}
