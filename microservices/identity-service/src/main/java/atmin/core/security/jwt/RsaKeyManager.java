package atmin.core.security.jwt;

import jakarta.annotation.PostConstruct;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.math.BigInteger;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.interfaces.RSAPrivateCrtKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.RSAPublicKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import java.util.List;
import java.util.Map;

/**
 * Manages the RSA keypair used by identity-service to sign RS256 access tokens
 * and publishes public JWK metadata for downstream verification.
 */
@Component
@RequiredArgsConstructor
@Slf4j
@Getter
public class RsaKeyManager {

    private final JwtProperties jwtProperties;

    private PrivateKey privateKey;
    private RSAPublicKey publicKey;
    private String keyId;

    @PostConstruct
    public void init() {
        this.keyId = (jwtProperties.getKeyId() != null && !jwtProperties.getKeyId().isBlank())
                ? jwtProperties.getKeyId()
                : "holiday-rsa-1";

        String configuredPrivate = jwtProperties.getRsaPrivateKey();
        String configuredPublic = jwtProperties.getPublicKey();

        if (configuredPrivate != null && !configuredPrivate.isBlank()) {
            this.privateKey = parsePrivateKey(configuredPrivate);
            if (configuredPublic != null && !configuredPublic.isBlank()) {
                this.publicKey = parsePublicKey(configuredPublic);
            } else if (this.privateKey instanceof RSAPrivateCrtKey crt) {
                this.publicKey = derivePublicKey(crt);
            } else {
                throw new IllegalStateException("jwt.public-key must be set when private key is not RSA CRT");
            }
            log.info("[JWT] Initialized configured RSA keypair (kid={})", this.keyId);
            return;
        }

        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            KeyPair keyPair = generator.generateKeyPair();
            this.privateKey = keyPair.getPrivate();
            this.publicKey = (RSAPublicKey) keyPair.getPublic();
            log.warn("[JWT] jwt.rsa-private-key is not set; generated ephemeral 2048-bit RSA keypair (kid={}). "
                    + "Configure JWT_RSA_PRIVATE_KEY in production so tokens stay valid across restarts.", this.keyId);
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to initialize RSA keypair", ex);
        }
    }

    public Map<String, Object> toJwkSet() {
        Map<String, Object> jwk = Map.of(
                "kty", "RSA",
                "use", "sig",
                "alg", "RS256",
                "kid", keyId,
                "n", base64UrlUnsigned(publicKey.getModulus()),
                "e", base64UrlUnsigned(publicKey.getPublicExponent())
        );
        return Map.of("keys", List.of(jwk));
    }

    private static String base64UrlUnsigned(BigInteger value) {
        byte[] bytes = value.toByteArray();
        if (bytes.length > 1 && bytes[0] == 0) {
            byte[] stripped = new byte[bytes.length - 1];
            System.arraycopy(bytes, 1, stripped, 0, stripped.length);
            bytes = stripped;
        }
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static PrivateKey parsePrivateKey(String raw) {
        try {
            String normalized = raw
                    .replace("-----BEGIN PRIVATE KEY-----", "")
                    .replace("-----END PRIVATE KEY-----", "")
                    .replaceAll("\\s+", "");
            byte[] der = Base64.getDecoder().decode(normalized);
            return KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(der));
        } catch (Exception ex) {
            throw new IllegalStateException("Invalid jwt.rsa-private-key (expected PKCS#8 PEM/Base64)", ex);
        }
    }

    private static RSAPublicKey parsePublicKey(String raw) {
        try {
            String normalized = raw
                    .replace("-----BEGIN PUBLIC KEY-----", "")
                    .replace("-----END PUBLIC KEY-----", "")
                    .replaceAll("\\s+", "");
            byte[] der = Base64.getDecoder().decode(normalized);
            return (RSAPublicKey) KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(der));
        } catch (Exception ex) {
            throw new IllegalStateException("Invalid jwt.public-key (expected X.509 PEM/Base64)", ex);
        }
    }

    private static RSAPublicKey derivePublicKey(RSAPrivateCrtKey crt) {
        try {
            RSAPublicKeySpec spec = new RSAPublicKeySpec(crt.getModulus(), crt.getPublicExponent());
            return (RSAPublicKey) KeyFactory.getInstance("RSA").generatePublic(spec);
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to derive RSA public key from CRT private key", ex);
        }
    }
}
