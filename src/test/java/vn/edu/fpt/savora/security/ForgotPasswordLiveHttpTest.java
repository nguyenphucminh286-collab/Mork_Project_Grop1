package vn.edu.fpt.savora.security;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.HttpCookie;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("render")
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:savora_live_csrf_it;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH;DB_CLOSE_DELAY=-1",
        "ai.gemini.api-key=",
        "gemini.api-key=",
        "spring.autoconfigure.exclude=org.springframework.boot.security.oauth2.client.autoconfigure.OAuth2ClientAutoConfiguration,org.springframework.boot.security.oauth2.client.autoconfigure.servlet.OAuth2ClientWebSecurityAutoConfiguration"
})
class ForgotPasswordLiveHttpTest {

    @LocalServerPort
    private int port;

    @Test
    void realTomcatIssuesXsrfCookieAndAcceptsForgotPasswordPost() throws Exception {
        CookieManager cookies = new CookieManager(null, CookiePolicy.ACCEPT_ALL);
        HttpClient client = HttpClient.newBuilder().cookieHandler(cookies).build();

        URI pageUri = URI.create("http://localhost:" + port + "/forgot-password");
        HttpResponse<String> getResp = client.send(
                HttpRequest.newBuilder(pageUri).GET().build(),
                HttpResponse.BodyHandlers.ofString()
        );
        assertEquals(200, getResp.statusCode());
        assertTrue(getResp.body().contains("<meta name=\"_csrf\" content=\""), "Page must render non-empty meta _csrf");

        List<HttpCookie> stored = cookies.getCookieStore().get(pageUri);
        HttpCookie xsrf = stored.stream()
                .filter(c -> "XSRF-TOKEN".equals(c.getName()))
                .findFirst()
                .orElse(null);
        assertNotNull(xsrf, "Real Tomcat GET /forgot-password must set XSRF-TOKEN cookie. Headers: " + getResp.headers().map());
        assertFalse(xsrf.getValue().isBlank());
        assertFalse(xsrf.isHttpOnly(), "XSRF-TOKEN must NOT be HttpOnly so JS document.cookie can read it");

        HttpResponse<String> postResp = client.send(
                HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/auth/forgot-password/send-otp"))
                        .header("Content-Type", "application/json")
                        .header("X-XSRF-TOKEN", xsrf.getValue())
                        .POST(HttpRequest.BodyPublishers.ofString("{\"email\":\"staff@savora.vn\"}"))
                        .build(),
                HttpResponse.BodyHandlers.ofString()
        );
        assertNotEquals(403, postResp.statusCode(), "Valid XSRF-TOKEN must pass CSRF on real Tomcat; body=" + postResp.body());

        // Even with stale/missing XSRF cookie/header, /api/auth/forgot-password/** must not fail with 403 CSRF
        HttpClient bareClient = HttpClient.newBuilder().build();
        HttpResponse<String> barePostResp = bareClient.send(
                HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/auth/forgot-password/send-otp"))
                        .header("Content-Type", "application/json")
                        .header("Cookie", "XSRF-TOKEN=stale-old-cookie")
                        .header("X-XSRF-TOKEN", "different-stale-header")
                        .POST(HttpRequest.BodyPublishers.ofString("{\"email\":\"missing-user@savora.vn\"}"))
                        .build(),
                HttpResponse.BodyHandlers.ofString()
        );
        assertNotEquals(403, barePostResp.statusCode(), "Mismatched/stale CSRF on /api/auth/forgot-password/** must not return 403; body=" + barePostResp.body());
    }

    @Test
    void realTomcatAdminDashboardIssuesXsrfAndUploadSupportsCsrfRecovery() throws Exception {
        CookieManager cookies = new CookieManager(null, CookiePolicy.ACCEPT_ALL);
        HttpClient client = HttpClient.newBuilder()
                .cookieHandler(cookies)
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();

        URI loginUri = URI.create("http://localhost:" + port + "/login");
        HttpResponse<String> loginGet = client.send(
                HttpRequest.newBuilder(loginUri).GET().build(),
                HttpResponse.BodyHandlers.ofString()
        );
        assertEquals(200, loginGet.statusCode());
        HttpCookie loginXsrf = cookies.getCookieStore().get(loginUri).stream()
                .filter(c -> "XSRF-TOKEN".equals(c.getName()))
                .findFirst()
                .orElse(null);
        assertNotNull(loginXsrf);

        String formBody = "email=admin%40savora.vn&password=123456&_csrf=" + java.net.URLEncoder.encode(loginXsrf.getValue(), java.nio.charset.StandardCharsets.UTF_8);
        HttpResponse<String> loginPost = client.send(
                HttpRequest.newBuilder(loginUri)
                        .header("Content-Type", "application/x-www-form-urlencoded")
                        .POST(HttpRequest.BodyPublishers.ofString(formBody))
                        .build(),
                HttpResponse.BodyHandlers.ofString()
        );
        assertEquals(200, loginPost.statusCode());
        assertTrue(loginPost.body().contains("<meta name=\"_csrf\" content=\""), "Admin dashboard must render meta _csrf");

        // Drop XSRF-TOKEN cookie (keeping only JSESSIONID) to simulate missing/cleared XSRF cookie in browser
        List<HttpCookie> remaining = cookies.getCookieStore().get(loginUri).stream()
                .filter(c -> !"XSRF-TOKEN".equals(c.getName()))
                .toList();
        cookies.getCookieStore().removeAll();
        for (HttpCookie c : remaining) {
            cookies.getCookieStore().add(loginUri, c);
        }

        // Simulate missing XSRF cookie/header -> 403 CSRF
        String boundary = "----SavoraUploadBoundary";
        String multipartPayload = "--" + boundary + "\r\n"
                + "Content-Disposition: form-data; name=\"file\"; filename=\"bad.txt\"\r\n"
                + "Content-Type: text/plain\r\n\r\n"
                + "hello\r\n"
                + "--" + boundary + "\r\n"
                + "Content-Disposition: form-data; name=\"folder\"\r\n\r\n"
                + "savora/dishes\r\n"
                + "--" + boundary + "--\r\n";

        HttpResponse<String> bareUpload = client.send(
                HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/admin/upload-image"))
                        .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                        .POST(HttpRequest.BodyPublishers.ofString(multipartPayload))
                        .build(),
                HttpResponse.BodyHandlers.ofString()
        );
        assertEquals(403, bareUpload.statusCode());
        assertTrue(bareUpload.body().contains("CSRF"));

        // Recover via /api/auth/csrf and retry multipart upload -> passes CSRF and reaches 400 validation
        HttpResponse<String> refreshCsrf = client.send(
                HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/auth/csrf")).GET().build(),
                HttpResponse.BodyHandlers.ofString()
        );
        assertEquals(200, refreshCsrf.statusCode());
        String refreshedToken = cookies.getCookieStore().get(loginUri).stream()
                .filter(c -> "XSRF-TOKEN".equals(c.getName()))
                .findFirst().map(HttpCookie::getValue).orElse("");
        assertFalse(refreshedToken.isBlank());

        HttpResponse<String> recoveredUpload = client.send(
                HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/admin/upload-image"))
                        .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                        .header("X-XSRF-TOKEN", refreshedToken)
                        .POST(HttpRequest.BodyPublishers.ofString(multipartPayload))
                        .build(),
                HttpResponse.BodyHandlers.ofString()
        );
        assertEquals(400, recoveredUpload.statusCode());
        assertTrue(recoveredUpload.body().contains("Unsupported image extension"));
    }
}
