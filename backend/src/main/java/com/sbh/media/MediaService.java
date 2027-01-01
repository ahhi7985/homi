package com.sbh.media;

import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Dịch vụ lưu trữ ảnh bằng chứng (thuộc module kỹ thuật `media`).
 * Tính SHA-256 ở Backend, kiểm tra định dạng/kích thước file (<= 25MB) và lưu metadata `COMMITTED`.
 */
@Service
public class MediaService {

    private static final Set<String> ALLOWED_CONTENT_TYPES = Set.of(
            "image/jpeg", "image/png", "image/webp", "application/pdf");
    private static final long MAX_BYTES = 26_214_400L;

    private final ImageMetadataRepository imageMetadataRepository;
    private final String bucketName;

    public MediaService(
            ImageMetadataRepository imageMetadataRepository,
            @Value("${sbh.storage.bucket:sbh-private}") String bucketName) {
        this.imageMetadataRepository = imageMetadataRepository;
        this.bucketName = bucketName;
    }

    @Transactional
    public ImageMetadata commitOriginalImage(
            UUID landlordId,
            boolean demo,
            UUID uploadedBy,
            String contentType,
            byte[] fileBytes) {
        if (contentType == null || !ALLOWED_CONTENT_TYPES.contains(contentType)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported content type: " + contentType);
        }
        if (fileBytes == null || fileBytes.length == 0 || fileBytes.length > MAX_BYTES) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid file size (must be 1B..25MB)");
        }
        String sha256 = sha256Hex(fileBytes);
        UUID imageId = UUID.randomUUID();
        String key = "landlords/" + landlordId + "/originals/" + imageId;
        return imageMetadataRepository.save(new ImageMetadata(
                imageId, landlordId, demo, bucketName, key, sha256, contentType, fileBytes.length, uploadedBy));
    }

    @Transactional(readOnly = true)
    public ImageMetadata requireOwnedImage(UUID landlordId, UUID imageId) {
        return imageMetadataRepository.findByIdAndLandlordId(imageId, landlordId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Image not found"));
    }

    private static String sha256Hex(byte[] bytes) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(bytes);
            return HexFormat.of().formatHex(digest);
        } catch (Exception ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }
}
