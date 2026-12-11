package com.startmywedding.modules.vendor.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.mock.web.MockMultipartFile;

import com.startmywedding.common.exception.DuplicateResourceException;
import com.startmywedding.common.exception.FileTooLargeException;
import com.startmywedding.common.exception.UnauthorizedException;
import com.startmywedding.modules.vendor.dto.request.VendorApplicationRequest;
import com.startmywedding.modules.vendor.dto.response.VendorApplicationResponse;
import com.startmywedding.modules.vendor.entity.VendorApplicationStatus;
import com.startmywedding.modules.vendor.service.port.ApplicationProofStorage;
import com.startmywedding.modules.vendor.service.port.VendorApplicantGateway;

import jakarta.validation.ConstraintViolationException;

// The orchestrator with everything mocked: order of steps and file cleanup.
class VendorApplicationSubmitServiceTest {

    private static final String TOKEN = "raw-token";
    private static final Long USER_ID = 7L;
    private static final String KEY = "private/documents/abc.pdf";

    private final VendorApplicantGateway gateway = mock(VendorApplicantGateway.class);
    private final VendorApplicationValidator validator = mock(VendorApplicationValidator.class);
    private final ApplicationProofStorage storage = mock(ApplicationProofStorage.class);
    private final VendorApplicationWriter writer = mock(VendorApplicationWriter.class);
    private final VendorApplicationSubmitService service =
            new VendorApplicationSubmitService(gateway, validator, storage, writer);

    private final VendorApplicationRequest request = new VendorApplicationRequest("Lotus Studio", "+94771234567",
            "PHOTOGRAPHER", "COLOMBO", null, "https://facebook.com/lotus");
    private final MockMultipartFile pdf =
            new MockMultipartFile("proof", "proof.pdf", "application/pdf", PdfSignatureTest.PDF_BYTES);
    private final VendorApplicationResponse created = new VendorApplicationResponse(12L, VendorApplicationStatus.PENDING);

    @BeforeEach
    void setUp() {
        when(gateway.requireApplicant(TOKEN)).thenReturn(USER_ID);
        when(validator.validate(any(), any())).thenAnswer(inv -> new ApplicationSubmission(inv.getArgument(0),
                inv.getArgument(1)));
        when(storage.storePrivate(pdf)).thenReturn(KEY);
        when(writer.write(eq(TOKEN), any(), any())).thenReturn(created);
    }

    @Test
    void withPdfRunsAllStepsInOrder() {
        assertThat(service.submit(TOKEN, request, pdf)).isEqualTo(created);

        InOrder order = inOrder(gateway, validator, storage, writer);
        order.verify(gateway).requireApplicant(TOKEN);
        order.verify(validator).checkCanApply(USER_ID);
        order.verify(validator).validate(request, pdf);
        order.verify(storage).storePrivate(pdf);
        order.verify(writer).write(eq(TOKEN), any(ApplicationSubmission.class), eq(KEY));
        verify(storage, never()).delete(anyString());
    }

    @Test
    void linkOnlyUploadsNothing() {
        assertThat(service.submit(TOKEN, request, null)).isEqualTo(created);

        verify(storage, never()).storePrivate(any());
        verify(writer).write(eq(TOKEN), any(ApplicationSubmission.class), isNull());
    }

    @Test
    void emptyPartWithoutFileNameUploadsNothing() {
        MockMultipartFile nothingChosen = new MockMultipartFile("proof", "", "application/octet-stream", new byte[0]);

        service.submit(TOKEN, request, nothingChosen);

        verify(storage, never()).storePrivate(any());
        verify(writer).write(eq(TOKEN), any(ApplicationSubmission.class), isNull());
    }

    @Test
    void missingTokenGives401WithCodeWithoutCallingTheGateway() {
        for (String token : new String[] { null, "", "   " }) {
            assertThatThrownBy(() -> service.submit(token, request, pdf))
                    .isInstanceOfSatisfying(UnauthorizedException.class, ex -> {
                        assertThat(ex.getCode()).isEqualTo(VendorApplicationErrorCodes.APPLICATION_TOKEN_INVALID);
                        assertThat(ex.getMessage()).isEqualTo(VendorApplicationErrorCodes.INVALID_TOKEN_MESSAGE);
                    });
        }
        verifyNoInteractions(gateway, validator, storage, writer);
    }

