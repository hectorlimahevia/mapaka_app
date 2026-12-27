package cat.mapaka.points;

import cat.mapaka.common.TransactionType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.UUID;

public interface PointsTransactionRepository extends JpaRepository<PointsTransaction, UUID> {

    List<PointsTransaction> findByChildIdOrderByCreatedAtDesc(UUID childId);

    boolean existsByChildId(UUID childId);

    @Query("""
        SELECT COALESCE(SUM(CASE WHEN t.transactionType = :credit THEN t.points ELSE -t.points END), 0)
        FROM PointsTransaction t
        WHERE t.child.id = :childId
        """)
    int balanceFor(UUID childId, TransactionType credit);

    default int balanceFor(UUID childId) {
        return balanceFor(childId, TransactionType.CREDIT);
    }
}
