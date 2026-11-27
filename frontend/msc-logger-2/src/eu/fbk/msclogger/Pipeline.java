package eu.fbk.msclogger;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Phases 1 and 2 of the approach: interception and extraction, then classification and enrichment.
 * Phase 3 (rendering) is done by the MSC Drawer web app, which receives the enriched events from a {@link Sink}.
 */
public final class Pipeline {

    /** Receives enriched events, e.g. to send them to the web app or to append them to a log. */
    public interface Sink { void accept(Event e); }

    private static final String[] STATIC_SUFFIXES = {".css", ".js", ".map", ".png", ".jpg", ".jpeg", ".gif", ".svg",
            ".ico", ".woff", ".woff2", ".ttf", ".eot"};

    private final Config cfg;
    private final List<Sink> sinks = new ArrayList<>();

    public Pipeline(Config cfg) { this.cfg = cfg; }

    public Pipeline addSink(Sink s) { sinks.add(s); return this; }

    /** Which events of an exchange to emit: capture back-ends emit the request event as soon as the request is
     *  seen and the response event when the response arrives, so that the MSC follows the real order. */
    public enum Emit { REQUEST, RESPONSE, BOTH }

    /** Processes one intercepted exchange and returns (and emits) its request and response events. */
    public List<Event> process(HttpExchange x) { return process(x, Emit.BOTH); }

    public synchronized List<Event> process(HttpExchange x, Emit emit) {
        List<Event> out = new ArrayList<>();
        // ---- Phase 1: interception and extraction ----------------------------------------------------------
        String lowerPath = x.path.toLowerCase(Locale.ROOT);
        for (String s : STATIC_SUFFIXES) if (lowerPath.endsWith(s)) return out;      // static resources
        String dstActor = cfg.actorOfHost(x.host);
        if (dstActor == null) return out;                                           // not part of the deployment
        String srcActor = cfg.listeners.getOrDefault(x.listener, cfg.defaultSource);
        Config.Endpoint ep = null;
        for (Config.Endpoint e : cfg.endpoints) if (e.matches(x.host, x.path)) { ep = e; break; }
        List<String> anomalies = new ArrayList<>();
        if (ep == null) anomalies.add("endpoint not in the Endpoint List: " + x.host + x.path);

        // ---- Phase 2, step 1: relevance filtering ----------------------------------------------------------
        if (ep != null) {
            if (!ep.methods.isEmpty() && !ep.methods.contains(x.method))
                anomalies.add("unexpected method " + x.method + " (expected " + ep.methods + ")");
            String ct = x.requestContentType();
            if (!ep.contentTypes.isEmpty() && !ep.contentTypes.contains(ct))
                anomalies.add("unexpected content type '" + ct + "' (expected " + ep.contentTypes + ")");
            for (String h : ep.requiredHeaders)
                if (HttpExchange.header(x.requestHeaders, h) == null) anomalies.add("missing header " + h);
        }
        if (!anomalies.isEmpty() && !cfg.keepAnomalous) return out;

        // ---- Phase 2, steps 2-3: semantic labeling and structural enrichment ----------------------------------
        Event req = new Event();
        req.src = srcActor;
        req.dst = dstActor;
        req.timestamp = x.timestamp;
        req.status = "sent";
        req.httpSummary = x.method + " " + x.path;
        for (String[] h : x.requestHeaders) req.headers.add(h);
        req.body = x.requestBody;
        addParams(req, HttpExchange.parseForm(x.query), "query");
        String rct = x.requestContentType();
        if (rct.equals("application/x-www-form-urlencoded")) addParams(req, HttpExchange.parseForm(x.requestBody), "body");
        else if (rct.contains("json")) addJson(req, x.requestBody, "json");
        addHeaderMetadata(req, x.requestHeaders);
        req.genericLabel = req.metadata.containsKey("error") ? "Error" : (ep != null && ep.notification ? "Notification" : "Request");
        finish(req, x.path, anomalies, ep != null);
        out.add(req);

        if (x.status != 0) {
            Event res = new Event();
            res.src = dstActor;
            res.dst = srcActor;
            res.timestamp = x.timestamp;
            res.status = "received";
            String loc = HttpExchange.header(x.responseHeaders, "Location");
            res.httpSummary = x.status + (loc != null ? " -> " + loc.split("\\?")[0] : "");
            for (String[] h : x.responseHeaders) res.headers.add(h);
            res.body = x.responseBody;
            if (loc != null) {
                int q = loc.indexOf('?');
                int f = loc.indexOf('#');
                if (q >= 0) addParams(res, HttpExchange.parseForm(loc.substring(q + 1, f > q ? f : loc.length())), "location query");
                if (f >= 0) addParams(res, HttpExchange.parseForm(loc.substring(f + 1)), "location fragment");
            }
            String sct = x.responseContentType();
            if (sct.contains("json")) addJson(res, x.responseBody, "json body");
            addHeaderMetadata(res, x.responseHeaders);
            res.genericLabel = (x.status >= 400 || res.metadata.containsKey("error")) ? "Error" : "Response";
            // the response to a malformed request on a known endpoint is a regular response; only the responses
            // of unknown endpoints are unclassified
            finish(res, x.path, ep == null ? anomalies : new ArrayList<>(), ep != null);
            out.add(res);
        }
        List<Event> emitted = new ArrayList<>();
        for (Event e : out)
            if (emit == Emit.BOTH || (emit == Emit.REQUEST) == e.status.equals("sent")) emitted.add(e);
        for (Event e : emitted) for (Sink s : sinks) s.accept(e);
        return emitted;
    }

