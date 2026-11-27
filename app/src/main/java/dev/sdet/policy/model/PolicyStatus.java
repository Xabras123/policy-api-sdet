package dev.sdet.policy.model;

public enum PolicyStatus {
    /** La fecha de inicio es futura. */
    PENDING,
    ACTIVE,
    CANCELLED,
    EXPIRED;

    /** Regla 3: una póliza cerrada ya no se puede modificar. */
    public boolean isClosed() {
        return this == CANCELLED || this == EXPIRED;
    }
}
