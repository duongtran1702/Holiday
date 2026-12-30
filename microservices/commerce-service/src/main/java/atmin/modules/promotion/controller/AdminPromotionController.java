package atmin.modules.promotion.controller;

import atmin.modules.promotion.dto.PromotionCreateReq;
import atmin.modules.promotion.dto.PromotionDTO;
import atmin.modules.promotion.service.PromotionService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/admin/promotions")
@RequiredArgsConstructor
public class AdminPromotionController {

    private final PromotionService promotionService;

    @GetMapping
    @PreAuthorize("hasAuthority('VIEW_PROMOTIONS')")
    public ResponseEntity<List<PromotionDTO>> getAllPromotions() {
        return ResponseEntity.ok(promotionService.getAllPromotions());
    }

    @PostMapping
    @PreAuthorize("hasAuthority('CREATE_PROMOTIONS')")
    public ResponseEntity<PromotionDTO> createPromotion(
            @Valid @RequestBody PromotionCreateReq req,
            Authentication authentication) {
        return ResponseEntity.ok(promotionService.createPromotion(req, resolveActor(authentication)));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('UPDATE_PROMOTIONS')")
    public ResponseEntity<PromotionDTO> updatePromotion(
            @PathVariable String id,
            @Valid @RequestBody PromotionCreateReq req,
            Authentication authentication) {
        return ResponseEntity.ok(promotionService.updatePromotion(id, req, resolveActor(authentication)));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('DELETE_PROMOTIONS')")
    public ResponseEntity<Void> deletePromotion(
            @PathVariable String id,
            Authentication authentication) {
        promotionService.deletePromotion(id, resolveActor(authentication));
        return ResponseEntity.noContent().build();
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize("hasAuthority('UPDATE_PROMOTIONS')")
    public ResponseEntity<Void> togglePromotionStatus(
            @PathVariable String id,
            Authentication authentication) {
        promotionService.togglePromotionStatus(id, resolveActor(authentication));
        return ResponseEntity.ok().build();
    }

    private String resolveActor(Authentication authentication) {
        return authentication != null && authentication.getName() != null
                ? authentication.getName()
                : "SYSTEM";
    }
}