    /**
     * Applies the protocol-specific label refinement and records the anomalies. A message to a known endpoint that
     * fails relevance filtering keeps its label and is marked as malformed (anomalous, with the reasons), so that the
     * checker can still recognise the transition; a message to an endpoint that is not in the Endpoint List is
     * labeled Unclassified.
     */
    private void finish(Event e, String path, List<String> anomalies, boolean knownEndpoint) {
        e.label = e.genericLabel;
        for (Config.LabelRule r : cfg.labels) {
            if (!r.generic.equals(e.genericLabel)) continue;
            if (r.path != null && !(r.path.endsWith("*") ? path.startsWith(r.path.substring(0, r.path.length() - 1)) : r.path.equals(path))) continue;
            if (!e.metadata.keySet().containsAll(r.requiredParams)) continue;
            e.label = r.label;
            break;
        }
        if (!anomalies.isEmpty()) {
            e.anomalous = true;
            e.anomalies.addAll(anomalies);
            if (!knownEndpoint) e.label = "Unclassified";
        }
    }

    private void addParams(Event e, Map<String, String> params, String location) {
        for (Map.Entry<String, String> p : params.entrySet()) {
            e.payload.add(new String[]{location, p.getKey(), p.getValue()});
            if (cfg.metadata.contains(p.getKey())) e.metadata.put(p.getKey(), new String[]{p.getValue(), location});
        }
    }

    @SuppressWarnings("unchecked")
    private void addJson(Event e, String body, String location) {
        try {
            Object o = Json.parse(body);
            if (!(o instanceof Map)) return;
            for (Map.Entry<String, Object> p : ((Map<String, Object>) o).entrySet()) {
                Object v = p.getValue();
                String s = v instanceof Double && ((Double) v) == Math.rint((Double) v) ? String.valueOf(((Double) v).longValue()) : String.valueOf(v);
                e.payload.add(new String[]{location, p.getKey(), s});
                if (cfg.metadata.contains(p.getKey())) e.metadata.put(p.getKey(), new String[]{s, location});
            }
        } catch (RuntimeException ignored) {
            // not JSON after all: keep the raw body only
        }
    }

    private void addHeaderMetadata(Event e, List<String[]> headers) {
        for (String[] h : headers)
            for (String m : cfg.metadata)
                if (m.equalsIgnoreCase(h[0])) {
                    String v = m.equalsIgnoreCase("Authorization") ? h[1].split(" ")[0] + " ..." : h[1];  // do not keep credentials
                    e.metadata.put(m, new String[]{v, "header"});
                }
    }
}
