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

// Renders templates/email/password-reset.html like Spring Boot does. No SMTP.
class PasswordResetTemplateTest {

    private static final String LINK = "http://localhost:5173/reset-password?token=abc_-XYZ";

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
    void showsNameLinkAndExpiryInsideTheSharedLayout() {
        String html = render("Nimal Perera", LINK);

        assertThat(html).contains("Nimal Perera", "<span>30</span> minutes");
        // Button and the copy-paste text both carry the real link
        assertThat(html).contains("href=\"" + LINK + "\"", ">" + LINK + "<");
        // The sample link from the template file is replaced everywhere
        assertThat(html).doesNotContain("token=example");
        assertThat(html).contains("Start My Wedding", "&copy;");
        assertThat(html).doesNotContain("th:utext", "Model: fullName");
    }

    @Test
    void escapesTheName() {
        String html = render("<script>alert('x')</script>", LINK);

        assertThat(html).doesNotContain("<script>");
        assertThat(html).contains("&lt;script&gt;alert(&#39;x&#39;)&lt;/script&gt;");
    }

    @Test
    void keepsSinhalaNames() {
        assertThat(render("නිමල්", LINK)).contains("නිමල්");
    }

    private String render(String fullName, String link) {
        Context context = new Context();
        context.setVariables(Map.of("fullName", fullName, "resetLink", link, "expiresInMinutes", 30L));
        return engine.process("email/" + AuthService.RESET_EMAIL_TEMPLATE, context);
    }
}
