package com.sbh.media;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ImageMetadataRepository extends JpaRepository<ImageMetadata, UUID> {
    Optional<ImageMetadata> findByIdAndLandlordId(UUID id, UUID landlordId);
}
