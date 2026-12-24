package io.github.mt24learning.eutaxia;

import com.sun.net.httpserver.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.LocalDate;
import java.util.*;

/** The page talks to the real scanning code here, on a fake phone. Arguments: folder of the phone, port. */
public final class LabServer {
    static FakePhone phone; static Scan scan; static Held held; static String report = "{}"; static boolean sizes = false; static long freed = 0;
    static final List<String> asked = new ArrayList<>();

    static void look() throws Exception { held.expire(LocalDate.now()); scan = new Scan(phone.root, phone, FakePhone.NOW); scan.run(); scan.findCopies(); scan.sort(); tell(); }
    static void tell() { report = Report.of(scan, held, 1_500_000_000L, 400_000_000L + freed, sizes ? "{\"seen\":true,\"size\":61000000,\"apps\":[{\"id\":\"org.maps\",\"name\":\"Maps\",\"size\":40000000},{\"id\":\"com.x\",\"name\":\"Browser\",\"size\":21000000}]}" : "{\"seen\":false,\"size\":0,\"apps\":[]}"); }

    static String call(String name, String a, String b) throws Exception {
        if (!name.equals("asked")) asked.add(name + (a == null ? "" : " " + a) + (b == null ? "" : " " + b));
        switch (name) {
            case "scan": look(); break;
            case "measure": tell(); break;
            case "bringBack": held.bringBack(); look(); return String.valueOf(held.stayed);
            case "touch": Files.write(phone.root.toPath().resolve(a), new byte[] {1}); break; // someone else changes a file
            case "remove": Files.delete(phone.root.toPath().resolve(a)); break;
            case "freeNow": freed += held.size(); held.free(); tell(); break;
            case "seeSizes": sizes = true; break;
            case "asked": return String.join("\n", asked);
            case "hold":
                Scan.Taken taken = scan.take(a, b, held, phone, LocalDate.now());
                if (taken.stayed > 0) look(); else tell();
                return String.valueOf(taken.stayed);
            default:
        }
        return "";
    }

    public static void main(String[] args) throws Exception {
        phone = new FakePhone(new File(args[0])); held = new Held(phone.root);
        final Path assets = Paths.get(args[2]);
        HttpServer server = HttpServer.create(new InetSocketAddress("localhost", Integer.parseInt(args[1])), 0);
        server.createContext("/", exchange -> {
            String path = exchange.getRequestURI().getPath(); byte[] body; String type = "text/plain"; int code = 200;
            try {
                if (path.startsWith("/native/")) {
                    String[] p = path.substring(8).split("/", 2); String[] q = p.length > 1 ? p[1].split("\\|") : new String[0];
                    body = call(p[0], q.length > 0 ? q[0] : null, q.length > 1 ? q[1] : null).getBytes(StandardCharsets.UTF_8);
                } else if (path.equals("/found")) { body = report.getBytes(StandardCharsets.UTF_8); type = "application/json"; }
                else { body = Files.readAllBytes(assets.resolve(path.substring(1))); type = path.endsWith(".html") ? "text/html" : path.endsWith(".js") ? "text/javascript" : path.endsWith(".css") ? "text/css" : path.endsWith(".webp") ? "image/webp" : "font/woff2"; }
            } catch (Exception e) { body = String.valueOf(e).getBytes(); code = 404; if (path.startsWith("/native/")) e.printStackTrace(); }
            exchange.getResponseHeaders().add("Content-Type", type + (type.startsWith("text") ? "; charset=utf-8" : ""));
            exchange.sendResponseHeaders(code, body.length); exchange.getResponseBody().write(body); exchange.close();
        });
        server.start(); System.out.println("ready");
    }
}
