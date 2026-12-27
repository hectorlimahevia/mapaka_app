package cat.mapaka.task;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TaskAssignmentRepository extends JpaRepository<TaskAssignment, UUID> {

    List<TaskAssignment> findByChildId(UUID childId);

    List<TaskAssignment> findByTaskId(UUID taskId);

    /** Assignacions que compten per decidir si una tasca és col·laborativa (més d'un fill): un
     * fill desactivat no pot ajudar ningú, així que no hi compta. */
    @Query("""
        SELECT a FROM TaskAssignment a JOIN FETCH a.child c
        WHERE a.task.id = :taskId AND a.active = true AND c.active = true
        ORDER BY c.birthDate, c.displayName
        """)
    List<TaskAssignment> findActiveByTaskId(UUID taskId);

    Optional<TaskAssignment> findByTaskIdAndChildId(UUID taskId, UUID childId);

    void deleteByChildId(UUID childId);
}
