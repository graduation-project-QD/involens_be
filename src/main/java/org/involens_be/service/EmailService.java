package org.involens_be.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import jakarta.mail.MessagingException;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.web.util.HtmlUtils;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

@Slf4j
@Service
public class EmailService {
    private final JavaMailSender mailSender;
    private final String from;

    /** Uses the configured SMTP transport and verified sender for application email delivery. */
    public EmailService(JavaMailSender mailSender, @Value("${app.mail.from}") String from) {
        this.mailSender = mailSender;
        this.from = from;
    }

    /** Delivers a one-time code with instructions for the requested account operation. */
    public boolean sendOtp(String recipient, String subject, String instruction, String otp) {
        if (from.isBlank()) {
            log.error("Email delivery unavailable: BREVO_FROM_EMAIL is not configured");
            return false;
        }
        try {
            String validity = "Mã có hiệu lực trong 5 phút và chỉ dùng được một lần.";
            String warning = "Nếu bạn không gửi yêu cầu này, hãy bỏ qua email. Vui lòng không chia sẻ mã với bất kỳ ai.";
            String plain = String.join("\n\n", "Xin chào bạn,", instruction, otp, validity, warning);
            String html = new ClassPathResource("templates/email/otp.html").getContentAsString(StandardCharsets.UTF_8)
                    .replace("{{instruction}}", HtmlUtils.htmlEscape(instruction, StandardCharsets.UTF_8.name()))
                    .replace("{{otp}}", HtmlUtils.htmlEscape(otp))
                    .replace("{{validity}}", validity)
                    .replace("{{warning}}", warning);
            var message = mailSender.createMimeMessage();
            var helper = new MimeMessageHelper(message, true, StandardCharsets.UTF_8.name());
            helper.setFrom(from);
            helper.setTo(recipient);
            helper.setSubject(subject);
            helper.setText(plain, html);
            helper.addInline("otp-logo", new ClassPathResource("templates/email/otp-logo.png"), "image/png");
            mailSender.send(message);
            return true;
        } catch (MailException | MessagingException | IOException exception) {
            // MailSendException can contain the full message, including the OTP.
            log.error("Email delivery failed. failureType={}", exception.getClass().getSimpleName());
            return false;
        }
    }
}
