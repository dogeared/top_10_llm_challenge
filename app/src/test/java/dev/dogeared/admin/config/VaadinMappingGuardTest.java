package dev.dogeared.admin.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The admin security chain matches /admin and /admin/**, so any other Vaadin mapping serves the
 * console outside that chain — i.e. unauthenticated. The boot must fail rather than come up
 * quietly wrong.
 */
class VaadinMappingGuardTest {

    @Test
    void acceptsTheMappingTheSecurityChainCovers() {
        assertThatCode(() -> VaadinMappingGuard.verify("/admin/*")).doesNotThrowAnyException();
    }

    @Test
    void toleratesSurroundingWhitespace() {
        assertThatCode(() -> VaadinMappingGuard.verify("  /admin/*  ")).doesNotThrowAnyException();
    }

    /**
     * "/*" is Vaadin's default — what you get when the property is missing entirely, which is
     * precisely how this reached production.
     */
    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"/*", "/", "/**", "", "   ", "/console/*", "/admin", "/admin/**"})
    void refusesToStartOnAnyOtherMapping(String mapping) {
        assertThatThrownBy(() -> VaadinMappingGuard.verify(mapping))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("WITHOUT AUTHENTICATION")
            .hasMessageContaining("VAADIN_URL_MAPPING");
    }
}
