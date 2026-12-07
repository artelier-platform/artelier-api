package com.artelier.api.banner.dto;

import com.artelier.api.banner.dto.request.BannerRequest;
import com.artelier.api.banner.dto.request.ItemBannerRequest;
import com.artelier.api.banner.dto.request.ItemBannerUpdateRequest;
import com.artelier.api.banner.dto.request.PositionRequest;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Validation contract of the banner request DTOs, checked with a plain Bean Validation
 * {@link Validator} (no Spring context, no HTTP).
 *
 * <p>The rules come from the DTO Javadoc, from the V7 migration (column sizes, background CHECK)
 * and from the approved decisions: D2-A (only https URLs for assets; https or root-relative
 * paths for the button). Item rules are exercised against BOTH {@link ItemBannerRequest} and
 * {@link ItemBannerUpdateRequest} so the two can never drift apart.</p>
 *
 * <p>Violations are matched by a fragment of the property path (case-insensitive) so the tests do
 * not care whether a rule is implemented with {@code @Size}, {@code @Pattern} or an
 * {@code @AssertTrue} method.</p>
 */
@DisplayName("Banner request DTOs - validation contract")
class BannerRequestValidationTest {

    private static final String IMAGE_URL = "https://res.cloudinary.com/artelier/image/upload/bg.jpg";
    private static final String MODEL_URL = "https://res.cloudinary.com/artelier/raw/upload/model.glb";

    private static ValidatorFactory factory;
    private static Validator validator;

    @BeforeAll
    static void setUp() {
        factory = Validation.buildDefaultValidatorFactory();
        validator = factory.getValidator();
    }

    @AfterAll
    static void tearDown() {
        factory.close();
    }

    // =========================
    // FIXTURES
    // =========================

    enum Variant { CREATE, UPDATE }

    /** Mutable draft of an item payload that can be built as a creation or an update request. */
    private static final class Draft {
        int sortOrder = 1;
        String title = "Summer";
        boolean showTitle = true;
        String backgroundImageUrl = IMAGE_URL;
        String backgroundImageCloudinaryId = "artelier/banners/bg";
        String model3dUrl = null;
        String model3dPublicId = null;
        String description = "Handmade pieces";
        boolean showDescription = true;
        String buttonLabel = "Shop now";
        String buttonUrl = "https://artelier.com/shop";
        boolean showButton = true;

        Draft with(Consumer<Draft> change) {
            change.accept(this);
            return this;
        }

        Object build(Variant variant) {
            if (variant == Variant.CREATE) {
                return new ItemBannerRequest(
                        sortOrder, title, showTitle,
                        backgroundImageUrl, backgroundImageCloudinaryId,
                        model3dUrl, model3dPublicId,
                        description, showDescription,
                        buttonLabel, buttonUrl, showButton);
            }
            return new ItemBannerUpdateRequest(
                    title, showTitle,
                    backgroundImageUrl, backgroundImageCloudinaryId,
                    model3dUrl, model3dPublicId,
                    description, showDescription,
                    buttonLabel, buttonUrl, showButton);
        }
    }

    private static Draft draft() {
        return new Draft();
    }

    private static ItemBannerRequest validCreateItem() {
        return (ItemBannerRequest) draft().build(Variant.CREATE);
    }

    private static String repeat(int length) {
        return "x".repeat(length);
    }

    /** A https URL of exactly {@code length} characters. */
    private static String httpsUrlOfLength(int length) {
        String prefix = "https://res.cloudinary.com/";
        return prefix + "a".repeat(length - prefix.length());
    }

    private static Set<String> violatedPaths(Object dto) {
        return validator.validate(dto).stream()
                .map(v -> v.getPropertyPath().toString())
                .collect(Collectors.toSet());
    }

    private static void assertValid(Object dto) {
        Set<ConstraintViolation<Object>> violations = validator.validate(dto);
        assertTrue(violations.isEmpty(), () -> "Expected no violations but got: " + violatedPaths(dto));
    }

    private static void assertViolatesOn(Object dto, String fragment) {
        Set<String> paths = violatedPaths(dto);
        assertTrue(
                paths.stream().anyMatch(p -> p.toLowerCase().contains(fragment.toLowerCase())),
                () -> "Expected a violation on '" + fragment + "' but got: " + paths);
    }

    private static Stream<Arguments> cross(Object... values) {
        return Arrays.stream(Variant.values())
                .flatMap(variant -> Arrays.stream(values).map(value -> Arguments.of(variant, value)));
    }

