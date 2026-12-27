package cat.mapaka.task;

import cat.mapaka.child.ChildProfile;
import cat.mapaka.common.DomainException;
import cat.mapaka.common.TransactionType;
import cat.mapaka.points.PointsSourceType;
import cat.mapaka.points.PointsTransaction;
import cat.mapaka.points.PointsTransactionRepository;
import cat.mapaka.user.User;
import cat.mapaka.user.UserRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Tasques amb penalització incomplertes i la seva penalització manual (Prompt 15) —
 * mai s'aplica sola: només quan el PARENT ho decideix explícitament des d'aquesta llista. */
@Service
public class TaskPenaltyService {

    private final TaskRepository taskRepository;
    private final TaskAssignmentRepository taskAssignmentRepository;
    private final TaskCompletionRepository taskCompletionRepository;
    private final PointsTransactionRepository pointsTransactionRepository;
    private final UserRepository userRepository;

    public TaskPenaltyService(
            TaskRepository taskRepository,
            TaskAssignmentRepository taskAssignmentRepository,
            TaskCompletionRepository taskCompletionRepository,
            PointsTransactionRepository pointsTransactionRepository,
            UserRepository userRepository) {
        this.taskRepository = taskRepository;
        this.taskAssignmentRepository = taskAssignmentRepository;
        this.taskCompletionRepository = taskCompletionRepository;
        this.pointsTransactionRepository = pointsTransactionRepository;
        this.userRepository = userRepository;
    }

    @Transactional(readOnly = true)
    public List<IncompleteTaskResponse> incomplete(UUID familyId, Instant asOf) {
        List<IncompleteTaskResponse> result = new ArrayList<>();
        List<Task> penalizable = taskRepository.findByFamilyId(familyId).stream()
                .filter(Task::isActive)
                .filter(t -> t.getPenaltyPoints() > 0)
                .filter(t -> t.getRecurrenceType() != RecurrenceType.NONE)
                .toList();

        for (Task task : penalizable) {
            List<TaskAssignment> assignments = taskAssignmentRepository.findActiveByTaskId(task.getId());
            // En una tasca col·laborativa n'hi ha prou que la faci un: la resta de fills la
            // troben bloquejada, i no se'ls pot penalitzar per no fer el que no podien fer.
            boolean collaborative = assignments.size() > 1;
            for (TaskAssignment assignment : assignments) {
                ChildProfile child = assignment.getChild();
                ZoneId familyZone = ZoneId.of(child.getUser().getFamily().getTimezone());
                List<TaskCompletion> completions = collaborative
                        ? taskCompletionRepository.findByTaskId(task.getId())
                        : taskCompletionRepository.findByTaskIdAndChildIdOrderByCompletedAtDesc(task.getId(), child.getId());
                boolean approvedThisPeriod = completions.stream()
                        .anyMatch(c -> c.getStatus() == TaskCompletionStatus.APPROVED
                                && RecurrenceWindow.isWithinCurrentPeriod(c.getCompletedAt(), task.getRecurrenceType(), familyZone, asOf));
                if (!approvedThisPeriod) {
                    result.add(new IncompleteTaskResponse(
                            task.getId(), task.getName(), child.getId(), child.getDisplayName(),
                            task.getPenaltyPoints()));
                }
            }
        }
        return result;
    }

    @Transactional
    public void applyPenalty(Task task, ChildProfile child, UUID actingUserId) {
        if (task.getPenaltyPoints() <= 0) {
            throw new DomainException("INVALID_TASK_PENALTY", HttpStatus.BAD_REQUEST,
                    "Aquesta tasca no té cap penalització configurada");
        }
        User parent = userRepository.getReferenceById(actingUserId);
        pointsTransactionRepository.save(PointsTransaction.builder()
                .child(child).transactionType(TransactionType.DEBIT).points(task.getPenaltyPoints())
                .description(task.getName()).sourceType(PointsSourceType.TASK_PENALTY)
                .sourceId(task.getId()).createdBy(parent).build());
    }
}
