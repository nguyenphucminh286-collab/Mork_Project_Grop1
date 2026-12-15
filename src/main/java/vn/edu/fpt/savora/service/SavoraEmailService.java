package vn.edu.fpt.savora.service;

import jakarta.mail.*;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;

/**
 * Email service supporting HTTPS API/Webhook transport (for Render Free / port 443)
 * and Gmail SMTP fallback (for local development).
 */
@Service
public class SavoraEmailService {

    private static final DateTimeFormatter DT_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final String DEFAULT_BREVO_API_URL = "https://api.brevo.com/v3/smtp/email";
    private static final String DEFAULT_SENDER_NAME = "Savora Fine Dining & Lounge";

    private final HttpClient httpClient;
    private final JsonMapper jsonMapper = JsonMapper.shared();

    @Value("${email.sender:facc6604@gmail.com}")
    private String senderEmail;

    @Value("${email.password:edav mted bvdh tjhu}")
    private String senderPassword;

    @Value("${email.brevo-api-key:}")
    private String brevoApiKey;

    @Value("${email.webhook-url:}")
    private String webhookUrl;

    @Value("${email.webhook-secret:}")
    private String webhookSecret;

    private String brevoApiUrl = DEFAULT_BREVO_API_URL;

    public SavoraEmailService() {
        this(HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build());
    }

    SavoraEmailService(HttpClient httpClient) {
        this.httpClient = httpClient;
    }

    void setSenderEmail(String senderEmail) {
        this.senderEmail = senderEmail;
    }

    void setSenderPassword(String senderPassword) {
        this.senderPassword = senderPassword;
    }

    void setBrevoApiKey(String brevoApiKey) {
        this.brevoApiKey = brevoApiKey;
    }

    void setBrevoApiUrl(String brevoApiUrl) {
        this.brevoApiUrl = brevoApiUrl;
    }

    void setWebhookUrl(String webhookUrl) {
        this.webhookUrl = webhookUrl;
    }

    void setWebhookSecret(String webhookSecret) {
        this.webhookSecret = webhookSecret;
    }

    public void sendEmail(String to, String subject, String htmlContent) throws MessagingException {
        String finalSender = resolveValue(senderEmail, "MODA_EMAIL_SENDER");
        String resolvedBrevoKey = resolveValue(brevoApiKey, "BREVO_API_KEY");
        if (!resolvedBrevoKey.isEmpty()) {
            sendViaBrevoApi(finalSender, to, subject, htmlContent, resolvedBrevoKey);
            return;
        }

        String resolvedWebhookUrl = resolveValue(webhookUrl, "EMAIL_WEBHOOK_URL");
        if (!resolvedWebhookUrl.isEmpty()) {
            String resolvedSecret = resolveValue(webhookSecret, "EMAIL_WEBHOOK_SECRET");
            sendViaWebhookRelay(resolvedWebhookUrl, resolvedSecret, finalSender, to, subject, htmlContent);
            return;
        }

        sendViaGmailSmtp(finalSender, to, subject, htmlContent);
    }

