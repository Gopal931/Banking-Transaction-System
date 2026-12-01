package com.newgen.banking.service;

import com.newgen.banking.exception.EmailDeliveryException;
import jakarta.mail.BodyPart;
import jakarta.mail.Multipart;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SmtpEmailDeliveryServiceTest {

    @Mock
    private JavaMailSender mailSender;

    private SmtpEmailDeliveryService emailDeliveryService;
    private MimeMessage mimeMessage;

    @BeforeEach
    void setUp() {
        emailDeliveryService = new SmtpEmailDeliveryService(
                mailSender,
                "no-reply@newgenbanking.test",
                "NewGen Banking",
                "NewGen Banking",
                "support@newgenbanking.test"
        );
        mimeMessage = new MimeMessage(Session.getInstance(new Properties()));
    }

    @Test
    @DisplayName("1. Sends multipart HTML + text activation email with recipient, URL, and expiry")
    void testSendActivationEmailSuccess() throws Exception {
        when(mailSender.createMimeMessage()).thenReturn(mimeMessage);
        OffsetDateTime expiresAt = OffsetDateTime.of(2026, 12, 2, 10, 30, 0, 0, ZoneOffset.UTC);
        String activationUrl = "http://localhost:5173/customer/activate?token=sample-token-123";

        emailDeliveryService.sendActivationEmail(
                "alice@example.com",
                "Alice Owner",
                activationUrl,
                expiresAt
        );

        verify(mailSender).send(mimeMessage);
        assertThat(mimeMessage.getAllRecipients()[0].toString()).contains("alice@example.com");
        assertThat(mimeMessage.getSubject()).contains("Activate Your Online Banking Account");

        String contentText = extractAllText(mimeMessage.getContent());
        assertThat(contentText).contains("Alice Owner");
        assertThat(contentText).contains(activationUrl);
        assertThat(contentText).contains("2026-12-02 10:30 UTC");
        assertThat(contentText).contains("Do not share this link");
    }

    @Test
    @DisplayName("2. Wraps MailException in EmailDeliveryException when SMTP fails")
    void testSendActivationEmailSmtpFailure() {
        when(mailSender.createMimeMessage()).thenReturn(mimeMessage);
        doThrow(new MailSendException("SMTP connection refused"))
                .when(mailSender).send(any(MimeMessage.class));

        assertThatThrownBy(() -> emailDeliveryService.sendActivationEmail(
                "alice@example.com",
                "Alice Owner",
                "http://localhost:5173/customer/activate?token=abc",
                OffsetDateTime.now().plusHours(24)))
                .isInstanceOf(EmailDeliveryException.class)
                .hasMessageContaining("Unable to send activation email");
    }

    @Test
    @DisplayName("3. Rejects blank recipient before invoking mailSender")
    void testRejectsMissingRecipient() {
        assertThatThrownBy(() -> emailDeliveryService.sendActivationEmail(
                "   ",
                "Alice",
                "http://localhost:5173/customer/activate?token=abc",
                OffsetDateTime.now().plusHours(24)))
                .isInstanceOf(EmailDeliveryException.class)
                .hasMessageContaining("email address is missing");
    }

    private String extractAllText(Object content) throws Exception {
        if (content instanceof String s) {
            return s;
        }
        if (content instanceof Multipart multipart) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < multipart.getCount(); i++) {
                BodyPart part = multipart.getBodyPart(i);
                sb.append(extractAllText(part.getContent())).append('\n');
            }
            return sb.toString();
        }
        return String.valueOf(content);
    }
}
