package com.cinebook.show;

import java.util.EnumSet;
import java.util.Set;

/**
 * Explicit lifecycle state machine for {@link Show}.
 * <ul>
 *   <li>{@code SCHEDULED} -> {@code PUBLISHED}, {@code CANCELLED}</li>
 *   <li>{@code PUBLISHED} -> {@code CANCELLED}, {@code COMPLETED}</li>
 *   <li>{@code CANCELLED}, {@code COMPLETED} -> terminal</li>
 * </ul>
 */
public enum ShowStatus {
    SCHEDULED,
    PUBLISHED,
    CANCELLED,
    COMPLETED;

    public Set<ShowStatus> allowedTransitions() {
        return switch (this) {
            case SCHEDULED -> EnumSet.of(PUBLISHED, CANCELLED);
            case PUBLISHED -> EnumSet.of(CANCELLED, COMPLETED);
            case CANCELLED, COMPLETED -> EnumSet.noneOf(ShowStatus.class);
        };
    }

    public boolean canTransitionTo(ShowStatus target) {
        return target != null && allowedTransitions().contains(target);
    }
}
