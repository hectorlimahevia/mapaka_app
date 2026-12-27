package cat.mapaka.task;

import cat.mapaka.child.ChildProfile;
import cat.mapaka.common.DomainException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Tasques vistes pel fill (Família+.pdf secció 2.1 i 12-13). Marcar una tasca com a feta
 * només crea un/uns TaskCompletion PENDING amb un snapshot de la recompensa vigent — mai
 * toca els ledgers directament (això és feina de l'aprovació del PARENT, ApprovalService).
 */
@Service
public class TaskService {

    private final TaskAssignmentRepository taskAssignmentRepository;
    private final TaskCompletionRepository taskCompletionRepository;

    public TaskService(
            TaskAssignmentRepository taskAssignmentRepository,
            TaskCompletionRepository taskCompletionRepository) {
        this.taskAssignmentRepository = taskAssignmentRepository;
        this.taskCompletionRepository = taskCompletionRepository;
    }

    @Transactional(readOnly = true)
    public List<ChildTaskResponse> getTasksFor(ChildProfile child) {
        ZoneId familyZone = ZoneId.of(child.getUser().getFamily().getTimezone());

        return taskAssignmentRepository.findByChildId(child.getId()).stream()
                .filter(TaskAssignment::isActive)
                .map(TaskAssignment::getTask)
                .filter(Task::isActive)
                .map(task -> toResponse(task, child, familyZone))
                .toList();
    }

    /** Marca una tasca com a feta. Que sigui individual o col·laborativa depèn només de quants
     * fills té assignats (Prompt 17); els col·laboradors han de ser d'entre aquests. */
    @Transactional
    public void complete(Task task, ChildProfile child, List<UUID> collaboratorIds, ZoneId familyZone) {
        List<ChildProfile> assigned = assignedChildren(task);
        if (assigned.stream().noneMatch(c -> c.getId().equals(child.getId()))) {
            throw new DomainException("TASK_NOT_ASSIGNED", HttpStatus.FORBIDDEN, "Aquesta tasca no està assignada a aquest fill");
        }
        List<ChildProfile> coAssignees = othersThan(child, assigned);
        List<ChildProfile> collaborators = coAssignees.stream().filter(c -> collaboratorIds.contains(c.getId())).toList();
        if (collaborators.size() != Set.copyOf(collaboratorIds).size()) {
            throw new DomainException("INVALID_COLLABORATOR", HttpStatus.BAD_REQUEST,
                    "Només hi poden col·laborar els altres fills assignats a la tasca");
        }

        if (coAssignees.isEmpty()) {
            completeTask(task, child, familyZone);
        } else {
            completeCollaborative(task, child, collaborators, familyZone);
        }
    }

    private List<ChildProfile> assignedChildren(Task task) {
        return taskAssignmentRepository.findActiveByTaskId(task.getId()).stream().map(TaskAssignment::getChild).toList();
    }

    private List<ChildProfile> othersThan(ChildProfile child, List<ChildProfile> assigned) {
        return assigned.stream().filter(c -> !c.getId().equals(child.getId())).toList();
    }

    /** Finalització individual (un únic fill assignat). Genera igualment un completion_group_id
     * propi perquè l'aprovació sempre tracti un grup, encara que sigui d'un sol participant. */
    private void completeTask(Task task, ChildProfile child, ZoneId familyZone) {
        if (currentPeriodCompletion(task, child, familyZone).isPresent()) {
            throw new DomainException("TASK_ALREADY_COMPLETED", HttpStatus.CONFLICT,
                    "Aquesta tasca ja s'ha marcat com a feta per a aquest període");
        }

        taskCompletionRepository.save(TaskCompletion.builder()
                .task(task)
                .child(child)
                .completedAt(Instant.now())
                .status(TaskCompletionStatus.PENDING)
                .completionGroupId(UUID.randomUUID())
                .rewardPoints(task.getPoints())
                .build());
    }

    /** Finalització d'una tasca amb més d'un fill assignat: crea una fila per
     * participant (qui truca + col·laboradors), totes amb el mateix completion_group_id.
     * Bloqueja a l'instant la tasca per a la resta de fills assignats fins que s'aprovi o
     * es rebutgi el grup. */
    private void completeCollaborative(Task task, ChildProfile initiator, List<ChildProfile> collaborators, ZoneId familyZone) {
        if (currentPeriodGroup(task, familyZone).isPresent()) {
            throw new DomainException("TASK_ALREADY_CLAIMED", HttpStatus.CONFLICT,
                    "Aquesta tasca ja ha estat reclamada per a aquest període");
        }

        UUID groupId = UUID.randomUUID();
        List<ChildProfile> participants = new ArrayList<>(collaborators);
        participants.add(0, initiator);

        for (ChildProfile participant : participants) {
            taskCompletionRepository.save(TaskCompletion.builder()
                    .task(task)
                    .child(participant)
                    .completedAt(Instant.now())
                    .status(TaskCompletionStatus.PENDING)
                    .completionGroupId(groupId)
                    .rewardPoints(task.getPoints())
                    .build());
        }
    }

    private ChildTaskResponse toResponse(Task task, ChildProfile child, ZoneId familyZone) {
        List<ChildProfile> coAssignees = othersThan(child, assignedChildren(task));
        if (coAssignees.isEmpty()) {
            ChildTaskStatus status = currentPeriodCompletion(task, child, familyZone)
                    .map(c -> mapStatus(c.getStatus()))
                    .orElse(ChildTaskStatus.AVAILABLE);
            return response(task, status, coAssignees, List.of());
        }

        List<TaskCompletion> group = currentPeriodGroup(task, familyZone).orElse(List.of());
        if (group.isEmpty()) {
            return response(task, ChildTaskStatus.AVAILABLE, coAssignees, List.of());
        }
        List<String> names = group.stream().map(c -> c.getChild().getDisplayName()).toList();
        ChildTaskStatus status = group.stream()
                .filter(c -> c.getChild().getId().equals(child.getId()))
                .findFirst()
                .map(c -> mapStatus(c.getStatus()))
                .orElse(ChildTaskStatus.CLAIMED_BY_OTHERS);
        return response(task, status, coAssignees, names);
    }

    private ChildTaskResponse response(
            Task task, ChildTaskStatus status, List<ChildProfile> coAssignees, List<String> participantNames) {
        return new ChildTaskResponse(
                task.getId(), task.getName(), task.getDescription(), task.getIcon(), task.getPoints(), status,
                !coAssignees.isEmpty(),
                coAssignees.stream().map(c -> new ChildTaskResponse.CoAssignee(c.getId(), c.getDisplayName())).toList(),
                participantNames);
    }

    private ChildTaskStatus mapStatus(TaskCompletionStatus status) {
        return switch (status) {
            case PENDING -> ChildTaskStatus.PENDING;
            case APPROVED -> ChildTaskStatus.APPROVED;
            case REJECTED -> ChildTaskStatus.REJECTED;
            case CANCELLED -> ChildTaskStatus.AVAILABLE;
        };
    }

    private Optional<TaskCompletion> currentPeriodCompletion(Task task, ChildProfile child, ZoneId familyZone) {
        return taskCompletionRepository.findByTaskIdAndChildIdOrderByCompletedAtDesc(task.getId(), child.getId())
                .stream()
                .filter(c -> c.getStatus() != TaskCompletionStatus.CANCELLED)
                .filter(c -> RecurrenceWindow.isWithinCurrentPeriod(c.getCompletedAt(), task.getRecurrenceType(), familyZone))
                .findFirst();
    }

    /** Grup de finalització actiu per a la tasca (qualsevol fill), dins del període vigent —
     * és el que bloqueja una tasca col·laborativa per a la resta de fills un cop reclamada. */
    private Optional<List<TaskCompletion>> currentPeriodGroup(Task task, ZoneId familyZone) {
        List<TaskCompletion> all = taskCompletionRepository.findByTaskId(task.getId());
        Optional<TaskCompletion> anchor = all.stream()
                .filter(c -> c.getStatus() != TaskCompletionStatus.CANCELLED)
                .filter(c -> RecurrenceWindow.isWithinCurrentPeriod(c.getCompletedAt(), task.getRecurrenceType(), familyZone))
                .findFirst();
        return anchor.map(a -> all.stream()
                .filter(c -> Objects.equals(c.getCompletionGroupId(), a.getCompletionGroupId()))
                .toList());
    }
}
