package com.artelier.api.customorder.enums;

import java.util.Set;

/** Lifecycle of a custom order request. */
public enum CustomOrderStatus {
    NEW,
    IN_REVIEW,
    ACCEPTED,
    REJECTED,
    COMPLETED;

    public boolean canTransitionTo(CustomOrderStatus target) {
        Set<CustomOrderStatus> allowed = switch (this) {
            case NEW -> Set.of(IN_REVIEW, ACCEPTED, REJECTED);
            case IN_REVIEW -> Set.of(ACCEPTED, REJECTED);
            case ACCEPTED -> Set.of(COMPLETED, REJECTED);
            case REJECTED, COMPLETED -> Set.of();
        };
        return allowed.contains(target);
    }
}
