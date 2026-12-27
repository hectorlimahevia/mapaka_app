package cat.mapaka.redemption;

import cat.mapaka.child.ChildAccessService;
import cat.mapaka.child.ChildProfile;
import cat.mapaka.common.DomainException;
import cat.mapaka.family.FamilyAccessService;
import cat.mapaka.security.AuthenticatedUser;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
public class RedemptionController {

    private final ChildAccessService childAccessService;
    private final FamilyAccessService familyAccessService;
    private final RedemptionService redemptionService;
    private final RedemptionCatalogService redemptionCatalogService;
    private final RedemptionItemRepository redemptionItemRepository;

    public RedemptionController(
            ChildAccessService childAccessService,
            FamilyAccessService familyAccessService,
            RedemptionService redemptionService,
            RedemptionCatalogService redemptionCatalogService,
            RedemptionItemRepository redemptionItemRepository) {
        this.childAccessService = childAccessService;
        this.familyAccessService = familyAccessService;
        this.redemptionService = redemptionService;
        this.redemptionCatalogService = redemptionCatalogService;
        this.redemptionItemRepository = redemptionItemRepository;
    }

    /** Catàleg actiu de la família, tal com el veu el fill. */
    @GetMapping("/api/children/{childId}/redemptions/catalog")
    public List<RedemptionCatalogItemResponse> catalog(
            @PathVariable UUID childId, @AuthenticationPrincipal AuthenticatedUser user) {
        ChildProfile child = childAccessService.requireAccess(childId, user);
        return redemptionCatalogService.list(child.getUser().getFamily().getId());
    }

    /** Només el propi fill bescanvia els seus punts: qui consta com a autor dels moviments és ell. */
    @PreAuthorize("hasRole('CHILD')")
    @PostMapping("/api/children/{childId}/redemptions")
    public RedemptionResponse redeem(
            @PathVariable UUID childId, @Valid @RequestBody RedeemRequest request,
            @AuthenticationPrincipal AuthenticatedUser user) {
        ChildProfile child = childAccessService.requireAccess(childId, user);
        return redemptionService.redeem(child, request.catalogItemIds(), child.getUser());
    }

    @GetMapping("/api/children/{childId}/redemptions")
    public List<RedemptionResponse> history(@PathVariable UUID childId, @AuthenticationPrincipal AuthenticatedUser user) {
        return redemptionService.history(childAccessService.requireAccess(childId, user));
    }

    @PreAuthorize("hasRole('PARENT')")
    @GetMapping("/api/families/{familyId}/redemption-items/pending")
    public List<PendingActivityResponse> pendingActivities(
            @PathVariable UUID familyId, @AuthenticationPrincipal AuthenticatedUser user) {
        familyAccessService.requireParentAccess(familyId, user);
        return redemptionService.pendingActivities(familyId);
    }

    @PreAuthorize("hasRole('PARENT')")
    @PatchMapping("/api/redemption-items/{id}/complete")
    public void complete(@PathVariable UUID id, @AuthenticationPrincipal AuthenticatedUser user) {
        RedemptionItem item = redemptionItemRepository.findByIdFetchFamily(id)
                .orElseThrow(() -> new DomainException("REDEMPTION_ITEM_NOT_FOUND", HttpStatus.NOT_FOUND, "Bescanvi no trobat"));
        if (!item.getRedemption().getChild().getUser().getFamily().getId().equals(user.familyId())) {
            throw new DomainException("ACCESS_DENIED", HttpStatus.FORBIDDEN, "No pots gestionar els bescanvis d'una altra família");
        }
        redemptionService.markActivityDone(item);
    }
}
