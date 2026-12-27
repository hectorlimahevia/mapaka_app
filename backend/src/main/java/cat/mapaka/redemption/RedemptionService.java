package cat.mapaka.redemption;

import cat.mapaka.allowance.MoneySplitCalculator;
import cat.mapaka.child.ChildProfile;
import cat.mapaka.child.ChildProfileRepository;
import cat.mapaka.common.DomainException;
import cat.mapaka.common.TransactionType;
import cat.mapaka.money.MoneySourceType;
import cat.mapaka.points.PointsSourceType;
import cat.mapaka.points.PointsTransaction;
import cat.mapaka.points.PointsTransactionRepository;
import cat.mapaka.screentime.ScreenSourceType;
import cat.mapaka.screentime.ScreenTimeTransaction;
import cat.mapaka.screentime.ScreenTimeTransactionRepository;
import cat.mapaka.user.User;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Bescanvi de punts (Prompt 17): autoservei del fill, sense aprovació de cap pare. Els punts,
 * els diners i la pantalla es mouen tots en una única transacció.
 */
@Service
public class RedemptionService {

    private final RedemptionRepository redemptionRepository;
    private final RedemptionItemRepository redemptionItemRepository;
    private final RedemptionCatalogItemRepository catalogItemRepository;
    private final PointsTransactionRepository pointsTransactionRepository;
    private final ScreenTimeTransactionRepository screenTimeTransactionRepository;
    private final ChildProfileRepository childProfileRepository;
    private final MoneySplitCalculator moneySplitCalculator;

    public RedemptionService(
            RedemptionRepository redemptionRepository,
            RedemptionItemRepository redemptionItemRepository,
            RedemptionCatalogItemRepository catalogItemRepository,
            PointsTransactionRepository pointsTransactionRepository,
            ScreenTimeTransactionRepository screenTimeTransactionRepository,
            ChildProfileRepository childProfileRepository,
            MoneySplitCalculator moneySplitCalculator) {
        this.redemptionRepository = redemptionRepository;
        this.redemptionItemRepository = redemptionItemRepository;
        this.catalogItemRepository = catalogItemRepository;
        this.pointsTransactionRepository = pointsTransactionRepository;
        this.screenTimeTransactionRepository = screenTimeTransactionRepository;
        this.childProfileRepository = childProfileRepository;
        this.moneySplitCalculator = moneySplitCalculator;
    }

    @Transactional
    public RedemptionResponse redeem(ChildProfile child, List<UUID> catalogItemIds, User actor) {
        childProfileRepository.findByIdForUpdate(child.getId());

        List<RedemptionCatalogItem> chosen = resolveCatalogItems(child, catalogItemIds);
        long total = chosen.stream().mapToLong(RedemptionCatalogItem::getPointsCost).sum();
        int balance = pointsTransactionRepository.balanceFor(child.getId());
        if (total > balance) {
            throw new DomainException("INSUFFICIENT_POINTS", HttpStatus.BAD_REQUEST,
                    "No hi ha prou punts per a aquest bescanvi");
        }
        int totalPoints = (int) total;

        Redemption redemption = redemptionRepository.saveAndFlush(
                Redemption.builder().child(child).totalPoints(totalPoints).build());

        // Un sol moviment pel total, no un per ítem: un bescanvi és un únic gest.
        pointsTransactionRepository.save(PointsTransaction.builder()
                .child(child).transactionType(TransactionType.DEBIT).points(totalPoints)
                .description(describe(chosen)).sourceType(PointsSourceType.REDEMPTION)
                .sourceId(redemption.getId()).createdBy(actor).build());

        List<RedemptionItem> items = new ArrayList<>();
        for (RedemptionCatalogItem catalogItem : chosen) {
            items.add(redeemItem(redemption, catalogItem, child, actor));
        }
        return RedemptionResponse.from(redemption, items, balance - totalPoints);
    }

