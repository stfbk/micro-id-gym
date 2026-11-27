package eu.fbk.msclogger.conformance;

import eu.fbk.msclogger.Json;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Phase 4, conformance derivation: compares an observed run (the enriched events logged by MSC Logger 2, one JSON
 * object per line) against a reference model of the protocol, and reports every deviation.
 *
 * Checks: (i) completeness, every reference transition is matched by an observed event; (ii) order preservation,
 * matched events occur in the reference order; (iii) absence of unauthorized transitions, every observed event is
 * matched, auxiliary, or reported (unknown label, duplicate, wrong actor pair, unclassified anomalous event, error);
 * (iv) field constraints, required fields, expected values and locations on each matched transition, plus single-
 * and cross-event constraints. A labeled event that failed relevance filtering (e.g. a token request without the
 * expected client authentication header) is matched to its transition and reported as malformed, not as missing.
 *
 * Matching is linear: each observed event is matched to the first not yet matched reference transition with the
 * same label. Branching, loops and concurrency are not supported.
 *
 * Usage: java -cp msc-logger-2.jar eu.fbk.msclogger.conformance.Checker model.json run1.jsonl [run2.jsonl ...]
 *        [--json report.json]
 */
public final class Checker {

    /** One deviation. {@code code} is a stable identifier, e.g. "missing:T4", "constraint:C3". */
    public static final class Violation {
        public final String code, check, message;
        Violation(String code, String check, String message) { this.code = code; this.check = check; this.message = message; }
        Map<String, Object> toMap() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("code", code); m.put("check", check); m.put("message", message);
            return m;
        }
    }

    private final Map<String, Object> model;
    private final List<Map<String, Object>> transitions;
    private final List<String> auxiliary;
    private final List<Map<String, Object>> constraints;

    @SuppressWarnings("unchecked")
    public Checker(Map<String, Object> model) {
        this.model = model;
        this.transitions = (List<Map<String, Object>>) (List<?>) model.getOrDefault("transitions", new ArrayList<>());
        this.auxiliary = new ArrayList<>();
        for (Object o : (List<Object>) model.getOrDefault("auxiliary", new ArrayList<>())) auxiliary.add(String.valueOf(o));
        this.constraints = (List<Map<String, Object>>) (List<?>) model.getOrDefault("constraints", new ArrayList<>());
    }

    @SuppressWarnings("unchecked")
    public static Checker load(Path p) throws java.io.IOException {
        return new Checker((Map<String, Object>) Json.parse(new String(Files.readAllBytes(p), StandardCharsets.UTF_8)));
    }

    @SuppressWarnings("unchecked")
    public static List<Map<String, Object>> readRun(Path p) throws java.io.IOException {
        List<Map<String, Object>> events = new ArrayList<>();
        for (String line : Files.readAllLines(p, StandardCharsets.UTF_8))
            if (!line.trim().isEmpty()) events.add((Map<String, Object>) Json.parse(line));
        return events;
    }

    @SuppressWarnings("unchecked")
    public List<Violation> check(List<Map<String, Object>> events) {
        List<Violation> v = new ArrayList<>();
        int n = transitions.size();
        Map<String, Object>[] matched = new Map[n];
        List<Integer> observedOrder = new ArrayList<>();

        // ---- matching and (iii) unauthorized transitions -------------------------------------------------
        for (int i = 0; i < events.size(); i++) {
            Map<String, Object> e = events.get(i);
            String label = String.valueOf(e.get("label"));
            String where = "event " + (i + 1) + " (" + label + ", " + e.get("src") + " -> " + e.get("dst") + ")";
            boolean anomalous = Boolean.TRUE.equals(e.get("anomalous"));
            boolean modelLabel = false;
            for (Map<String, Object> tr : transitions) if (tr.get("label").equals(label)) modelLabel = true;
            if (anomalous && !modelLabel && !auxiliary.contains(label)) {
                // unknown endpoint, or a message that could not be labeled: an unauthorized transition
                v.add(new Violation("unexpected:anomalous", "unauthorized", where + " failed relevance filtering: " + e.get("anomalies")));
                continue;
            }
            int t = -1;
            boolean knownLabel = false;
            for (int k = 0; k < n; k++) {
                if (!transitions.get(k).get("label").equals(label)) continue;
                knownLabel = true;
                if (matched[k] == null) { t = k; break; }
            }
            if (t >= 0) {
                Map<String, Object> tr = transitions.get(t);
                if (!tr.get("src").equals(e.get("src")) || !tr.get("dst").equals(e.get("dst"))) {
                    v.add(new Violation("unexpected:actors:" + tr.get("id"), "unauthorized", where + " has actors different from "
                            + tr.get("id") + " (" + tr.get("src") + " -> " + tr.get("dst") + ")"));
                    continue;
                }
                matched[t] = e;
                observedOrder.add(t);
                if (anomalous)        // the transition occurred, but its message is malformed
                    v.add(new Violation("malformed:" + tr.get("id"), "fields", where + " matches " + tr.get("id")
                            + " but failed relevance filtering: " + e.get("anomalies")));
            } else if (knownLabel) {
                v.add(new Violation("unexpected:duplicate:" + label, "unauthorized", where + " repeats a transition already matched"));
            } else if (!auxiliary.contains(label)) {
                v.add(new Violation("unexpected:" + label, "unauthorized", where + " is not in the reference model"));
            }
        }

        // ---- (i) completeness ------------------------------------------------------------------------------
        for (int k = 0; k < n; k++)
            if (matched[k] == null) v.add(new Violation("missing:" + transitions.get(k).get("id"), "completeness",
                    transitions.get(k).get("id") + " (" + transitions.get(k).get("label") + ") was not observed"));

        // ---- (ii) order preservation ------------------------------------------------------------------------
        for (int a = 0; a < observedOrder.size(); a++)
            for (int b = a + 1; b < observedOrder.size(); b++)
                if (observedOrder.get(a) > observedOrder.get(b)) {
                    String ta = (String) transitions.get(observedOrder.get(b)).get("id");
                    String tb = (String) transitions.get(observedOrder.get(a)).get("id");
                    v.add(new Violation("order:" + ta + "<" + tb, "order", tb + " was observed before " + ta));
                }

        // ---- (iv) fields of each matched transition -------------------------------------------------------
        for (int k = 0; k < n; k++) {
            if (matched[k] == null) continue;
            Map<String, Object> tr = transitions.get(k);
            String id = (String) tr.get("id");
            Map<String, Object> md = (Map<String, Object>) matched[k].getOrDefault("metadata", new LinkedHashMap<>());
            for (Object f : (List<Object>) tr.getOrDefault("required", new ArrayList<>()))
                if (!md.containsKey(String.valueOf(f)))
                    v.add(new Violation("field:" + id + "." + f, "fields", id + " lacks the required field " + f));
            List<Object> ci = (List<Object>) model.getOrDefault("caseInsensitive", new ArrayList<>());
            for (Map.Entry<String, Object> ev : ((Map<String, Object>) tr.getOrDefault("values", new LinkedHashMap<>())).entrySet()) {
                Object got = md.containsKey(ev.getKey()) ? ((Map<String, Object>) md.get(ev.getKey())).get("value") : null;
                boolean same = got == null || (ci.contains(ev.getKey())
                        ? String.valueOf(got).equalsIgnoreCase(String.valueOf(ev.getValue()))
                        : String.valueOf(got).equals(String.valueOf(ev.getValue())));
                if (!same)
                    v.add(new Violation("value:" + id + "." + ev.getKey(), "fields", id + "." + ev.getKey() + " is '" + got
                            + "', expected '" + ev.getValue() + "'"));
            }
            for (Map.Entry<String, Object> el : ((Map<String, Object>) tr.getOrDefault("locations", new LinkedHashMap<>())).entrySet()) {
                Object got = md.containsKey(el.getKey()) ? ((Map<String, Object>) md.get(el.getKey())).get("location") : null;
                if (got != null && !String.valueOf(got).equals(String.valueOf(el.getValue())))
                    v.add(new Violation("location:" + id + "." + el.getKey(), "fields", id + "." + el.getKey() + " is carried in "
                            + got + ", expected " + el.getValue()));
            }
        }

        // ---- (iv) single- and cross-event constraints --------------------------------------------------------
        List<String> violatedConstraints = new ArrayList<>();
        for (Map<String, Object> c : constraints) {
            String id = (String) c.get("id");
            String type = (String) c.get("type");
            String desc = String.valueOf(c.getOrDefault("description", ""));
            if (type.equals("absentIfViolated")) continue;               // evaluated after the others
            String a = field(matched, (String) c.get("field"));
            if (a == null) continue;                                     // not evaluable: reported by completeness/fields
            boolean ok;
            if (type.equals("equal")) {
                String b = field(matched, (String) c.get("other"));
                if (b == null) continue;
                ok = a.equals(b);
            } else if (type.equals("oneOf")) {
                ok = ((List<Object>) c.get("values")).stream().anyMatch(x -> String.valueOf(x).equals(a));
            } else continue;
            if (!ok) {
                violatedConstraints.add(id);
                v.add(new Violation("constraint:" + id, "constraints", id + " violated: " + desc));
            }
        }
        for (Map<String, Object> c : constraints) {
            if (!"absentIfViolated".equals(c.get("type"))) continue;
            int t = index((String) c.get("transition"));
            if (violatedConstraints.contains((String) c.get("violated")) && t >= 0 && matched[t] != null)
                v.add(new Violation("constraint:" + c.get("id"), "constraints", c.get("id") + " violated: " + c.getOrDefault("description", "")));
        }
        return v;
    }

    private int index(String id) {
        for (int k = 0; k < transitions.size(); k++) if (transitions.get(k).get("id").equals(id)) return k;
        return -1;
    }

    /** Value of "Tn.field" in the observed run, or null if the transition or the field is absent. */
    @SuppressWarnings("unchecked")
    private String field(Map<String, Object>[] matched, String ref) {
        int dot = ref.indexOf('.');
        int t = index(ref.substring(0, dot));
        if (t < 0 || matched[t] == null) return null;
        Map<String, Object> md = (Map<String, Object>) matched[t].getOrDefault("metadata", new LinkedHashMap<>());
        Object f = md.get(ref.substring(dot + 1));
        return f == null ? null : String.valueOf(((Map<String, Object>) f).get("value"));
    }

    public static void main(String[] args) throws Exception {
        Checker c = load(Paths.get(args[0]));
        String jsonOut = null;
        List<Object> all = new ArrayList<>();
        for (int i = 1; i < args.length; i++) {
            if (args[i].equals("--json")) { jsonOut = args[++i]; continue; }
            List<Violation> v = c.check(readRun(Paths.get(args[i])));
            Map<String, Object> r = new LinkedHashMap<>();
            r.put("run", args[i]);
            r.put("conforms", v.isEmpty());
            List<Object> vs = new ArrayList<>();
            for (Violation x : v) vs.add(x.toMap());
            r.put("violations", vs);
            all.add(r);
            if (jsonOut == null || args.length <= 4) {
                System.out.println(args[i] + ": " + (v.isEmpty() ? "CONFORMS" : v.size() + " deviation(s)"));
                for (Violation x : v) System.out.println("  [" + x.check + "] " + x.message);
            }
        }
        if (jsonOut != null) Files.write(Paths.get(jsonOut), Json.write(all).getBytes(StandardCharsets.UTF_8));
    }
}
