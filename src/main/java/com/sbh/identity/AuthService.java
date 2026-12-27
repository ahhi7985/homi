package com.sbh.identity;

import com.sbh.shared.security.SecurityProperties;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AuthService {

    private static final int MAX_FAILED_ATTEMPTS = 5;
    private static final Duration LOCK_DURATION = Duration.ofMinutes(15);

    private final UserRepository userRepository;
    private final RefreshTokenFamilyRepository familyRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenService jwtTokenService;
    private final SecurityProperties securityProperties;

    public AuthService(
            UserRepository userRepository,
            RefreshTokenFamilyRepository familyRepository,
            RefreshTokenRepository refreshTokenRepository,
            PasswordEncoder passwordEncoder,
            JwtTokenService jwtTokenService,
            SecurityProperties securityProperties) {
        this.userRepository = userRepository;
        this.familyRepository = familyRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtTokenService = jwtTokenService;
        this.securityProperties = securityProperties;
    }

    @Transactional
    public User createUser(String loginIdentifier, String rawPassword, User.SystemRole role, boolean isDemo) {
        String normalized = loginIdentifier.trim().toLowerCase();
        if (userRepository.existsByLoginIdentifierIgnoreCase(normalized)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Login identifier is already registered");
        }
        String hash = passwordEncoder.encode(rawPassword);
        User user = new User(UUID.randomUUID(), normalized, hash, role, isDemo, Instant.now());
        return userRepository.save(user);
    }

    @Transactional
    public AuthSessionResult issueNewSession(User user, String deviceFingerprint) {
        Instant now = Instant.now();
        RefreshTokenFamily family = familyRepository.save(
                new RefreshTokenFamily(UUID.randomUUID(), user.getId(), deviceFingerprint, now));
        return issueTokenPair(user, family, null, now);
    }

    @Transactional(noRollbackFor = ResponseStatusException.class)
    public AuthSessionResult login(String loginIdentifier, String rawPassword, String deviceFingerprint) {
        Instant now = Instant.now();
        User user = userRepository.findByLoginIdentifierIgnoreCase(loginIdentifier.trim())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid credentials"));

        if (user.getStatus() == User.Status.DISABLED) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Account is disabled");
        }
        if (user.isCurrentlyLocked(now)) {
            throw new ResponseStatusException(HttpStatus.LOCKED, "Account temporarily locked due to repeated failed attempts");
        }

        if (!passwordEncoder.matches(rawPassword, user.getPasswordHash())) {
            user.recordFailedLogin(now, MAX_FAILED_ATTEMPTS, LOCK_DURATION);
            userRepository.save(user);
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid credentials");
        }

        user.recordSuccessfulLogin(now);
        userRepository.save(user);
        return issueNewSession(user, deviceFingerprint);
    }

    @Transactional(noRollbackFor = ResponseStatusException.class)
    public AuthSessionResult refresh(String rawRefreshToken) {
        if (rawRefreshToken == null || rawRefreshToken.isBlank()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Missing refresh token");
        }
        Instant now = Instant.now();
        String hash = jwtTokenService.sha256Hex(rawRefreshToken);

        RefreshToken token = refreshTokenRepository.findByTokenSha256ForUpdate(hash)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid refresh token"));

        RefreshTokenFamily family = familyRepository.findById(token.getFamilyId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Session family not found"));

        if (family.getFamilyStatus() != RefreshTokenFamily.FamilyStatus.ACTIVE) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Session has been revoked");
        }

        // Reuse Detection (ARCH-10): presenting an already-rotated token compromises the entire session family!
        if (token.getUsedAt() != null) {
            family.revoke(RefreshTokenFamily.FamilyStatus.REVOKED_REUSE_DETECTED, "TOKEN_REUSE_DETECTED", now);
            familyRepository.save(family);
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Refresh token reuse detected; session revoked");
        }

        if (token.getRevokedAt() != null || !token.getExpiresAt().isAfter(now)) {
            family.revoke(RefreshTokenFamily.FamilyStatus.EXPIRED, "TOKEN_EXPIRED", now);
            familyRepository.save(family);
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Refresh token expired");
        }

        User user = userRepository.findById(token.getUserId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "User not found"));

        if (user.getStatus() != User.Status.ACTIVE) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Account is not active");
        }

        token.markUsed(now);
        refreshTokenRepository.save(token);
        return issueTokenPair(user, family, token.getId(), now);
    }

    @Transactional
    public void logout(String rawRefreshToken) {
        if (rawRefreshToken == null || rawRefreshToken.isBlank()) {
            return;
        }
        String hash = jwtTokenService.sha256Hex(rawRefreshToken);
        refreshTokenRepository.findByTokenSha256(hash).ifPresent(token ->
                familyRepository.findById(token.getFamilyId()).ifPresent(family -> {
                    if (family.getFamilyStatus() == RefreshTokenFamily.FamilyStatus.ACTIVE) {
                        family.revoke(RefreshTokenFamily.FamilyStatus.REVOKED_LOGOUT, "USER_LOGOUT", Instant.now());
                        familyRepository.save(family);
                    }
                }));
    }

    @Transactional(readOnly = true)
    public UserSummary getUserSummary(UUID userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));
        return UserSummary.from(user);
    }

    private AuthSessionResult issueTokenPair(User user, RefreshTokenFamily family, UUID parentTokenId, Instant now) {
        String accessToken = jwtTokenService.issueAccessToken(user, now);
        String rawRefresh = jwtTokenService.generateOpaqueRefreshToken();
        String refreshHash = jwtTokenService.sha256Hex(rawRefresh);
        Duration refreshTtl = securityProperties.jwt().refreshTokenTtl();
        RefreshToken rt = new RefreshToken(
                UUID.randomUUID(),
                family.getId(),
                user.getId(),
                refreshHash,
                parentTokenId,
                now.plus(refreshTtl),
                now);
        refreshTokenRepository.save(rt);
        return new AuthSessionResult(
                accessToken,
                securityProperties.jwt().accessTokenTtl().toSeconds(),
                rawRefresh,
                refreshTtl,
                UserSummary.from(user));
    }

    public record UserSummary(UUID id, String loginIdentifier, String role, boolean isDemo) {
        public static UserSummary from(User user) {
            return new UserSummary(user.getId(), user.getLoginIdentifier(), user.getSystemRole().name(), user.isDemo());
        }
    }

    public record AuthSessionResult(
            String accessToken,
            long expiresInSeconds,
            String rawRefreshToken,
            Duration refreshTokenTtl,
            UserSummary user) {
    }
}
