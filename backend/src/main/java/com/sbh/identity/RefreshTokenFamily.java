package com.sbh.identity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "refresh_token_families")
public class RefreshTokenFamily {

    public enum FamilyStatus {
        ACTIVE, REVOKED_LOGOUT, REVOKED_REUSE_DETECTED, EXPIRED
    }

    @Id
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Enumerated(EnumType.STRING)
    @Column(name = "family_status", nullable = false, length = 32)
    private FamilyStatus familyStatus;

    @Column(name = "device_fingerprint", length = 255)
    private String deviceFingerprint;

    @Column(name = "revoked_at")
    private Instant revokedAt;

    @Column(name = "revoke_reason", length = 64)
    private String revokeReason;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected RefreshTokenFamily() {
    }

    public RefreshTokenFamily(UUID id, UUID userId, String deviceFingerprint, Instant now) {
        this.id = id;
        this.userId = userId;
        this.familyStatus = FamilyStatus.ACTIVE;
        this.deviceFingerprint = deviceFingerprint;
        this.createdAt = now;
    }

    public void revoke(FamilyStatus status, String reason, Instant now) {
        this.familyStatus = status;
        this.revokeReason = reason;
        this.revokedAt = now;
    }

    public UUID getId() { return id; }
    public UUID getUserId() { return userId; }
    public FamilyStatus getFamilyStatus() { return familyStatus; }
}