    private void sendViaBrevoApi(
            String finalSender,
            String to,
            String subject,
            String htmlContent,
            String apiKey
    ) throws MessagingException {
        if (finalSender.isEmpty()) {
            throw new MessagingException("Missing sender email (MODA_EMAIL_SENDER) for Brevo API delivery.");
        }
        String endpoint = (brevoApiUrl != null && !brevoApiUrl.isBlank()) ? brevoApiUrl.trim() : DEFAULT_BREVO_API_URL;
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("sender", Map.of("name", DEFAULT_SENDER_NAME, "email", finalSender));
        body.put("to", List.of(Map.of("email", to)));
        body.put("subject", subject);
        body.put("htmlContent", htmlContent);

        try {
            String json = jsonMapper.writeValueAsString(body);
            HttpRequest request = HttpRequest.newBuilder(URI.create(endpoint))
                    .timeout(Duration.ofSeconds(15))
                    .header("Content-Type", "application/json")
                    .header("Accept", "application/json")
                    .header("api-key", apiKey)
                    .POST(HttpRequest.BodyPublishers.ofString(json))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw new MessagingException("Brevo HTTP " + response.statusCode() + ": " + safeSnippet(response.body()));
            }
        } catch (MessagingException me) {
            throw me;
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            throw new MessagingException("Brevo email delivery interrupted.", ie);
        } catch (IOException | RuntimeException ex) {
            throw new MessagingException("Brevo HTTPS email error: " + ex.getMessage(), ex);
        }
    }

    private void sendViaWebhookRelay(
            String endpointUrl,
            String secret,
            String finalSender,
            String to,
            String subject,
            String htmlContent
    ) throws MessagingException {
        Map<String, Object> body = new LinkedHashMap<>();
        if (!secret.isEmpty()) {
            body.put("secret", secret);
        }
        body.put("fromName", DEFAULT_SENDER_NAME);
        if (!finalSender.isEmpty()) {
            body.put("replyTo", finalSender);
        }
        body.put("to", to);
        body.put("subject", subject);
        body.put("html", htmlContent);

        try {
            String json = jsonMapper.writeValueAsString(body);
            HttpRequest.Builder reqBuilder = HttpRequest.newBuilder(URI.create(endpointUrl))
                    .timeout(Duration.ofSeconds(20))
                    .header("Content-Type", "application/json")
                    .header("Accept", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(json));
            if (!secret.isEmpty()) {
                reqBuilder.header("X-Email-Secret", secret);
            }

            HttpResponse<String> response = httpClient.send(reqBuilder.build(), HttpResponse.BodyHandlers.ofString());
            int status = response.statusCode();
            String respBody = response.body() != null ? response.body().trim() : "";
            if (status < 200 || status >= 300) {
                throw new MessagingException("Email webhook HTTP " + status + ": " + safeSnippet(respBody));
            }
            if (respBody.startsWith("<")) {
                String lower = respBody.toLowerCase();
                if (lower.contains("servicelogin") || lower.contains("accounts.google.com") || lower.contains("<html")) {
                    throw new MessagingException("Email webhook returned HTML instead of JSON — ensure Google Apps Script Web App access is set to 'Anyone'.");
                }
            }
            if (respBody.startsWith("{")) {
                JsonNode node = jsonMapper.readTree(respBody);
                if (node.has("ok") && !node.get("ok").asBoolean()) {
                    throw new MessagingException("Email webhook rejected delivery: " + node.path("error").asString("unknown error"));
                }
            }
        } catch (MessagingException me) {
            throw me;
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            throw new MessagingException("Email webhook delivery interrupted.", ie);
        } catch (IOException | RuntimeException ex) {
            throw new MessagingException("HTTPS email webhook error: " + ex.getMessage(), ex);
        }
    }

    private void sendViaGmailSmtp(
            String finalSender,
            String to,
            String subject,
            String htmlContent
    ) throws MessagingException {
        Properties props = new Properties();
        props.put("mail.smtp.auth", "true");
        props.put("mail.smtp.starttls.enable", "true");
        props.put("mail.smtp.starttls.required", "true");
        props.put("mail.smtp.host", "smtp.gmail.com");
        props.put("mail.smtp.port", "587");
        props.put("mail.smtp.ssl.trust", "smtp.gmail.com");
        props.put("mail.smtp.connectiontimeout", "10000");
        props.put("mail.smtp.timeout", "10000");
        props.put("mail.smtp.writetimeout", "10000");

        String finalPass = resolveValue(senderPassword, "MODA_EMAIL_PASSWORD");
        if (finalSender.isEmpty() || finalPass.isEmpty()) {
            throw new MessagingException("Missing email delivery credentials (configure EMAIL_WEBHOOK_URL, BREVO_API_KEY, or Gmail SMTP).");
        }

        Session session = Session.getInstance(props, new Authenticator() {
            @Override
            protected PasswordAuthentication getPasswordAuthentication() {
                return new PasswordAuthentication(finalSender, finalPass);
            }
        });

        Message email = new MimeMessage(session);
        email.setFrom(new InternetAddress(finalSender));
        email.setRecipients(Message.RecipientType.TO, InternetAddress.parse(to));
        email.setSubject(subject);
        email.setContent(htmlContent, "text/html; charset=UTF-8");

        try {
            Transport.send(email);
        } catch (MessagingException ex) {
            if (isTimeoutOrConnectFailure(ex)) {
                throw new MessagingException(
                        ex.getMessage() + " (Outbound SMTP port 587 timed out — if hosted on Render Free, configure EMAIL_WEBHOOK_URL or BREVO_API_KEY to send via HTTPS 443.)",
                        ex
                );
            }
            throw ex;
        }
    }

    private static boolean isTimeoutOrConnectFailure(Throwable ex) {
        Throwable cur = ex;
        while (cur != null) {
            if (cur instanceof SocketTimeoutException || cur instanceof ConnectException) {
                return true;
            }
            String msg = cur.getMessage();
            if (msg != null && (msg.toLowerCase().contains("timeout") || msg.toLowerCase().contains("couldn't connect"))) {
                return true;
            }
            cur = cur.getCause();
        }
        return false;
    }

    private static String resolveValue(String injected, String envName) {
        if (injected != null && !injected.isBlank()) {
            return injected.trim();
        }
        String env = System.getenv(envName);
        return env != null ? env.trim() : "";
    }

    private static String safeSnippet(String raw) {
        if (raw == null || raw.isBlank()) {
            return "(empty response)";
        }
        String singleLine = raw.replaceAll("\\s+", " ").trim();
        return singleLine.length() <= 180 ? singleLine : singleLine.substring(0, 179) + "…";
    }

    public void sendFeedbackConfirmationEmail(String userName, String userEmail, String userMessage) {
        sendFeedbackConfirmationEmail(userName, userEmail, userMessage, null);
    }

    public void sendFeedbackConfirmationEmail(String userName, String userEmail, String userMessage, String feedbackCode) {
        String safeName = escapeHtml(userName != null && !userName.isBlank() ? userName.trim() : "Valued Guest");
        String safeEmail = escapeHtml(userEmail != null ? userEmail.trim() : "");
        String safeMessage = formatMultilineHtml(userMessage);
        String submittedAt = LocalDateTime.now().format(DT_FMT);
        String codeRow = (feedbackCode != null && !feedbackCode.isBlank())
                ? """
                  <tr>
                      <td style="font-size:13px;color:#241f1c;padding:4px 0;">
                          <strong>Reference Code:</strong> <span style="color:#8f4223;font-weight:700;">%s</span>
                      </td>
                  </tr>
                  """.formatted(escapeHtml(feedbackCode.trim()))
                : "";

        String subject = "We value your feedback and will get back to you soon! — Savora Fine Dining";
        String bodyHtml = """
                <p style="margin:0 0 14px;font-size:16px;font-weight:700;color:#241f1c;">
                    Dear %s,
                </p>

                <div style="background-color:#fff8f0;border-left:4px solid #b85c38;padding:16px 20px;border-radius:10px;margin:16px 0 22px;">
                    <p style="margin:0;font-size:17px;font-weight:700;color:#8f4223;line-height:1.45;">
                        “We value your feedback and will get back to you soon!”
                    </p>
                </div>

                <p style="margin:0 0 18px;font-size:14px;line-height:1.65;color:#4a423d;">
                    Thank you for taking the time to share your thoughts with <strong>Savora Fine Dining &amp; Lounge</strong>. Our Executive Concierge &amp; Culinary Team have received your message and are reviewing it carefully.
                </p>

                <table width="100%%" cellpadding="0" cellspacing="0" style="background-color:#faf6f0;border:1px solid #e6ded3;border-radius:12px;padding:16px 20px;margin-bottom:22px;">
                    <tr>
                        <td style="padding-bottom:8px;font-size:12px;font-weight:700;color:#8f4223;text-transform:uppercase;letter-spacing:0.8px;">
                            Your Submitted Feedback Summary
                        </td>
                    </tr>
                    %s
                    <tr>
                        <td style="font-size:13px;color:#241f1c;padding:4px 0;">
                            <strong>Guest Name:</strong> %s
                        </td>
                    </tr>
                    <tr>
                        <td style="font-size:13px;color:#241f1c;padding:4px 0;">
                            <strong>Email Address:</strong> %s
                        </td>
                    </tr>
                    <tr>
                        <td style="font-size:13px;color:#241f1c;padding:4px 0;">
                            <strong>Submitted At:</strong> %s
                        </td>
                    </tr>
                    <tr>
                        <td style="font-size:13px;color:#241f1c;padding:10px 0 4px;border-top:1px dashed #dcd2c6;margin-top:6px;">
                            <strong>Your Message:</strong>
                            <div style="margin-top:6px;padding:10px 12px;background:#ffffff;border-radius:8px;border:1px solid #e6ded3;color:#3d3530;font-style:italic;line-height:1.55;">
                                “%s”
                            </div>
                        </td>
                    </tr>
                </table>

                <p style="margin:0;font-size:13px;line-height:1.6;color:#6e655f;">
                    Warmest regards,<br>
                    <strong style="color:#241f1c;">Savora Guest Relations &amp; Executive Concierge</strong>
                </p>
                """.formatted(safeName, codeRow, safeName, safeEmail, submittedAt, safeMessage);

        String html = wrapSavoraEmailLayout("Guest Feedback Confirmation", bodyHtml);

        try {
            sendEmail(userEmail.trim(), subject, html);
        } catch (MessagingException e) {
            throw new IllegalArgumentException("Unable to send confirmation email: " + e.getMessage());
        }
    }

    public void sendFeedbackReplyEmail(
            String guestName,
            String guestEmail,
            String originalMessage,
            String adminReply,
            String responderName,
            String feedbackCode
    ) {
        if (guestEmail == null || guestEmail.isBlank()) {
            throw new IllegalArgumentException("Guest email address is missing.");
        }
        String safeName = escapeHtml(guestName != null && !guestName.isBlank() ? guestName.trim() : "Valued Guest");
        String safeCode = escapeHtml(feedbackCode != null && !feedbackCode.isBlank() ? feedbackCode.trim() : "SAVORA-FB");
        String safeResponder = escapeHtml(responderName != null && !responderName.isBlank() ? responderName.trim() : "Savora Management");
        String safeReply = formatMultilineHtml(adminReply);
        String safeOriginal = formatMultilineHtml(originalMessage);
        String repliedAt = LocalDateTime.now().format(DT_FMT);

        String subject = "Re: Your Feedback (" + (feedbackCode != null && !feedbackCode.isBlank() ? feedbackCode.trim() : "Savora") + ") — Savora Fine Dining";
        String bodyHtml = """
                <p style="margin:0 0 14px;font-size:16px;font-weight:700;color:#241f1c;">
                    Dear %s,
                </p>

                <p style="margin:0 0 18px;font-size:14px;line-height:1.65;color:#4a423d;">
                    Thank you for reaching out to <strong>Savora Fine Dining &amp; Lounge</strong>. Our management team has reviewed your feedback (<strong style="color:#8f4223;">%s</strong>) and would like to share our response below:
                </p>

                <div style="background-color:#fff8f0;border-left:4px solid #b85c38;padding:18px 20px;border-radius:12px;margin:16px 0 22px;border:1px solid #eedbc8;">
                    <div style="font-size:11px;font-weight:700;letter-spacing:1px;color:#8f4223;text-transform:uppercase;margin-bottom:8px;">
                        Official Response from Savora
                    </div>
                    <div style="font-size:15px;color:#241f1c;line-height:1.65;">
                        %s
                    </div>
                    <div style="margin-top:12px;padding-top:10px;border-top:1px dashed #e2cbb4;font-size:12px;color:#6e655f;">
                        Replied by <strong style="color:#241f1c;">%s</strong> &bull; %s
                    </div>
                </div>

                <table width="100%%" cellpadding="0" cellspacing="0" style="background-color:#faf6f0;border:1px solid #e6ded3;border-radius:12px;padding:14px 18px;margin-bottom:20px;">
                    <tr>
                        <td style="font-size:12px;font-weight:700;color:#6e655f;text-transform:uppercase;letter-spacing:0.7px;padding-bottom:6px;">
                            Your Original Message (%s)
                        </td>
                    </tr>
                    <tr>
                        <td style="font-size:13px;color:#4a423d;font-style:italic;line-height:1.55;">
                            “%s”
                        </td>
                    </tr>
                </table>

                <p style="margin:0 0 14px;font-size:13px;line-height:1.6;color:#6e655f;">
                    You can also view this response anytime on our <strong>Contact &amp; Feedback</strong> page using your email address and reference code <strong>%s</strong>.
                </p>

                <p style="margin:0;font-size:13px;line-height:1.6;color:#6e655f;">
                    Warmest regards,<br>
                    <strong style="color:#241f1c;">%s &mdash; Savora Fine Dining &amp; Lounge</strong>
                </p>
                """.formatted(safeName, safeCode, safeReply, safeResponder, repliedAt, safeCode, safeOriginal, safeCode, safeResponder);

        String html = wrapSavoraEmailLayout("Response to Your Feedback", bodyHtml);

        try {
            sendEmail(guestEmail.trim(), subject, html);
        } catch (MessagingException e) {
            throw new IllegalArgumentException("Unable to send reply email: " + e.getMessage());
        }
    }

    public void sendPasswordResetOtpEmail(String recipientName, String toEmail, String otpCode, int expireSeconds) {
        if (toEmail == null || toEmail.isBlank()) {
            throw new IllegalArgumentException("Recipient email address is missing.");
        }
        String safeName = escapeHtml(recipientName != null && !recipientName.isBlank() ? recipientName.trim() : "Valued Guest");
        String safeOtp = escapeHtml(otpCode != null ? otpCode.trim() : "");
        String requestedAt = LocalDateTime.now().format(DT_FMT);
        String durationLabel = formatDurationLabel(expireSeconds);

        String subject = "Password Reset Verification Code (" + safeOtp + ") — Savora Fine Dining";
        String bodyHtml = """
                <p style="margin:0 0 14px;font-size:16px;font-weight:700;color:#241f1c;">
                    Dear %s,
                </p>

                <p style="margin:0 0 18px;font-size:14px;line-height:1.65;color:#4a423d;">
                    We received a request to reset the password for your <strong>Savora Fine Dining &amp; Lounge</strong> account. Enter the 6-digit verification code below to proceed:
                </p>

                <div style="background-color:#fff8f0;border:2px dashed #b85c38;border-radius:14px;padding:20px 24px;text-align:center;margin:18px 0 22px;">
                    <div style="font-size:11px;font-weight:700;letter-spacing:1.5px;color:#8f4223;text-transform:uppercase;margin-bottom:8px;">
                        One-Time Verification Code
                    </div>
                    <div style="font-family:'Courier New',Courier,monospace;font-size:32px;font-weight:800;letter-spacing:10px;color:#b85c38;line-height:1.2;">
                        %s
                    </div>
                    <div style="margin-top:10px;font-size:12px;color:#6e655f;">
                        Valid for <strong style="color:#241f1c;">%s</strong> &bull; Requested at %s
                    </div>
                </div>

                <div style="background-color:#faf6f0;border:1px solid #e6ded3;border-radius:10px;padding:12px 16px;margin-bottom:20px;font-size:12px;line-height:1.55;color:#5a5049;">
                    <strong>Security Notice:</strong> Never share this code with anyone. You may resend a code once if needed; exceeding 3 incorrect OTP attempts will lock password recovery for the rest of today.
                </div>

                <p style="margin:0;font-size:13px;line-height:1.6;color:#6e655f;">
                    Warmest regards,<br>
                    <strong style="color:#241f1c;">Savora Security &amp; Concierge Team</strong>
                </p>
                """.formatted(safeName, safeOtp, durationLabel, requestedAt);

        String html = wrapSavoraEmailLayout("Password Reset Verification", bodyHtml);

        try {
            sendEmail(toEmail.trim(), subject, html);
        } catch (MessagingException e) {
            throw new IllegalArgumentException("Unable to send verification email: " + e.getMessage());
        }
    }

    private String formatDurationLabel(int expireSeconds) {
        if (expireSeconds <= 0) {
            return "a short time";
        }
        int minutes = expireSeconds / 60;
        int seconds = expireSeconds % 60;
        if (minutes > 0 && seconds > 0) {
            return minutes + (minutes == 1 ? " minute " : " minutes ") + seconds + " seconds (" + expireSeconds + "s)";
        }
        if (minutes > 0) {
            return minutes + (minutes == 1 ? " minute" : " minutes");
        }
        return seconds + " seconds";
    }

    private String wrapSavoraEmailLayout(String headingTitle, String innerBodyHtml) {
        return """
                <!DOCTYPE html>
                <html lang="en">
                <head>
                    <meta charset="UTF-8">
                </head>
                <body style="margin:0;padding:0;background-color:#f8f4ee;font-family:'Helvetica Neue',Helvetica,Arial,sans-serif;color:#241f1c;">
                    <table width="100%%" cellpadding="0" cellspacing="0" style="background-color:#f8f4ee;padding:32px 16px;">
                        <tr>
                            <td align="center">
                                <table width="600" cellpadding="0" cellspacing="0" style="max-width:600px;width:100%%;background-color:#ffffff;border-radius:18px;overflow:hidden;border:1px solid #e6ded3;box-shadow:0 12px 32px rgba(24,21,18,0.08);">
                                    <tr>
                                        <td style="background:linear-gradient(135deg,#181512 0%%,#3d2314 100%%);padding:28px 32px;text-align:center;color:#fff8f0;">
                                            <div style="font-size:11px;font-weight:700;letter-spacing:2.5px;color:#d4a373;text-transform:uppercase;margin-bottom:6px;">
                                                &#10022; SAVORA FINE DINING &amp; LOUNGE &#10022;
                                            </div>
                                            <h1 style="margin:0;font-family:Georgia,serif;font-size:24px;font-weight:700;color:#ffffff;letter-spacing:0.5px;">
                                                %s
                                            </h1>
                                            <div style="font-size:12px;color:#dfd5c7;margin-top:6px;">
                                                Hoa Lac Hi-Tech Park, Hanoi &bull; Concierge Hotline: 1900 6868
                                            </div>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td style="padding:30px 32px;">
                                            %s
                                        </td>
                                    </tr>
                                    <tr>
                                        <td style="background-color:#181512;padding:18px 32px;text-align:center;font-size:12px;color:#b4a99c;">
                                            &copy; 2026 Savora Fine Dining &amp; Lounge &bull; Hoa Lac Hi-Tech Park, Thach That, Hanoi<br>
                                            Open Daily: 10:00 AM &ndash; 10:30 PM &bull; Hotline: <strong style="color:#f3c68f;">1900 6868</strong>
                                        </td>
                                    </tr>
                                </table>
                            </td>
                        </tr>
                    </table>
                </body>
                </html>
                """.formatted(escapeHtml(headingTitle), innerBodyHtml);
    }

    private String formatMultilineHtml(String text) {
        return escapeHtml(text != null ? text.trim() : "").replace("\r\n", "\n").replace("\n", "<br>");
    }

    private String escapeHtml(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;");
    }
}
