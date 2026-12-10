package com.startmywedding.modules.vendor.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Arrays;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import com.startmywedding.common.config.CorsConfig;
import com.startmywedding.common.exception.GlobalExceptionHandler;
import com.startmywedding.common.security.JwtService;
import com.startmywedding.common.security.SecurityConfig;
import com.startmywedding.common.security.SecurityErrorHandler;
import com.startmywedding.modules.vendor.dto.response.VendorApplicationResponse;
import com.startmywedding.modules.vendor.entity.VendorApplicationStatus;
import com.startmywedding.modules.vendor.service.VendorApplicationSubmitService;

// The multipart size limit lives in Tomcat, so MockMvc can't test it: this starts a real server on a random port.
// Slim context: web, security, the controller and the handlers; no databases (the service is mocked).
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        classes = VendorApplicationUploadLimitTest.UploadLimitTestConfig.class,
        properties = "jwt.secret=" + VendorApplicationApiIntegrationTest.TEST_SECRET)
class VendorApplicationUploadLimitTest {

    private static final String BOUNDARY = "smw-test-boundary";
    private static final int MB = 1024 * 1024;

    @Configuration
    @EnableAutoConfiguration(excludeName = {
            "org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration",
            "org.springframework.boot.jdbc.autoconfigure.DataSourceTransactionManagerAutoConfiguration",
            "org.springframework.boot.hibernate.autoconfigure.HibernateJpaAutoConfiguration",
            "org.springframework.boot.data.jpa.autoconfigure.DataJpaRepositoriesAutoConfiguration",
            "org.springframework.boot.flyway.autoconfigure.FlywayAutoConfiguration",
            "org.springframework.boot.mongodb.autoconfigure.MongoAutoConfiguration",
            "org.springframework.boot.data.mongodb.autoconfigure.DataMongoAutoConfiguration",
            "org.springframework.boot.data.mongodb.autoconfigure.DataMongoRepositoriesAutoConfiguration",
            "org.springframework.boot.mail.autoconfigure.MailSenderAutoConfiguration" })
    @Import({ VendorApplicationController.class, GlobalExceptionHandler.class, SecurityConfig.class,
            JwtService.class, SecurityErrorHandler.class, CorsConfig.class })
    static class UploadLimitTestConfig {
    }

    @LocalServerPort
    private int port;

    @MockitoBean
    private VendorApplicationSubmitService submitService;

    private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    @Test
    void fileOverTenMegabytesGets413FileTooLarge() throws Exception {
        HttpResponse<String> response = post(pdfOfSize(11 * MB));

        assertThat(response.statusCode()).isEqualTo(413);
        assertThat(response.body()).contains("\"code\":\"FILE_TOO_LARGE\"");
        verify(submitService, never()).submit(any(), any(), any());
    }

    @Test
    void fileJustUnderTheLimitStillReachesTheController() throws Exception {
        // Over the old 5MB limit, under the new 10MB one
        when(submitService.submit(any(), any(), any()))
                .thenReturn(new VendorApplicationResponse(1L, VendorApplicationStatus.PENDING));

        HttpResponse<String> response = post(pdfOfSize(9 * MB));

        assertThat(response.statusCode()).isEqualTo(201);
    }

    private HttpResponse<String> post(byte[] pdf) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1/vendor-applications"))
                .timeout(Duration.ofSeconds(60))
                .header("Content-Type", "multipart/form-data; boundary=" + BOUNDARY)
                .header("X-Vendor-Application-Token", "any-token")
                .POST(HttpRequest.BodyPublishers.ofByteArray(multipartBody(pdf)))
                .build();
        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }

    // Hand-built multipart body: a JSON "data" part and a "proof" file part
    private static byte[] multipartBody(byte[] pdf) {
        String json = """
                {"businessName":"Lotus Studio","phone":"+94771234567","category":"PHOTOGRAPHER","district":"COLOMBO"}""";
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        write(body, "--" + BOUNDARY + "\r\n"
                + "Content-Disposition: form-data; name=\"data\"\r\n"
                + "Content-Type: application/json\r\n\r\n" + json + "\r\n");
        write(body, "--" + BOUNDARY + "\r\n"
                + "Content-Disposition: form-data; name=\"proof\"; filename=\"proof.pdf\"\r\n"
                + "Content-Type: application/pdf\r\n\r\n");
        body.writeBytes(pdf);
        write(body, "\r\n--" + BOUNDARY + "--\r\n");
        return body.toByteArray();
    }

    private static void write(ByteArrayOutputStream out, String text) {
        out.writeBytes(text.getBytes(StandardCharsets.UTF_8));
    }

    private static byte[] pdfOfSize(int size) {
        byte[] content = new byte[size];
        Arrays.fill(content, (byte) 'a');
        byte[] start = "%PDF-1.7\n".getBytes(StandardCharsets.US_ASCII);
        System.arraycopy(start, 0, content, 0, start.length);
        return content;
    }
}
