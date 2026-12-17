package com.artelier.api.shared.web;

import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PageUtilsTest {

    private static final Sort DEFAULT = Sort.by("name");
    private static final PageUtils.PagePolicy POLICY =
            new PageUtils.PagePolicy(Set.of("name", "price"), DEFAULT, 50);

    @Test
    void sanitize_nullPageable_throws() {
        assertThatThrownBy(() -> PageUtils.sanitize(null, POLICY))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("pageable");
    }

    @Test
    void sanitize_nullPolicy_throws() {
        Pageable pageable = PageRequest.of(0, 10);
        assertThatThrownBy(() -> PageUtils.sanitize(pageable, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("policy");
    }

    @Test
    void sanitize_pageSizeClampedToMax() {
        Pageable in = PageRequest.of(2, 200, Sort.by("name"));
        Pageable out = PageUtils.sanitize(in, POLICY);
        assertThat(out.getPageNumber()).isEqualTo(2);
        assertThat(out.getPageSize()).isEqualTo(50);
    }

    @Test
    void sanitize_pageSizeBelowMax_kept() {
        Pageable in = PageRequest.of(0, 10);
        assertThat(PageUtils.sanitize(in, POLICY).getPageSize()).isEqualTo(10);
    }

    @Test
    void sanitize_disallowedSort_fallsBackToDefault() {
        Pageable in = PageRequest.of(0, 10, Sort.by("secret"));
        Pageable out = PageUtils.sanitize(in, POLICY);
        assertThat(out.getSort()).isEqualTo(DEFAULT);
    }

    @Test
    void sanitize_partiallyAllowedSort_keepsAllowedOnly() {
        Pageable in = PageRequest.of(0, 10,
                Sort.by(Sort.Order.asc("name"), Sort.Order.desc("secret")));
        Pageable out = PageUtils.sanitize(in, POLICY);
        assertThat(out.getSort().getOrderFor("name")).isNotNull();
        assertThat(out.getSort().getOrderFor("secret")).isNull();
    }

    @Test
    void sanitize_noSort_fallsBackToDefault() {
        Pageable in = PageRequest.of(0, 10);
        assertThat(PageUtils.sanitize(in, POLICY).getSort()).isEqualTo(DEFAULT);
    }

    // ---------- PagePolicy validation ----------
    @Test
    void policy_nullSortable_throws() {
        assertThatThrownBy(() -> new PageUtils.PagePolicy(null, DEFAULT, 10))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void policy_emptySortable_throws() {
        Set<String> empty = Set.of();
        assertThatThrownBy(() -> new PageUtils.PagePolicy(empty, DEFAULT, 10))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void policy_nullDefaultSort_throws() {
        Set<String> sortable = Set.of("name");
        assertThatThrownBy(() -> new PageUtils.PagePolicy(sortable, null, 10))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void policy_nonPositiveMaxPageSize_throws() {
        Set<String> sortable = Set.of("name");
        assertThatThrownBy(() -> new PageUtils.PagePolicy(sortable, DEFAULT, 0))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new PageUtils.PagePolicy(sortable, DEFAULT, -1))
                .isInstanceOf(IllegalArgumentException.class);
    }
}