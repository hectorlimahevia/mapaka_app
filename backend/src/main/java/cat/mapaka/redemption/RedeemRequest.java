package cat.mapaka.redemption;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.util.List;
import java.util.UUID;

public record RedeemRequest(@NotEmpty List<@NotNull UUID> catalogItemIds) {
}
