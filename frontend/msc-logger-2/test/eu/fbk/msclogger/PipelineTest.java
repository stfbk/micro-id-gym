package eu.fbk.msclogger;

import java.nio.charset.StandardCharsets;
import java.nio.file.Paths;
import java.util.List;

/** Self-contained tests of phases 1-2 (no test framework needed): java -cp ... eu.fbk.msclogger.PipelineTest config.json */
public final class PipelineTest {
    private static int failures = 0;

    private static void check(boolean ok, String what) {
        System.out.println((ok ? "PASS " : "FAIL ") + what);
        if (!ok) failures++;
    }

    private static byte[] b(String s) { return s.replace("\n", "\r\n").getBytes(StandardCharsets.ISO_8859_1); }

    public static void main(String[] args) throws Exception {
        Config cfg = Config.load(Paths.get(args[0]));
        cfg.webapp = ""; cfg.eventLog = "";
        Pipeline p = new Pipeline(cfg);

        // Authorization request from the browser (listener 8081), answered with the login page
        List<Event> ev = p.process(new HttpExchange("8081", 1, b("GET /authorize?response_type=code&client_id=msc-rp&redirect_uri=http%3A%2F%2Flocalhost%3A5050%2Fcb&scope=openid&state=S1&nonce=N1 HTTP/1.1\nHost: localhost:8080\n\n"),
                b("HTTP/1.1 200 OK\nContent-Type: text/html\n\n<html></html>"), "localhost:8080"));
        check(ev.size() == 2, "request and response events are produced");
        check(ev.get(0).label.equals("AuthRequest") && ev.get(0).src.equals("User-Agent") && ev.get(0).dst.equals("AS"), "AuthRequest from User-Agent to AS");
        check("S1".equals(ev.get(0).metadata.get("state")[0]) && "query".equals(ev.get(0).metadata.get("state")[1]), "state extracted from the query string");
        check(ev.get(1).genericLabel.equals("Response") && ev.get(1).dst.equals("User-Agent"), "login page is a Response to the User-Agent");

        // Login form submission, answered with a redirect carrying the code
        ev = p.process(new HttpExchange("8081", 2, b("POST /authenticate?session_code=x HTTP/1.1\nHost: localhost:8080\nContent-Type: application/x-www-form-urlencoded\nContent-Length: 10\n\nusername=a"),
                b("HTTP/1.1 302 Found\nLocation: http://localhost:5050/cb?state=S1&session_state=z&iss=http%3A%2F%2Flocalhost%3A8080&code=C1\nContent-Length: 0\n\n"), "localhost:8080"));
        check(ev.get(1).label.equals("AuthResponse") && "C1".equals(ev.get(1).metadata.get("code")[0]), "AuthResponse carries the code in the Location header");
        check("location query".equals(ev.get(1).metadata.get("code")[1]), "code location is the redirect query string");

        // Back-channel token request from the Client (listener 8082)
        ev = p.process(new HttpExchange("8082", 3, b("POST /token HTTP/1.1\nHost: localhost:8080\nAuthorization: Basic c2VjcmV0\nContent-Type: application/x-www-form-urlencoded\nContent-Length: 42\n\ngrant_type=authorization_code&code=C1&x=1"),
                b("HTTP/1.1 200 OK\nContent-Type: application/json\nCache-Control: no-store\nPragma: no-cache\n\n{\"access_token\":\"AT\",\"token_type\":\"Bearer\",\"expires_in\":300,\"id_token\":\"IT\"}"), "localhost:8080"));
        check(ev.get(0).label.equals("TokenRequest") && ev.get(0).src.equals("Client"), "TokenRequest sent by the Client, not by the User-Agent");
        check(ev.get(0).metadata.get("Authorization")[0].equals("Basic ..."), "client credentials are not kept in the metadata");
        check(ev.get(1).label.equals("TokenResponse") && "Bearer".equals(ev.get(1).metadata.get("token_type")[0]), "TokenResponse with token_type from the JSON body");
        check("no-store".equals(ev.get(1).metadata.get("Cache-Control")[0]), "Cache-Control header extracted");

        // Token request without client authentication: keeps its label, marked as malformed
        ev = p.process(new HttpExchange("8082", 4, b("POST /token HTTP/1.1\nHost: localhost:8080\nContent-Type: application/x-www-form-urlencoded\nContent-Length: 37\n\ngrant_type=authorization_code&code=C1"),
                b("HTTP/1.1 401 Unauthorized\nContent-Type: application/json\n\n{\"error\":\"unauthorized_client\"}"), "localhost:8080"));
        check(ev.get(0).anomalous && ev.get(0).label.equals("TokenRequest") && ev.get(0).anomalies.get(0).contains("Authorization"), "missing required header -> labeled TokenRequest, marked malformed");
        check(!ev.get(1).anomalous, "response to a malformed request on a known endpoint is not anomalous");
        check(ev.get(1).genericLabel.equals("Error"), "401 with error field -> Error");

        // Request to an endpoint of a known actor that is not in the Endpoint List
        ev = p.process(new HttpExchange("8081", 5, b("GET /logout HTTP/1.1\nHost: localhost:8080\n\n"),
                b("HTTP/1.1 200 OK\n\n"), "localhost:8080"));
        check(ev.size() == 2 && ev.get(0).anomalous && ev.get(0).label.equals("Unclassified") && ev.get(1).label.equals("Unclassified"), "unlisted endpoint of a known actor -> retained as Unclassified, anomalous");

        // Unrelated host and static resources are discarded
        check(p.process(new HttpExchange("8081", 6, b("GET /x HTTP/1.1\nHost: example.org\n\n"), b("HTTP/1.1 200 OK\n\n"), "example.org")).isEmpty(), "unrelated host discarded");
        check(p.process(new HttpExchange("8081", 7, b("GET /resources/a.css HTTP/1.1\nHost: localhost:8080\n\n"), b("HTTP/1.1 200 OK\n\n"), "localhost:8080")).isEmpty(), "static resource discarded");

        // Request and response events can be emitted separately, in the order in which they occur
        byte[] cbReq = b("GET /cb?code=C1&state=S1 HTTP/1.1\nHost: localhost:5050\n\n");
        ev = p.process(new HttpExchange("8081", 9, cbReq, null, "localhost:5050"), Pipeline.Emit.REQUEST);
        check(ev.size() == 1 && ev.get(0).label.equals("Callback"), "request event emitted alone when the request is seen");
        ev = p.process(new HttpExchange("8081", 10, cbReq, b("HTTP/1.1 200 OK\n\n"), "localhost:5050"), Pipeline.Emit.RESPONSE);
        check(ev.size() == 1 && ev.get(0).status.equals("received") && ev.get(0).src.equals("Client"), "response event emitted alone when the response arrives");

        // keepAnomalous = false reproduces the original discard behaviour
        cfg.keepAnomalous = false;
        check(p.process(new HttpExchange("8081", 8, b("GET /logout HTTP/1.1\nHost: localhost:8080\n\n"), b("HTTP/1.1 200 OK\n\n"), "localhost:8080")).isEmpty(), "keepAnomalous=false discards anomalous messages");

        System.out.println(failures == 0 ? "ALL TESTS PASSED" : failures + " TEST(S) FAILED");
        System.exit(failures == 0 ? 0 : 1);
    }
}
