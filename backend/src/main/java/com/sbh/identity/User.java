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
@Table(name = "users")
public class User {

    public enum SystemRole {
        LANDLORD, TENANT
    }

    public enum Status {
        ACTIVE, LOCKED, DISABLED
    }

    @Id
    private UUID id;

    @Column(name = "login_identifier", nullable = false, length = 150)
    private String loginIdentifier;

    @Column(name = "password_hash", nullable = false, length = 255)
    private String passwordHash;

    @Enumerated(EnumType.STRING)
    @Column(name = "system_role", nullable = false, length = 20)
    private SystemRole systemRole;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private Status status;

    @Column(name = "is_demo", nullable = false)
    private boolean isDemo;

    @Column(name = "failed_login_attempts", nullable = false)
    private short failedLoginAttempts;

    @Column(name = "locked_until")
    private Instant lockedUntil;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected User() {
    }

    public User(UUID id, String loginIdentifier, String passwordHash, SystemRole systemRole, boolean isDemo, Instant now) {
        this.id = id;
        this.loginIdentifier = loginIdentifier;
        this.passwordHash = passwordHash;
        this.systemRole = systemRole;
        this.status = Status.ACTIVE;
        this.isDemo = isDemo;
        this.failedLoginAttempts = 0;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public boolean isCurrentlyLocked(Instant now) {
        return status == Status.LOCKED && lockedUntil != null && lockedUntil.isAfter(now);
    }

    public void recordFailedLogin(Instant now, int maxAttempts, java.time.Duration lockDuration) {
        this.failedLoginAttempts = (short) (this.failedLoginAttempts + 1);
        this.updatedAt = now;
        if (this.failedLoginAttempts >= maxAttempts) {
            this.status = Status.LOCKED;
            this.lockedUntil = now.plus(lockDuration);
        }
    }

    public void recordSuccessfulLogin(Instant now) {
        this.failedLoginAttempts = 0;
        if (this.status == Status.LOCKED) {
            this.status = Status.ACTIVE;
            this.lockedUntil = null;
        }
        this.updatedAt = now;
    }

    public UUID getId() { return id; }
    public String getLoginIdentifier() { return loginIdentifier; }
    public String getPasswordHash() { return passwordHash; }
    public SystemRole getSystemRole() { return systemRole; }
    public Status getStatus() { return status; }
    public boolean isDemo() { return isDemo; }
    public short getFailedLoginAttempts() { return failedLoginAttempts; }
    public Instant getLockedUntil() { return lockedUntil; }
}
