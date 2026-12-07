package org.involens_be.service;

import org.junit.jupiter.api.Test;
import org.springframework.mail.MailSendException;
import jakarta.mail.Multipart;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.springframework.mail.javamail.JavaMailSender;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class EmailServiceTest {
    /** Sends to the requested recipient using the configured verified sender. */
    @Test
    void sendsThroughConfiguredTransport() throws Exception {
        JavaMailSender sender = mock(JavaMailSender.class);
        MimeMessage message = new MimeMessage((Session) null);
        when(sender.createMimeMessage()).thenReturn(message);
        EmailService service = new EmailService(sender, "sender@example.com");
        assertTrue(service.sendOtp("user@example.com", "Subject", "Nhập mã", "012345"));
        verify(sender).send(message);
        message.saveChanges();
        assertEquals("sender@example.com", message.getFrom()[0].toString());
        assertEquals("user@example.com", message.getAllRecipients()[0].toString());
        Multipart mixed = (Multipart) message.getContent();
        Multipart related = (Multipart) mixed.getBodyPart(0).getContent();
        Multipart alternatives = (Multipart) related.getBodyPart(0).getContent();
        assertTrue(alternatives.getBodyPart(0).isMimeType("text/plain"));
        assertTrue(alternatives.getBodyPart(1).isMimeType("text/html"));
        assertTrue(alternatives.getBodyPart(1).getContent().toString().contains("cid:otp-logo"));
        var logo = related.getBodyPart(1);
        assertTrue(logo.isMimeType("image/png"));
        assertEquals("inline", logo.getDisposition());
        assertEquals("<otp-logo>", logo.getHeader("Content-ID")[0]);
        try (var input = logo.getInputStream()) {
            var icon = javax.imageio.ImageIO.read(input);
            assertEquals(30, icon.getWidth());
            assertEquals(30, icon.getHeight());
        }
        for (int index = 0; index < 2; index++) {
            String body = alternatives.getBodyPart(index).getContent().toString();
            assertTrue(body.contains("012345"));
            assertTrue(body.contains("Nhập mã"));
            assertTrue(body.contains("5 phút"));
            assertFalse(body.contains("{{"));
        }
    }

    /** Reports a transport failure without throwing a mail exception containing sensitive content. */
    @Test
    void reportsDeliveryFailure() {
        JavaMailSender sender = mock(JavaMailSender.class);
        when(sender.createMimeMessage()).thenReturn(new MimeMessage((Session) null));
        doThrow(new MailSendException("Sensitive message content")).when(sender).send(any(MimeMessage.class));
        assertFalse(new EmailService(sender, "sender@example.com").sendOtp("user@example.com", "Subject", "Body", "012345"));
    }

    /** An unset sender disables delivery until the verified Brevo address is configured. */
    @Test
    void rejectsMissingSender() {
        JavaMailSender sender = mock(JavaMailSender.class);
        assertFalse(new EmailService(sender, "").sendOtp("user@example.com", "Subject", "Body", "012345"));
        verifyNoInteractions(sender);
    }
}
