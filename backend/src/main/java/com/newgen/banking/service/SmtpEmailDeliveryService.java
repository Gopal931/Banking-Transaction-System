package com.newgen.banking.service;

import com.newgen.banking.exception.EmailDeliveryException;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;
import org.springframework.web.util.HtmlUtils;

import java.io.UnsupportedEncodingException;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.function.Supplier;

/**
 * Sends multipart HTML + plain-text customer activation emails via {@link JavaMailSender}.
 * Never logs activation tokens, full activation URLs, or SMTP credentials.
 */
@Service
public class SmtpEmailDeliveryService implements EmailDeliveryService {

    private static final Logger log = LoggerFactory.getLogger(SmtpEmailDeliveryService.class);
    private static final DateTimeFormatter EXPIRY_FORMATTER =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm 'UTC'");

    private final Supplier<JavaMailSender> mailSenderSupplier;
    private final String fromAddress;
    private final String fromName;
    private final String applicationName;
    private final String supportEmail;

    @Autowired
    public SmtpEmailDeliveryService(
            ObjectProvider<JavaMailSender> mailSenderProvider,
            @Value("${app.mail.from:no-reply@newgenbanking.local}") String fromAddress,
            @Value("${app.mail.from-name:NewGen Banking}") String fromName,
            @Value("${app.mail.application-name:NewGen Banking}") String applicationName,
            @Value("${app.mail.support-email:}") String supportEmail) {
        this(mailSenderProvider::getIfAvailable, fromAddress, fromName, applicationName, supportEmail);
    }

    SmtpEmailDeliveryService(
            JavaMailSender mailSender,
            String fromAddress,
            String fromName,
            String applicationName,
            String supportEmail) {
        this(() -> mailSender, fromAddress, fromName, applicationName, supportEmail);
    }

    private SmtpEmailDeliveryService(
            Supplier<JavaMailSender> mailSenderSupplier,
            String fromAddress,
            String fromName,
            String applicationName,
            String supportEmail) {
        this.mailSenderSupplier = mailSenderSupplier;
        this.fromAddress = fromAddress;
        this.fromName = fromName;
        this.applicationName = applicationName;
        this.supportEmail = supportEmail;
    }

