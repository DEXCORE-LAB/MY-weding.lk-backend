package com.startmywedding.modules.admin.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.GenericApplicationContext;
import org.thymeleaf.context.Context;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.spring6.templateresolver.SpringResourceTemplateResolver;
import org.thymeleaf.templatemode.TemplateMode;

import com.startmywedding.modules.vendor.entity.RejectionReason;

// Renders vendor-approved.html and vendor-rejected.html like Spring Boot does. No SMTP.
class VendorReviewTemplateTest {

    private static final String LOGIN = "http://localhost:5173/login";
    private static final String REAPPLY = "http://localhost:5173/register/vendor";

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
    void approvedShowsTheNameAndTheLoginLinkInsideTheSharedLayout() {
        String html = render(VendorReviewEmailListener.APPROVED_TEMPLATE,
                Map.of("fullName", "Nimal Perera", "loginLink", LOGIN));

        assertThat(html).contains("Nimal Perera", "Your business is approved", "href=\"" + LOGIN + "\"", "&copy;");
        assertThat(html).doesNotContain("Model: fullName", "example.com");
    }

    @Test
    void rejectedListsEveryReasonTextAndTheNote() {
        String html = render(VendorReviewEmailListener.REJECTED_TEMPLATE, rejected("Nimal Perera",
                List.of(RejectionReason.DOCUMENT_UNCLEAR.emailText(), RejectionReason.OTHER.emailText()),
                "Please upload the registration certificate."));

        assertThat(html).contains("Nimal Perera", "<li", "The PDF is hard to read. Please send a clear, complete copy.",
                "Another reason, explained in the note below.", "Note from our team:",
                "Please upload the registration certificate.", "href=\"" + REAPPLY + "\"");
        // Only the two reasons given, not the sample text
        assertThat(html.split("<li ", -1)).hasSize(3);
    }

    @Test
    void rejectedWithoutANoteHasNoNoteBox() {
        String html = render(VendorReviewEmailListener.REJECTED_TEMPLATE,
                rejected("Nimal Perera", List.of(RejectionReason.DOCUMENT_INVALID.emailText()), null));

        // th:text escapes the apostrophe
        assertThat(html).contains("The PDF isn&#39;t a valid business document.");
        assertThat(html).doesNotContain("Note from our team", "registration certificate");
    }

    @Test
    void escapesTheNoteAndTheName() {
        String html = render(VendorReviewEmailListener.REJECTED_TEMPLATE, rejected("<script>alert('x')</script>",
                List.of(RejectionReason.OTHER.emailText()), "<a href=\"http://evil.example\">click</a>"));

        assertThat(html).doesNotContain("<a href=\"http://evil.example\">", "<script>");
        assertThat(html).contains("&lt;a href=&quot;http://evil.example&quot;&gt;click&lt;/a&gt;",
                "&lt;script&gt;alert(&#39;x&#39;)&lt;/script&gt;");
    }

    private Map<String, Object> rejected(String fullName, List<String> reasons, String note) {
        Map<String, Object> model = new HashMap<>();
        model.put("fullName", fullName);
        model.put("reasons", reasons);
        model.put("note", note);
        model.put("reapplyLink", REAPPLY);
        return model;
    }

    private String render(String template, Map<String, Object> model) {
        Context context = new Context();
        context.setVariables(model);
        return engine.process("email/" + template, context);
    }
}
