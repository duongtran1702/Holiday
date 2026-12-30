package atmin.modules.auth.service;

import atmin.common.exception.UnauthorizedException;
import atmin.modules.auth.dto.AuthResponse;
import atmin.modules.auth.dto.GoogleLoginRequest;
import atmin.modules.user.entity.Role;
import atmin.modules.user.entity.User;
import atmin.modules.user.repository.RoleRepository;
import atmin.modules.user.repository.UserRepository;
import com.google.api.client.googleapis.auth.oauth2.GoogleIdToken;
import com.google.api.client.googleapis.auth.oauth2.GoogleIdTokenVerifier;
import com.google.api.client.http.javanet.NetHttpTransport;
import com.google.api.client.json.gson.GsonFactory;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collections;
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

    @Value("${google.client-id:}")
    private String googleClientId;

    @Override
    @Transactional
    public AuthResponse loginWithGoogle(GoogleLoginRequest request) {
        if (googleClientId == null || googleClientId.isBlank()) {
            throw new UnauthorizedException("Google Client ID chưa được cấu hình");
        }
        try {
            GoogleIdTokenVerifier verifier = new GoogleIdTokenVerifier.Builder(
                    new NetHttpTransport(),
                    GsonFactory.getDefaultInstance())
                    .setAudience(Collections.singletonList(googleClientId.trim()))
                    .build();

            GoogleIdToken idToken = verifier.verify(request.getIdToken());
            if (idToken == null) {
                throw new UnauthorizedException("Google ID Token không hợp lệ hoặc không khớp ứng dụng");
            }

            GoogleIdToken.Payload payload = idToken.getPayload();
            String email = payload.getEmail();
            if (email == null || email.isBlank()) {
                throw new UnauthorizedException("Không lấy được email từ Google ID Token");
            }
            if (!Boolean.TRUE.equals(payload.getEmailVerified())) {
                throw new UnauthorizedException("Email Google chưa được xác minh");
            }

            String name = payload.get("name") instanceof String s && !s.isBlank() ? s : email;

            User user = userRepository.findByEmailAndDeletedAtIsNull(email).orElse(null);

            if (user == null) {
                Role customerRole = roleRepository.findByNameAndDeletedAtIsNull("CUSTOMER")
                        .orElseGet(() -> roleRepository.save(Role.builder().name("CUSTOMER").build()));

                user = User.builder()
                        .email(email)
                        .password(passwordEncoder.encode(UUID.randomUUID().toString()))
                        .fullName(name)
                        .status("ACTIVE")
                        .isEnabled(true)
                        .authProvider("GOOGLE")
                        .roles(Set.of(customerRole))
                        .build();

                user = userRepository.save(user);
            } else {
                validateExistingGoogleUser(user);
            }

            log.info("Người dùng {} ({}) đăng nhập Google ID Token thành công", user.getFullName(), user.getEmail());
            return tokenManagementService.buildAuthResponse(user, true);
        } catch (UnauthorizedException e) {
            throw e;
        } catch (Exception e) {
            log.error("Google ID Token login failed", e);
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
