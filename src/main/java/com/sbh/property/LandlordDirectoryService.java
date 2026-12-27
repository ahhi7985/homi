package com.sbh.property;

import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class LandlordDirectoryService {

    private final LandlordRepository landlordRepository;

    public LandlordDirectoryService(LandlordRepository landlordRepository) {
        this.landlordRepository = landlordRepository;
    }

    @Transactional
    public Landlord createProfile(UUID userId, String displayName, String contactPhone, boolean isDemo) {
        Landlord landlord = new Landlord(
                UUID.randomUUID(),
                userId,
                displayName.trim(),
                contactPhone.trim(),
                isDemo,
                Instant.now());
        return landlordRepository.save(landlord);
    }

    @Transactional(readOnly = true)
    public Landlord requireByUserId(UUID userId) {
        return landlordRepository.findByUserId(userId)
                .orElseThrow(() -> new IllegalArgumentException("Landlord profile not found for user"));
    }
}
