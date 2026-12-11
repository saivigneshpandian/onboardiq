package com.onboardiq.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;

import org.junit.jupiter.api.Test;

import com.onboardiq.domain.User;

class TemplateRendererTest {

    private final TemplateRenderer renderer = new TemplateRenderer();
    private final User asha = new User("Asha Rao", "asha@example.com", "Product Manager", LocalDate.of(2026, 12, 10));

    @Test
    void t09_replacesNameAndDay_andLeavesUnknownPlaceholdersUntouched() {
        String out = renderer.render("Hi {{name}}, day {{day}} as {{role}}. {{unknown}} stays.", asha, 3);

        assertThat(out).isEqualTo("Hi Asha Rao, day 3 as Product Manager. {{unknown}} stays.");
    }

    @Test
    void toleratesSpacesAndCaseInsidePlaceholders() {
        assertThat(renderer.render("{{ NAME }} / {{Day}}", asha, 2)).isEqualTo("Asha Rao / 2");
    }

    @Test
    void replacesEveryOccurrence() {
        assertThat(renderer.render("{{name}} {{name}}", asha, 1)).isEqualTo("Asha Rao Asha Rao");
    }

    @Test
    void valuesWithDollarSignsAreInsertedLiterally() {
        User odd = new User("$1 Bob", "bob@example.com", null, LocalDate.of(2026, 12, 10));
        assertThat(renderer.render("Hi {{name}}{{role}}", odd, 1)).isEqualTo("Hi $1 Bob");
    }

    @Test
    void nullTextStaysNull() {
        assertThat(renderer.render(null, asha, 1)).isNull();
    }
}
