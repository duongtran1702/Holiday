package atmin.modules.auth.service;

import atmin.common.exception.UnauthorizedException;
import atmin.modules.auth.dto.AuthResponse;
import atmin.modules.auth.dto.GoogleLoginRequest;
import atmin.modules.user.entity.Role;
import atmin.modules.user.entity.User;
import atmin.modules.user.repository.RoleRepository;
import atmin.modules.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClient;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class OAuth2ServiceImpl implements IOAuth2Service {

    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final PasswordEncoder passwordEncoder;
    private final ITokenManagementService tokenManagementService;
    private final RestClient.Builder restClientBuilder;

    @Value("${google.client-id:}")
    private String googleClientId;

    @Override
    @Transactional
    public AuthResponse loginWithGoogle(GoogleLoginRequest request) {
        try {
            RestClient restClient = restClientBuilder.build();
            ParameterizedTypeReference<Map<String, Object>> typeRef = new ParameterizedTypeReference<>() {};

            // Verify token audience (aud/azp) against our configured Google Client ID
            if (googleClientId != null && !googleClientId.isBlank()) {
                Map<String, Object> tokenInfo = restClient.get()
                        .uri(uriBuilder -> uriBuilder
                                .scheme("https")
                                .host("oauth2.googleapis.com")
                                .path("/tokeninfo")
                                .queryParam("access_token", request.getAccessToken())
                                .build())
                        .retrieve()
                        .body(typeRef);

                if (tokenInfo == null) {
                    throw new UnauthorizedException("Token Google không hợp lệ");
                }
                String aud = String.valueOf(tokenInfo.getOrDefault("aud", ""));
                String azp = String.valueOf(tokenInfo.getOrDefault("azp", ""));
                if (!googleClientId.equals(aud) && !googleClientId.equals(azp)) {
                    log.warn("Google token audience mismatch: aud={}, azp={}", aud, azp);
                    throw new UnauthorizedException("Token Google không thuộc ứng dụng này");
                }
            }

            Map<String, Object> payload = restClient
                    .get()
                    .uri("https://www.googleapis.com/oauth2/v3/userinfo")
                    .headers(headers -> headers.setBearerAuth(request.getAccessToken()))
                    .retrieve()
                    .body(typeRef);

            if (payload == null || !payload.containsKey("email")) {
                throw new UnauthorizedException("Invalid Access Token");
            }
            if (!Boolean.TRUE.equals(payload.get("email_verified"))) {
                throw new UnauthorizedException("Email Google chưa được xác minh");
            }

            String email = (String) payload.get("email");
            String name = (String) payload.get("name");

            User user = userRepository.findByEmailAndDeletedAtIsNull(email).orElse(null);

            if (user == null) {
                Role customerRole = roleRepository.findByNameAndDeletedAtIsNull("CUSTOMER")
                        .orElseGet(() -> roleRepository.save(Role.builder().name("CUSTOMER").build()));

                user = User.builder()
                        .email(email)
                        .password(passwordEncoder.encode(UUID.randomUUID().toString()))
                        .fullName(name)
                        .status("active")
                        .isEnabled(true)
                        .authProvider("GOOGLE")
                        .roles(Set.of(customerRole))
                        .build();

                user = userRepository.save(user);
            } else {
                validateExistingGoogleUser(user);
            }

            log.info("Người dùng {} ({}) đăng nhập Google thành công", user.getFullName(), user.getEmail());
            return tokenManagementService.buildAuthResponse(user, true);
        } catch (UnauthorizedException e) {
            throw e;
        } catch (Exception e) {
            log.error("Google login failed", e);
            throw new UnauthorizedException("Đăng nhập bằng Google thất bại: " + e.getMessage());
        }
    }

    void validateExistingGoogleUser(User user) {
        if (Boolean.FALSE.equals(user.getIsEnabled()) || !user.isAccountNonLocked()) {
            throw new UnauthorizedException("Tài khoản đã bị khóa hoặc vô hiệu hóa");
        }
        String primaryRole = AuthResponse.UserInfo.resolvePrimaryRole(user);
        if (AuthResponse.UserInfo.isAdministrativeRole(primaryRole)) {
            throw new UnauthorizedException("Tài khoản quản trị phải đăng nhập bằng mật khẩu và xác thực 2FA");
        }
    }
}
