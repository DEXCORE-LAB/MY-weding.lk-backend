package com.startmywedding.common.email;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Map;
import java.util.Properties;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.spring6.templateresolver.SpringResourceTemplateResolver;
import org.thymeleaf.templatemode.TemplateMode;

import jakarta.mail.Message;
import jakarta.mail.Session;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;

// No Spring Boot context and no SMTP: send() is called directly, so it runs synchronously here
@ExtendWith(OutputCaptureExtension.class)
class SmtpEmailServiceTest {

    private static final String FROM = "no-reply@startmywedding.local";
    private static final String TO = "dewmini@gmail.com";

    private JavaMailSender mailSender;
    private SmtpEmailService emailService;

    @BeforeEach
    void setUp() {
        mailSender = mock(JavaMailSender.class);
        when(mailSender.createMimeMessage()).thenReturn(new MimeMessage(Session.getInstance(new Properties())));
        emailService = new SmtpEmailService(mailSender, bootLikeTemplateEngine(), FROM);
    }

    @Test
    void sendsRenderedHtmlEmail() throws Exception {
        emailService.send(TO, "Test subject", "test-email",
                Map.of("heading", "Welcome Dewmini", "message", "Your planner is ready."));

        MimeMessage message = sentMessage();
        assertThat(message.getSubject()).isEqualTo("Test subject");
        assertThat(message.getRecipients(Message.RecipientType.TO)).containsExactly(new InternetAddress(TO));
        assertThat(message.getFrom()).containsExactly(new InternetAddress(FROM));
        assertThat(message.getContentType()).startsWith("text/html").containsIgnoringCase("charset=UTF-8");

        String html = (String) message.getContent();
        assertThat(html).contains("Welcome Dewmini", "Your planner is ready.");
        // Layout applied: wordmark and footer
        assertThat(html).contains("Start My Wedding", "&copy;");
    }

    @Test
    void nonAsciiTextIsSentAsUtf8() throws Exception {
        emailService.send(TO, "Ready ✓", "test-email", Map.of("heading", "සුභ පැතුම් ✓", "message", "Done ✓"));

        MimeMessage message = sentMessage();
        assertThat(message.getContentType()).containsIgnoringCase("charset=UTF-8");
        assertThat((String) message.getContent()).contains("සුභ පැතුම් ✓", "Done ✓");
        // Raw header is encoded as UTF-8, decoded subject is unchanged
        assertThat(message.getHeader("Subject")[0]).startsWithIgnoringCase("=?UTF-8?");
        assertThat(message.getSubject()).isEqualTo("Ready ✓");
    }

    @Test
    void modelValuesAreHtmlEscaped() throws Exception {
        emailService.send(TO, "Subject", "test-email", Map.of("heading", "<script>x</script>", "message", "hi"));

        String html = (String) sentMessage().getContent();
        assertThat(html).doesNotContain("<script>").contains("&lt;script&gt;");
    }

    @Test
    void sendFailureIsLoggedNotThrown(CapturedOutput output) {
        doThrow(new MailSendException("Could not send to " + TO)).when(mailSender).send(any(MimeMessage.class));

        assertThatCode(() -> emailService.send(TO, "Your code", "test-email",
                Map.of("heading", "Your code", "message", "123456")))
                .doesNotThrowAnyException();

        assertThat(output).contains("WARN", "Email 'test-email' to d***@gmail.com failed: MailSendException");
        // Never the full address, the exception message or model values
        assertThat(output).doesNotContain(TO, "Could not send", "123456");
    }

    @Test
    void invalidTemplateNameIsLoggedNotThrown(CapturedOutput output) {
        assertThatCode(() -> emailService.send(TO, "Subject", "../email/layout", Map.of()))
                .doesNotThrowAnyException();

        assertThat(output).contains("WARN", "to d***@gmail.com failed: IllegalArgumentException");
        verify(mailSender, never()).send(any(MimeMessage.class));
    }

    @Test
    void missingTemplateIsLoggedNotThrown(CapturedOutput output) {
        assertThatCode(() -> emailService.send(TO, "Subject", "does-not-exist", Map.of()))
                .doesNotThrowAnyException();

        assertThat(output).contains("Email 'does-not-exist' to d***@gmail.com failed: TemplateInputException");
        verify(mailSender, never()).send(any(MimeMessage.class));
    }

    @ParameterizedTest
    @CsvSource(value = {
            "dewmini@gmail.com, d***@gmail.com",
            "a@x.lk, a***@x.lk",
            "no-at-sign, ***",
            "@gmail.com, ***",
            "NULL, ***"
    }, nullValues = "NULL")
    void maskEmailHidesTheName(String email, String expected) {
        assertThat(SmtpEmailService.maskEmail(email)).isEqualTo(expected);
    }

    private MimeMessage sentMessage() throws Exception {
        ArgumentCaptor<MimeMessage> captor = ArgumentCaptor.forClass(MimeMessage.class);
        verify(mailSender).send(captor.capture());
        MimeMessage message = captor.getValue();
        // The real sender does this before sending; it writes the Content-Type header
        message.saveChanges();
        return message;
    }

    // Same settings Spring Boot uses for its Thymeleaf engine
    private static SpringTemplateEngine bootLikeTemplateEngine() {
        SpringResourceTemplateResolver resolver = new SpringResourceTemplateResolver();
        // Only used to load classpath: files, never started
        resolver.setApplicationContext(new GenericApplicationContext());
        resolver.setPrefix("classpath:/templates/");
        resolver.setSuffix(".html");
        resolver.setTemplateMode(TemplateMode.HTML);
        resolver.setCharacterEncoding("UTF-8");
        resolver.setCheckExistence(true);

        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.setTemplateResolver(resolver);
        return engine;
    }
}
