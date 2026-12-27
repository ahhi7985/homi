package com.sbh.orchestration;

import com.sbh.identity.AuthController;
import com.sbh.identity.AuthService;
import com.sbh.shared.security.SecurityProperties;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
public class LandlordRegistrationController {

    private final RegisterLandlordUseCase registerLandlordUseCase;
    private final SecurityProperties securityProperties;

    public LandlordRegistrationController(
            RegisterLandlordUseCase registerLandlordUseCase,
            SecurityProperties securityProperties) {
        this.registerLandlordUseCase = registerLandlordUseCase;
        this.securityProperties = securityProperties;
    }

    @PostMapping("/register/landlord")
    public ResponseEntity<AuthController.AuthTokenResponse> registerLandlord(
            @Valid @RequestBody RegisterLandlordRequest request,
            @RequestHeader(value = "User-Agent", required = false) String userAgent) {
        AuthService.AuthSessionResult result = registerLandlordUseCase.execute(
                request.loginIdentifier(),
                request.password(),
                request.displayName(),
                request.contactPhone(),
                userAgent);

        ResponseCookie cookie = ResponseCookie.from(AuthController.REFRESH_COOKIE_NAME, result.rawRefreshToken())
                .httpOnly(true)
                .secure(securityProperties.jwt().cookieSecure())
                .sameSite("Lax")
                .path("/api/v1/auth")
                .maxAge(result.refreshTokenTtl())
                .build();

        return ResponseEntity.status(HttpStatus.CREATED)
                .header(HttpHeaders.SET_COOKIE, cookie.toString())
                .body(new AuthController.AuthTokenResponse(
                        result.accessToken(), "Bearer", result.expiresInSeconds(), result.user()));
    }

    public record RegisterLandlordRequest(
            @NotBlank @Email @Size(max = 150) String loginIdentifier,
            @NotBlank @Size(min = 8, max = 128) String password,
            @NotBlank @Size(max = 150) String displayName,
            @NotBlank @Size(max = 30) String contactPhone) {
    }
}
