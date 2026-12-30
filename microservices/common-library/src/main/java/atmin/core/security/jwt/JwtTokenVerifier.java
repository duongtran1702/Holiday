package atmin.core.security.jwt;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.MalformedJwtException;
import io.jsonwebtoken.UnsupportedJwtException;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import io.jsonwebtoken.security.SignatureException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import javax.crypto.SecretKey;
import java.math.BigInteger;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.Key;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.spec.RSAPublicKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.time.Duration;
import java.util.Base64;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Shared JWT verification and claim extraction component used by Gateway and downstream services.
 * Supports asymmetric RS256 (via PEM public key or JWKS endpoint) and HMAC HS256 during transition.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class JwtTokenVerifier {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final HttpClient HTTP_CLIENT = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(2))
            .build();
    private static final long JWKS_CACHE_TTL_MS = 5 * 60 * 1000L;

    protected final JwtProperties jwtProperties;

    private final ConcurrentHashMap<String, PublicKey> jwksCache = new ConcurrentHashMap<>();
    private volatile long jwksLastLoadedAt = 0L;
    private volatile PublicKey cachedStaticPublicKey;

    protected Key signingKey() {
        byte[] keyBytes = Decoders.BASE64.decode(jwtProperties.getSecretKey());
        return Keys.hmacShaKeyFor(keyBytes);
    }

    protected Claims extractClaimsJws(String token) {
        JwtHeader header = parseHeader(token);
        String alg = header.alg();
        if (alg != null && alg.startsWith("RS")) {
            PublicKey rsaKey = resolveRsaPublicKey(header.kid());
            return Jwts.parser()
                    .verifyWith(rsaKey)
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();
        }
        if (alg != null && alg.startsWith("HS")
                && jwtProperties.getSecretKey() != null
                && !jwtProperties.getSecretKey().isBlank()) {
            return Jwts.parser()
                    .verifyWith((SecretKey) signingKey())
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();
        }
        throw new JwtException("Unsupported or unconfigured JWT algorithm: " + alg);
    }

    public Claims validateAndExtractClaims(String token) {
        try {
            Claims claims = extractClaimsJws(token);
            String type = claims.get("type", String.class);
            if (!"access_token".equals(type)) {
                throw new JwtException("Invalid token type. Expected access_token");
            }
            return claims;
        } catch (ExpiredJwtException e) {
            throw new JwtException("Token has expired");
        } catch (SignatureException | MalformedJwtException e) {
            throw new JwtException("Signature or structure not valid");
        } catch (UnsupportedJwtException e) {
            throw new JwtException("Unsupported token type");
        } catch (IllegalArgumentException e) {
            throw new JwtException("Invalid token argument");
        }
    }

    public void validateAccessToken(String token) {
        validateAndExtractClaims(token);
    }

    public String getUsernameFromToken(String token) {
        return extractClaimsJws(token).getSubject();
    }

    @SuppressWarnings("unchecked")
    public List<String> getRolesFromToken(String token) {
        return extractClaimsJws(token).get("roles", List.class);
    }

    @SuppressWarnings("unchecked")
    public List<String> getPermissionsFromToken(String token) {
        List<String> permissions = extractClaimsJws(token).get("permissions", List.class);
        return permissions == null ? List.of() : permissions;
    }

    public Date getExpirationDateFromToken(String token) {
        return extractClaimsJws(token).getExpiration();
    }

    public Date getIssuedAtFromToken(String token) {
        return extractClaimsJws(token).getIssuedAt();
    }

    protected PublicKey resolveRsaPublicKey(String kid) {
        String jwksUri = jwtProperties.getJwksUri();
        if (jwksUri != null && !jwksUri.isBlank()) {
            long now = System.currentTimeMillis();
            if (now - jwksLastLoadedAt > JWKS_CACHE_TTL_MS || (kid != null && !jwksCache.containsKey(kid))) {
                refreshJwks(jwksUri);
            }
            PublicKey key = (kid != null)
                    ? jwksCache.get(kid)
                    : jwksCache.values().stream().findFirst().orElse(null);
            if (key != null) {
                return key;
            }
        }

        if (jwtProperties.getPublicKey() != null && !jwtProperties.getPublicKey().isBlank()) {
            if (cachedStaticPublicKey == null) {
                cachedStaticPublicKey = parsePemPublicKey(jwtProperties.getPublicKey());
            }
            return cachedStaticPublicKey;
        }

        throw new JwtException("RSA public key or JWKS is not configured for RS256 verification");
    }

    private synchronized void refreshJwks(String jwksUri) {
        try {
            HttpRequest.Builder reqBuilder = HttpRequest.newBuilder(URI.create(jwksUri))
                    .timeout(Duration.ofSeconds(2))
                    .GET();
            String internalKey = jwtProperties.getJwksInternalKey();
            if (internalKey != null && !internalKey.isBlank()) {
                reqBuilder.header("X-Internal-Key", internalKey);
            }
            HttpRequest request = reqBuilder.build();
            HttpResponse<String> response = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                log.warn("[JWKS] Failed to fetch JWKS from {}: HTTP {}", jwksUri, response.statusCode());
                return;
            }
            Map<String, Object> body = JSON.readValue(response.body(), new TypeReference<>() {});
            Object keysObj = body.get("keys");
            if (!(keysObj instanceof List<?> keys)) {
                return;
            }
            for (Object entry : keys) {
                if (!(entry instanceof Map<?, ?> jwk)) {
                    continue;
                }
                if (!"RSA".equals(jwk.get("kty"))) {
                    continue;
                }
                String n = (String) jwk.get("n");
                String e = (String) jwk.get("e");
                String kid = (String) jwk.get("kid");
                if (n == null || e == null) {
                    continue;
                }
                PublicKey pub = buildRsaKey(n, e);
                jwksCache.put(kid != null ? kid : "_default", pub);
            }
            jwksLastLoadedAt = System.currentTimeMillis();
        } catch (Exception ex) {
            log.warn("[JWKS] Error refreshing JWKS from {}: {}", jwksUri, ex.getMessage());
        }
    }

    private static PublicKey buildRsaKey(String modulusB64Url, String exponentB64Url) throws Exception {
        byte[] nBytes = Base64.getUrlDecoder().decode(modulusB64Url);
        byte[] eBytes = Base64.getUrlDecoder().decode(exponentB64Url);
        RSAPublicKeySpec spec = new RSAPublicKeySpec(new BigInteger(1, nBytes), new BigInteger(1, eBytes));
        return KeyFactory.getInstance("RSA").generatePublic(spec);
    }

    private static PublicKey parsePemPublicKey(String rawKey) {
        try {
            String normalized = rawKey
                    .replace("-----BEGIN PUBLIC KEY-----", "")
                    .replace("-----END PUBLIC KEY-----", "")
                    .replaceAll("\\s+", "");
            byte[] der = Base64.getDecoder().decode(normalized);
            return KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(der));
        } catch (Exception ex) {
            throw new JwtException("Invalid RSA public key format", ex);
        }
    }

    private static JwtHeader parseHeader(String token) {
        if (token == null) {
            throw new JwtException("Token is null");
        }
        int dot = token.indexOf('.');
        if (dot <= 0) {
            throw new MalformedJwtException("Invalid JWT header structure");
        }
        try {
            byte[] decoded = Base64.getUrlDecoder().decode(token.substring(0, dot));
            Map<String, Object> map = JSON.readValue(decoded, new TypeReference<>() {});
            String alg = map.get("alg") instanceof String s ? s : null;
            String kid = map.get("kid") instanceof String s ? s : null;
            return new JwtHeader(alg, kid);
        } catch (Exception ex) {
            throw new MalformedJwtException("Cannot parse JWT header", ex);
        }
    }

    private record JwtHeader(String alg, String kid) {}
}
