package com.shecancode.attendence.auth.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.shecancode.attendence.registration.Exception.EmailDeliveryException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.util.HtmlUtils;
import org.thymeleaf.TemplateEngine;
import org.thymeleaf.context.Context;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;


@Slf4j
@Service
public class EmailService {

    private static final URI BREVO_ENDPOINT = URI.create("https://api.brevo.com/v3/smtp/email");

    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;
    private final TemplateEngine templateEngine;
    private final String appName;
    private final String fromAddress;
    private final String fromName;
    private final String apiKey;

    private final DateTimeFormatter expiryFormat;

    public EmailService(
            ObjectMapper objectMapper,
            TemplateEngine templateEngine,
            @Value("${app.name}") String appName,
            @Value("${app.mail.from-address}") String fromAddress,
            @Value("${app.mail.from-name}") String fromName,
            @Value("${app.mail.brevo-api-key}") String apiKey,
            @Value("${app.attendance.timezone}") ZoneId zone
    ) {
        // "28 December 2026 at 6:00 PM (Kigali)"
        String place = zone.getId().substring(zone.getId().lastIndexOf('/') + 1).replace('_', ' ');
        this.expiryFormat = DateTimeFormatter
                .ofPattern("d MMMM yyyy 'at' h:mm a '(" + place + ")'", Locale.ENGLISH).withZone(zone);
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .build();
        this.objectMapper = objectMapper;
        this.templateEngine = templateEngine;
        this.appName = appName;
        this.fromAddress = fromAddress;
        this.fromName = fromName;
        this.apiKey = apiKey;
    }

    public void sendStudentInvitation(String toEmail, String programName, String cohortNumber,
                                      String activationUrl, Instant expiresAt) {
        Context ctx = new Context();
        ctx.setVariable("appName", appName);
        ctx.setVariable("email", toEmail);
        ctx.setVariable("programName", programName);
        ctx.setVariable("cohortNumber", cohortNumber);
        ctx.setVariable("activationUrl", activationUrl);
        ctx.setVariable("expiresAt", expiryFormat.format(expiresAt));

        String html = templateEngine.process("email/student-invitation", ctx);
        send(toEmail, "Activate your " + appName + " account", html);
    }

    public void sendTrainerInvitation(String toEmail, String fullName,
                                      String activationUrl, Instant expiresAt) {
        Context ctx = new Context();
        ctx.setVariable("appName", appName);
        ctx.setVariable("email", toEmail);
        ctx.setVariable("fullName", fullName);
        ctx.setVariable("activationUrl", activationUrl);
        ctx.setVariable("expiresAt", expiryFormat.format(expiresAt));

        String html = templateEngine.process("email/trainer-invitation", ctx);
        send(toEmail, "Activate your " + appName + " trainer account", html);
    }

    public void sendFinanceInvitation(String toEmail, String fullName,
                                      String activationUrl, Instant expiresAt) {
        Context ctx = new Context();
        ctx.setVariable("appName", appName);
        ctx.setVariable("email", toEmail);
        ctx.setVariable("fullName", fullName);
        ctx.setVariable("activationUrl", activationUrl);
        ctx.setVariable("expiresAt", expiryFormat.format(expiresAt));

        String html = templateEngine.process("email/finance-invitation", ctx);
        send(toEmail, "Activate your " + appName + " finance account", html);
    }

    public void sendPasswordReset(String toEmail, String fullName, String resetUrl, Instant expiresAt) {
        Context ctx = new Context();
        ctx.setVariable("appName", appName);
        ctx.setVariable("email", toEmail);
        ctx.setVariable("name", fullName == null || fullName.isBlank() ? toEmail : fullName);
        ctx.setVariable("resetUrl", resetUrl);
        ctx.setVariable("expiresAt", expiryFormat.format(expiresAt));

        String html = templateEngine.process("email/password-reset", ctx);
        send(toEmail, "Reset your " + appName + " password", html);
    }

    public void sendAbsenceAlertToStudent(String toEmail, String studentName, String programName,
                                          String cohortNumber, List<String> reasons) {
        Context ctx = new Context();
        ctx.setVariable("appName", appName);
        ctx.setVariable("studentName", studentName);
        ctx.setVariable("programName", programName);
        ctx.setVariable("cohortNumber", cohortNumber);
        ctx.setVariable("reasons", reasons);

        String html = templateEngine.process("email/attendance-alert-student", ctx);
        send(toEmail, "About your attendance in " + programName, html);
    }

    public void sendAbsenceAlertToTrainer(String toEmail, String trainerName, String studentName,
                                          String programName, String cohortNumber, List<String> reasons) {
        Context ctx = new Context();
        ctx.setVariable("appName", appName);
        ctx.setVariable("trainerName", trainerName);
        ctx.setVariable("studentName", studentName);
        ctx.setVariable("programName", programName);
        ctx.setVariable("cohortNumber", cohortNumber);
        ctx.setVariable("reasons", reasons);

        String html = templateEngine.process("email/attendance-alert-trainer", ctx);
        send(toEmail, "Attendance follow-up: " + studentName + ", " + cohortNumber, html);
    }

    /** The same message without the design, for readers and spam filters that want plain text. */
    static String plainText(String html) {
        return HtmlUtils.htmlUnescape(html
                        .replaceAll("(?s)<!--.*?-->|<head>.*?</head>", "")
                        .replaceAll("\\s+", " ")
                        .replaceAll("<li[^>]*>", "- ")
                        .replaceAll("(?i)<br ?/?>|</(p|h1|li|ul|tr)>", "\n")
                        .replaceAll("<[^>]+>", ""))
                .replaceAll("[ \u00a0]*\n[ \u00a0]*", "\n").replaceAll("\n{2,}", "\n\n").strip();
    }

    void send(String toEmail, String subject, String htmlBody) {
        ObjectNode payload = objectMapper.createObjectNode();
        ObjectNode sender = payload.putObject("sender");
        sender.put("email", fromAddress);
        sender.put("name", fromName);
        payload.putArray("to").addObject().put("email", toEmail);
        payload.put("subject", subject);
        payload.put("htmlContent", htmlBody);
        payload.put("textContent", plainText(htmlBody));

        HttpRequest request;
        try {
            request = HttpRequest.newBuilder(BREVO_ENDPOINT)
                    .timeout(Duration.ofSeconds(10))
                    .header("api-key", apiKey)
                    .header("Content-Type", "application/json")
                    .header("Accept", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(payload)))
                    .build();
        } catch (IOException e) {
            throw new EmailDeliveryException("Failed to build email payload for " + toEmail, e);
        }

        try {
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() >= 200 && response.statusCode() < 300) {
                log.info("Email '{}' sent to [{}]", subject, toEmail);
                return;
            }
            log.error("Brevo API rejected email to [{}]: HTTP {} - {}",
                    toEmail, response.statusCode(), response.body());
            throw new EmailDeliveryException(
                    "Brevo API returned HTTP " + response.statusCode() + " for " + toEmail);
        } catch (IOException e) {
            log.error("Failed to reach Brevo API sending email to [{}]: {}", toEmail, e.getMessage());
            throw new EmailDeliveryException("Could not reach Brevo API for " + toEmail, e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new EmailDeliveryException("Interrupted while sending email to " + toEmail, e);
        }
    }
}