    private static Stream<Arguments> cross2(Object[][] pairs) {
        return Arrays.stream(Variant.values())
                .flatMap(variant -> Arrays.stream(pairs).map(pair -> Arguments.of(variant, pair[0], pair[1])));
    }

    // =========================
    // ITEM - BASELINE
    // =========================

    @ParameterizedTest
    @EnumSource(Variant.class)
    @DisplayName("A fully populated item is valid")
    void baselineIsValid(Variant variant) {
        assertValid(draft().build(variant));
    }

    // =========================
    // ITEM - BACKGROUND SOURCE (V7: chk_banner_item_background)
    // =========================

    @ParameterizedTest
    @EnumSource(Variant.class)
    @DisplayName("An image alone is a valid background")
    void imageAloneIsEnough(Variant variant) {
        assertValid(draft().with(d -> {
            d.model3dUrl = null;
            d.model3dPublicId = null;
        }).build(variant));
    }

    @ParameterizedTest
    @EnumSource(Variant.class)
    @DisplayName("A 3D model alone is a valid background")
    void modelAloneIsEnough(Variant variant) {
        assertValid(draft().with(d -> {
            d.backgroundImageUrl = null;
            d.backgroundImageCloudinaryId = null;
            d.model3dUrl = MODEL_URL;
            d.model3dPublicId = "artelier/banners/model";
        }).build(variant));
    }

    static Stream<Arguments> noBackgroundCombinations() {
        return cross2(new Object[][]{
                {null, null}, {"", ""}, {"   ", "\t"}, {null, ""}, {"   ", null}
        });
    }

    @ParameterizedTest
    @MethodSource("noBackgroundCombinations")
    @DisplayName("Neither image nor model (null or blank) is rejected")
    void rejectsWithoutAnyBackground(Variant variant, String image, String model) {
        Object dto = draft().with(d -> {
            d.backgroundImageUrl = image;
            d.model3dUrl = model;
        }).build(variant);

        assertViolatesOn(dto, "background");
    }

    // =========================
    // ITEM - TITLE / DESCRIPTION / BUTTON CROSS-FIELD RULES
    // =========================

    static Stream<Arguments> blankTexts() {
        return cross(null, "", "   ", "\t\n");
    }

    @ParameterizedTest
    @MethodSource("blankTexts")
    @DisplayName("showTitle=true requires a non-blank title")
    void titleRequiredWhenShown(Variant variant, String blank) {
        assertViolatesOn(draft().with(d -> {
            d.showTitle = true;
            d.title = blank;
        }).build(variant), "title");
    }

    @ParameterizedTest
    @MethodSource("blankTexts")
    @DisplayName("showTitle=false does not require a title")
    void titleOptionalWhenHidden(Variant variant, String blank) {
        assertValid(draft().with(d -> {
            d.showTitle = false;
            d.title = blank;
        }).build(variant));
    }

    @ParameterizedTest
    @MethodSource("blankTexts")
    @DisplayName("showDescription=true requires a non-blank description")
    void descriptionRequiredWhenShown(Variant variant, String blank) {
        assertViolatesOn(draft().with(d -> {
            d.showDescription = true;
            d.description = blank;
        }).build(variant), "description");
    }

    @ParameterizedTest
    @MethodSource("blankTexts")
    @DisplayName("showDescription=false does not require a description")
    void descriptionOptionalWhenHidden(Variant variant, String blank) {
        assertValid(draft().with(d -> {
            d.showDescription = false;
            d.description = blank;
        }).build(variant));
    }

    static Stream<Arguments> incompleteButtons() {
        String label = "Shop now";
        String url = "https://artelier.com/shop";
        return cross2(new Object[][]{
                {null, url}, {"", url}, {"  ", url},
                {label, null}, {label, ""}, {label, "  "},
                {null, null}
        });
    }

    @ParameterizedTest
    @MethodSource("incompleteButtons")
    @DisplayName("showButton=true requires both a label and a URL")
    void buttonRequiresLabelAndUrlWhenShown(Variant variant, String label, String url) {
        assertViolatesOn(draft().with(d -> {
            d.showButton = true;
            d.buttonLabel = label;
            d.buttonUrl = url;
        }).build(variant), "button");
    }

