package com.startmywedding.modules.vendor.mapper;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

// Plain JUnit, no Spring: only the short description rules.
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
}
