package cat.mapaka.redemption;

import java.math.BigDecimal;
import java.util.UUID;

public record RedemptionCatalogItemResponse(
        UUID id, String name, String icon, RedemptionItemType itemType, int pointsCost,
        BigDecimal moneyAmount, Integer screenMinutes) {

    public static RedemptionCatalogItemResponse from(RedemptionCatalogItem item) {
        return new RedemptionCatalogItemResponse(
                item.getId(), item.getName(), item.getIcon(), item.getItemType(), item.getPointsCost(),
                item.getMoneyAmount(), item.getScreenMinutes());
    }
}
