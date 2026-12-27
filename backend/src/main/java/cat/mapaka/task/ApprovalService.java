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
import java.util.List;
import java.util.UUID;

/**
 * Aprovar/rebutjar tasques (Família+.pdf secció 13.2 i RN-01/02/03/12): l'aprovació és
 * l'únic punt on una recompensa de tasca es converteix en moviments reals al ledger —
 * tot dins d'una única transacció.
 */
@Service
public class ApprovalService {

    private final TaskCompletionRepository taskCompletionRepository;
    private final PointsTransactionRepository pointsTransactionRepository;
    private final UserRepository userRepository;

    public ApprovalService(
            TaskCompletionRepository taskCompletionRepository,
            PointsTransactionRepository pointsTransactionRepository,
            UserRepository userRepository) {
        this.taskCompletionRepository = taskCompletionRepository;
        this.pointsTransactionRepository = pointsTransactionRepository;
        this.userRepository = userRepository;
    }

    @Transactional
    public void approve(TaskCompletion completion, UUID approvingUserId) {
        requirePending(completion);
        User parent = userRepository.getReferenceById(approvingUserId);

        completion.setStatus(TaskCompletionStatus.APPROVED);
        completion.setReviewedBy(parent);
        completion.setReviewedAt(Instant.now());
        taskCompletionRepository.save(completion);

        creditPoints(completion.getChild(), completion.getRewardPoints(), completion, parent);
    }

    @Transactional
    public void reject(TaskCompletion completion, UUID rejectingUserId) {
        requirePending(completion);
        completion.setStatus(TaskCompletionStatus.REJECTED);
        completion.setReviewedBy(userRepository.getReferenceById(rejectingUserId));
        completion.setReviewedAt(Instant.now());
        taskCompletionRepository.save(completion);
    }

    /** Aprova totes les files d'una finalització col·laborativa en un sol acte: reparteix a
     * parts iguals entre els participants els punts que es van desar a cada fila en
     * completar-se (el mateix total a totes). Divisió entera: el residu es descarta. */
    @Transactional
    public void approveGroup(List<TaskCompletion> group, UUID approvingUserId) {
        if (group.isEmpty()) {
            return;
        }
        for (TaskCompletion completion : group) {
            requirePending(completion);
        }
        User parent = userRepository.getReferenceById(approvingUserId);
        int perParticipantPoints = group.get(0).getRewardPoints() / group.size();

        for (TaskCompletion completion : group) {
            completion.setStatus(TaskCompletionStatus.APPROVED);
            completion.setReviewedBy(parent);
            completion.setReviewedAt(Instant.now());
            taskCompletionRepository.save(completion);

            creditPoints(completion.getChild(), perParticipantPoints, completion, parent);
        }
    }

    @Transactional
    public void rejectGroup(List<TaskCompletion> group, UUID rejectingUserId) {
        User parent = userRepository.getReferenceById(rejectingUserId);
        for (TaskCompletion completion : group) {
            requirePending(completion);
            completion.setStatus(TaskCompletionStatus.REJECTED);
            completion.setReviewedBy(parent);
            completion.setReviewedAt(Instant.now());
            taskCompletionRepository.save(completion);
        }
    }

    /** El ledger només admet imports positius: una part de 0 (1 punt entre 2 fills) no hi
     * deixa cap moviment. */
    private void creditPoints(ChildProfile child, int points, TaskCompletion completion, User parent) {
        if (points <= 0) {
            return;
        }
        pointsTransactionRepository.save(PointsTransaction.builder()
                .child(child).transactionType(TransactionType.CREDIT).points(points)
                .description(completion.getTask().getName()).sourceType(PointsSourceType.TASK)
                .sourceId(completion.getId()).createdBy(parent).build());
    }

    private void requirePending(TaskCompletion completion) {
        if (completion.getStatus() != TaskCompletionStatus.PENDING) {
            throw new DomainException("TASK_ALREADY_APPROVED", HttpStatus.CONFLICT,
                    "Aquesta tasca ja s'ha revisat (" + completion.getStatus() + ")");
        }
    }
}
