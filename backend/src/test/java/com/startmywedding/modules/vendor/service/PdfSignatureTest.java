package com.startmywedding.modules.vendor.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

class PdfSignatureTest {

    static final byte[] PDF_BYTES = "%PDF-1.7\n%âãÏÓ\n1 0 obj\n<<>>\nendobj\n".getBytes(StandardCharsets.ISO_8859_1);
    static final byte[] PNG_BYTES = { (byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n', 0, 0, 0, 13 };

    @Test
    void realPdfIsAccepted() {
        assertThat(PdfSignature.isPdf(file("proof.pdf", "application/pdf", PDF_BYTES))).isTrue();
    }

    @Test
    void realPdfWithWrongNameAndTypeIsStillAccepted() {
        assertThat(PdfSignature.isPdf(file("scan.png", "image/png", PDF_BYTES))).isTrue();
    }

    @Test
    void pngRenamedToPdfIsRejected() {
        assertThat(PdfSignature.isPdf(file("proof.pdf", "image/png", PNG_BYTES))).isFalse();
    }

    @Test
    void pngSentAsApplicationPdfIsRejected() {
        assertThat(PdfSignature.isPdf(file("proof.pdf", "application/pdf", PNG_BYTES))).isFalse();
    }

    @Test
    void fileShorterThanTheSignatureIsRejected() {
        assertThat(PdfSignature.isPdf(file("proof.pdf", "application/pdf", "%PDF".getBytes(StandardCharsets.US_ASCII))))
                .isFalse();
    }

    @Test
    void emptyFileIsRejected() {
        assertThat(PdfSignature.isPdf(file("proof.pdf", "application/pdf", new byte[0]))).isFalse();
    }

    @Test
    void noFileIsRejected() {
        assertThat(PdfSignature.isPdf(null)).isFalse();
    }

    private static MockMultipartFile file(String name, String contentType, byte[] content) {
        return new MockMultipartFile("proof", name, contentType, content);
    }
}
