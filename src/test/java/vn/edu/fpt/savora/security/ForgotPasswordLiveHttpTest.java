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
}
