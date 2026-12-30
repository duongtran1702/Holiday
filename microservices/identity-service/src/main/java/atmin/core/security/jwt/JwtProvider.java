package atmin.core.security.jwt;

import atmin.modules.user.entity.Permission;
import atmin.modules.user.entity.Role;
import atmin.modules.user.entity.User;
import io.jsonwebtoken.Jwts;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

import java.security.PublicKey;
import java.util.Date;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

@Component
@Primary
public class JwtProvider extends JwtTokenVerifier {

    private final RsaKeyManager rsaKeyManager;

    public JwtProvider(JwtProperties jwtProperties, RsaKeyManager rsaKeyManager) {
        super(jwtProperties);
        this.rsaKeyManager = rsaKeyManager;
    }

    @Override
    protected PublicKey resolveRsaPublicKey(String kid) {
        return rsaKeyManager.getPublicKey();
    }

    public String generateAccessToken(User user) {
        long nowMillis = System.currentTimeMillis();
        Date issuedDate = new Date(nowMillis);
        Date expirationDate = new Date(nowMillis + jwtProperties.getAccessExpiration());

        List<String> roles = user.getRoles() == null ? List.of() : user.getRoles().stream()
                .map(Role::getName)
                .toList();

        Stream<Permission> rolePermissions = user.getRoles() == null ? Stream.empty() : user.getRoles().stream()
                .flatMap(role -> role.getPermissions() == null ? Stream.empty() : role.getPermissions().stream());
        Stream<Permission> directPermissions = user.getDirectPermissions() == null
                ? Stream.empty()
                : user.getDirectPermissions().stream();

        List<String> permissions = Stream.concat(rolePermissions, directPermissions)
                .map(Permission::getName)
                .distinct()
                .toList();

        return Jwts.builder()
                .header().keyId(rsaKeyManager.getKeyId()).and()
                .id(UUID.randomUUID().toString())
                .subject(user.getUsername())
                .claim("uid", user.getId())
                .claim("email", user.getEmail())
                .claim("roles", roles)
                .claim("permissions", permissions)
                .claim("type", "access_token")
                .signWith(rsaKeyManager.getPrivateKey(), Jwts.SIG.RS256)
                .issuedAt(issuedDate)
                .expiration(expirationDate)
                .compact();
    }
}
