package com.artelier.api.shared.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Enables Spring's scheduled task execution across the application (for
 * example, {@code @Scheduled} jobs such as pending order expiration).
 */
@Configuration
@EnableScheduling
public class SchedulingConfig {
}