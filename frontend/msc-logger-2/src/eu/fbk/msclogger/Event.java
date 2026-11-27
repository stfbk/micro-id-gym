package eu.fbk.msclogger;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * An enriched event, i.e. the tuple E_i = (A_src, A_dst, L, C, t, ID, s, MD) of the paper, plus the outcome of
 * relevance filtering: events that fail it are retained as anomalous, with the reasons, instead of being dropped.
 */
public final class Event {
    public final String id = UUID.randomUUID().toString();
    public String src;                     // network sender actor
    public String dst;                     // network receiver actor
    public String genericLabel;            // Request, Response, Notification, Error, or Unclassified
    public String label;                   // protocol-specific label (e.g. TokenRequest), or the generic one
    public String httpSummary;             // e.g. "POST /token" or "302"
    public long timestamp;
    public String status;                  // sent (requests) or received (responses)
    public final List<String[]> headers = new ArrayList<>();          // payload headers {name, value}
    public final List<String[]> payload = new ArrayList<>();          // payload parameters {location, name, value}
    public final Map<String, String[]> metadata = new LinkedHashMap<>(); // protocol parameter -> {value, location}
    public String body = "";
    public boolean anomalous;
    public final List<String> anomalies = new ArrayList<>();

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id);
        m.put("src", src);
        m.put("dst", dst);
        m.put("genericLabel", genericLabel);
        m.put("label", label);
        m.put("http", httpSummary);
        m.put("timestamp", timestamp);
        m.put("status", status);
        Map<String, Object> md = new LinkedHashMap<>();
        for (Map.Entry<String, String[]> e : metadata.entrySet()) {
            Map<String, Object> v = new LinkedHashMap<>();
            v.put("value", e.getValue()[0]);
            v.put("location", e.getValue()[1]);
            md.put(e.getKey(), v);
        }
        m.put("metadata", md);
        m.put("anomalous", anomalous);
        m.put("anomalies", new ArrayList<Object>(anomalies));
        return m;
    }
}
