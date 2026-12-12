package com.startmywedding.modules.vendor.mapper;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import com.startmywedding.modules.vendor.entity.District;
import com.startmywedding.modules.vendor.entity.Vendor;
import com.startmywedding.modules.vendor.entity.VendorCategory;
import com.startmywedding.modules.vendor.entity.VendorStatus;

// Plain JUnit, no Spring: short description and verified badge rules.
class VendorMapperTest {

    private static final String ELLIPSIS = "…";

    @Test
    void nullOrBlankDescriptionGivesNull() {
        assertThat(VendorMapper.shortDescription(null)).isNull();
        assertThat(VendorMapper.shortDescription("   \n ")).isNull();
    }

    @Test
    void shortDescriptionIsKeptAsIs() {
        assertThat(VendorMapper.shortDescription("  Elegant hall in Kandy.  ")).isEqualTo("Elegant hall in Kandy.");
    }

    @Test
    void extraWhitespaceAndLineBreaksAreCollapsed() {
        assertThat(VendorMapper.shortDescription("Elegant\n\nhall   in\tKandy")).isEqualTo("Elegant hall in Kandy");
    }

    @Test
    void exactlyTheLimitIsNotShortened() {
        String text = "a".repeat(VendorMapper.SHORT_DESCRIPTION_LENGTH);

        assertThat(VendorMapper.shortDescription(text)).isEqualTo(text);
    }

    @Test
    void longDescriptionIsCutAtAWordBoundary() {
        String text = "word ".repeat(40) + "end";

        String result = VendorMapper.shortDescription(text);

        assertThat(result).endsWith("word" + ELLIPSIS);
        assertThat(result.length()).isLessThanOrEqualTo(VendorMapper.SHORT_DESCRIPTION_LENGTH + 1);
        // 28 full words fit in 140 characters (5 each, the last space is trimmed)
        assertThat(result).isEqualTo(("word ".repeat(28)).strip() + ELLIPSIS);
    }

    @Test
    void halfWordAtTheLimitIsDropped() {
        // 137 characters and a space, then a word that crosses the limit
        String text = "x".repeat(137) + " wonderful hall";

        assertThat(VendorMapper.shortDescription(text)).isEqualTo("x".repeat(137) + ELLIPSIS);
    }

    @Test
    void trailingPunctuationIsRemovedBeforeTheEllipsis() {
        String text = "y".repeat(130) + " hall, garden and pool";

        assertThat(VendorMapper.shortDescription(text)).isEqualTo("y".repeat(130) + " hall" + ELLIPSIS);
    }

    @Test
    void oneVeryLongWordIsCutHard() {
        String text = "z".repeat(200);

        assertThat(VendorMapper.shortDescription(text)).isEqualTo("z".repeat(140) + ELLIPSIS);
    }

    // SMW-98: verified badge

    @Test
    void approvedWithPdfIsVerified() {
        Vendor vendor = vendor(VendorStatus.APPROVED, true);

        assertThat(VendorMapper.isVerified(vendor)).isTrue();
        assertThat(VendorMapper.toSummary(vendor, null).verifiedDocument()).isTrue();
        assertThat(VendorMapper.toDetail(vendor, List.of()).verifiedDocument()).isTrue();
    }

    @Test
    void approvedWithSocialLinkOnlyIsNotVerified() {
        Vendor vendor = vendor(VendorStatus.APPROVED, false);

        assertThat(VendorMapper.isVerified(vendor)).isFalse();
        assertThat(VendorMapper.toSummary(vendor, null).verifiedDocument()).isFalse();
        assertThat(VendorMapper.toDetail(vendor, List.of()).verifiedDocument()).isFalse();
    }

    @ParameterizedTest
    @EnumSource(value = VendorStatus.class, names = "APPROVED", mode = EnumSource.Mode.EXCLUDE)
    void notApprovedIsNeverVerifiedEvenWithPdf(VendorStatus status) {
        Vendor vendor = vendor(status, true);

        assertThat(VendorMapper.isVerified(vendor)).isFalse();
        assertThat(VendorMapper.toSummary(vendor, null).verifiedDocument()).isFalse();
        assertThat(VendorMapper.toDetail(vendor, List.of()).verifiedDocument()).isFalse();
    }

    @Test
    void ratingAndReviewsAreNeverMadeUp() {
        Vendor vendor = vendor(VendorStatus.APPROVED, true);

        assertThat(VendorMapper.toSummary(vendor, null).averageRating()).isNull();
        assertThat(VendorMapper.toSummary(vendor, null).reviewCount()).isZero();
        assertThat(VendorMapper.toDetail(vendor, List.of()).averageRating()).isNull();
        assertThat(VendorMapper.toDetail(vendor, List.of()).reviewCount()).isZero();
    }

    private static Vendor vendor(VendorStatus status, boolean verifiedDocument) {
        VendorCategory category = new VendorCategory();
        category.setId(1L);
        category.setCode("PHOTOGRAPHER");
        category.setName("Photographer");

        Vendor vendor = new Vendor();
        vendor.setId(10L);
        vendor.setBusinessName("Test Studio");
        vendor.setCategory(category);
        vendor.setDistrict(District.COLOMBO);
        vendor.setStatus(status);
        vendor.setVerifiedDocument(verifiedDocument);
        return vendor;
    }
}
