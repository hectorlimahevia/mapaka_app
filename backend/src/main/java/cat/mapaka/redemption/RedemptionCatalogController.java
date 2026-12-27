package cat.mapaka.redemption;

import cat.mapaka.common.DomainException;
import cat.mapaka.family.Family;
import cat.mapaka.family.FamilyAccessService;
import cat.mapaka.security.AuthenticatedUser;
import cat.mapaka.user.UserRepository;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@PreAuthorize("hasRole('PARENT')")
public class RedemptionCatalogController {

    private final RedemptionCatalogService redemptionCatalogService;
    private final RedemptionCatalogItemRepository catalogItemRepository;
    private final FamilyAccessService familyAccessService;
    private final UserRepository userRepository;

    public RedemptionCatalogController(
            RedemptionCatalogService redemptionCatalogService,
            RedemptionCatalogItemRepository catalogItemRepository,
            FamilyAccessService familyAccessService,
            UserRepository userRepository) {
        this.redemptionCatalogService = redemptionCatalogService;
        this.catalogItemRepository = catalogItemRepository;
        this.familyAccessService = familyAccessService;
        this.userRepository = userRepository;
    }

    @GetMapping("/api/families/{familyId}/redemption-catalog")
    public List<RedemptionCatalogItemResponse> list(
            @PathVariable UUID familyId, @AuthenticationPrincipal AuthenticatedUser user) {
        familyAccessService.requireParentAccess(familyId, user);
        return redemptionCatalogService.list(familyId);
    }

    @PostMapping("/api/families/{familyId}/redemption-catalog")
    public RedemptionCatalogItemResponse create(
            @PathVariable UUID familyId, @Valid @RequestBody RedemptionCatalogRequest request,
            @AuthenticationPrincipal AuthenticatedUser user) {
        Family family = familyAccessService.requireParentAccess(familyId, user);
        return redemptionCatalogService.create(family, userRepository.getReferenceById(user.userId()), request);
    }

    @PutMapping("/api/redemption-catalog/{id}")
    public RedemptionCatalogItemResponse update(
            @PathVariable UUID id, @Valid @RequestBody RedemptionCatalogRequest request,
            @AuthenticationPrincipal AuthenticatedUser user) {
        return redemptionCatalogService.update(requireItemInFamily(id, user), request);
    }

    @DeleteMapping("/api/redemption-catalog/{id}")
    public void deactivate(@PathVariable UUID id, @AuthenticationPrincipal AuthenticatedUser user) {
        redemptionCatalogService.deactivate(requireItemInFamily(id, user));
    }

    private RedemptionCatalogItem requireItemInFamily(UUID id, AuthenticatedUser user) {
        RedemptionCatalogItem item = catalogItemRepository.findById(id)
                .filter(RedemptionCatalogItem::isActive)
                .orElseThrow(() -> new DomainException("REDEMPTION_ITEM_NOT_FOUND", HttpStatus.NOT_FOUND, "Bescanvi no trobat"));
        if (!item.getFamily().getId().equals(user.familyId())) {
            throw new DomainException("ACCESS_DENIED", HttpStatus.FORBIDDEN, "No pots gestionar el catàleg d'una altra família");
        }
        return item;
    }
}
