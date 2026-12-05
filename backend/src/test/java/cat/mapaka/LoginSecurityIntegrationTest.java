package cat.mapaka;

import cat.mapaka.auth.AuthService;
import cat.mapaka.auth.LoginRequest;
import cat.mapaka.auth.RecoverResetPinRequest;
import cat.mapaka.child.ChildManagementService;
import cat.mapaka.child.CreateChildRequest;
import cat.mapaka.common.DomainException;
import cat.mapaka.family.AddParentRequest;
import cat.mapaka.family.Family;
import cat.mapaka.family.FamilyRegisterRequest;
import cat.mapaka.family.FamilyRegistrationService;
import cat.mapaka.family.FamilyRepository;
import cat.mapaka.security.AuthenticatedUser;
import cat.mapaka.security.JwtService;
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
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Bloqueig per intents fallits de PIN i rebuig de PINs dèbils. Els tests NO són
 * `@Transactional` a propòsit: així es comprova que el comptador d'errors es desa de debò
 * encara que el login acabi en excepció.
 */
@SpringBootTest
class LoginSecurityIntegrationTest {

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

    @Autowired AuthService authService;
    @Autowired UserManagementService userManagementService;
    @Autowired FamilyRegistrationService familyRegistrationService;
    @Autowired ChildManagementService childManagementService;
    @Autowired JwtService jwtService;
    @Autowired FamilyRepository familyRepository;
    @Autowired UserRepository userRepository;
    @Autowired PasswordEncoder passwordEncoder;

    private record Account(Family family, User user) {
    }

    private Account seed(String pin) {
        Family family = familyRepository.save(Family.builder()
                .name("Lock Family").familyCode(UUID.randomUUID().toString().substring(0, 8).toUpperCase())
                .currency("EUR").timezone("Europe/Madrid").language("ca").active(true)
                .taskApprovalRequired(true).allowSavingsTransfer(true)
                .build());
        User user = userRepository.save(User.builder()
                .family(family).username("p" + UUID.randomUUID())
                .passwordHash(passwordEncoder.encode(pin)).role(UserRole.PARENT).active(true)
                .build());
        return new Account(family, user);
    }

    private void login(Account account, String pin) {
        authService.login(new LoginRequest(account.family().getId(), account.user().getUsername(), pin));
    }

    private void failsWith(Runnable action, String code) {
        assertThatThrownBy(action::run)
                .isInstanceOf(DomainException.class)
                .hasFieldOrPropertyWithValue("code", code);
    }

    private User reload(Account account) {
        return userRepository.findById(account.user().getId()).orElseThrow();
    }

    private void lock(Account account) {
        for (int i = 0; i < 4; i++) {
            failsWith(() -> login(account, WRONG), "INVALID_CREDENTIALS");
        }
        failsWith(() -> login(account, WRONG), "ACCOUNT_LOCKED");
    }

    @Test
    void fifthWrongPin_locksFor15Minutes_evenAgainstTheRightPin() {
        Account account = seed(PIN);

        for (int i = 1; i <= 4; i++) {
            failsWith(() -> login(account, WRONG), "INVALID_CREDENTIALS");
            assertThat(reload(account).getFailedPinAttempts()).isEqualTo(i);
        }
        failsWith(() -> login(account, WRONG), "ACCOUNT_LOCKED");

        User locked = reload(account);
        assertThat(locked.getFailedPinAttempts()).isZero();
        assertThat(locked.getLockedUntil()).isBetween(
                Instant.now().plus(Duration.ofMinutes(14)), Instant.now().plus(Duration.ofMinutes(16)));
        failsWith(() -> login(account, PIN), "ACCOUNT_LOCKED");
    }

    @Test
    void successfulLogin_resetsTheCounter() {
        Account account = seed(PIN);
        for (int i = 0; i < 4; i++) {
            failsWith(() -> login(account, WRONG), "INVALID_CREDENTIALS");
        }

        login(account, PIN);

        assertThat(reload(account).getFailedPinAttempts()).isZero();
        failsWith(() -> login(account, WRONG), "INVALID_CREDENTIALS");
    }

    @Test
    void afterTheLockExpires_theRightPinWorksAgain() {
        Account account = seed(PIN);
        lock(account);
        User user = reload(account);
        user.setLockedUntil(Instant.now().minusSeconds(1));
        userRepository.save(user);

        login(account, PIN);

        assertThat(reload(account).getLockedUntil()).isNull();
    }

    @Test
    void parallelGuesses_cannotGetMoreThanFiveTries() throws Exception {
        Account account = seed(PIN);
        List<Callable<String>> guesses = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            guesses.add(() -> {
                try {
                    login(account, WRONG);
                    return "OK";
                } catch (DomainException e) {
                    return e.code();
                }
            });
        }

        List<String> codes = new ArrayList<>();
        try (var pool = Executors.newFixedThreadPool(8)) {
            for (var result : pool.invokeAll(guesses)) {
                codes.add(result.get());
            }
        }

        assertThat(codes).filteredOn("INVALID_CREDENTIALS"::equals).hasSize(4);
        assertThat(codes).filteredOn("ACCOUNT_LOCKED"::equals).hasSize(16);
    }

    @Test
    void changingOwnPin_sharesTheSameLockout() {
        Account account = seed(PIN);
        UUID userId = account.user().getId();
        for (int i = 0; i < 4; i++) {
            failsWith(() -> userManagementService.changeOwnPin(userId, WRONG, "2580"), "INVALID_CURRENT_PIN");
        }
        failsWith(() -> userManagementService.changeOwnPin(userId, WRONG, "2580"), "ACCOUNT_LOCKED");
        failsWith(() -> login(account, PIN), "ACCOUNT_LOCKED");
    }

    @Test
    void aParentResettingThePin_unlocksTheAccount() {
        Account account = seed(PIN);
        lock(account);
        AuthenticatedUser parent = new AuthenticatedUser(
                UUID.randomUUID(), account.family().getId(), UserRole.PARENT, null);

        userManagementService.resetPin(account.user().getId(), "2580", parent);

        login(account, "2580");
    }

    @Test
    void weakPin_isRejectedEverywhereAPinIsDefined() {
        Account account = seed(PIN);
        UUID userId = account.user().getId();
        AuthenticatedUser parent = new AuthenticatedUser(userId, account.family().getId(), UserRole.PARENT, null);
        long usersBefore = userRepository.count();

        failsWith(() -> familyRegistrationService.register(
                new FamilyRegisterRequest("Weak", "Mama", "1234", "ca")), "WEAK_PIN");
        failsWith(() -> familyRegistrationService.addParent(
                new AddParentRequest("Papa", "0000", "ca"), parent), "WEAK_PIN");
        failsWith(() -> childManagementService.createChild(
                account.family(), new CreateChildRequest("Kid", LocalDate.of(2016, 1, 1), null, null, "4321", "ca")),
                "WEAK_PIN");
        failsWith(() -> userManagementService.resetPin(userId, "9999", parent), "WEAK_PIN");
        failsWith(() -> userManagementService.changeOwnPin(userId, PIN, "6789"), "WEAK_PIN");
        failsWith(() -> familyRegistrationService.resetPinWithRecoveryToken(new RecoverResetPinRequest(
                jwtService.generateRecoveryToken(userId, account.family().getId()), "1111")), "WEAK_PIN");

        assertThat(userRepository.count()).isEqualTo(usersBefore);
        login(account, PIN);
    }

    @Test
    void anExistingWeakPin_canStillLogIn() {
        Account account = seed("1234");

        login(account, "1234");
    }
}
