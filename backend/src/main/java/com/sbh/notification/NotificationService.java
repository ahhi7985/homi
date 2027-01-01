package com.sbh.notification;

import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Dịch vụ gửi thông báo trong app và đẩy vào Outbox bền vững cho các sự cố khẩn cấp.
 */
@Service
public class NotificationService {

    private final NotificationRepository notificationRepository;
    private final NotificationOutboxRepository outboxRepository;

    public NotificationService(
            NotificationRepository notificationRepository,
            NotificationOutboxRepository outboxRepository) {
        this.notificationRepository = notificationRepository;
        this.outboxRepository = outboxRepository;
    }

    @Transactional
    public Notification notifyUser(
            UUID recipientUserId,
            UUID boardingHouseId,
            String category,
            String priority,
            String title,
            String message,
            String referenceType,
            UUID referenceId,
            boolean enqueueExternalAlert) {
        Notification notification = notificationRepository.save(new Notification(
                UUID.randomUUID(),
                recipientUserId,
                boardingHouseId,
                category,
                priority,
                title,
                message,
                referenceType,
                referenceId));

        if (enqueueExternalAlert) {
            String payloadJson = "{\"referenceType\":\"" + referenceType
                    + "\",\"referenceId\":\"" + referenceId
                    + "\",\"priority\":\"" + priority + "\"}";
            outboxRepository.save(new NotificationOutbox(
                    UUID.randomUUID(),
                    recipientUserId,
                    "SMS_AND_PUSH",
                    priority,
                    title,
                    payloadJson));
        }
        return notification;
    }

    @Transactional(readOnly = true)
    public List<Notification> listForUser(UUID userId) {
        return notificationRepository.findAllByRecipientUserIdOrderByCreatedAtDesc(userId);
    }
}
