package com.artelier.api.catalog.controller;

import com.artelier.api.auth.service.SessionCacheService;

import com.artelier.api.catalog.service.ProductService;
import com.artelier.api.config.WithSecurity;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.HttpMethod;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.params.provider.Arguments.arguments;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ProductController.class)
@WithSecurity
@DisplayName("ProductController – routing")
class ProductControllerRoutingTest {

    @MockitoBean
    private SessionCacheService sessionCacheService;

    private static final String SOURCE = "com.artelier.api.catalog.controller.ProductControllerRoutingTest#";
    private static final String DETAIL_URI =
            "/products/handmade-ceramic-mug/p/550e8400-e29b-41d4-a716-446655440000";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ProductService productService;

    static Stream<Arguments> authenticatedUnsupportedMethods() {
        List<String> roles = List.of("BUYER", "ADMIN");
        List<String> methods = List.of("POST", "PUT", "DELETE", "PATCH");
        List<String> uris = List.of("/products", DETAIL_URI);
        return roles.stream().flatMap(role -> methods.stream().flatMap(
                method -> uris.stream().map(uri -> arguments(role, method, uri))));
    }

    @ParameterizedTest(name = "{0} {1} {2} -> 405")
    @MethodSource(SOURCE + "authenticatedUnsupportedMethods")
    @DisplayName("405 – authenticated caller using a method the product routes do not support")
    void unsupportedMethod(String role, String method, String uri) throws Exception {
        mockMvc.perform(request(HttpMethod.valueOf(method), uri).with(user("someone").roles(role)))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.success").value(false));

        verifyNoInteractions(productService);
    }

    @ParameterizedTest(name = "anonymous {0} {1} -> 401")
    @CsvSource({
            "POST,   /products",
            "PUT,    /products",
            "DELETE, /products",
            "PATCH,  /products",
            "POST,   /products/handmade-ceramic-mug/p/550e8400-e29b-41d4-a716-446655440000",
            "PUT,    /products/handmade-ceramic-mug/p/550e8400-e29b-41d4-a716-446655440000",
            "DELETE, /products/handmade-ceramic-mug/p/550e8400-e29b-41d4-a716-446655440000",
            "PATCH,  /products/handmade-ceramic-mug/p/550e8400-e29b-41d4-a716-446655440000"
    })
    @DisplayName("401 – anonymous non-GET requests are rejected before routing")
    void anonymousNonGetIsUnauthorized(String method, String uri) throws Exception {
        mockMvc.perform(request(HttpMethod.valueOf(method), uri))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false));

        verifyNoInteractions(productService);
    }

    @ParameterizedTest(name = "GET {0} -> 404")
    @CsvSource({"/products/a/b", "/products/a/b/c"})
    @DisplayName("404 – unknown product path (public GET, no handler) is an error envelope, not a 500")
    void unknownPath(String uri) throws Exception {
        mockMvc.perform(get(uri))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.success").value(false));

        verifyNoInteractions(productService);
    }

    @Test
    @DisplayName("401 – a route that is not in the public list requires authentication (does not reveal whether it exists)")
    void unlistedRouteRequiresAuthentication() throws Exception {
        mockMvc.perform(get("/product"))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(productService);
    }

    @Test
    @DisplayName("404 – an authenticated user hitting an unknown route gets a 404 envelope")
    void authenticatedUnknownRoute() throws Exception {
        mockMvc.perform(get("/product").with(user("someone").roles("BUYER")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.success").value(false));

        verifyNoInteractions(productService);
    }
}