package cat.mapaka.redemption;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/** `moneyAmount` només té sentit per a MONEY i `screenMinutes` per a SCREEN_TIME: el servei
 * els exigeix segons el tipus i descarta el que no hi correspongui. */
public record RedemptionCatalogRequest(
        @NotBlank @Size(max = 150) String name,
        @Size(max = 50) String icon,
        @NotNull RedemptionItemType itemType,
        @Min(1) int pointsCost,
        @Digits(integer = 8, fraction = 2) BigDecimal moneyAmount,
        Integer screenMinutes) {
}
