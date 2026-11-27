package burp;

import eu.fbk.msclogger.Config;
import eu.fbk.msclogger.Event;
import eu.fbk.msclogger.HttpExchange;
import eu.fbk.msclogger.Pipeline;
import eu.fbk.msclogger.Sinks;

import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * Burp Suite extension (legacy Extender API) for MSC Logger 2.
 *
 * Configure one Burp proxy listener per sending actor (e.g. 127.0.0.1:8081 for the browser, 127.0.0.1:8082 for
 * the Client's back-channel), and map each listener port to its actor in the "listeners" section of the
 * configuration file. The file is read from the MSC_LOGGER_CONFIG environment variable or Java system property,
 * or from ~/msc-logger.json.
 */
public class BurpExtender implements IBurpExtender, IProxyListener {
    private Pipeline pipeline;
    private PrintStream out;
    private PrintStream err;

    @Override
    public void registerExtenderCallbacks(IBurpExtenderCallbacks callbacks) {
        callbacks.setExtensionName("MSC Logger 2");
        out = new PrintStream(callbacks.getStdout(), true);
        err = new PrintStream(callbacks.getStderr(), true);
        String p = System.getenv("MSC_LOGGER_CONFIG");
        if (p == null) p = System.getProperty("MSC_LOGGER_CONFIG");
        Path file = p != null ? Paths.get(p) : Paths.get(System.getProperty("user.home"), "msc-logger.json");
        try {
            if (!Files.exists(file)) throw new java.io.FileNotFoundException(file.toString());
            Config cfg = Config.load(file);
            pipeline = new Pipeline(cfg).addSink(Sinks.webApp(cfg, err)).addSink(Sinks.eventLog(cfg, err));
            out.println("MSC Logger 2: configuration " + file + " (" + cfg.endpoints.size() + " endpoints, listeners "
                    + cfg.listeners + ")");
            callbacks.registerProxyListener(this);
        } catch (Exception e) {
            err.println("MSC Logger 2: cannot load configuration: " + e);
        }
    }

    @Override
    public void processProxyMessage(boolean messageIsRequest, IInterceptedProxyMessage message) {
        if (pipeline == null) return;
        IHttpRequestResponse rr = message.getMessageInfo();
        String li = message.getListenerInterface();              // e.g. "127.0.0.1:8081"
        String listener = li.contains(":") ? li.substring(li.lastIndexOf(':') + 1) : li;
        IHttpService svc = rr.getHttpService();
        boolean defaultPort = ("http".equalsIgnoreCase(svc.getProtocol()) && svc.getPort() == 80)
                || ("https".equalsIgnoreCase(svc.getProtocol()) && svc.getPort() == 443);
        String host = defaultPort ? svc.getHost() : svc.getHost() + ":" + svc.getPort();
        try {
            // request event when the request is seen, response event when the response arrives (real order)
            HttpExchange x = new HttpExchange(listener, System.currentTimeMillis(), rr.getRequest(),
                    messageIsRequest ? null : rr.getResponse(), host);
            for (Event e : pipeline.process(x, messageIsRequest ? Pipeline.Emit.REQUEST : Pipeline.Emit.RESPONSE))
                if (e.anomalous) out.println("MSC Logger 2: anomalous event " + e.httpSummary + " " + e.anomalies);
        } catch (RuntimeException e) {
            err.println("MSC Logger 2: " + e);
        }
    }
}