    @Override
    public void sendActivationEmail(
            String recipientEmail,
            String customerName,
            String activationUrl,
            OffsetDateTime expiresAt) {
        if (recipientEmail == null || recipientEmail.isBlank()) {
            throw new EmailDeliveryException("Customer email address is missing");
        }
        if (activationUrl == null || activationUrl.isBlank()) {
            throw new EmailDeliveryException("Activation URL could not be constructed");
        }
        JavaMailSender mailSender = mailSenderSupplier.get();
        if (mailSender == null) {
            throw new EmailDeliveryException(
                    "Email delivery service is not configured (missing SMTP host configuration)");
        }

        String safeName = (customerName != null && !customerName.isBlank()) ? customerName.trim() : "Customer";
        String formattedExpiry = expiresAt != null
                ? expiresAt.withOffsetSameInstant(ZoneOffset.UTC).format(EXPIRY_FORMATTER)
                : "24 hours";

        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(
                    message, MimeMessageHelper.MULTIPART_MODE_MIXED_RELATED, StandardCharsets.UTF_8.name());

            helper.setFrom(new InternetAddress(fromAddress, fromName, StandardCharsets.UTF_8.name()));
            helper.setTo(recipientEmail.trim());
            helper.setSubject(applicationName + " - Activate Your Online Banking Account");
            helper.setText(
                    buildPlainTextBody(safeName, activationUrl, formattedExpiry),
                    buildHtmlBody(safeName, activationUrl, formattedExpiry)
            );

            mailSender.send(message);
            log.info("Activation email accepted by SMTP server for recipient={}", maskEmail(recipientEmail));
        } catch (MailException | MessagingException | UnsupportedEncodingException ex) {
            log.warn("Activation email delivery failed for recipient={} errorType={}",
                    maskEmail(recipientEmail), ex.getClass().getSimpleName());
            throw new EmailDeliveryException(
                    "Unable to send activation email. Please verify email service settings and retry.", ex);
        }
    }

    private String buildPlainTextBody(String customerName, String activationUrl, String formattedExpiry) {
        StringBuilder sb = new StringBuilder();
        sb.append(applicationName).append(" - Online Banking Activation\n\n");
        sb.append("Hello ").append(customerName).append(",\n\n");
        sb.append("An administrator has invited you to activate your ").append(applicationName)
                .append(" online banking account.\n");
        sb.append("Please open the link below to set your password and complete activation:\n\n");
        sb.append(activationUrl).append("\n\n");
        sb.append("This activation link expires at ").append(formattedExpiry).append(" (24 hours from issuance).\n\n");
        sb.append("Security Notice: Do not share this link with anyone. ")
                .append(applicationName)
                .append(" will never ask for your password or activation link.\n");
        if (supportEmail != null && !supportEmail.isBlank()) {
            sb.append("\nIf you need assistance, contact ").append(supportEmail.trim()).append(".\n");
        }
        return sb.toString();
    }

    private String buildHtmlBody(String customerName, String activationUrl, String formattedExpiry) {
        String escapedApp = HtmlUtils.htmlEscape(applicationName);
        String escapedName = HtmlUtils.htmlEscape(customerName);
        String escapedUrl = HtmlUtils.htmlEscape(activationUrl);
        String escapedExpiry = HtmlUtils.htmlEscape(formattedExpiry);
        String supportSection = (supportEmail != null && !supportEmail.isBlank())
                ? "<p style=\"margin:16px 0 0;color:#475569;font-size:13px;\">Need help? Contact "
                        + HtmlUtils.htmlEscape(supportEmail.trim()) + ".</p>"
                : "";

        return """
                <!DOCTYPE html>
                <html lang="en">
                <body style="margin:0;padding:24px;background-color:#f4f6f9;font-family:Arial,Helvetica,sans-serif;color:#1e293b;">
                  <div style="max-width:560px;margin:0 auto;background:#ffffff;border-radius:10px;padding:32px;border:1px solid #e2e8f0;">
                    <h2 style="margin:0 0 8px;color:#0f3a68;">%s</h2>
                    <p style="margin:0 0 20px;color:#64748b;font-size:14px;">Online Banking Account Activation</p>
                    <p style="margin:0 0 14px;font-size:15px;">Hello %s,</p>
                    <p style="margin:0 0 20px;font-size:15px;line-height:1.5;">
                      An administrator has invited you to activate your online banking profile.
                      Click the button below to create your password and activate your account.
                    </p>
                    <p style="margin:24px 0;text-align:center;">
                      <a href="%s" style="display:inline-block;padding:12px 24px;background-color:#0f3a68;color:#ffffff;text-decoration:none;border-radius:6px;font-weight:bold;font-size:15px;">
                        Activate Online Banking
                      </a>
                    </p>
                    <p style="margin:0 0 12px;font-size:13px;color:#475569;">
                      If the button does not work, copy and paste this link into your browser:
                    </p>
                    <p style="margin:0 0 16px;font-size:12px;word-break:break-all;color:#0f3a68;">%s</p>
                    <p style="margin:0 0 16px;font-size:13px;color:#475569;">
                      <strong>Expiry:</strong> This link expires on %s (24 hours from issuance) and can only be used once.
                    </p>
                    <div style="padding:12px 14px;background-color:#fff7ed;border-left:4px solid #ea580c;font-size:13px;color:#7c2d12;">
                      <strong>Security Notice:</strong> Do not share this link with anyone. %s staff will never ask for your password or activation link.
                    </div>
                    %s
                  </div>
                </body>
                </html>
                """.formatted(escapedApp, escapedName, escapedUrl, escapedUrl, escapedExpiry, escapedApp, supportSection);
    }

    private String maskEmail(String email) {
        String trimmed = email.trim();
        int at = trimmed.indexOf('@');
        if (at <= 1) {
            return "***";
        }
        return trimmed.charAt(0) + "***" + trimmed.substring(at);
    }
}
