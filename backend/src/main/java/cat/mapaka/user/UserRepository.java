package cat.mapaka.user;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface UserRepository extends JpaRepository<User, UUID> {

    Optional<User> findByFamilyIdAndUsername(UUID familyId, String username);

    /** SELECT ... FOR UPDATE: per comprovar el PIN sense que dues peticions simultànies
     * llegeixin el mateix comptador d'errors. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT u FROM User u WHERE u.family.id = :familyId AND u.username = :username")
    Optional<User> findForPinCheck(UUID familyId, String username);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT u FROM User u WHERE u.id = :id")
    Optional<User> findByIdForPinCheck(UUID id);

    List<User> findAllByFamilyIdAndUsernameStartingWith(UUID familyId, String usernamePrefix);

    Optional<User> findFirstByFamilyIdAndRoleOrderByCreatedAtAsc(UUID familyId, UserRole role);

    List<User> findAllByFamilyIdAndRoleAndActiveTrue(UUID familyId, UserRole role);

    /** Evita LazyInitializationException quan cal comparar user.family.id fora de transacció. */
    @Query("SELECT u FROM User u JOIN FETCH u.family WHERE u.id = :id")
    Optional<User> findByIdFetchFamily(UUID id);
}