    @ParameterizedTest
    @EnumSource(Variant.class)
    @DisplayName("showButton=false does not require label nor URL")
    void buttonOptionalWhenHidden(Variant variant) {
        assertValid(draft().with(d -> {
            d.showButton = false;
            d.buttonLabel = null;
            d.buttonUrl = null;
        }).build(variant));
    }

    @ParameterizedTest
    @EnumSource(Variant.class)
    @DisplayName("Every violated rule is reported at once (no short-circuit)")
    void reportsAllViolationsTogether(Variant variant) {
        Object dto = draft().with(d -> {
            d.backgroundImageUrl = null;
            d.model3dUrl = null;
            d.showTitle = true;
            d.title = null;
            d.showDescription = true;
            d.description = null;
            d.showButton = true;
            d.buttonLabel = null;
            d.buttonUrl = "javascript:alert(1)";
        }).build(variant);

        assertViolatesOn(dto, "background");
        assertViolatesOn(dto, "title");
        assertViolatesOn(dto, "description");
        assertViolatesOn(dto, "button");
    }

    // =========================
    // ITEM - LENGTH BOUNDARIES (V7 column sizes)
    // =========================

    @ParameterizedTest
    @EnumSource(Variant.class)
    @DisplayName("title: 120 characters pass, 121 fail")
    void titleLength(Variant variant) {
        assertValid(draft().with(d -> d.title = repeat(120)).build(variant));
        assertViolatesOn(draft().with(d -> d.title = repeat(121)).build(variant), "title");
    }

    @ParameterizedTest
    @EnumSource(Variant.class)
    @DisplayName("description: 300 characters pass, 301 fail")
    void descriptionLength(Variant variant) {
        assertValid(draft().with(d -> d.description = repeat(300)).build(variant));
        assertViolatesOn(draft().with(d -> d.description = repeat(301)).build(variant), "description");
    }

    @ParameterizedTest
    @EnumSource(Variant.class)
    @DisplayName("buttonLabel: 40 characters pass, 41 fail")
    void buttonLabelLength(Variant variant) {
        assertValid(draft().with(d -> d.buttonLabel = repeat(40)).build(variant));
        assertViolatesOn(draft().with(d -> d.buttonLabel = repeat(41)).build(variant), "buttonLabel");
    }

    @ParameterizedTest
    @EnumSource(Variant.class)
    @DisplayName("buttonUrl: 500 characters pass, 501 fail")
    void buttonUrlLength(Variant variant) {
        assertValid(draft().with(d -> d.buttonUrl = httpsUrlOfLength(500)).build(variant));
        assertViolatesOn(draft().with(d -> d.buttonUrl = httpsUrlOfLength(501)).build(variant), "buttonUrl");
    }

    @ParameterizedTest
    @EnumSource(Variant.class)
    @DisplayName("backgroundImageUrl: 2048 characters pass, 2049 fail")
    void backgroundImageUrlLength(Variant variant) {
        assertValid(draft().with(d -> d.backgroundImageUrl = httpsUrlOfLength(2048)).build(variant));
        assertViolatesOn(draft().with(d -> d.backgroundImageUrl = httpsUrlOfLength(2049)).build(variant),
                "backgroundImageUrl");
    }

    @ParameterizedTest
    @EnumSource(Variant.class)
    @DisplayName("model3dUrl: 2048 characters pass, 2049 fail")
    void model3dUrlLength(Variant variant) {
        assertValid(draft().with(d -> d.model3dUrl = httpsUrlOfLength(2048)).build(variant));
        assertViolatesOn(draft().with(d -> d.model3dUrl = httpsUrlOfLength(2049)).build(variant), "model3dUrl");
    }

    /** Finding 4: V7 limits both Cloudinary ids to VARCHAR(255) but the DTOs did not. */
    @ParameterizedTest
    @EnumSource(Variant.class)
    @DisplayName("backgroundImageCloudinaryId: 255 characters pass, 256 fail (DB is VARCHAR(255))")
    void backgroundImageCloudinaryIdLength(Variant variant) {
        assertValid(draft().with(d -> d.backgroundImageCloudinaryId = repeat(255)).build(variant));
        assertViolatesOn(draft().with(d -> d.backgroundImageCloudinaryId = repeat(256)).build(variant),
                "backgroundImageCloudinaryId");
    }

