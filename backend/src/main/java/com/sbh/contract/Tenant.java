package com.sbh.contract;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Hồ sơ người thuê trọ (bảng `tenants`).
 * Số CCCD không bao giờ lưu dạng chữ thường mà được mã hóa AES-256-GCM.
 */
@Entity
@Table(name = "tenants")
public class Tenant {

    @Id
    private UUID id;

    @Column(name = "landlord_id", nullable = false)
    private UUID landlordId;

    @Column(name = "user_id")
    private UUID userId;

    @Column(name = "is_demo", nullable = false)
    private boolean demo;

    @Column(name = "full_name", nullable = false, length = 150)
    private String fullName;

    @Column(name = "phone", length = 30)
    private String phone;

    @Column(name = "national_id_ciphertext")
    private byte[] nationalIdCiphertext;

    @Column(name = "national_id_iv")
    private byte[] nationalIdIv;

    @Column(name = "national_id_key_version")
    private Short nationalIdKeyVersion;

    @Column(name = "national_id_alg_version", length = 24)
    private String nationalIdAlgVersion;

    @Column(name = "national_id_format_version")
    private Short nationalIdFormatVersion;

    @Column(name = "privacy_notice_version", length = 32)
    private String privacyNoticeVersion;

    @Column(name = "consented_at")
    private OffsetDateTime consentedAt;

    @Column(name = "pseudonymized_at")
    private OffsetDateTime pseudonymizedAt;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    protected Tenant() {
    }

    public Tenant(
            UUID id,
            UUID landlordId,
            UUID userId,
            boolean demo,
            String fullName,
            String phone,
            NationalIdCryptoService.EncryptedEnvelope encryptedNationalId) {
        OffsetDateTime now = OffsetDateTime.now();
        this.id = id;
        this.landlordId = landlordId;
        this.userId = userId;
        this.demo = demo;
        this.fullName = fullName;
        this.phone = phone;
        if (encryptedNationalId != null) {
            this.nationalIdCiphertext = encryptedNationalId.ciphertext();
            this.nationalIdIv = encryptedNationalId.iv();
            this.nationalIdKeyVersion = encryptedNationalId.keyVersion();
            this.nationalIdAlgVersion = encryptedNationalId.algVersion();
            this.nationalIdFormatVersion = encryptedNationalId.formatVersion();
        }
        this.createdAt = now;
        this.updatedAt = now;
    }

    public UUID getId() { return id; }
    public UUID getLandlordId() { return landlordId; }
    public UUID getUserId() { return userId; }
    public boolean isDemo() { return demo; }
    public String getFullName() { return fullName; }
    public String getPhone() { return phone; }
    public byte[] getNationalIdCiphertext() { return nationalIdCiphertext; }
    public byte[] getNationalIdIv() { return nationalIdIv; }
    public OffsetDateTime getCreatedAt() { return createdAt; }
}
