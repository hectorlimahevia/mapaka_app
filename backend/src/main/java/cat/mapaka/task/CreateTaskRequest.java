package cat.mapaka.task;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.util.List;
import java.util.UUID;

public record CreateTaskRequest(
        @NotBlank String name,
        String description,
        String icon,
        boolean requiresApproval,
        @NotNull RecurrenceType recurrenceType,
        @Min(1) int points,
        /** 0 = sense penalització. */
        @Min(0) int penaltyPoints,
        @NotEmpty List<UUID> childIds) {
}
