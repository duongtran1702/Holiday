package atmin.modules.user.service;

import atmin.common.exception.DuplicateResourceException;
import atmin.modules.auth.service.IAuthEmailService;
import atmin.modules.auth.service.ITokenManagementService;
import atmin.modules.user.dto.CreateStaffRequest;
import atmin.modules.user.dto.CustomerResponseDTO;
import atmin.modules.user.dto.StaffResponseDTO;
import atmin.modules.user.entity.Permission;
import atmin.modules.user.entity.Role;
import atmin.modules.user.entity.User;
import atmin.modules.user.repository.PermissionRepository;
import atmin.modules.user.repository.RoleRepository;
import atmin.modules.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Service
@RequiredArgsConstructor
public class AdminUserServiceImpl implements AdminUserService {

    private static final String LOCKED_USER_PREFIX = "locked_user:";
    private static final Duration LOCKED_USER_TTL = Duration.ofMinutes(5);

    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final PermissionRepository permissionRepository;
    private final PasswordEncoder passwordEncoder;
    private final IAuthEmailService emailService;
    private final ITokenManagementService tokenManagementService;
    private final StringRedisTemplate stringRedisTemplate;
    private final AuditLogService auditLogService;

    @Override
    @Transactional
    public void createStaff(CreateStaffRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("Dữ liệu tạo tài khoản không được để trống");
        }
        if (userRepository.existsByEmailAndDeletedAtIsNull(request.getEmail())) {
            throw new DuplicateResourceException("Email đã tồn tại: " + request.getEmail());
        }
        String phone = request.getPhoneNumber();
        if (phone != null && phone.isBlank()) {
            phone = null;
        }

        if (phone != null && userRepository.existsByPhoneNumberAndDeletedAtIsNull(phone)) {
            throw new DuplicateResourceException("Số điện thoại đã được sử dụng: " + phone);
        }

        Role staffRole = roleRepository.findByNameAndDeletedAtIsNull("STAFF")
                .orElseGet(() -> roleRepository.save(Role.builder().name("STAFF").build()));

        // Sinh ngẫu nhiên mật khẩu 8 ký tự
        String rawPassword = UUID.randomUUID().toString().replace("-", "").substring(0, 8);

        User staffUser = User.builder()
                .email(request.getEmail())
                .password(passwordEncoder.encode(rawPassword))
                .fullName(request.getFullName())
                .phoneNumber(phone)
                .status("ACTIVE")
                .isEnabled(true)
                .mustChangePassword(true)
                .roles(Set.of(staffRole))
                .build();

        userRepository.save(staffUser);
        auditLogService.recordLocalAudit("STAFF_CREATED", "USER", staffUser.getId(),
                "Tạo tài khoản nhân viên " + staffUser.getEmail());

