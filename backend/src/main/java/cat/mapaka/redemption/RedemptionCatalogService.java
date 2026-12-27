package cat.mapaka.redemption;

import cat.mapaka.common.DomainException;
import cat.mapaka.family.Family;
import cat.mapaka.user.User;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/** Catàleg de bescanvis d'una família (Prompt 17). Comença buit: cap ítem precarregat. */
@Service
public class RedemptionCatalogService {

    private final RedemptionCatalogItemRepository catalogItemRepository;

    public RedemptionCatalogService(RedemptionCatalogItemRepository catalogItemRepository) {
        this.catalogItemRepository = catalogItemRepository;
    }

    /** Només els ítems actius: els donats de baixa queden únicament com a referència de l'historial. */
    @Transactional(readOnly = true)
    public List<RedemptionCatalogItemResponse> list(UUID familyId) {
        return catalogItemRepository.findByFamilyIdAndActiveTrueOrderByCreatedAt(familyId).stream()
                .map(RedemptionCatalogItemResponse::from)
                .toList();
    }

    @Transactional
    public RedemptionCatalogItemResponse create(Family family, User user, RedemptionCatalogRequest request) {
        RedemptionCatalogItem item = RedemptionCatalogItem.builder().family(family).createdBy(user).active(true).build();
        return save(item, request);
    }

    @Transactional
    public RedemptionCatalogItemResponse update(RedemptionCatalogItem item, RedemptionCatalogRequest request) {
        return save(item, request);
    }

    /** Mai un DELETE físic: un ítem pot tenir historial a redemption_items. */
    @Transactional
    public void deactivate(RedemptionCatalogItem item) {
        item.setActive(false);
        catalogItemRepository.save(item);
    }

    private RedemptionCatalogItemResponse save(RedemptionCatalogItem item, RedemptionCatalogRequest request) {
        requireValidValue(request);
        item.setName(request.name().trim());
        item.setIcon(request.icon());
        item.setItemType(request.itemType());
        item.setPointsCost(request.pointsCost());
        item.setMoneyAmount(request.itemType() == RedemptionItemType.MONEY ? request.moneyAmount() : null);
        item.setScreenMinutes(request.itemType() == RedemptionItemType.SCREEN_TIME ? request.screenMinutes() : null);
        return RedemptionCatalogItemResponse.from(catalogItemRepository.save(item));
    }

    private void requireValidValue(RedemptionCatalogRequest request) {
        boolean valid = switch (request.itemType()) {
            case MONEY -> request.moneyAmount() != null && request.moneyAmount().compareTo(BigDecimal.ZERO) > 0;
            case SCREEN_TIME -> request.screenMinutes() != null && request.screenMinutes() > 0;
            case ACTIVITY -> true;
        };
        if (!valid) {
            throw new DomainException("INVALID_REDEMPTION_ITEM", HttpStatus.BAD_REQUEST,
                    "Un bescanvi de diners o de pantalla necessita un import superior a 0");
        }
    }
}
