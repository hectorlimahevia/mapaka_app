package cat.mapaka.task;

import java.util.List;
import java.util.UUID;

public record TaskManagementResponse(
        UUID id,
        String name,
        String description,
        String icon,
        boolean requiresApproval,
        boolean active,
        RecurrenceType recurrenceType,
        int points,
        int penaltyPoints,
        List<AssignedChild> assignedChildren) {

    public record AssignedChild(UUID childId, String displayName) {
    }
}
