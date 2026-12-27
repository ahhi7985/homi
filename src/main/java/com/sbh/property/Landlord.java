package com.sbh.property;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "landlords")
public class Landlord {

    @Id
    private UUID id;

    @Column(name = "user_id", nullable = false, unique = true)
    private UUID userId;

    @Column(name = "display_name", nullable = false, length = 150)
    private String displayName;

    @Column(name = "legal_name", length = 200)
    private String legalName;

    @Column(name = "tax_code", length = 32)
    private String taxCode;

    @Column(name = "contact_phone", nullable = false, length = 30)
    private String contactPhone;

    @Column(name = "is_demo", nullable = false)
    private boolean isDemo;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Landlord() {
    }

    public Landlord(UUID id, UUID userId, String displayName, String contactPhone, boolean isDemo, Instant now) {
        this.id = id;
        this.userId = userId;
        this.displayName = displayName;
        this.contactPhone = contactPhone;
        this.isDemo = isDemo;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public UUID getId() { return id; }
    public UUID getUserId() { return userId; }
    public String getDisplayName() { return displayName; }
    public String getContactPhone() { return contactPhone; }
    public boolean isDemo() { return isDemo; }
}
