
package com.artelier.api.integration.wompi.config;

import com.artelier.api.shared.config.properties.WompiProperties;
import feign.RequestTemplate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class WompiAuthRequestInterceptorTest {

    private WompiAuthRequestInterceptor interceptor;

    @BeforeEach
    void setUp() {
        WompiProperties wompi = new WompiProperties();
        wompi.setPrivateKey("prv_test_123456");

        interceptor = new WompiAuthRequestInterceptor(wompi);
    }

    @Test
    void apply_ShouldAddAuthorizationHeaderWithBearerToken() {
        // Arrange
        RequestTemplate template = new RequestTemplate();

        // Act
        interceptor.apply(template);

        // Assert
        assertThat(template.headers())
                .containsKey("Authorization");

        assertThat(template.headers().get("Authorization"))
                .containsExactly("Bearer prv_test_123456");
    }
}