    @ParameterizedTest
    @EnumSource(Variant.class)
    @DisplayName("model3dPublicId: 255 characters pass, 256 fail (DB is VARCHAR(255))")
    void model3dPublicIdLength(Variant variant) {
        assertValid(draft().with(d -> {
            d.model3dUrl = MODEL_URL;
            d.model3dPublicId = repeat(255);
        }).build(variant));
        assertViolatesOn(draft().with(d -> {
            d.model3dUrl = MODEL_URL;
            d.model3dPublicId = repeat(256);
        }).build(variant), "model3dPublicId");
    }

    // =========================
    // ITEM - sortOrder (create only)
    // =========================

    @ParameterizedTest
    @ValueSource(ints = {0, -1, Integer.MIN_VALUE})
    @DisplayName("sortOrder below 1 is rejected on create")
    void sortOrderBelowOne(int sortOrder) {
        assertViolatesOn(draft().with(d -> d.sortOrder = sortOrder).build(Variant.CREATE), "sortOrder");
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 1000, Integer.MAX_VALUE})
    @DisplayName("sortOrder of 1 or more is accepted on create")
    void sortOrderOneOrMore(int sortOrder) {
        assertValid(draft().with(d -> d.sortOrder = sortOrder).build(Variant.CREATE));
    }

    // =========================
    // ITEM - URL SAFETY (D2-A)
    // =========================

    private static final String[] UNSAFE_ASSET_URLS = {
            "http://res.cloudinary.com/artelier/image/upload/a.jpg",
            "javascript:alert(1)",
            "JaVaScRiPt:alert(1)",
            "data:image/png;base64,AAAA",
            "//res.cloudinary.com/artelier/a.jpg",
            "/images/a.jpg",
            "ftp://res.cloudinary.com/a.jpg",
            "file:///etc/passwd",
            "https://",
            "https:///a.jpg",
            " https://res.cloudinary.com/a.jpg",
            "https://res.cloudinary.com/a b.jpg",
            "not a url"
    };

    private static final String[] SAFE_ASSET_URLS = {
            "https://res.cloudinary.com/artelier/image/upload/a.jpg",
            "https://res.cloudinary.com/artelier/image/upload/a.jpg?v=2",
            "https://cdn.example.org/path/to/model.glb"
    };

    private static final String[] UNSAFE_BUTTON_URLS = {
            "javascript:alert(1)",
            "JaVaScRiPt:alert(1)",
            " javascript:alert(1)",
            "\tjavascript:alert(1)",
            "vbscript:msgbox(1)",
            "data:text/html,<script>alert(1)</script>",
            "http://artelier.com/shop",
            "//evil.example.com",
            "/\\evil.example.com",
            "https://",
            "ftp://example.com",
            "mailto:someone@example.com",
            "shop",
            "artelier.com/shop"
    };

    private static final String[] SAFE_BUTTON_URLS = {
            "https://artelier.com/shop",
            "https://artelier-web.vercel.app/products?category=1#top",
            "/",
            "/products",
            "/products/123?sort=price"
    };

    static Stream<Arguments> unsafeAssetUrls() {
        return cross((Object[]) UNSAFE_ASSET_URLS);
    }

    static Stream<Arguments> safeAssetUrls() {
        return cross((Object[]) SAFE_ASSET_URLS);
    }

    static Stream<Arguments> unsafeButtonUrls() {
        return Stream.of(true, false).flatMap(showButton ->
                Arrays.stream(Variant.values()).flatMap(variant ->
                        Arrays.stream(UNSAFE_BUTTON_URLS).map(url -> Arguments.of(variant, showButton, url))));
    }

    static Stream<Arguments> safeButtonUrls() {
        return cross((Object[]) SAFE_BUTTON_URLS);
    }

    @ParameterizedTest
    @MethodSource("unsafeAssetUrls")
    @DisplayName("backgroundImageUrl must be an absolute https URL")
    void rejectsUnsafeBackgroundImageUrl(Variant variant, String url) {
        assertViolatesOn(
                draft().with(d -> {
                    d.backgroundImageUrl = url;
                    d.model3dUrl = MODEL_URL;
                }).build(variant),
                "backgroundImageUrl"
        );
    }

    @ParameterizedTest
    @MethodSource("unsafeAssetUrls")
    @DisplayName("model3dUrl must be an absolute https URL")
    void rejectsUnsafeModelUrl(Variant variant, String url) {
        assertViolatesOn(
                draft().with(d -> {
                    d.backgroundImageUrl = IMAGE_URL;
                    d.model3dUrl = url;
                }).build(variant),
                "model3dUrl"
        );
    }

    @ParameterizedTest
    @MethodSource("safeAssetUrls")
    @DisplayName("Absolute https asset URLs are accepted")
    void acceptsHttpsAssetUrls(Variant variant, String url) {
        assertValid(draft().with(d -> {
            d.backgroundImageUrl = url;
            d.model3dUrl = url;
        }).build(variant));
    }

    /**
     * The URL is checked even when showButton=false: a stored {@code javascript:} URL would become
     * live the moment someone flips the flag.
     */
    @ParameterizedTest
    @MethodSource("unsafeButtonUrls")
    @DisplayName("buttonUrl must be https or a root-relative path, whatever showButton says")
    void rejectsUnsafeButtonUrl(Variant variant, boolean showButton, String url) {
        assertViolatesOn(draft().with(d -> {
            d.showButton = showButton;
            d.buttonUrl = url;
        }).build(variant), "buttonUrl");
    }

    @ParameterizedTest
    @MethodSource("safeButtonUrls")
    @DisplayName("https URLs and root-relative paths are accepted as button targets")
    void acceptsSafeButtonUrls(Variant variant, String url) {
        assertValid(draft().with(d -> d.buttonUrl = url).build(variant));
    }

    // =========================
    // BannerRequest
    // =========================

    private static BannerRequest banner(Boolean isActive, List<ItemBannerRequest> items) {
        return new BannerRequest(isActive, items);
    }

    @Test
    @DisplayName("BannerRequest: items are required")
    void bannerItemsRequired() {
        assertViolatesOn(banner(true, null), "items");
    }

    @Test
    @DisplayName("BannerRequest: an empty item list is rejected")
    void bannerEmptyItemsRejected() {
        assertViolatesOn(banner(true, List.of()), "items");
    }

    @Test
    @DisplayName("BannerRequest: 1 and 20 items pass, 21 fail")
    void bannerItemCountBoundaries() {
        assertValid(banner(true, List.of(validCreateItem())));
        assertValid(banner(true, Collections.nCopies(20, validCreateItem())));
        assertViolatesOn(banner(true, Collections.nCopies(21, validCreateItem())), "items");
    }

    @Test
    @DisplayName("BannerRequest: a null element inside items is rejected")
    void bannerNullElementRejected() {
        assertViolatesOn(banner(true, Arrays.asList(validCreateItem(), null)), "items");
    }

    @Test
    @DisplayName("BannerRequest: an invalid item is reported under its index (cascaded validation)")
    void bannerCascadesIntoItems() {
        ItemBannerRequest invalid = (ItemBannerRequest) draft().with(d -> {
            d.backgroundImageUrl = null;
            d.model3dUrl = null;
        }).build(Variant.CREATE);

        assertViolatesOn(banner(true, Arrays.asList(validCreateItem(), invalid)), "items[1]");
    }

    @Test
    @DisplayName("BannerRequest: isActive is optional (null, true and false are valid)")
    void bannerIsActiveOptional() {
        assertValid(banner(null, List.of(validCreateItem())));
        assertValid(banner(true, List.of(validCreateItem())));
        assertValid(banner(false, List.of(validCreateItem())));
    }

    @Test
    @DisplayName("BannerRequest: repeated or non-consecutive sortOrder values are accepted (the service renumbers)")
    void bannerAcceptsRepeatedSortOrders() {
        ItemBannerRequest a = (ItemBannerRequest) draft().with(d -> d.sortOrder = 5).build(Variant.CREATE);
        ItemBannerRequest b = (ItemBannerRequest) draft().with(d -> d.sortOrder = 5).build(Variant.CREATE);

        assertValid(banner(true, List.of(a, b)));
    }

    // =========================
    // PositionRequest
    // =========================

    @Test
    @DisplayName("PositionRequest: newOrder is required")
    void positionRequired() {
        assertViolatesOn(new PositionRequest(null), "newOrder");
    }

    @ParameterizedTest
    @ValueSource(ints = {0, -1, Integer.MIN_VALUE})
    @DisplayName("PositionRequest: newOrder below 1 is rejected")
    void positionBelowOne(int newOrder) {
        assertViolatesOn(new PositionRequest(newOrder), "newOrder");
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 20, Integer.MAX_VALUE})
    @DisplayName("PositionRequest: newOrder of 1 or more is accepted")
    void positionOneOrMore(int newOrder) {
        assertValid(new PositionRequest(newOrder));
    }
}