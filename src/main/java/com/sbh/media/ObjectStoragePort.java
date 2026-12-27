package com.sbh.media;

import java.net.URL;
import java.time.Duration;

/**
 * Storage-provider-agnostic port for private immutable evidence objects
 * (MinIO in local/dev, S3-compatible storage in production).
 */
public interface ObjectStoragePort {

    /**
     * Uploads raw bytes using an immutable conditional write (never overwrites existing keys).
     *
     * @return SHA-256 hex digest computed over the uploaded bytes.
     */
    String putImmutableObject(String objectKey, byte[] content, String contentType);

    /**
     * Generates a short-lived presigned GET URL.
     * Callers MUST verify owning-business-record authorization before invoking this method.
     */
    URL generatePresignedGetUrl(String objectKey, Duration ttl);

    boolean objectExists(String objectKey);
}
