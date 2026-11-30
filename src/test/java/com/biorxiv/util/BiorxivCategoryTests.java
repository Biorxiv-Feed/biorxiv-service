package com.biorxiv.util;

import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;

class BiorxivCategoryTests {

    @Test
    void catalogueHasBiorxivSubjectAreasInNormalizedAlphabeticalOrder() {
        assertThat(BiorxivCategory.values()).hasSize(27);
        assertThat(Arrays.stream(BiorxivCategory.values()).map(BiorxivCategory::value))
                .allSatisfy(value -> assertThat(CategoryUtils.normalize(value)).isEqualTo(value))
                .isSorted()
                .doesNotHaveDuplicates();
        assertThat(BiorxivCategory.CELL_BIOLOGY.value()).isEqualTo("cell biology");
        assertThat(BiorxivCategory.CELL_BIOLOGY.label()).isEqualTo("Cell Biology");
    }

    @Test
    void findAcceptsAnySpellingOfAKnownCategory() {
        assertThat(BiorxivCategory.find(" Cell  Biology ")).contains(BiorxivCategory.CELL_BIOLOGY);
        assertThat(BiorxivCategory.find("epidemiology")).contains(BiorxivCategory.EPIDEMIOLOGY);
        assertThat(BiorxivCategory.find("cell biolgy")).isEmpty();
        assertThat(BiorxivCategory.find(" ")).isEmpty();
        assertThat(BiorxivCategory.find(null)).isEmpty();
    }

    @Test
    void subscribableLeavesOutCategoriesMovedToMedrxiv() {
        assertThat(BiorxivCategory.subscribable())
                .hasSize(25)
                .doesNotContain(BiorxivCategory.EPIDEMIOLOGY, BiorxivCategory.CLINICAL_TRIALS)
                .first().isEqualTo(BiorxivCategory.ANIMAL_BEHAVIOR_AND_COGNITION);
    }
}
