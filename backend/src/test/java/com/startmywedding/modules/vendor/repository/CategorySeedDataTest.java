package com.startmywedding.modules.vendor.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import com.startmywedding.common.config.JpaConfig;
import com.startmywedding.modules.vendor.entity.AttributeDataType;
import com.startmywedding.modules.vendor.entity.CategoryAttribute;
import com.startmywedding.modules.vendor.entity.VendorCategory;

// Checks the category seed migration against a throwaway MySQL (skipped if Docker isn't running).
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(JpaConfig.class)
@Testcontainers(disabledWithoutDocker = true)
class CategorySeedDataTest {

    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.4");

    // Code → number of attributes, in display order
    private static final Map<String, Integer> ATTRIBUTE_COUNTS = new LinkedHashMap<>();

    static {
        ATTRIBUTE_COUNTS.put("RECEPTION_HALL", 4);
        ATTRIBUTE_COUNTS.put("PHOTOGRAPHER", 4);
        ATTRIBUTE_COUNTS.put("VIDEOGRAPHER", 3);
        ATTRIBUTE_COUNTS.put("DECORATOR", 4);
        ATTRIBUTE_COUNTS.put("FLORIST", 3);
        ATTRIBUTE_COUNTS.put("CATERER", 2);
        ATTRIBUTE_COUNTS.put("BRIDAL_DRESSING", 4);
        ATTRIBUTE_COUNTS.put("GROOM_WEAR", 3);
        ATTRIBUTE_COUNTS.put("WEDDING_CAKE", 4);
        ATTRIBUTE_COUNTS.put("MUSIC_DJ_BAND", 3);
        ATTRIBUTE_COUNTS.put("DANCING_TROUPE", 3);
        ATTRIBUTE_COUNTS.put("TRANSPORT", 4);
        ATTRIBUTE_COUNTS.put("INVITATION_CARDS", 3);
        ATTRIBUTE_COUNTS.put("PORUWA_CEREMONY", 3);
        ATTRIBUTE_COUNTS.put("JEWELLERY", 3);
        ATTRIBUTE_COUNTS.put("WEDDING_ASTROLOGER", 3);
    }

    @Autowired
    private VendorCategoryRepository categoryRepository;

    @Autowired
    private CategoryAttributeRepository attributeRepository;

    @Test
    void sixteenActiveCategoriesInDisplayOrder() {
        List<VendorCategory> categories = categoryRepository.findByActiveTrueOrderByDisplayOrderAsc();

        assertThat(categories).extracting(VendorCategory::getCode)
                .containsExactlyElementsOf(ATTRIBUTE_COUNTS.keySet());
        assertThat(categories).allSatisfy(c -> {
            assertThat(c.getName()).isNotBlank();
            assertThat(c.getDescription()).isNotBlank();
        });
    }

    @Test
    void everyCategoryHasItsAttributes() {
        ATTRIBUTE_COUNTS.forEach((code, count) -> {
            VendorCategory category = categoryRepository.findByCode(code).orElseThrow();
            assertThat(attributeRepository.findByCategoryIdOrderByDisplayOrderAsc(category.getId()))
                    .as(code)
                    .hasSize(count);
        });
        assertThat(attributeRepository.count()).isEqualTo(53);
    }

    @Test
    void requiredFieldsFollowTheDesignNote() {
        assertThat(keysOf("RECEPTION_HALL", true)).containsExactly("max_guests", "table_count", "chair_count");
        assertThat(keysOf("RECEPTION_HALL", false)).containsExactly("menu_included");
        assertThat(keysOf("PHOTOGRAPHER", true)).containsExactly("coverage_hours");
        assertThat(keysOf("VIDEOGRAPHER", true)).containsExactly("coverage_hours");
        assertThat(keysOf("CATERER", true)).containsExactly("plates_included");
        assertThat(keysOf("WEDDING_ASTROLOGER", true)).isEmpty();
        // Every other category has exactly one required field
        assertThat(attributeRepository.findAll()).filteredOn(CategoryAttribute::isRequired).hasSize(17);
    }

    @Test
    void attributeTypesAndUnitsAreStored() {
        CategoryAttribute weight = attribute("WEDDING_CAKE", "weight");
        assertThat(weight.getDataType()).isEqualTo(AttributeDataType.DECIMAL);
        assertThat(weight.getUnit()).isEqualTo("kg");

        CategoryAttribute menu = attribute("CATERER", "menu_items");
        assertThat(menu.getDataType()).isEqualTo(AttributeDataType.TEXT);
        assertThat(menu.getUnit()).isNull();

        assertThat(attribute("BRIDAL_DRESSING", "going_away_dressing_included").getDataType())
                .isEqualTo(AttributeDataType.BOOLEAN);
        assertThat(attribute("RECEPTION_HALL", "max_guests").getUnit()).isEqualTo("guests");
    }

    private List<String> keysOf(String code, boolean required) {
        Long categoryId = categoryRepository.findByCode(code).orElseThrow().getId();
        return attributeRepository.findByCategoryIdOrderByDisplayOrderAsc(categoryId).stream()
                .filter(a -> a.isRequired() == required)
                .map(CategoryAttribute::getAttrKey)
                .toList();
    }

    private CategoryAttribute attribute(String code, String key) {
        Long categoryId = categoryRepository.findByCode(code).orElseThrow().getId();
        return attributeRepository.findByCategoryIdOrderByDisplayOrderAsc(categoryId).stream()
                .filter(a -> a.getAttrKey().equals(key))
                .findFirst()
                .orElseThrow();
    }
}
