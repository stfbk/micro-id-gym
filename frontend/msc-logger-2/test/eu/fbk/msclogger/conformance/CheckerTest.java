package eu.fbk.msclogger.conformance;

import eu.fbk.msclogger.Json;

import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/** Self-contained tests of the conformance checker: java -cp ... CheckerTest reference.json */
public final class CheckerTest {
    private static int failures = 0;

    private static Map<String, Object> ev(String label, String src, String dst, String... md) {
        Map<String, Object> e = new LinkedHashMap<>();
        e.put("label", label); e.put("src", src); e.put("dst", dst); e.put("anomalous", false);
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i + 2 < md.length + 1; i += 3) {
            Map<String, Object> f = new LinkedHashMap<>();
            f.put("value", md[i + 1]); f.put("location", md[i + 2]);
            m.put(md[i], f);
        }
        e.put("metadata", m);
        return e;
    }

    private static List<Map<String, Object>> conforming() {
        List<Map<String, Object>> r = new ArrayList<>();
        r.add(ev("LoginInit", "User-Agent", "Client"));
        r.add(ev("AuthRequest", "User-Agent", "AS", "response_type", "code", "query", "client_id", "msc-rp", "query",
                "redirect_uri", "http://localhost:5050/cb", "query", "scope", "openid", "query", "state", "S", "query", "nonce", "N", "query"));
        r.add(ev("Response", "AS", "User-Agent"));
        r.add(ev("AuthResponse", "AS", "User-Agent", "code", "C", "location query", "state", "S", "location query", "iss", "I", "location query"));
        r.add(ev("Callback", "User-Agent", "Client", "code", "C", "query", "state", "S", "query"));
        r.add(ev("TokenRequest", "Client", "AS", "grant_type", "authorization_code", "body", "code", "C", "body",
                "redirect_uri", "http://localhost:5050/cb", "body", "Authorization", "Basic ...", "header"));
        r.add(ev("TokenResponse", "AS", "Client", "access_token", "A", "json body", "token_type", "Bearer", "json body",
                "id_token", "J", "json body", "Cache-Control", "no-store", "header", "Pragma", "no-cache", "header"));
        return r;
    }

    private static Set<String> codes(Checker c, List<Map<String, Object>> run) {
        Set<String> s = new TreeSet<>();
        for (Checker.Violation v : c.check(run)) s.add(v.code);
        return s;
    }

    private static void expect(Checker c, List<Map<String, Object>> run, String what, String... expected) {
        Set<String> got = codes(c, run);
        Set<String> exp = new TreeSet<>(java.util.Arrays.asList(expected));
        boolean ok = got.equals(exp);
        System.out.println((ok ? "PASS " : "FAIL ") + what + (ok ? "" : "  expected " + exp + " got " + got));
        if (!ok) failures++;
    }

    @SuppressWarnings("unchecked")
    private static void set(Map<String, Object> e, String field, String value) {
        ((Map<String, Object>) ((Map<String, Object>) e.get("metadata")).get(field)).put("value", value);
    }

    @SuppressWarnings("unchecked")
    public static void main(String[] args) throws Exception {
        Checker c = Checker.load(Paths.get(args[0]));
        expect(c, conforming(), "conforming run has no deviation");

        List<Map<String, Object>> r = conforming(); r.remove(5);
        expect(c, r, "missing TokenRequest -> completeness", "missing:T4");

        r = conforming(); Map<String, Object> t = r.get(5); r.set(5, r.get(6)); r.set(6, t);
        expect(c, r, "TokenResponse before TokenRequest -> order", "order:T4<T5");

        r = conforming(); r.add(r.get(5));
        expect(c, r, "replayed TokenRequest -> unauthorized duplicate", "unexpected:duplicate:TokenRequest");

        r = conforming(); r.add(ev("Error", "AS", "Client"));
        expect(c, r, "Error event -> unauthorized", "unexpected:Error");

        r = conforming(); Map<String, Object> a = ev("Unclassified", "Client", "AS"); a.put("anomalous", true); r.add(a);
        expect(c, r, "anomalous event -> unauthorized", "unexpected:anomalous");

        r = conforming(); r.get(4).put("src", "AS");
        expect(c, r, "Callback with wrong sender -> unauthorized actors, Callback missing", "unexpected:actors:T3", "missing:T3");

        r = conforming(); set(r.get(4), "state", "X");
        expect(c, r, "tampered state accepted -> C3 and C7 (CSRF)", "constraint:C3", "constraint:C7");

        r = conforming(); set(r.get(4), "state", "X"); r.remove(6); r.remove(5);
        expect(c, r, "tampered state rejected -> C3 and incomplete, no C7", "constraint:C3", "missing:T4", "missing:T5");

        r = conforming(); set(r.get(1), "redirect_uri", "http://evil/cb");
        expect(c, r, "unregistered redirect_uri -> C1 and C6", "constraint:C1", "constraint:C6");

        r = conforming(); ((Map<String, Object>) r.get(5).get("metadata")).remove("Authorization");
        expect(c, r, "missing client authentication header -> field", "field:T4.Authorization");

        r = conforming(); ((Map<String, Object>) r.get(5).get("metadata")).remove("Authorization"); r.get(5).put("anomalous", true);
        r.get(5).put("anomalies", java.util.Collections.singletonList("missing header Authorization"));
        expect(c, r, "malformed TokenRequest (credentials in the body) -> matched, malformed, not missing", "malformed:T4", "field:T4.Authorization");

        r = conforming(); set(r.get(6), "token_type", "bearer");
        expect(c, r, "token_type compared case-insensitively (RFC 6749, 5.1)");

        r = conforming(); set(r.get(6), "Cache-Control", "no-cache");
        expect(c, r, "TokenResponse cacheable -> value", "value:T5.Cache-Control");

        r = conforming(); ((Map<String, Object>) r.get(6).get("metadata")).remove("Pragma");
        expect(c, r, "TokenResponse without Pragma: no-cache -> field (RFC 6749, 5.1)", "field:T5.Pragma");

        r = conforming(); ((Map<String, Object>) ((Map<String, Object>) r.get(5).get("metadata")).get("code")).put("location", "query");
        expect(c, r, "code in the query string of the token request -> location", "location:T4.code");

        System.out.println(failures == 0 ? "ALL CHECKER TESTS PASSED" : failures + " CHECKER TEST(S) FAILED");
        System.exit(failures == 0 ? 0 : 1);
    }
}
