package com.startmywedding.modules.auth.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import com.startmywedding.common.exception.TooManyRequestsException;
import com.startmywedding.common.security.JwtService;
import com.startmywedding.common.security.Role;
import com.startmywedding.common.security.SecurityConfig;
import com.startmywedding.common.security.SecurityErrorHandler;
import com.startmywedding.modules.auth.config.AuthConfig;
import com.startmywedding.modules.auth.dto.response.LoginResponse;
import com.startmywedding.modules.auth.ratelimit.AuthRateLimiter;
import com.startmywedding.modules.auth.service.AuthErrorCodes;
import com.startmywedding.modules.auth.service.AuthService;
import com.startmywedding.modules.auth.service.RefreshTokenCookies;

/**
 * SMW-106: the real AuthRateLimiter in front of a mocked AuthService, with small limits:
 * 3 per IP (one every 20 s) and 2 per email (one every 30 s) a minute on every endpoint.
 * The limiter lives as long as the cached Spring context, so every test uses its own IPs and emails.
 */
@WebMvcTest(AuthController.class)
@Import({ SecurityConfig.class, JwtService.class, SecurityErrorHandler.class, AuthConfig.class,
        RefreshTokenCookies.class, AuthRateLimiter.class })
@TestPropertySource(properties = { "jwt.secret=" + AuthControllerTest.TEST_SECRET,
        "app.auth.email-verification-code-secret=" + AuthControllerTest.TEST_CODE_SECRET,
        "app.rate-limit.enabled=true",
        "app.rate-limit.login.ip=3/1m", "app.rate-limit.login.email=2/1m",
        "app.rate-limit.register-couple.ip=3/1m", "app.rate-limit.register-couple.email=2/1m",
        "app.rate-limit.register-vendor.ip=3/1m", "app.rate-limit.register-vendor.email=2/1m",
        "app.rate-limit.verify-email.ip=3/1m", "app.rate-limit.verify-email.email=2/1m",
        "app.rate-limit.resend-verification.ip=3/1m", "app.rate-limit.resend-verification.email=2/1m",
        "app.rate-limit.forgot-password.ip=3/1m", "app.rate-limit.forgot-password.email=2/1m",
        "app.rate-limit.reset-password.ip=3/1m" })
class AuthRateLimitWebTest {

    private static final AtomicInteger NEXT = new AtomicInteger();

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AuthService authService;

    // One limited endpoint and a valid body for a given email
    record Endpoint(String name, String path, Function<String, String> body) {
        @Override
        public String toString() {
            return name;
        }
    }

    static Stream<Endpoint> allEndpoints() {
        return Stream.concat(emailEndpoints(), Stream.of(new Endpoint("reset-password",
                "/api/v1/auth/reset-password",
                email -> "{\"token\": \"some-reset-token\", \"newPassword\": \"Password1\"}")));
    }

    static Stream<Endpoint> emailEndpoints() {
        return Stream.of(
                new Endpoint("login", "/api/v1/auth/login",
                        email -> "{\"email\": \"" + email + "\", \"password\": \"Password1\"}"),
                new Endpoint("register-couple", "/api/v1/auth/register/couple",
                        email -> "{\"email\": \"" + email + "\", \"password\": \"Password1\", \"brideName\": \"Nimali\","
                                + " \"groomName\": \"Kasun\", \"phone\": \"0771234567\", \"acceptedTerms\": true}"),
                new Endpoint("register-vendor", "/api/v1/auth/register/vendor",
                        email -> "{\"email\": \"" + email + "\", \"password\": \"Password1\","
                                + " \"fullName\": \"Saman Studio\"}"),
                new Endpoint("verify-email", "/api/v1/auth/verify-email",
                        email -> "{\"email\": \"" + email + "\", \"code\": \"123456\"}"),
                new Endpoint("resend-verification", "/api/v1/auth/resend-verification",
                        email -> "{\"email\": \"" + email + "\"}"),
                new Endpoint("forgot-password", "/api/v1/auth/forgot-password",
                        email -> "{\"email\": \"" + email + "\"}"));
    }

