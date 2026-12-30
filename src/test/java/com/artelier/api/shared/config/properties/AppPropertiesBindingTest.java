package com.artelier.api.shared.config.properties;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.support.PropertiesLoaderUtils;
import org.springframework.mock.env.MockEnvironment;

import java.io.IOException;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;

class AppPropertiesBindingTest {

    @Test
    void mainPropertiesBindTheOwnerEmail() throws IOException {
        // Read from disk: the test application.properties shadows the main one on the classpath.
        Properties file = PropertiesLoaderUtils.loadProperties(
                new FileSystemResource("src/main/resources/application.properties"));
        MockEnvironment environment = new MockEnvironment();
        file.stringPropertyNames()
                .forEach(key -> environment.setProperty(key, file.getProperty(key)));
        // Bind against the canonical relaxed property names under the "app" prefix.
        environment.setProperty("app.owner-email", "owner@example.com");
        environment.setProperty("app.mail.frontend-url", "http://localhost:3000");

        AppProperties properties = Binder.get(environment).bind("app", AppProperties.class).get();

        assertThat(properties.getOwnerEmail()).isEqualTo("owner@example.com");
    }
}