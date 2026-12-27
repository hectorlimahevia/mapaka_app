package cat.mapaka.task;

import java.util.List;
import java.util.UUID;

/** Buit (`[]`) si el fill no ha rebut ajuda. Cada id ha de ser d'un altre fill assignat a la
 * mateixa tasca (Prompt 17). */
public record CompleteTaskRequest(List<UUID> collaboratorChildIds) {
}
