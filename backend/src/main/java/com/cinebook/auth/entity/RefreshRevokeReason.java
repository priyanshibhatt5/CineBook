package com.cinebook.auth.entity;

public enum RefreshRevokeReason {
    ROTATED,
    LOGOUT,
    PASSWORD_RESET,
    REUSE_DETECTED,
    ADMIN_REVOKED,
    EXPIRED
}
