package com.shecancode.attendence.auth.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** Renders all six emails. They are also written to target/emails, to look at in a browser. */
class EmailServiceTest {

    private static final Instant EXPIRES = Instant.parse("2026-12-28T16:00:00Z");
    private static final String URL = "https://app.example/activate?token=abc&x=1";
    private final Map<String, String> sent = new LinkedHashMap<>();
    private EmailService emails;

    @BeforeEach
    void setUp() {
        var resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        resolver.setCharacterEncoding("UTF-8");
        var engine = new SpringTemplateEngine();
        engine.setTemplateResolver(resolver);
        emails = new EmailService(new ObjectMapper(), engine, "SheCanCODE", "no-reply@example.org", "SheCanCODE",
                "none", ZoneId.of("Africa/Kigali")) {
            @Override
            void send(String toEmail, String subject, String html) {
                sent.put(subject, html);
            }
        };
        emails.sendStudentInvitation("aline@example.com", "Backend", "Cohort-10", URL, EXPIRES);
        emails.sendTrainerInvitation("jane@example.com", "Jane <Umutoni>", URL, EXPIRES);
        emails.sendFinanceInvitation("eric@example.com", "Eric Mugabo", URL, EXPIRES);
        emails.sendPasswordReset("aline@example.com", null, URL, EXPIRES);
        List<String> reasons = List.of("3 absences in a row, up to 4 March 2026", "5 absences in total, up to 4 March 2026");
        emails.sendAbsenceAlertToStudent("aline@example.com", "Aline Keza", "Backend", "Cohort-10", reasons);
        emails.sendAbsenceAlertToTrainer("jane@example.com", "Jane Umutoni", "Aline Keza", "Backend", "Cohort-10", reasons);
    }

    @Test
    void everyEmailHasTheSameDesignAndNothingLeftUnfilled() throws Exception {
        Path folder = Files.createDirectories(Path.of("target/emails"));
        assertEquals(6, sent.size());
        int n = 0;
        for (var email : sent.entrySet()) {
            String html = email.getValue();
            Files.writeString(folder.resolve(++n + ".html"), html);
            assertTrue(html.contains("Igire Rwanda, <span>SheCanCODE</span>"), email.getKey());
            assertTrue(html.contains(">Dear "), email.getKey());
            assertFalse(html.contains(" th:"), email.getKey());
            assertFalse(html.contains("\u2014"), email.getKey());
            assertFalse(html.contains("Reply to this email"), email.getKey());
        }
    }

    @Test
    void linksExpiryAndNamesAreShownAndEscaped() {
        String trainer = sent.get("Activate your SheCanCODE trainer account");
        assertTrue(trainer.contains("href=\"https://app.example/activate?token=abc&amp;x=1\""));
        assertTrue(trainer.contains("28 December 2026 at 6:00 PM (Kigali)"));
        assertTrue(trainer.contains("Jane &lt;Umutoni&gt;"));
        assertTrue(sent.get("Reset your SheCanCODE password").contains("Dear <strong>aline@example.com</strong>"));
    }

    @Test
    void plainTextCarriesTheMessageAndTheLink() {
        String text = EmailService.plainText(sent.get("Activate your SheCanCODE trainer account"));
        assertTrue(text.startsWith("Your trainer account is ready\n"), text);
        assertTrue(text.contains("Dear Jane <Umutoni>,"), text);
        assertTrue(text.contains(URL), text);
        assertTrue(EmailService.plainText(sent.get("About your attendance in Backend")).contains("- 3 absences in a row"));
    }
}
