package ca.docgix.core.setup;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class ReferencePrefixTest {

    @ParameterizedTest
    @CsvSource({
            "Mairie de Novikopé, NVK",
            "Clinique Espérance, ESP",
            "Université du Lac 2, LAC",
            "ÉAU, EAU",
            "B2, ORG",
            "株式会社, ORG"
    })
    void usesTheLastMeaningfulWord(String name, String prefix) {
        assertThat(ReferencePrefix.from(name)).isEqualTo(prefix);
    }
}
