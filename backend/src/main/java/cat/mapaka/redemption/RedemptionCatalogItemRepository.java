package cat.mapaka.redemption;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface RedemptionCatalogItemRepository extends JpaRepository<RedemptionCatalogItem, UUID> {

    List<RedemptionCatalogItem> findByFamilyIdAndActiveTrueOrderByCreatedAt(UUID familyId);
}