        // Gửi email chứa mật khẩu
        emailService.sendNewStaffEmail(staffUser.getEmail(), staffUser.getFullName(), rawPassword);
    }

    @Override
    @Transactional(readOnly = true)
    public List<StaffResponseDTO> getAllStaffs() {
        return userRepository.findAll().stream()
                .filter(user -> user.getDeletedAt() == null && user.getRoles() != null
                        && user.getRoles().stream().anyMatch(role -> isStaffRole(role.getName())))
                .map(user -> {
                    List<String> perms = user.getRoles().stream()
                            .flatMap(role -> role.getPermissions() == null
                                    ? Stream.empty()
                                    : role.getPermissions().stream())
                            .map(Permission::getName)
                            .distinct()
                            .collect(Collectors.toList());

                    return StaffResponseDTO.builder()
                            .id(user.getId())
                            .fullName(user.getFullName())
                            .email(user.getEmail())
                            .phoneNumber(user.getPhoneNumber())
                            .status(Boolean.TRUE.equals(user.getIsEnabled()) ? "active" : "inactive")
                            .permissions(perms)
                            .build();
                })
                .collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    public List<CustomerResponseDTO> getAllCustomers() {
        return userRepository.findByRoles_NameAndDeletedAtIsNull("CUSTOMER").stream()
                .map(user -> CustomerResponseDTO.builder()
                        .id(user.getId())
                        .fullName(user.getFullName())
                        .email(user.getEmail())
                        .phoneNumber(user.getPhoneNumber())
                        .status(Boolean.TRUE.equals(user.getIsEnabled()) ? "active" : "inactive")
                        .build())
                .collect(Collectors.toList());
    }

    @Override
    @Transactional
    public void toggleUserStatus(String id) {
        User user = userRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Không tìm thấy người dùng"));
        boolean current = Boolean.TRUE.equals(user.getIsEnabled());
        boolean nextEnabled = !current;
        user.setIsEnabled(nextEnabled);
        user.setStatus(nextEnabled ? "ACTIVE" : "LOCKED");
        userRepository.save(user);

        if (!nextEnabled) {
            stringRedisTemplate.opsForValue().set(LOCKED_USER_PREFIX + user.getId(), "1", LOCKED_USER_TTL);
            tokenManagementService.revokeAllUserTokens(user);
            auditLogService.recordLocalAudit("USER_LOCKED", "USER", user.getId(),
                    "Khóa tài khoản " + user.getEmail());
        } else {
            stringRedisTemplate.delete(LOCKED_USER_PREFIX + user.getId());
            auditLogService.recordLocalAudit("USER_UNLOCKED", "USER", user.getId(),
                    "Mở khóa tài khoản " + user.getEmail());
        }
    }

    @Override
    @Transactional
    public void updateStaffPermissions(String id, List<String> permissions) {
        User user = userRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Không tìm thấy nhân viên"));

        boolean isStaff = user.getRoles() != null
                && user.getRoles().stream().anyMatch(role -> isStaffRole(role.getName()));
        if (!isStaff) {
            throw new IllegalArgumentException("Chỉ có thể cập nhật quyền cho tài khoản nhân viên");
        }

        List<String> requestedPermissions = permissions == null ? List.of() : permissions.stream().distinct().toList();
        List<Permission> allPerms = permissionRepository.findAll();
        Set<String> validPermissionNames = allPerms.stream()
                .map(Permission::getName)
                .collect(Collectors.toSet());
        List<String> invalidPermissions = requestedPermissions.stream()
                .filter(permission -> !validPermissionNames.contains(permission))
                .toList();
        if (!invalidPermissions.isEmpty()) {
            throw new IllegalArgumentException("Quyền không hợp lệ: " + String.join(", ", invalidPermissions));
        }

        Role staffRole = roleRepository.findByNameAndDeletedAtIsNull("STAFF")
                .orElseGet(() -> roleRepository.save(Role.builder().name("STAFF").build()));

        String roleName = "ROLE_STAFF_" + id;
        Role customRole = roleRepository.findByNameAndDeletedAtIsNull(roleName)
                .orElseGet(() -> roleRepository.save(Role.builder().name(roleName).build()));

        Set<Permission> assignedPerms = allPerms.stream()
                .filter(p -> requestedPermissions.contains(p.getName()))
                .collect(Collectors.toSet());

        customRole.setPermissions(assignedPerms);
        roleRepository.save(customRole);

        Set<Role> assignedRoles = new HashSet<>();
        assignedRoles.add(staffRole);
        assignedRoles.add(customRole);
        user.setRoles(assignedRoles);
        userRepository.save(user);

        auditLogService.recordLocalAudit("STAFF_PERMISSIONS_UPDATED", "USER", user.getId(),
                "Cập nhật " + requestedPermissions.size() + " quyền cho " + user.getEmail());
    }

    private boolean isStaffRole(String roleName) {
        return roleName != null
                && (roleName.equalsIgnoreCase("STAFF") || roleName.toUpperCase().startsWith("ROLE_STAFF_"));
    }
}
