package com.artelier.api.shared.config;

import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.context.annotation.Configuration;

/**
 * Enables type-safe configuration binding for all classes annotated with
 * {@link org.springframework.boot.context.properties.ConfigurationProperties}
 * located under the {@code com.artelier.api.shared.config.properties} package.
 *
 * <p>Centralizing the scan here means individual properties classes do not need
 * {@code @Component} or {@code @EnableConfigurationProperties}; they are picked up
 * automatically and registered as beans during context startup.</p>
 *
 * <h2>Why this is preferred over the alternatives</h2>
 * <ul>
 *   <li><strong>vs {@code @Component} on each properties class:</strong> no, that
 *       mixes two concerns (a properties class is a data holder, not a
 *       component) and forces the class to live in a component-scanned
 *       package.</li>
 *   <li><strong>vs {@code @EnableConfigurationProperties(MyProps.class)} on a
 *       config class:</strong> that requires listing every properties class
 *       explicitly, which is easy to forget when adding a new one.</li>
 *   <li><strong>vs {@code @ConfigurationPropertiesScan} here:</strong> one line,
 *       zero maintenance, and the properties classes stay as plain
 *       {@code @ConfigurationProperties} records/classes with no Spring
 *       annotation beyond that.</li>
 * </ul>
 *
 * <h2>Scope</h2>
 * <p>The scan is limited to the {@code com.artelier.api.shared.config.properties}
 * package (recursively). A {@code @ConfigurationProperties} class placed elsewhere
 * (e.g. {@code com.artelier.api.integration.wompi.config}) will <strong>not</strong>
 * be picked up by this scan and must either be moved under this package, listed
 * via {@code @EnableConfigurationProperties}, or covered by a second
 * {@code @ConfigurationPropertiesScan} on its own module.</p>
 *
 * <p>The {@code @Configuration} annotation is not strictly required by
 * {@code @ConfigurationPropertiesScan} (which registers its own bean-definition
 * registrar), but keeping it makes the class discoverable as configuration and
 * groups it with the rest of the {@code config} package.</p>
 *
 * @see org.springframework.boot.context.properties.ConfigurationPropertiesScan
 * @see org.springframework.boot.context.properties.ConfigurationProperties
 */
@Configuration
@ConfigurationPropertiesScan("com.artelier.api.shared.config.properties")
public class PropertiesConfig {
}