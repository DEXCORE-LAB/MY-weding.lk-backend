package com.startmywedding.modules.gallery.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;

import com.startmywedding.common.security.JwtService;
import com.startmywedding.common.security.Role;
import com.startmywedding.common.security.SecurityConfig;
import com.startmywedding.common.security.SecurityErrorHandler;
import com.startmywedding.modules.gallery.dto.request.GalleryPostRequest;
import com.startmywedding.modules.gallery.dto.response.GalleryPhotoResponse;
import com.startmywedding.modules.gallery.entity.WeddingStyle;
import com.startmywedding.modules.gallery.service.CoupleGalleryService;
import com.startmywedding.modules.gallery.service.GalleryPhotoService;

// Real security rules, mocked services, no database
@WebMvcTest(CoupleGalleryController.class)
@Import({ SecurityConfig.class, JwtService.class, SecurityErrorHandler.class })
@TestPropertySource(properties = "jwt.secret=" + CoupleGalleryControllerTest.TEST_SECRET)
class CoupleGalleryControllerTest {

    // Test only, not a real secret
    static final String TEST_SECRET = "dGVzdC1vbmx5LXNlY3JldC1rZXktdGVzdC1vbmx5LXNlY3JldC1rZXk=";
    private static final String POST = "/api/v1/couple/gallery/post";
    private static final String PHOTOS = "/api/v1/couple/gallery/photos";
    private static final long COUPLE_ID = 7L;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @MockitoBean
    private CoupleGalleryService galleryService;

    @MockitoBean
    private GalleryPhotoService photoService;

    private static List<AbstractMockHttpServletRequestBuilder<?>> everyEndpoint() {
        return List.of(get(POST), delete(POST), delete(PHOTOS + "/1"),
                put(POST).contentType(MediaType.APPLICATION_JSON).content(body("GARDEN", "Our day", "[1]")),
                multipart(PHOTOS).file(photo()));
    }

    @Test
    void anonymousGets401Everywhere() throws Exception {
        for (AbstractMockHttpServletRequestBuilder<?> request : everyEndpoint()) {
            mockMvc.perform(request).andExpect(status().isUnauthorized());
        }
        verifyNoInteractions(galleryService, photoService);
    }

    @ParameterizedTest
    @EnumSource(value = Role.class, names = { "VENDOR", "ADMIN" })
    void otherRolesGet403Everywhere(Role role) throws Exception {
        for (AbstractMockHttpServletRequestBuilder<?> request : everyEndpoint()) {
            mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION, bearer(role))).andExpect(status().isForbidden());
        }
        verifyNoInteractions(galleryService, photoService);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "null       | \"Our day\" | [1]                      | style",
            "\"CASTLE\" | \"Our day\" | [1]                      | style",
            "\"GARDEN\" | null        | [1]                      | story",
            "\"GARDEN\" | \"   \"     | [1]                      | story",
            "\"GARDEN\" | \"Our day\" | null                     | photoIds",
            "\"GARDEN\" | \"Our day\" | []                       | photoIds",
            "\"GARDEN\" | \"Our day\" | [1,2,3,4,5,6,7,8,9,10,11] | photoIds" })
    void badFieldsAreFieldErrorsWithoutACode(String style, String story, String photoIds, String field)
            throws Exception {
        String json = "{\"style\":" + style + ",\"story\":" + story + ",\"photoIds\":" + photoIds + "}";
        mockMvc.perform(put(POST).header(HttpHeaders.AUTHORIZATION, bearer(Role.COUPLE))
                        .contentType(MediaType.APPLICATION_JSON).content(json))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[*].field", hasItem(field)))
                .andExpect(jsonPath("$.code").doesNotExist());
        verifyNoInteractions(galleryService);
    }

    @Test
    void storyCanHave2000CharactersButNotMore() throws Exception {
        save(body("GARDEN", "a".repeat(2000), "[1]")).andExpect(status().isOk());
        save(body("GARDEN", "a".repeat(2001), "[1]"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("story"));
    }

    @Test
    void tenPhotosAreAllowed() throws Exception {
        String ids = IntStream.rangeClosed(1, 10).mapToObj(String::valueOf).collect(Collectors.joining(",", "[", "]"));
        save(body("GARDEN", "Our day", ids)).andExpect(status().isOk());
        verify(galleryService).save(eq(COUPLE_ID), any());
    }

    @Test
    void everyStyleIsAccepted() {
        assertThat(GalleryPostRequest.STYLES.split("\\|"))
                .containsExactlyInAnyOrder(Arrays.stream(WeddingStyle.values()).map(Enum::name).toArray(String[]::new));
    }

    @Test
    void uploadAnswers201WithIdAndUrl() throws Exception {
        when(photoService.upload(eq(COUPLE_ID), any())).thenReturn(new GalleryPhotoResponse(3L, "http://x/3.jpg"));
        mockMvc.perform(multipart(PHOTOS).file(photo()).header(HttpHeaders.AUTHORIZATION, bearer(Role.COUPLE)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(3))
                .andExpect(jsonPath("$.url").value("http://x/3.jpg"));
    }

    @Test
    void deletesAnswer204() throws Exception {
        mockMvc.perform(delete(POST).header(HttpHeaders.AUTHORIZATION, bearer(Role.COUPLE)))
                .andExpect(status().isNoContent());
        mockMvc.perform(delete(PHOTOS + "/3").header(HttpHeaders.AUTHORIZATION, bearer(Role.COUPLE)))
                .andExpect(status().isNoContent());
        verify(galleryService).delete(COUPLE_ID);
        verify(photoService).delete(COUPLE_ID, 3L);
    }

    private ResultActions save(String json) throws Exception {
        return mockMvc.perform(put(POST).header(HttpHeaders.AUTHORIZATION, bearer(Role.COUPLE))
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private static String body(String style, String story, String photoIds) {
        return "{\"style\":\"" + style + "\",\"story\":\"" + story + "\",\"photoIds\":" + photoIds + "}";
    }

    private static MockMultipartFile photo() {
        return new MockMultipartFile("file", "a.jpg", "image/jpeg", new byte[] { 1 });
    }

    private String bearer(Role role) {
        return "Bearer " + jwtService.generateAccessToken(COUPLE_ID, "user@example.com", role);
    }
}
