package com.startmywedding.modules.user.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.GenericApplicationContext;
import org.thymeleaf.context.Context;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.spring6.templateresolver.SpringResourceTemplateResolver;
import org.thymeleaf.templatemode.TemplateMode;

// Renders templates/email/password-changed.html like Spring Boot does. No SMTP.
class PasswordChangedTemplateTest {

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
    void showsNameTimeAndWhoToContactInsideTheSharedLayout() {
        String html = render("Nimal Perera", "team@smw.example");

        assertThat(html).contains("Nimal Perera", "3 Dec 2026, 15:30 (Sri Lanka time)", "team@smw.example",
                "Contact us right away");
        assertThat(html).contains("Start My Wedding", "&copy;");
        assertThat(html).doesNotContain("Model: fullName");
    }

    @Test
    void hasNoLinksAtAll() {
        // Nothing to click: a phishing copy of this email can't hide a fake link among real ones
        String html = render("Nimal Perera", "team@smw.example");

        assertThat(html).doesNotContain("<a ", "href=", "token");
    }

    @Test
    void escapesTheName() {
        String html = render("<script>alert('x')</script>", "team@smw.example");

        assertThat(html).doesNotContain("<script>");
        assertThat(html).contains("&lt;script&gt;alert(&#39;x&#39;)&lt;/script&gt;");
    }

    private String render(String fullName, String supportEmail) {
        Context context = new Context();
        context.setVariables(Map.of("fullName", fullName, "changedAt", "3 Dec 2026, 15:30 (Sri Lanka time)",
                "supportEmail", supportEmail));
        return engine.process("email/" + PasswordChangedEmailListener.TEMPLATE, context);
    }
}
