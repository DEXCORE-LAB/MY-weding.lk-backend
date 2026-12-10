package com.startmywedding.modules.auth.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.GenericApplicationContext;
import org.thymeleaf.context.Context;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.spring6.templateresolver.SpringResourceTemplateResolver;
import org.thymeleaf.templatemode.TemplateMode;

// Renders templates/email/verify-email.html like Spring Boot does. No SMTP.
class VerifyEmailTemplateTest {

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
    void showsNameCodeAndExpiryInsideTheSharedLayout() {
        String html = render("Nimal Perera", "907135");

        assertThat(html).contains("Nimal Perera", ">907135<", "<span>10</span> minutes");
        // The sample code from the template file is replaced
        assertThat(html).doesNotContain("042913");
        assertThat(html).contains("Start My Wedding", "&copy;");
        assertThat(html).doesNotContain("th:utext", "Model: fullName");
    }

    @Test
    void keepsLeadingZeros() {
        assertThat(render("Nimal Perera", "000123")).contains(">000123<");
    }

    @Test
    void hasNoLinkAtAll() {
        String html = render("Nimal Perera", "907135");

        assertThat(html).doesNotContain("<a ", "href", "token=", "verify-email?");
    }

    @Test
    void escapesTheName() {
        String html = render("<script>alert('x')</script>", "907135");

        assertThat(html).doesNotContain("<script>");
        assertThat(html).contains("&lt;script&gt;alert(&#39;x&#39;)&lt;/script&gt;");
    }

    @Test
    void keepsSinhalaNames() {
        assertThat(render("නිමල්", "907135")).contains("නිමල්");
    }

    private String render(String fullName, String code) {
        Context context = new Context();
        context.setVariables(Map.of("fullName", fullName, "code", code, "expiresInMinutes", 10L));
        return engine.process("email/" + AuthService.VERIFY_EMAIL_TEMPLATE, context);
    }
}