    @BeforeEach
    void loginReturnsAResult() {
        // login needs a result to build its response; the other methods are fine with Mockito's defaults
        LoginResponse body = new LoginResponse("access-token", 900,
                new LoginResponse.LoggedInUser(1L, "user@example.com", Role.COUPLE, "Nimali & Kasun"));
        when(authService.login(any())).thenReturn(new AuthService.LoginResult(body, "raw-refresh-token"));
    }

    private static String newIp() {
        int n = NEXT.incrementAndGet();
        return "10." + (n / 65_536 % 256) + "." + (n / 256 % 256) + "." + (n % 256);
    }

    private static String newEmail() {
        return "user" + NEXT.incrementAndGet() + "@example.com";
    }

    private ResultActions send(Endpoint endpoint, String ip, String email) throws Exception {
        return mockMvc.perform(post(endpoint.path()).contentType(MediaType.APPLICATION_JSON)
                .content(endpoint.body().apply(email))
                .with(request -> {
                    request.setRemoteAddr(ip);
                    return request;
                }));
    }

    private int serviceCalls() {
        return mockingDetails(authService).getInvocations().size();
    }

    private static void expectAllowed(ResultActions result) throws Exception {
        int status = result.andReturn().getResponse().getStatus();
        assertThat(status).as("allowed request status").isBetween(200, 299);
    }

