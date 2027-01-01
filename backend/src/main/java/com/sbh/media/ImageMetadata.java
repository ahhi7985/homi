package com.sbh.media;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Siêu dữ liệu ảnh bằng chứng (bảng `image_metadata` — thuộc module kỹ thuật `media`).
 * Ảnh gốc (ORIGINAL) luôn được tính mã băm SHA-256 ở Backend và không bao giờ bị ghi đè.
 */
@Entity
@Table(name = "image_metadata")
public class ImageMetadata {

    @Id
    private UUID id;

    @Column(name = "landlord_id", nullable = false)
    private UUID landlordId;

    @Column(name = "is_demo", nullable = false)
    private boolean demo;

    @Column(name = "bucket_name", nullable = false, length = 100)
    private String bucketName;

    @Column(name = "image_key", nullable = false, unique = true, length = 512)
    private String imageKey;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "image_sha256", length = 64, columnDefinition = "char(64)")
    private String imageSha256;

    @Column(name = "content_type", nullable = false, length = 100)
    private String contentType;

    @Column(name = "file_size_bytes")
    private Long fileSizeBytes;

    @Column(name = "storage_status", nullable = false, length = 20)
    private String storageStatus;

    @Column(name = "image_variant", nullable = false, length = 20)
    private String imageVariant;

    @Column(name = "parent_original_image_id")
    private UUID parentOriginalImageId;

    @Column(name = "upload_lease_expires_at", nullable = false)
    private OffsetDateTime uploadLeaseExpiresAt;

    @Column(name = "committed_at")
    private OffsetDateTime committedAt;

    @Column(name = "uploaded_by", nullable = false)
    private UUID uploadedBy;

    @Column(name = "uploaded_at", nullable = false)
    private OffsetDateTime uploadedAt;

    protected ImageMetadata() {
    }

    public ImageMetadata(
            UUID id,
            UUID landlordId,
            boolean demo,
            String bucketName,
            String imageKey,
            String imageSha256,
            String contentType,
            long fileSizeBytes,
            UUID uploadedBy) {
        OffsetDateTime now = OffsetDateTime.now();
        this.id = id;
        this.landlordId = landlordId;
        this.demo = demo;
        this.bucketName = bucketName;
        this.imageKey = imageKey;
        this.imageSha256 = imageSha256;
        this.contentType = contentType;
        this.fileSizeBytes = fileSizeBytes;
        this.storageStatus = "COMMITTED";
        this.imageVariant = "ORIGINAL";
        this.uploadLeaseExpiresAt = now.plusMinutes(15);
        this.committedAt = now;
        this.uploadedBy = uploadedBy;
        this.uploadedAt = now;
    }

    public UUID getId() { return id; }
    public UUID getLandlordId() { return landlordId; }
    public String getImageKey() { return imageKey; }
    public String getImageSha256() { return imageSha256; }
    public String getContentType() { return contentType; }
    public Long getFileSizeBytes() { return fileSizeBytes; }
    public String getStorageStatus() { return storageStatus; }
    public OffsetDateTime getUploadedAt() { return uploadedAt; }
}
