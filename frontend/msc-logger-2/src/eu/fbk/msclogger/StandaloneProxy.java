package eu.fbk.msclogger;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Paths;

/**
 * Standalone capture back-end: a plain-HTTP forward proxy listening on the ports configured in "listeners".
 * Each listener corresponds to one sending actor (e.g. 8081 for the browser, i.e. the User-Agent, and 8082 for
 * the Client's back-channel requests). Every exchange is passed to the pipeline. HTTPS (CONNECT) is not supported:
 * use the Burp extension for TLS traffic.
 *
 * Usage: java -cp msc-logger.jar eu.fbk.msclogger.StandaloneProxy config.json
 */
public final class StandaloneProxy {

    public static void main(String[] args) throws Exception {
        Config cfg = Config.load(Paths.get(args[0]));
        Pipeline p = new Pipeline(cfg).addSink(Sinks.webApp(cfg, System.err)).addSink(Sinks.eventLog(cfg, System.err));
        for (String listener : cfg.listeners.keySet()) {
            int port = Integer.parseInt(listener);
            ServerSocket ss = new ServerSocket(port, 50, InetAddress.getLoopbackAddress());
            System.out.println("MSC Logger proxy: listener " + port + " -> source actor " + cfg.listeners.get(listener));
            Thread t = new Thread(() -> {
                while (true) {
                    try {
                        Socket s = ss.accept();
                        new Thread(() -> handle(s, listener, p)).start();
                    } catch (IOException e) {
                        System.err.println(e.getMessage());
                    }
                }
            });
            t.start();
        }
    }

    private static void handle(Socket client, String listener, Pipeline p) {
        try (Socket c = client) {
            c.setSoTimeout(30000);
            InputStream in = c.getInputStream();
            byte[] head = readHead(in);
            if (head.length == 0) return;
            String headStr = new String(head, StandardCharsets.ISO_8859_1);
            String[] lines = headStr.split("\r\n");
            String[] reqLine = lines[0].split(" ");
            if (reqLine.length < 3 || reqLine[0].equals("CONNECT")) {
                c.getOutputStream().write("HTTP/1.1 501 Not Implemented\r\nConnection: close\r\n\r\n".getBytes(StandardCharsets.ISO_8859_1));
                return;
            }
            int len = 0;
            StringBuilder fwdHeaders = new StringBuilder();
            String hostHeader = null;
            for (int i = 1; i < lines.length; i++) {
                String l = lines[i];
                String name = l.contains(":") ? l.substring(0, l.indexOf(':')).trim().toLowerCase() : "";
                if (name.equals("content-length")) len = Integer.parseInt(l.substring(l.indexOf(':') + 1).trim());
                if (name.equals("host")) hostHeader = l.substring(l.indexOf(':') + 1).trim();
                if (name.equals("proxy-connection") || name.equals("connection") || name.equals("accept-encoding") || name.equals("keep-alive")) continue;
                fwdHeaders.append(l).append("\r\n");
            }
            byte[] body = in.readNBytes(len);
            String target = reqLine[1];
            String host = hostHeader;
            String originForm = target;
            if (target.startsWith("http://")) {
                String rest = target.substring(7);
                int slash = rest.indexOf('/');
                if (host == null) host = slash < 0 ? rest : rest.substring(0, slash);
                originForm = slash < 0 ? "/" : rest.substring(slash);
            }
            if (host == null) return;
            String h = host.contains(":") ? host.substring(0, host.indexOf(':')) : host;
            int port = host.contains(":") ? Integer.parseInt(host.substring(host.indexOf(':') + 1)) : 80;
            String fwd = reqLine[0] + " " + originForm + " " + reqLine[2] + "\r\n" + fwdHeaders + "Connection: close\r\n\r\n";
            ByteArrayOutputStream request = new ByteArrayOutputStream();
            request.write(fwd.getBytes(StandardCharsets.ISO_8859_1));
            request.write(body);
            p.process(new HttpExchange(listener, System.currentTimeMillis(), request.toByteArray(), null, host), Pipeline.Emit.REQUEST);
            byte[] response;
            try (Socket up = new Socket(h, port)) {
                up.setSoTimeout(30000);
                OutputStream uo = up.getOutputStream();
                uo.write(request.toByteArray());
                uo.flush();
                response = up.getInputStream().readAllBytes();
            }
            OutputStream co = c.getOutputStream();
            co.write(response);
            co.flush();
            p.process(new HttpExchange(listener, System.currentTimeMillis(), request.toByteArray(), response, host), Pipeline.Emit.RESPONSE);
        } catch (Exception e) {
            System.err.println("MSC Logger proxy: " + e);
        }
    }

    private static byte[] readHead(InputStream in) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        int state = 0, ch;
        while ((ch = in.read()) != -1) {
            b.write(ch);
            if ((state == 0 || state == 2) && ch == '\r') state++;
            else if ((state == 1 || state == 3) && ch == '\n') state++;
            else state = ch == '\r' ? 1 : 0;
            if (state == 4) break;
        }
        return b.toByteArray();
    }
}
