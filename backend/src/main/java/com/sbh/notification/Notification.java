package com.sbh.notification;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Thông báo hiển thị trong ứng dụng (bảng `notifications`).
 */
@Entity
@Table(name = "notifications")
public class Notification {

    @Id
    private UUID id;

    @Column(name = "recipient_user_id", nullable = false)
    private UUID recipientUserId;

    @Column(name = "boarding_house_id")
    private UUID boardingHouseId;

    @Column(name = "category", nullable = false, length = 32)
    private String category;

    @Column(name = "priority", nullable = false, length = 16)
    private String priority;

    @Column(name = "title", nullable = false, length = 200)
    private String title;

    @Column(name = "message", nullable = false, columnDefinition = "text")
    private String message;

    @Column(name = "reference_type", length = 48)
    private String referenceType;

    @Column(name = "reference_id")
    private UUID referenceId;

    @Column(name = "read_at")
    private OffsetDateTime readAt;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    protected Notification() {
    }

    public Notification(
            UUID id,
            UUID recipientUserId,
            UUID boardingHouseId,
            String category,
            String priority,
            String title,
            String message,
            String referenceType,
            UUID referenceId) {
        this.id = id;
        this.recipientUserId = recipientUserId;
        this.boardingHouseId = boardingHouseId;
        this.category = category;
        this.priority = priority;
        this.title = title;
        this.message = message;
        this.referenceType = referenceType;
        this.referenceId = referenceId;
        this.createdAt = OffsetDateTime.now();
    }

    public UUID getId() { return id; }
    public UUID getRecipientUserId() { return recipientUserId; }
    public UUID getBoardingHouseId() { return boardingHouseId; }
    public String getCategory() { return category; }
    public String getPriority() { return priority; }
    public String getTitle() { return title; }
    public String getMessage() { return message; }
    public String getReferenceType() { return referenceType; }
    public UUID getReferenceId() { return referenceId; }
    public OffsetDateTime getReadAt() { return readAt; }
    public OffsetDateTime getCreatedAt() { return createdAt; }
    public void markRead() { this.readAt = OffsetDateTime.now(); }
}
