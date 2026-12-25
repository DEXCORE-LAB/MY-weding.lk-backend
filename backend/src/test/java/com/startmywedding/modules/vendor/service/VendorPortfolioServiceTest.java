package com.startmywedding.modules.vendor.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.Locale;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.mock.web.MockMultipartFile;

import com.startmywedding.common.exception.BadRequestException;
import com.startmywedding.common.exception.ForbiddenException;
import com.startmywedding.common.storage.FileStorageService;
import com.startmywedding.modules.vendor.dto.response.PortfolioPhotoResponse;
import com.startmywedding.modules.vendor.entity.VendorPortfolioPhoto;
import com.startmywedding.modules.vendor.repository.VendorPortfolioPhotoRepository;
import com.startmywedding.modules.vendor.repository.VendorRepository;

import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;

// Upload order and file cleanup with mocks; the real database flow is in VendorPortfolioApiIntegrationTest
class VendorPortfolioServiceTest {

    private static final Long USER = 7L;
    private static final String KEY = "portfolio/abc.jpg";

    private static Locale previousLocale;
    private static ValidatorFactory validatorFactory;

    private final VendorPortfolioWriter writer = mock(VendorPortfolioWriter.class);
    private final PortfolioFileCleaner cleaner = mock(PortfolioFileCleaner.class);
    private final FileStorageService storage = mock(FileStorageService.class);
    private final MockMultipartFile file = new MockMultipartFile("file", "a.jpg", "image/jpeg", new byte[] { 1 });
    private VendorPortfolioService service;

    @BeforeAll
    static void englishMessages() {
        previousLocale = Locale.getDefault();
        Locale.setDefault(Locale.ENGLISH);
        validatorFactory = Validation.buildDefaultValidatorFactory();
    }

    @AfterAll
    static void restoreLocale() {
        validatorFactory.close();
        Locale.setDefault(previousLocale);
    }

    @BeforeEach
    void setUp() {
        service = new VendorPortfolioService(mock(VendorRepository.class), mock(VendorPortfolioPhotoRepository.class),
                writer, cleaner, storage, validatorFactory.getValidator());
        when(storage.upload(file, VendorPortfolioService.FOLDER)).thenReturn(KEY);
        when(storage.getUrl(anyString())).thenAnswer(call -> "http://files/" + call.getArgument(0));
    }

    @Test
    void savedPhotoIsReturnedWithItsUrlAndTheFileStays() {
        when(writer.add(USER, KEY, "Kandy")).thenReturn(photo(5L, "Kandy"));

        PortfolioPhotoResponse response = service.upload(USER, file, "  Kandy ");

        assertThat(response.id()).isEqualTo(5L);
        assertThat(response.url()).isEqualTo("http://files/" + KEY);
        assertThat(response.caption()).isEqualTo("Kandy");
        verify(cleaner, never()).deleteUnsaved(anyString());
    }

    @Test
    void blankCaptionReachesTheWriterAsNull() {
        when(writer.add(USER, KEY, null)).thenReturn(photo(5L, null));

        assertThat(service.upload(USER, file, " \t ").caption()).isNull();
        verify(writer).add(USER, KEY, null);
    }

    @Test
    void failedSaveDeletesTheStoredFileAndRethrowsTheSameError() {
        DataIntegrityViolationException failure = new DataIntegrityViolationException("insert failed");
        when(writer.add(USER, KEY, null)).thenThrow(failure);

        assertThatThrownBy(() -> service.upload(USER, file, null)).isSameAs(failure);
        verify(cleaner).deleteUnsaved(KEY);
    }

    @Test
    void limitReachedUnderTheLockDeletesTheStoredFile() {
        BadRequestException limit = new BadRequestException(PortfolioErrorCodes.LIMIT_MESSAGE,
                PortfolioErrorCodes.PORTFOLIO_LIMIT_REACHED);
        when(writer.add(USER, KEY, null)).thenThrow(limit);

        assertThatThrownBy(() -> service.upload(USER, file, null)).isSameAs(limit);
        verify(cleaner).deleteUnsaved(KEY);
    }

    @Test
    void notApprovedStoresNothing() {
        doThrow(new ForbiddenException(PackageErrorCodes.NOT_APPROVED_MESSAGE, PackageErrorCodes.VENDOR_NOT_APPROVED))
                .when(writer).checkCanAdd(USER);

        assertThatThrownBy(() -> service.upload(USER, file, null)).isInstanceOf(ForbiddenException.class);
        verify(storage, never()).upload(any(), anyString());
        verify(writer, never()).add(any(), anyString(), any());
    }

    @Test
    void limitInTheQuickCheckStoresNothing() {
        doThrow(new BadRequestException(PortfolioErrorCodes.LIMIT_MESSAGE, PortfolioErrorCodes.PORTFOLIO_LIMIT_REACHED))
                .when(writer).checkCanAdd(USER);

        assertThatThrownBy(() -> service.upload(USER, file, null)).isInstanceOf(BadRequestException.class);
        verify(storage, never()).upload(any(), anyString());
    }

    @Test
    void tooLongCaptionStoresNothing() {
        assertThatThrownBy(() -> service.upload(USER, file, "x".repeat(101)))
                .isInstanceOf(ConstraintViolationException.class)
                .satisfies(ex -> assertThat(((ConstraintViolationException) ex).getConstraintViolations())
                        .singleElement()
                        .satisfies(v -> assertThat(v.getPropertyPath().toString()).isEqualTo("caption")));
        verify(storage, never()).upload(any(), anyString());
    }

    @Test
    void urlProblemAfterTheSaveDoesNotDeleteTheFile() {
        when(writer.add(USER, KEY, null)).thenReturn(photo(5L, null));
        when(storage.getUrl(KEY)).thenThrow(new IllegalStateException("no url"));

        assertThatThrownBy(() -> service.upload(USER, file, null)).isInstanceOf(IllegalStateException.class);
        verify(cleaner, never()).deleteUnsaved(anyString());
    }

    private static VendorPortfolioPhoto photo(Long id, String caption) {
        VendorPortfolioPhoto photo = new VendorPortfolioPhoto();
        photo.setId(id);
        photo.setVendorId(3L);
        photo.setStorageKey(KEY);
        photo.setCaption(caption);
        photo.setCreatedAt(Instant.parse("2026-12-25T10:00:00Z"));
        return photo;
    }
}
