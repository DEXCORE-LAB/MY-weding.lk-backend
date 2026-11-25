package com.startmywedding.common.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.util.unit.DataSize;

import com.startmywedding.common.exception.BadRequestException;
import com.startmywedding.common.storage.FileValidator.ValidatedFile;

// Plain unit test, no Spring needed
class FileValidatorTest {

    private final FileValidator validator = TestFiles.validator();

    @Test
    void acceptsJpeg() {
        ValidatedFile result = validator.validate(TestFiles.file("photo.jpg", "image/jpeg", TestFiles.JPEG));

        assertThat(result.type()).isEqualTo(AllowedFileType.JPEG);
        assertThat(result.content()).isEqualTo(TestFiles.JPEG);
    }

    @Test
    void acceptsPng() {
        assertThat(validator.validate(TestFiles.file("logo.png", "image/png", TestFiles.PNG)).type())
                .isEqualTo(AllowedFileType.PNG);
    }

    @Test
    void acceptsWebp() {
        assertThat(validator.validate(TestFiles.file("cake.webp", "image/webp", TestFiles.WEBP)).type())
                .isEqualTo(AllowedFileType.WEBP);
    }

    @Test
    void typeComesFromBytesNotFromNameOrBrowserHeader() {
        // Says PNG, really a JPEG
        ValidatedFile result = validator.validate(TestFiles.file("photo.png", "image/png", TestFiles.JPEG));

        assertThat(result.type()).isEqualTo(AllowedFileType.JPEG);
    }

    @Test
    void rejectsTextFilePretendingToBeJpeg() {
        assertThatThrownBy(() -> validator.validate(TestFiles.file("photo.jpg", "image/jpeg", TestFiles.TEXT)))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("Only JPEG, PNG or WebP images are allowed");
    }

    @Test
    void rejectsGif() {
        assertThatThrownBy(() -> validator.validate(TestFiles.file("funny.gif", "image/gif", TestFiles.GIF)))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void rejectsRiffFileThatIsNotWebp() {
        assertThatThrownBy(() -> validator.validate(TestFiles.file("song.webp", "image/webp", TestFiles.WAV)))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void rejectsEmptyAndMissingFile() {
        assertThatThrownBy(() -> validator.validate(TestFiles.file("empty.jpg", "image/jpeg", new byte[0])))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("File is empty");
        assertThatThrownBy(() -> validator.validate(null))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("File is empty");
    }

    @Test
    void rejectsFileOverTheMaxSize() {
        FileValidator small = new FileValidator(
                TestFiles.properties(DataSize.ofBytes(32), List.of(AllowedFileType.values())));

        assertThatThrownBy(() -> small.validate(TestFiles.file("big.jpg", "image/jpeg", TestFiles.JPEG)))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("File is too large. Maximum size is 32B");
    }

    @Test
    void rejectsTypeThatIsNotInTheAllowedList() {
        FileValidator jpegAndPngOnly = new FileValidator(
                TestFiles.properties(DataSize.ofMegabytes(5), List.of(AllowedFileType.JPEG, AllowedFileType.PNG)));

        assertThatThrownBy(() -> jpegAndPngOnly.validate(TestFiles.file("cake.webp", "image/webp", TestFiles.WEBP)))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("Only JPEG or PNG images are allowed");
    }

    @Test
    void sizesAreShownInReadableUnits() {
        assertThat(FileValidator.readable(DataSize.ofMegabytes(5))).isEqualTo("5MB");
        assertThat(FileValidator.readable(DataSize.ofKilobytes(512))).isEqualTo("512KB");
        assertThat(FileValidator.readable(DataSize.ofBytes(1000))).isEqualTo("1000B");
    }
}
