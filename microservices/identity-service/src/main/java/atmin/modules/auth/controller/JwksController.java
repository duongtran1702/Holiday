package atmin.modules.auth.controller;

import atmin.core.security.jwt.RsaKeyManager;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequiredArgsConstructor
public class JwksController {

    private final RsaKeyManager rsaKeyManager;

    @GetMapping({"/api/v1/internal/.well-known/jwks.json", "/internal/.well-known/jwks.json"})
    public Map<String, Object> getJwks() {
        return rsaKeyManager.toJwkSet();
    }
}
