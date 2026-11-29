package com.startmywedding.modules.contact.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.GenericApplicationContext;
import org.thymeleaf.context.Context;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.spring6.templateresolver.SpringResourceTemplateResolver;
import org.thymeleaf.templatemode.TemplateMode;

// Renders templates/email/contact-notification.html with Thymeleaf set up like Spring Boot does. No SMTP.
class ContactNotificationTemplateTest {

    private SpringTemplateEngine engine;

    @BeforeEach
    void setUp() {
        SpringResourceTemplateResolver resolver = new SpringResourceTemplateResolver();
        // Only used to load classpath: files, never started
        resolver.setApplicationContext(new GenericApplicationContext());
        resolver.setPrefix("classpath:/templates/");
        resolver.setSuffix(".html");
        resolver.setTemplateMode(TemplateMode.HTML);
        resolver.setCharacterEncoding("UTF-8");
        resolver.setCheckExistence(true);
        engine = new SpringTemplateEngine();
        engine.setTemplateResolver(resolver);
    }

    @Test
    void showsAllValuesInsideTheSharedLayout() {
        String html = render(model("Nimal Perera", "nimal@example.com", "Question about packages",
                "Hello,\nDo you cover Kandy?"));

        assertThat(html).contains("Nimal Perera", "nimal@example.com", "Question about packages",
                "29 Nov 2026, 12:45 (Sri Lanka time)");
        // The line break is kept and shown by pre-wrap, no <br> added
        assertThat(html).contains("Hello,\nDo you cover Kandy?", "white-space:pre-wrap");
        // Layout applied: wordmark and footer
        assertThat(html).contains("Start My Wedding", "&copy;");
        // Template comments don't end up in the email
        assertThat(html).doesNotContain("th:utext", "Model: name");
    }

    @Test
    void escapesHtmlInEveryVisitorValue() {
        String html = render(model("<b>Nimal</b>", "x@example.com", "<i>Hi</i>",
                "<script>alert('x')</script> & <a href=\"https://evil.example\">click</a>"));

        assertThat(html).doesNotContain("<script>", "<b>Nimal", "<i>Hi", "<a href=\"https://evil.example\"");
        assertThat(html).contains("&lt;script&gt;alert(&#39;x&#39;)&lt;/script&gt; &amp; &lt;a href=&quot;https://evil.example&quot;&gt;click&lt;/a&gt;");
        assertThat(html).contains("&lt;b&gt;Nimal&lt;/b&gt;", "&lt;i&gt;Hi&lt;/i&gt;");
    }

    @Test
    void keepsSinhalaText() {
        String html = render(model("නිමල්", "nimal@example.com", "ප්‍රශ්නයක් ✓", "සුභ පැතුම්, Kandy?"));

        assertThat(html).contains("නිමල්", "ප්‍රශ්නයක් ✓", "සුභ පැතුම්, Kandy?");
    }

    private String render(Map<String, Object> model) {
        Context context = new Context();
        context.setVariables(model);
        return engine.process("email/" + ContactService.TEMPLATE, context);
    }

    private static Map<String, Object> model(String name, String email, String subject, String message) {
        return Map.of("name", name, "email", email, "subject", subject, "message", message,
                "receivedAt", "29 Nov 2026, 12:45 (Sri Lanka time)");
    }
}
