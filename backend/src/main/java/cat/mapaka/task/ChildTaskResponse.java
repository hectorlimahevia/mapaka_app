package cat.mapaka.task;

import java.util.List;
import java.util.UUID;

public record ChildTaskResponse(
        UUID id,
        String name,
        String description,
        String icon,
        int points,
        ChildTaskStatus status,
        /** La tasca té més d'un fill assignat: en completar-la es pregunta amb qui s'ha fet. */
        boolean collaborative,
        /** Els altres fills assignats a la tasca — els únics possibles col·laboradors. */
        List<CoAssignee> coAssignees,
        /** Noms dels fills que participen en la reclamació activa d'una tasca col·laborativa —
         * buit si encara està AVAILABLE. */
        List<String> participantNames) {

    public record CoAssignee(UUID childId, String displayName) {
    }
}
