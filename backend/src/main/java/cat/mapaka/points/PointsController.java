package cat.mapaka.points;

import cat.mapaka.child.ChildAccessService;
import cat.mapaka.security.AuthenticatedUser;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
public class PointsController {

    private final ChildAccessService childAccessService;
    private final PointsTransactionRepository pointsTransactionRepository;

    public PointsController(ChildAccessService childAccessService, PointsTransactionRepository pointsTransactionRepository) {
        this.childAccessService = childAccessService;
        this.pointsTransactionRepository = pointsTransactionRepository;
    }

    @GetMapping("/api/children/{id}/points")
    public PointsStatusResponse points(@PathVariable UUID id, @AuthenticationPrincipal AuthenticatedUser user) {
        childAccessService.requireAccess(id, user);
        return new PointsStatusResponse(pointsTransactionRepository.balanceFor(id));
    }
}
