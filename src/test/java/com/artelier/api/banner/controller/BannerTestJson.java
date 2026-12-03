package com.artelier.api.banner.controller;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Tiny JSON helper for the banner controller tests. It writes the payloads by hand on purpose:
 * the tests must not depend on the ObjectMapper configuration of the application, otherwise a
 * mapper that is stricter or looser than production could make a test pass for the wrong reason.
 */
final class BannerTestJson {

    static final String IMAGE_URL = "https://res.cloudinary.com/artelier/image/upload/bg.jpg";

    private BannerTestJson() {
    }

    /** Valid payload of an item for create endpoints (includes sortOrder). */
    static Map<String, Object> item() {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("sortOrder", 1);
        item.put("title", "Summer");
        item.put("showTitle", true);
        item.put("backgroundImageUrl", IMAGE_URL);
        item.put("backgroundImageCloudinaryId", "artelier/banners/bg");
        item.put("model3dUrl", null);
        item.put("model3dPublicId", null);
        item.put("description", "Handmade pieces");
        item.put("showDescription", true);
        item.put("buttonLabel", "Shop now");
        item.put("buttonUrl", "https://artelier.com/shop");
        item.put("showButton", true);
        return item;
    }

    /** Valid payload of an item for the update endpoint (no sortOrder). */
    static Map<String, Object> itemUpdate() {
        Map<String, Object> item = item();
        item.remove("sortOrder");
        return item;
    }

    /** Valid banner payload with {@code count} valid items. */
    static Map<String, Object> banner(Boolean isActive, int count) {
        List<Object> items = new ArrayList<>();
        for (int i = 1; i <= count; i++) {
            Map<String, Object> item = item();
            item.put("sortOrder", i);
            items.add(item);
        }
        Map<String, Object> banner = new LinkedHashMap<>();
        if (isActive != null) {
            banner.put("isActive", isActive);
        }
        banner.put("items", items);
        return banner;
    }

    static String write(Object value) {
        if (value == null) {
            return "null";
        }
        if (value instanceof String s) {
            return quote(s);
        }
        if (value instanceof Number || value instanceof Boolean) {
            return value.toString();
        }
        if (value instanceof Map<?, ?> map) {
            StringBuilder sb = new StringBuilder("{");
            boolean first = true;
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                if (!first) {
                    sb.append(',');
                }
                first = false;
                sb.append(quote(String.valueOf(entry.getKey()))).append(':').append(write(entry.getValue()));
            }
            return sb.append('}').toString();
        }
        if (value instanceof Iterable<?> iterable) {
            StringBuilder sb = new StringBuilder("[");
            boolean first = true;
            for (Object element : iterable) {
                if (!first) {
                    sb.append(',');
                }
                first = false;
                sb.append(write(element));
            }
            return sb.append(']').toString();
        }
        throw new IllegalArgumentException("Unsupported JSON value: " + value.getClass());
    }

    private static String quote(String s) {
        StringBuilder sb = new StringBuilder("\"");
        for (char c : s.toCharArray()) {
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> {
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
                }
            }
        }
        return sb.append('"').toString();
    }
}