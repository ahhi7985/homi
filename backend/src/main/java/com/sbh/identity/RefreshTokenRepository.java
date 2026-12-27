package com.sbh.identity;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface RefreshTokenRepository extends JpaRepository<RefreshToken, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT rt FROM RefreshToken rt WHERE rt.tokenSha256 = :tokenSha256")
    Optional<RefreshToken> findByTokenSha256ForUpdate(String tokenSha256);

    Optional<RefreshToken> findByTokenSha256(String tokenSha256);
}
