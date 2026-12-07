package com.tecsup.reservacanchas;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

public class ServidorWeb {

    static final int PUERTO = 8081;

    interface Accion { String ejecutar(Map<String, String> p) throws Exception; }

    public static void main(String[] args) throws IOException {
        HttpServer s = HttpServer.create(new InetSocketAddress(PUERTO), 0);
        s.createContext("/", ServidorWeb::estatico);
        s.createContext("/api/login", ex -> api(ex, ReservaService::login));
        s.createContext("/api/deportes", ex -> api(ex, ReservaService::deportes));
        s.createContext("/api/reservar", ex -> api(ex, ReservaService::reservar));
        s.createContext("/api/mis-reservas", ex -> api(ex, ReservaService::misReservas));
        s.createContext("/api/cuotas", ex -> api(ex, ReservaService::cuotas));
        s.createContext("/api/pagar", ex -> api(ex, ReservaService::pagar));
        s.createContext("/api/estado", ex -> api(ex, ReservaService::estado));
        s.start();
        System.out.println("Servidor listo: http://localhost:" + PUERTO);
    }

    // Archivos de la pagina (carpeta resources/web)
    static void estatico(HttpExchange ex) throws IOException {
        String ruta = ex.getRequestURI().getPath();
        if (ruta.equals("/")) ruta = "/index.html";
        InputStream in = ruta.contains("..") ? null
                : ServidorWeb.class.getResourceAsStream("/web" + ruta);
        if (in == null) {
            enviar(ex, 404, "text/plain; charset=UTF-8", "No encontrado");
            return;
        }
        try (in) {
            String tipo = ruta.endsWith(".css") ? "text/css"
                    : ruta.endsWith(".js") ? "application/javascript" : "text/html";
            enviar(ex, 200, tipo + "; charset=UTF-8",
                    new String(in.readAllBytes(), StandardCharsets.UTF_8));
        }
    }

    // Ejecuta una accion del servicio y devuelve JSON
    static void api(HttpExchange ex, Accion accion) throws IOException {
        try {
            enviar(ex, 200, "application/json; charset=UTF-8", accion.ejecutar(params(ex)));
        } catch (IllegalArgumentException e) {
            enviar(ex, 400, "application/json; charset=UTF-8",
                    "{\"error\":\"" + ReservaService.esc(e.getMessage()) + "\"}");
        } catch (Exception e) {
            enviar(ex, 500, "application/json; charset=UTF-8",
                    "{\"error\":\"Error del servidor: " + ReservaService.esc(e.getMessage()) + "\"}");
        }
    }

    static Map<String, String> params(HttpExchange ex) throws IOException {
        String q = ex.getRequestURI().getRawQuery();
        String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        Map<String, String> m = new HashMap<>();
        for (String par : ((q == null ? "" : q) + "&" + body).split("&")) {
            if (par.isEmpty()) continue;
            String[] kv = par.split("=", 2);
            m.put(URLDecoder.decode(kv[0], StandardCharsets.UTF_8),
                  kv.length > 1 ? URLDecoder.decode(kv[1], StandardCharsets.UTF_8) : "");
        }
        return m;
    }

    static void enviar(HttpExchange ex, int codigo, String tipo, String cuerpo) throws IOException {
        byte[] datos = cuerpo.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", tipo);
        ex.sendResponseHeaders(codigo, datos.length);
        try (OutputStream os = ex.getResponseBody()) {
            os.write(datos);
        }
    }
}