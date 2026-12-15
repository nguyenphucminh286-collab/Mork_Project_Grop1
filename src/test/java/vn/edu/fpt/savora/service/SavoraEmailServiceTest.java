package vn.edu.fpt.savora.service;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class SavoraEmailServiceTest {

    private final JsonMapper jsonMapper = JsonMapper.shared();
    private HttpServer server;

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void sendViaBrevoApi_sendsExpectedHeadersAndJsonPayload() throws Exception {
        AtomicReference<String> receivedApiKey = new AtomicReference<>();
        AtomicReference<String> receivedBody = new AtomicReference<>();

        server = HttpServer.create(new InetSocketAddress(0), 0);
        server.createContext("/v3/smtp/email", ex -> {
            receivedApiKey.set(ex.getRequestHeaders().getFirst("api-key"));
            receivedBody.set(new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] ok = "{\"messageId\":\"<msg-123>\"}".getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().add("Content-Type", "application/json");
            ex.sendResponseHeaders(201, ok.length);
            try (OutputStream os = ex.getResponseBody()) {
                os.write(ok);
            }
        });
        server.start();

        SavoraEmailService service = new SavoraEmailService();
        service.setSenderEmail("concierge@savora.vn");
        service.setBrevoApiKey("xkeysib-test-key");
        service.setBrevoApiUrl("http://localhost:" + server.getAddress().getPort() + "/v3/smtp/email");

        assertDoesNotThrow(() -> service.sendPasswordResetOtpEmail("Long", "guest@savora.vn", "123456", 90));

        assertEquals("xkeysib-test-key", receivedApiKey.get());
        JsonNode root = jsonMapper.readTree(receivedBody.get());
        assertEquals("concierge@savora.vn", root.path("sender").path("email").asString());
        assertEquals("guest@savora.vn", root.path("to").get(0).path("email").asString());
        assertTrue(root.path("subject").asString().contains("123456"));
        assertTrue(root.path("htmlContent").asString().contains("123456"));
    }

    @Test
    void sendViaWebhookRelay_followsAppsScript302RedirectAndSendsOtp() throws Exception {
        AtomicReference<String> receivedSecretHeader = new AtomicReference<>();
        AtomicReference<String> receivedBody = new AtomicReference<>();

        server = HttpServer.create(new InetSocketAddress(0), 0);
        int port = server.getAddress().getPort();
        server.createContext("/exec", ex -> {
            receivedSecretHeader.set(ex.getRequestHeaders().getFirst("X-Email-Secret"));
            receivedBody.set(new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            ex.getResponseHeaders().add("Location", "http://localhost:" + port + "/echo");
            ex.sendResponseHeaders(302, -1);
            ex.close();
        });
        server.createContext("/echo", ex -> {
            byte[] ok = "{\"ok\":true}".getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().add("Content-Type", "application/json");
            ex.sendResponseHeaders(200, ok.length);
            try (OutputStream os = ex.getResponseBody()) {
                os.write(ok);
            }
        });
        server.start();

        SavoraEmailService service = new SavoraEmailService();
        service.setSenderEmail("concierge@savora.vn");
        service.setWebhookUrl("http://localhost:" + port + "/exec");
        service.setWebhookSecret("savora-mail-secret");

        assertDoesNotThrow(() -> service.sendFeedbackReplyEmail(
                "Guest", "guest@savora.vn", "Great pho", "Thank you!", "Admin", "FB-100"
        ));

        assertEquals("savora-mail-secret", receivedSecretHeader.get());
        JsonNode root = jsonMapper.readTree(receivedBody.get());
        assertEquals("savora-mail-secret", root.path("secret").asString());
        assertEquals("concierge@savora.vn", root.path("replyTo").asString());
        assertEquals("guest@savora.vn", root.path("to").asString());
        assertTrue(root.path("subject").asString().contains("FB-100"));
        assertTrue(root.path("html").asString().contains("Thank you!"));
    }

    @Test
    void sendViaWebhookRelay_rejectsGoogleLoginHtmlAndJsonError() throws Exception {
        server = HttpServer.create(new InetSocketAddress(0), 0);
        server.createContext("/login-html", ex -> {
            byte[] html = "<!doctype html><html><body>accounts.google.com ServiceLogin</body></html>"
                    .getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().add("Content-Type", "text/html");
            ex.sendResponseHeaders(200, html.length);
            try (OutputStream os = ex.getResponseBody()) {
                os.write(html);
            }
        });
        server.createContext("/json-err", ex -> {
            byte[] err = "{\"ok\":false,\"error\":\"Invalid secret\"}".getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().add("Content-Type", "application/json");
            ex.sendResponseHeaders(200, err.length);
            try (OutputStream os = ex.getResponseBody()) {
                os.write(err);
            }
        });
        server.start();
        int port = server.getAddress().getPort();

        SavoraEmailService service = new SavoraEmailService();
        service.setWebhookUrl("http://localhost:" + port + "/login-html");

        IllegalArgumentException htmlEx = assertThrows(IllegalArgumentException.class,
                () -> service.sendPasswordResetOtpEmail("Long", "guest@savora.vn", "123456", 90));
        assertTrue(htmlEx.getMessage().contains("Anyone"));

        service.setWebhookUrl("http://localhost:" + port + "/json-err");
        IllegalArgumentException jsonEx = assertThrows(IllegalArgumentException.class,
                () -> service.sendFeedbackConfirmationEmail("Long", "guest@savora.vn", "Hi", "FB-1"));
        assertTrue(jsonEx.getMessage().contains("Invalid secret"));
    }
}