    // The exact 429 body: no fieldErrors, nothing else
    private static void expectRateLimited(ResultActions result, String path, int seconds) throws Exception {
        result.andExpect(status().isTooManyRequests())
                .andExpect(header().string(HttpHeaders.RETRY_AFTER, String.valueOf(seconds)))
                .andExpect(jsonPath("$.*", hasSize(6)))
                .andExpect(jsonPath("$.timestamp").isNotEmpty())
                .andExpect(jsonPath("$.status").value(429))
                .andExpect(jsonPath("$.error").value("Too Many Requests"))
                .andExpect(jsonPath("$.message").value("Too many attempts. Please try again in " + seconds
                        + " seconds."))
                .andExpect(jsonPath("$.path").value(path))
                .andExpect(jsonPath("$.code").value(AuthErrorCodes.RATE_LIMIT_EXCEEDED))
                .andExpect(jsonPath("$.fieldErrors").doesNotExist());
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("allEndpoints")
    void fourthRequestFromOneIpGets429AndNeverReachesTheService(Endpoint endpoint) throws Exception {
        String ip = newIp();
        for (int i = 0; i < 3; i++) {
            expectAllowed(send(endpoint, ip, newEmail()));
        }

        expectRateLimited(send(endpoint, ip, newEmail()), endpoint.path(), 20);

        // On login this means no password check ran either
        assertThat(serviceCalls()).isEqualTo(3);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("emailEndpoints")
    void thirdRequestForOneEmailGets429FromAnyIp(Endpoint endpoint) throws Exception {
        String email = newEmail();
        expectAllowed(send(endpoint, newIp(), email));
        expectAllowed(send(endpoint, newIp(), email));

        expectRateLimited(send(endpoint, newIp(), email), endpoint.path(), 30);

        assertThat(serviceCalls()).isEqualTo(2);
    }

    @Test
    void emailLimitIgnoresCase() throws Exception {
        Endpoint forgot = emailEndpoints().filter(e -> e.name().equals("forgot-password")).findFirst().orElseThrow();
        String email = newEmail();

        expectAllowed(send(forgot, newIp(), email));
        expectAllowed(send(forgot, newIp(), email.toUpperCase()));

        expectRateLimited(send(forgot, newIp(), email), forgot.path(), 30);
    }

    @Test
    void sameRefusalForARegisteredAndAnUnknownEmail() throws Exception {
        Endpoint forgot = emailEndpoints().filter(e -> e.name().equals("forgot-password")).findFirst().orElseThrow();
        // The limiter runs before AuthService, so it can't know which one is registered
        String registered = newEmail();
        String unknown = newEmail();

        String[] bodies = new String[2];
        String[] retryAfter = new String[2];
        int i = 0;
        for (String email : new String[] { registered, unknown }) {
            expectAllowed(send(forgot, newIp(), email));
            expectAllowed(send(forgot, newIp(), email));
            MvcResult refused = send(forgot, newIp(), email).andReturn();
            assertThat(refused.getResponse().getStatus()).isEqualTo(429);
            // Everything but the timestamp must match
            bodies[i] = refused.getResponse().getContentAsString().replaceAll("\"timestamp\":\"[^\"]*\"", "");
            retryAfter[i] = refused.getResponse().getHeader(HttpHeaders.RETRY_AFTER);
            i++;
        }

        assertThat(bodies[1]).isEqualTo(bodies[0]);
        assertThat(retryAfter[1]).isEqualTo(retryAfter[0]);
        assertThat(serviceCalls()).isEqualTo(4);
    }

    @Test
    void xForwardedForIsIgnored() throws Exception {
        Endpoint login = allEndpoints().filter(e -> e.name().equals("login")).findFirst().orElseThrow();
        String ip = newIp();

        // A new fake client IP in every request must not give a new bucket
        for (int i = 0; i < 3; i++) {
            String fake = newIp();
            expectAllowed(mockMvc.perform(post(login.path()).contentType(MediaType.APPLICATION_JSON)
                    .content(login.body().apply(newEmail()))
                    .header("X-Forwarded-For", fake)
                    .header("Forwarded", "for=" + fake)
                    .with(request -> {
                        request.setRemoteAddr(ip);
                        return request;
                    })));
        }

        expectRateLimited(mockMvc.perform(post(login.path()).contentType(MediaType.APPLICATION_JSON)
                .content(login.body().apply(newEmail()))
                .header("X-Forwarded-For", newIp())
                .with(request -> {
                    request.setRemoteAddr(ip);
                    return request;
                })), login.path(), 20);
    }

    @Test
    void frontendOnAnotherOriginCanReadRetryAfterOnA429() throws Exception {
        Endpoint resend = emailEndpoints().filter(e -> e.name().equals("resend-verification")).findFirst()
                .orElseThrow();
        String email = newEmail();
        expectAllowed(send(resend, newIp(), email));
        expectAllowed(send(resend, newIp(), email));

        mockMvc.perform(post(resend.path()).contentType(MediaType.APPLICATION_JSON)
                .header(HttpHeaders.ORIGIN, "http://localhost:5173")
                .content(resend.body().apply(email))
                .with(request -> {
                    request.setRemoteAddr(newIp());
                    return request;
                }))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value(AuthErrorCodes.RATE_LIMIT_EXCEEDED))
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "http://localhost:5173"))
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_EXPOSE_HEADERS, containsString("Retry-After")));
    }

    @Test
    void resendUnderTheLimitStillGivesTheCooldownCode() throws Exception {
        Endpoint resend = emailEndpoints().filter(e -> e.name().equals("resend-verification")).findFirst()
                .orElseThrow();
        String email = newEmail();
        doThrow(new TooManyRequestsException("Please wait 42 seconds before requesting a new code.", 42,
                AuthErrorCodes.RESEND_COOLDOWN))
                .when(authService).resendVerification(email);

        send(resend, newIp(), email)
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string(HttpHeaders.RETRY_AFTER, "42"))
                .andExpect(jsonPath("$.message").value("Please wait 42 seconds before requesting a new code."))
                .andExpect(jsonPath("$.code").value(AuthErrorCodes.RESEND_COOLDOWN));
    }

    @Test
    void invalidBodiesDoNotUseTheIpBudget() throws Exception {
        // Accepted in the plan: @Valid answers 400 before the limiter runs
        Endpoint login = allEndpoints().filter(e -> e.name().equals("login")).findFirst().orElseThrow();
        String ip = newIp();
        for (int i = 0; i < 5; i++) {
            mockMvc.perform(post(login.path()).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"email\": \"\", \"password\": \"\"}")
                    .with(request -> {
                        request.setRemoteAddr(ip);
                        return request;
                    }))
                    .andExpect(status().isBadRequest());
        }

        for (int i = 0; i < 3; i++) {
            expectAllowed(send(login, ip, newEmail()));
        }
        expectRateLimited(send(login, ip, newEmail()), login.path(), 20);
    }
}
