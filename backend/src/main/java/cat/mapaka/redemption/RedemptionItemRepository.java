package cat.mapaka.redemption;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface RedemptionItemRepository extends JpaRepository<RedemptionItem, UUID> {

    @Query("""
        SELECT i FROM RedemptionItem i JOIN FETCH i.redemption r
        WHERE r.child.id = :childId ORDER BY i.createdAt
        """)
    List<RedemptionItem> findByChildId(UUID childId);

    @Query("""
        SELECT i FROM RedemptionItem i JOIN FETCH i.redemption r JOIN FETCH r.child c
        WHERE c.user.family.id = :familyId AND i.status = :status ORDER BY i.createdAt
        """)
    List<RedemptionItem> findByFamilyIdAndStatus(UUID familyId, RedemptionItemStatus status);

    @Query("""
        SELECT i FROM RedemptionItem i JOIN FETCH i.redemption r
        JOIN FETCH r.child c JOIN FETCH c.user u JOIN FETCH u.family
        WHERE i.id = :id
        """)
    Optional<RedemptionItem> findByIdFetchFamily(UUID id);
}
