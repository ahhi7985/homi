package com.sbh.orchestration;

import com.sbh.identity.AuthService;
import com.sbh.identity.User;
import com.sbh.property.LandlordDirectoryService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Lớp điều phối Use-Case Đăng ký Chủ trọ:
 * Tạo nguyên tử cả 2 bản ghi `users` (module identity) và `landlords` (module property)
 * trong CÙNG MỘT transaction, giữ cho sơ đồ phụ thuộc giữa các module không bị vòng lặp.
 */
@Service
public class RegisterLandlordUseCase {

    private final AuthService authService;
    private final LandlordDirectoryService landlordDirectoryService;

    public RegisterLandlordUseCase(AuthService authService, LandlordDirectoryService landlordDirectoryService) {
        this.authService = authService;
        this.landlordDirectoryService = landlordDirectoryService;
    }

    @Transactional
    public AuthService.AuthSessionResult execute(
            String loginIdentifier,
            String rawPassword,
            String displayName,
            String contactPhone,
            String deviceFingerprint) {
        User user = authService.createUser(loginIdentifier, rawPassword, User.SystemRole.LANDLORD, false);
        landlordDirectoryService.createProfile(user.getId(), displayName, contactPhone, false);
        return authService.issueNewSession(user, deviceFingerprint);
    }
}
