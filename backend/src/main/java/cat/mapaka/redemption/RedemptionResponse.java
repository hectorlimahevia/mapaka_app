package cat.mapaka.redemption;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** `balance` és el saldo de punts actual del fill (just després del bescanvi, en crear-lo). */
public record RedemptionResponse(UUID id, int totalPoints, int balance, Instant createdAt, List<Item> items) {

    public record Item(
            UUID id, String name, String icon, RedemptionItemType itemType, int pointsCost,
            BigDecimal moneyAmount, Integer screenMinutes, RedemptionItemStatus status, Instant resolvedAt) {
    }

    public static RedemptionResponse from(Redemption redemption, List<RedemptionItem> items, int balance) {
        return new RedemptionResponse(
                redemption.getId(), redemption.getTotalPoints(), balance, redemption.getCreatedAt(),
                items.stream()
                        .map(i -> new Item(i.getId(), i.getName(), i.getIcon(), i.getItemType(), i.getPointsCost(),
                                i.getMoneyAmount(), i.getScreenMinutes(), i.getStatus(), i.getResolvedAt()))
                        .toList());
    }
}
