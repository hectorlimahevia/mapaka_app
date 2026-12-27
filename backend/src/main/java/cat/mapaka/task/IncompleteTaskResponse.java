package cat.mapaka.task;

import java.util.UUID;

/** Una tasca amb penalització, per a un fill concret, sense cap finalització aprovada dins la
 * finestra de recurrència vigent — llest perquè el PARENT decideixi aplicar-la manualment. */
public record IncompleteTaskResponse(
        UUID taskId, String taskName, UUID childId, String childDisplayName, int penaltyPoints) {
}
