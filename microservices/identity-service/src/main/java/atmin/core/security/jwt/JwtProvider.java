package atmin.core.security.jwt;

import atmin.modules.user.entity.Permission;
import atmin.modules.user.entity.Role;
import atmin.modules.user.entity.User;
import io.jsonwebtoken.Jwts;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

import java.util.Date;
import java.util.List;
import java.util.stream.Stream;

@Component
@Primary
public class JwtProvider extends JwtTokenVerifier {

    public JwtProvider(JwtProperties jwtProperties) {
        super(jwtProperties);
    }

    public String generateAccessToken(User user) {
        long nowMillis = System.currentTimeMillis();
        Date issuedDate = new Date(nowMillis);
        Date expirationDate = new Date(nowMillis + jwtProperties.getAccessExpiration());

        List<String> roles = user.getRoles() == null ? List.of() : user.getRoles().stream()
                .map(Role::getName).toList();
        List<String> permissions = user.getRoles() == null ? List.of() : user.getRoles().stream()
                .flatMap(role -> role.getPermissions() == null ? Stream.empty() : role.getPermissions().stream())
                .map(Permission::getName)
                .distinct()
                .toList();

        return Jwts.builder()
                .subject(user.getUsername())
                .claim("roles", roles)
                .claim("permissions", permissions)
                .claim("type", "access_token")
                .signWith(signingKey())
                .issuedAt(issuedDate)
                .expiration(expirationDate)
                .compact();
    }
}
