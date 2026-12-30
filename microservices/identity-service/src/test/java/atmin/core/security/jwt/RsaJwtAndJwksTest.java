package atmin.core.security.jwt;

import atmin.modules.user.entity.Permission;
import atmin.modules.user.entity.Role;
import atmin.modules.user.entity.User;
import io.jsonwebtoken.Claims;
import org.junit.jupiter.api.Test;

import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class RsaJwtAndJwksTest {

    @Test
    @SuppressWarnings("unchecked")
    void shouldSignWithRs256ExposeJwksAndVerifyWithPublicKey() {
        JwtProperties issuerProps = new JwtProperties();
        issuerProps.setKeyId("test-kid-1");
        issuerProps.setAccessExpiration(300_000L);

        RsaKeyManager rsaKeyManager = new RsaKeyManager(issuerProps);
        rsaKeyManager.init();

        JwtProvider provider = new JwtProvider(issuerProps, rsaKeyManager);

        User user = User.builder()
                .id("user-uuid-123")
                .email("staff@holiday.com")
                .roles(Set.of(Role.builder()
                        .name("STAFF")
                        .permissions(Set.of(Permission.builder().name("VIEW_ORDERS").build()))
                        .build()))
                .directPermissions(Set.of(Permission.builder().name("UPDATE_ORDERS").build()))
                .build();

        String token = provider.generateAccessToken(user);
        assertNotNull(token);

        // Verify JWK Set structure
        Map<String, Object> jwkSet = rsaKeyManager.toJwkSet();
        List<Map<String, Object>> keys = (List<Map<String, Object>>) jwkSet.get("keys");
        assertEquals(1, keys.size());
        assertEquals("RS256", keys.getFirst().get("alg"));
        assertEquals("test-kid-1", keys.getFirst().get("kid"));

        // Verify token independently using only X.509 RSA public key (no private key or HS256 secret)
        JwtProperties verifierProps = new JwtProperties();
        verifierProps.setPublicKey(Base64.getEncoder().encodeToString(rsaKeyManager.getPublicKey().getEncoded()));
        JwtTokenVerifier verifier = new JwtTokenVerifier(verifierProps);

        Claims claims = verifier.validateAndExtractClaims(token);
        assertEquals("staff@holiday.com", claims.getSubject());
        assertEquals("user-uuid-123", claims.get("uid", String.class));
        assertNotNull(claims.getId());
        List<String> perms = claims.get("permissions", List.class);
        assertTrue(perms.containsAll(List.of("VIEW_ORDERS", "UPDATE_ORDERS")));
    }
}
