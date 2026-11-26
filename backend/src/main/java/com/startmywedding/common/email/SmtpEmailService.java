package com.startmywedding.common.email;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.thymeleaf.ITemplateEngine;
import org.thymeleaf.context.Context;

import jakarta.mail.internet.MimeMessage;

/**
 * Renders a Thymeleaf template and sends it over SMTP (Mailpit in dev).
 */
@Service
public class SmtpEmailService implements EmailService {

    private static final Logger log = LoggerFactory.getLogger(SmtpEmailService.class);

    private static final String TEMPLATE_FOLDER = "email/";
    // Only plain names, so "../something" can't reach other templates
    private static final Pattern TEMPLATE_NAME = Pattern.compile("[a-z0-9-]+");

    private final JavaMailSender mailSender;
    private final ITemplateEngine templateEngine;
    private final String from;

    public SmtpEmailService(JavaMailSender mailSender, ITemplateEngine templateEngine,
            @Value("${app.mail.from}") String from) {
        this.mailSender = mailSender;
        this.templateEngine = templateEngine;
        this.from = from;
    }

    @Async(EmailConfig.EMAIL_EXECUTOR)
    @Override
    public void send(String to, String subject, String templateName, Map<String, Object> model) {
        try {
            if (templateName == null || !TEMPLATE_NAME.matcher(templateName).matches()) {
                throw new IllegalArgumentException("Invalid email template name");
            }

            Context context = new Context();
            if (model != null) {
                context.setVariables(model);
            }
            String html = templateEngine.process(TEMPLATE_FOLDER + templateName, context);

            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, StandardCharsets.UTF_8.name());
            helper.setFrom(from);
            helper.setTo(to);
            helper.setSubject(subject);
            helper.setText(html, true);

            mailSender.send(message);
            log.debug("Email '{}' sent to {}", templateName, maskEmail(to));
        } catch (Exception ex) {
            // Type only: messages can contain the address, and the model can contain codes
            log.warn("Email '{}' to {} failed: {}", templateName, maskEmail(to), ex.getClass().getSimpleName());
        }
    }

    // "dewmini@gmail.com" → "d***@gmail.com"
    static String maskEmail(String email) {
        if (email == null) {
            return "***";
        }
        int at = email.lastIndexOf('@');
        if (at < 1) {
            return "***";
        }
        return email.charAt(0) + "***" + email.substring(at);
    }
}