    private RedemptionItem redeemItem(
            Redemption redemption, RedemptionCatalogItem catalogItem, ChildProfile child, User actor) {
        boolean immediate = catalogItem.getItemType() != RedemptionItemType.ACTIVITY;
        RedemptionItem item = redemptionItemRepository.save(RedemptionItem.builder()
                .redemption(redemption).catalogItem(catalogItem)
                .name(catalogItem.getName()).icon(catalogItem.getIcon()).itemType(catalogItem.getItemType())
                .pointsCost(catalogItem.getPointsCost()).moneyAmount(catalogItem.getMoneyAmount())
                .screenMinutes(catalogItem.getScreenMinutes())
                .status(immediate ? RedemptionItemStatus.DONE : RedemptionItemStatus.PENDING)
                .resolvedAt(immediate ? Instant.now() : null)
                .build());

        switch (item.getItemType()) {
            case MONEY -> moneySplitCalculator.apply(child, item.getMoneyAmount(), TransactionType.CREDIT,
                    MoneySourceType.REDEMPTION, item.getId(), item.getName(), actor);
            case SCREEN_TIME -> screenTimeTransactionRepository.save(ScreenTimeTransaction.builder()
                    .child(child).transactionType(TransactionType.CREDIT).minutes(item.getScreenMinutes())
                    .description(item.getName()).sourceType(ScreenSourceType.REDEMPTION).sourceId(item.getId())
                    .occurredOn(LocalDate.now(ZoneId.of(child.getUser().getFamily().getTimezone())))
                    .createdBy(actor).build());
            case ACTIVITY -> { } // res a acreditar: queda "a agendar" fins que un pare la marca com a feta
        }
        return item;
    }

    private List<RedemptionCatalogItem> resolveCatalogItems(ChildProfile child, List<UUID> catalogItemIds) {
        UUID familyId = child.getUser().getFamily().getId();
        List<UUID> ids = catalogItemIds.stream().distinct().toList();
        List<RedemptionCatalogItem> items = catalogItemRepository.findAllById(ids).stream()
                .filter(RedemptionCatalogItem::isActive)
                .filter(i -> i.getFamily().getId().equals(familyId))
                .toList();
        if (items.isEmpty() || items.size() != ids.size()) {
            throw new DomainException("REDEMPTION_ITEM_NOT_FOUND", HttpStatus.NOT_FOUND,
                    "Algun dels bescanvis triats ja no està disponible");
        }
        return items;
    }

    private String describe(List<RedemptionCatalogItem> items) {
        String names = items.stream().map(RedemptionCatalogItem::getName).collect(Collectors.joining(", "));
        return names.length() <= 255 ? names : names.substring(0, 254) + "…";
    }

    @Transactional(readOnly = true)
    public List<RedemptionResponse> history(ChildProfile child) {
        int balance = pointsTransactionRepository.balanceFor(child.getId());
        Map<UUID, List<RedemptionItem>> itemsByRedemption = redemptionItemRepository.findByChildId(child.getId()).stream()
                .collect(Collectors.groupingBy(i -> i.getRedemption().getId()));
        return redemptionRepository.findByChildIdOrderByCreatedAtDesc(child.getId()).stream()
                .map(r -> RedemptionResponse.from(r, itemsByRedemption.getOrDefault(r.getId(), List.of()), balance))
                .toList();
    }

    /** Diners i pantalla es resolen a l'instant, així que tot el que hi ha pendent són activitats. */
    @Transactional(readOnly = true)
    public List<PendingActivityResponse> pendingActivities(UUID familyId) {
        return redemptionItemRepository.findByFamilyIdAndStatus(familyId, RedemptionItemStatus.PENDING).stream()
                .map(PendingActivityResponse::from)
                .toList();
    }

    @Transactional
    public void markActivityDone(RedemptionItem item) {
        if (item.getItemType() != RedemptionItemType.ACTIVITY || item.getStatus() != RedemptionItemStatus.PENDING) {
            throw new DomainException("REDEMPTION_ITEM_ALREADY_RESOLVED", HttpStatus.CONFLICT,
                    "Aquest bescanvi ja està resolt");
        }
        item.setStatus(RedemptionItemStatus.DONE);
        item.setResolvedAt(Instant.now());
        redemptionItemRepository.save(item);
    }
}
