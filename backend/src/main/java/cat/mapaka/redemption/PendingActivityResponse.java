package cat.mapaka.redemption;

import java.time.Instant;
import java.util.UUID;

/** Una activitat ja pagada amb punts que la família encara ha d'agendar. */
public record PendingActivityResponse(
        UUID id, String name, String icon, UUID childId, String childDisplayName, Instant createdAt) {

    public static PendingActivityResponse from(RedemptionItem item) {
        var child = item.getRedemption().getChild();
        return new PendingActivityResponse(
                item.getId(), item.getName(), item.getIcon(), child.getId(), child.getDisplayName(), item.getCreatedAt());
    }
}
