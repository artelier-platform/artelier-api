package com.artelier.api.catalog.util;

import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.Expression;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InOrder;

import java.util.Locale;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.params.provider.Arguments.arguments;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/**
 * Specification of {@link SearchTerms}: user input becomes a safe, lowercase, accent-free
 * {@code %term%} pattern in which the user can never inject LIKE wildcards.
 */
@DisplayName("SearchTerms")
class SearchTermsTest {

    private static final String SOURCE = "com.artelier.api.catalog.util.SearchTermsTest#";

    static Stream<Arguments> normalizationCases() {
        return Stream.of(
                arguments("  artelier  ", "%artelier%"),
                arguments("ARTELIER", "%artelier%"),
                arguments("camión", "%camion%"),
                arguments("DISEÑO ARTESANÁL", "%diseno artesanal%"),
                arguments("Crème Brûlée", "%creme brulee%"),
                arguments("NIÑO", "%nino%"),
                arguments("e\u0301", "%e%"),
                arguments("  Arte Hecho A Mano  ", "%arte hecho a mano%"),
                arguments("Hello, World.!-+", "%hello, world.!-+%"),
                arguments("東京", "%東京%")
        );
    }

    static Stream<Arguments> escapingCases() {
        return Stream.of(
                arguments("50%", "%50\\%%"),
                arguments("product_name", "%product\\_name%"),
                arguments("folder\\name", "%folder\\\\name%"),
                arguments("%%", "%\\%\\%%"),
                arguments("__", "%\\_\\_%"),
                arguments("a%b_c\\d", "%a\\%b\\_c\\\\d%"),
                arguments("\\%\\_", "%\\\\\\%\\\\\\_%"),
                arguments("Canción_50%", "%cancion\\_50\\%%")
        );
    }

    @Nested
    @DisplayName("toLikePattern – empty input")
    class EmptyInput {

        @ParameterizedTest(name = "[{0}] -> null")
        @NullSource
        @ValueSource(strings = {"", " ", "   \t\n  "})
        @DisplayName("null and blank input produce no pattern")
        void noPattern(String raw) {
            assertNull(SearchTerms.toLikePattern(raw));
        }
    }

    @Nested
    @DisplayName("toLikePattern – normalization")
    class Normalization {

        @ParameterizedTest(name = "\"{0}\" -> \"{1}\"")
        @MethodSource(SOURCE + "normalizationCases")
        @DisplayName("trims, lowercases, strips accents and wraps with %")
        void normalizes(String raw, String expected) {
            assertEquals(expected, SearchTerms.toLikePattern(raw));
        }

        @Test
        @DisplayName("lowercasing does not depend on the JVM default locale (Turkish dotless i)")
        void localeIndependent() {
            Locale previous = Locale.getDefault();
            try {
                Locale.setDefault(Locale.forLanguageTag("tr-TR"));
                assertEquals("%title%", SearchTerms.toLikePattern("TITLE"));
                assertEquals("%istanbul%", SearchTerms.toLikePattern("İSTANBUL"));
            } finally {
                Locale.setDefault(previous);
            }
        }
    }

    @Nested
    @DisplayName("toLikePattern – wildcard escaping")
    class Escaping {

        @ParameterizedTest(name = "\"{0}\" -> \"{1}\"")
        @MethodSource(SOURCE + "escapingCases")
        @DisplayName("%, _ and the escape character are matched literally")
        void escapes(String raw, String expected) {
            assertEquals(expected, SearchTerms.toLikePattern(raw));
        }

        @Test
        @DisplayName("the escape character is a single backslash")
        void escapeCharacter() {
            assertEquals('\\', SearchTerms.ESCAPE);
        }

        @Test
        @DisplayName("the user can never add an unescaped wildcard inside the term")
        void noUnescapedWildcardInside() {
            String pattern = SearchTerms.toLikePattern("100%_%");

            String inner = pattern.substring(1, pattern.length() - 1);
            assertEquals("100\\%\\_\\%", inner);
        }
    }

    @Nested
    @DisplayName("normalized(criteriaBuilder, expression)")
    class CriteriaExpression {

        @Test
        @DisplayName("builds unaccent(lower(expression)) and nothing else")
        @SuppressWarnings("unchecked")
        void lowerThenUnaccent() {
            CriteriaBuilder cb = mock(CriteriaBuilder.class);
            Expression<String> original = mock(Expression.class);
            Expression<String> lowered = mock(Expression.class);
            Expression<String> unaccented = mock(Expression.class);

            when(cb.lower(original)).thenReturn(lowered);
            when(cb.function("unaccent", String.class, lowered)).thenReturn(unaccented);

            Expression<String> result = SearchTerms.normalized(cb, original);

            assertSame(unaccented, result);
            InOrder order = inOrder(cb);
            order.verify(cb).lower(original);
            order.verify(cb).function("unaccent", String.class, lowered);
            verifyNoMoreInteractions(cb);
        }
    }
}