    @Test
    void badTokenStopsBeforeAnything() {
        when(gateway.requireApplicant(TOKEN)).thenThrow(new UnauthorizedException("Invalid or expired application token"));

        assertThatThrownBy(() -> service.submit(TOKEN, request, pdf)).isInstanceOf(UnauthorizedException.class);
        verifyNoInteractions(validator, storage, writer);
    }

    @Test
    void notAllowedStopsBeforeValidationAndUpload() {
        doThrow(new DuplicateResourceException("x", VendorApplicationErrorCodes.VENDOR_APPLICATION_NOT_ALLOWED))
                .when(validator).checkCanApply(USER_ID);

        assertThatThrownBy(() -> service.submit(TOKEN, request, pdf)).isInstanceOf(DuplicateResourceException.class);
        verify(validator, never()).validate(any(), any());
        verifyNoInteractions(storage, writer);
    }

    @Test
    void validationErrorStopsBeforeUpload() {
        when(validator.validate(any(), any())).thenThrow(new ConstraintViolationException(Set.of()));

        assertThatThrownBy(() -> service.submit(TOKEN, request, pdf))
                .isInstanceOf(ConstraintViolationException.class);
        verifyNoInteractions(storage, writer);
    }

    @Test
    void tooLargeFileStopsBeforeUploadAndTokenUse() {
        FileTooLargeException tooLarge = new FileTooLargeException("Proof PDF is over 10MB");
        when(validator.validate(any(), any())).thenThrow(tooLarge);

        assertThatThrownBy(() -> service.submit(TOKEN, request, pdf)).isSameAs(tooLarge);
        // The writer is where submitApplication runs, so the token stays open
        verifyNoInteractions(storage, writer);
        verify(gateway, never()).submitApplication(anyString());
    }

    @Test
    void failedUploadWritesNothing() {
        RuntimeException uploadError = new IllegalStateException("S3 down");
        when(storage.storePrivate(pdf)).thenThrow(uploadError);

        assertThatThrownBy(() -> service.submit(TOKEN, request, pdf)).isSameAs(uploadError);
        verifyNoInteractions(writer);
        verify(storage, never()).delete(anyString());
    }

    @Test
    void failedWriteDeletesTheFileAndRethrowsTheOriginal() {
        RuntimeException writeError = new DuplicateResourceException("x",
                VendorApplicationErrorCodes.VENDOR_APPLICATION_NOT_ALLOWED);
        when(writer.write(eq(TOKEN), any(), eq(KEY))).thenThrow(writeError);

        assertThatThrownBy(() -> service.submit(TOKEN, request, pdf)).isSameAs(writeError);
        verify(storage).delete(KEY);
    }

    @Test
    void usedTokenInsideTheWriterAlsoDeletesTheFile() {
        // submitApplication runs inside the writer, so its 401 comes from there
        RuntimeException tokenError = new UnauthorizedException("Invalid or expired application token");
        when(writer.write(eq(TOKEN), any(), eq(KEY))).thenThrow(tokenError);

        assertThatThrownBy(() -> service.submit(TOKEN, request, pdf)).isSameAs(tokenError);
        verify(storage).delete(KEY);
    }

    @Test
    void failedDeleteIsOnlyLoggedAndTheOriginalIsRethrown() {
        RuntimeException writeError = new IllegalStateException("database down");
        when(writer.write(eq(TOKEN), any(), eq(KEY))).thenThrow(writeError);
        doThrow(new IllegalStateException("S3 down")).when(storage).delete(KEY);

        assertThatThrownBy(() -> service.submit(TOKEN, request, pdf)).isSameAs(writeError);
        verify(storage).delete(KEY);
    }

    @Test
    void failedWriteWithoutPdfDeletesNothing() {
        RuntimeException writeError = new IllegalStateException("database down");
        when(writer.write(eq(TOKEN), any(), isNull())).thenThrow(writeError);

        assertThatThrownBy(() -> service.submit(TOKEN, request, null)).isSameAs(writeError);
        verify(storage, never()).delete(anyString());
    }
}
