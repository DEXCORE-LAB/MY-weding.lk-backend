package com.startmywedding.common.email;

import java.util.Map;

/**
 * Sends HTML emails built from templates in resources/templates/email/.
 * Sending runs in the background: it never throws, failures are only logged.
 */
public interface EmailService {

    /**
     * @param templateName file name without folder or .html, e.g. "test-email"
     * @param model        values the template reads, e.g. "heading" → "Welcome"
     */
    void send(String to, String subject, String templateName, Map<String, Object> model);
}
