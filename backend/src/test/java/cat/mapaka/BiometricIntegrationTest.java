package cat.mapaka;

import cat.mapaka.auth.AuthService;
import cat.mapaka.auth.LoginRequest;
import cat.mapaka.child.ChildManagementService;
import cat.mapaka.child.ChildProfile;
import cat.mapaka.child.ChildProfileRepository;
import cat.mapaka.child.CreateChildRequest;
import cat.mapaka.common.DomainException;
import cat.mapaka.family.Family;
import cat.mapaka.family.FamilyRepository;
import cat.mapaka.user.User;
import cat.mapaka.user.UserManagementService;
import cat.mapaka.user.UserRepository;
import cat.mapaka.user.UserRole;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Preferència de biometria: confirmació amb PIN i permís per fill. Sense
 * `@Transactional`, com LoginSecurityIntegrationTest, perquè el comptador es desi de debò. */
@SpringBootTest
class BiometricIntegrationTest {

    private static final String PIN = "4826";
    private static final String WRONG = "7391";

    static EmbeddedPostgres pg;

    @BeforeAll
    static void startDatabase() throws IOException {
        pg = EmbeddedPostgres.start();
    }

    @AfterAll
    static void stopDatabase() throws IOException {
        pg.close();
    }

    @DynamicPropertySource
    static void datasourceProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> pg.getJdbcUrl("postgres", "postgres"));
        registry.add("spring.datasource.username", () -> "postgres");
        registry.add("spring.datasource.password", () -> "postgres");
        registry.add("JWT_SECRET", () -> "test-secret-0123456789abcdef0123456789abcdef");
        registry.add("FRONTEND_URL", () -> "http://localhost:5173");
    }

    @Autowired UserManagementService userManagementService;
    @Autowired ChildManagementService childManagementService;
    @Autowired AuthService authService;
    @Autowired FamilyRepository familyRepository;
    @Autowired UserRepository userRepository;
    @Autowired ChildProfileRepository childProfileRepository;
    @Autowired PasswordEncoder passwordEncoder;

    private Family family() {
        return familyRepository.save(Family.builder()
                .name("Bio Family").familyCode(UUID.randomUUID().toString().substring(0, 8).toUpperCase())
                .currency("EUR").timezone("Europe/Madrid").language("ca").active(true)
                .taskApprovalRequired(true).allowSavingsTransfer(true)
                .build());
    }

    private User parent() {
        return userRepository.save(User.builder()
                .family(family()).username("p" + UUID.randomUUID()).displayName("Mama")
                .passwordHash(passwordEncoder.encode(PIN)).role(UserRole.PARENT).active(true)
                .build());
    }

    private ChildProfile child() {
        UUID childId = childManagementService.createChild(
                family(), new CreateChildRequest("Kid", LocalDate.of(2015, 3, 2), null, "#6C4DFF", PIN, "ca"))
                .childId();
        return childProfileRepository.findByIdFetchUserAndFamily(childId).orElseThrow();
    }

    private void failsWith(Runnable action, String code) {
        assertThatThrownBy(action::run)
                .isInstanceOf(DomainException.class)
                .hasFieldOrPropertyWithValue("code", code);
    }

    private boolean enabled(UUID userId) {
        return userRepository.findById(userId).orElseThrow().isBiometricEnabled();
    }

    @Test
    void parent_canEnableAndDisable_confirmingThePin() {
        UUID id = parent().getId();
        assertThat(userManagementService.biometricStatus(id).allowed()).isTrue();

        userManagementService.updateBiometric(id, true, PIN);
        assertThat(enabled(id)).isTrue();

        userManagementService.updateBiometric(id, false, PIN);
        assertThat(enabled(id)).isFalse();
    }

    @Test
    void wrongPin_changesNothing_andSharesTheLoginLockout() {
        User user = parent();
        UUID familyId = user.getFamily().getId();
        for (int i = 0; i < 4; i++) {
            failsWith(() -> userManagementService.updateBiometric(user.getId(), true, WRONG), "INVALID_CURRENT_PIN");
        }
        failsWith(() -> userManagementService.updateBiometric(user.getId(), true, WRONG), "ACCOUNT_LOCKED");

        assertThat(enabled(user.getId())).isFalse();
        // El login que dispara la biometria és el normal, així que també queda bloquejat.
        failsWith(() -> authService.login(new LoginRequest(familyId, user.getUsername(), PIN)), "ACCOUNT_LOCKED");
    }

    @Test
    void child_needsTheParentsPermission() {
        ChildProfile child = child();
        UUID userId = child.getUser().getId();

        assertThat(userManagementService.biometricStatus(userId).allowed()).isFalse();
        failsWith(() -> userManagementService.updateBiometric(userId, true, PIN), "BIOMETRIC_NOT_ALLOWED");

        childManagementService.setBiometricAllowed(child, true);
        assertThat(userManagementService.biometricStatus(userId).allowed()).isTrue();
        assertThat(userManagementService.biometricStatus(userId).displayName()).isEqualTo("Kid");
        userManagementService.updateBiometric(userId, true, PIN);
        assertThat(enabled(userId)).isTrue();
    }

    @Test
    void revokingThePermission_alsoTurnsThePreferenceOff() {
        ChildProfile child = child();
        UUID userId = child.getUser().getId();
        childManagementService.setBiometricAllowed(child, true);
        userManagementService.updateBiometric(userId, true, PIN);

        childManagementService.setBiometricAllowed(
                childProfileRepository.findByIdFetchUserAndFamily(child.getId()).orElseThrow(), false);

        assertThat(userManagementService.biometricStatus(userId).allowed()).isFalse();
        assertThat(enabled(userId)).isFalse();
    }
}
