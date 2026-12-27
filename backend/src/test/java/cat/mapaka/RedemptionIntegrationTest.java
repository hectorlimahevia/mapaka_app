package cat.mapaka;

import cat.mapaka.child.ChildManagementController;
import cat.mapaka.allowance.AllowanceRuleUpdateRequest;
import cat.mapaka.child.ChildProfile;
import cat.mapaka.child.ChildProfileRepository;
import cat.mapaka.common.DomainException;
import cat.mapaka.common.TransactionType;
import cat.mapaka.family.Family;
import cat.mapaka.family.FamilyRepository;
import cat.mapaka.money.MoneySourceType;
import cat.mapaka.money.MoneyTransactionRepository;
import cat.mapaka.money.WalletType;
import cat.mapaka.points.*;
import cat.mapaka.redemption.*;
import cat.mapaka.savings.SavingsGoal;
import cat.mapaka.savings.SavingsGoalRepository;
import cat.mapaka.savings.SavingsGoalStatus;
import cat.mapaka.screentime.ScreenSourceType;
import cat.mapaka.screentime.ScreenTimeTransactionRepository;
import cat.mapaka.security.AuthenticatedUser;
import cat.mapaka.user.User;
import cat.mapaka.user.UserRepository;
import cat.mapaka.user.UserRole;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
class RedemptionIntegrationTest {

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

    @Autowired FamilyRepository familyRepository;
    @Autowired UserRepository userRepository;
    @Autowired ChildProfileRepository childProfileRepository;
    @Autowired PointsTransactionRepository pointsTransactionRepository;
    @Autowired MoneyTransactionRepository moneyTransactionRepository;
    @Autowired ScreenTimeTransactionRepository screenTimeTransactionRepository;
    @Autowired SavingsGoalRepository savingsGoalRepository;

    @Autowired PointsController pointsController;
    @Autowired RedemptionCatalogController catalogController;
    @Autowired RedemptionController redemptionController;
    @Autowired ChildManagementController childManagementController;

    private record Fixture(Family family, AuthenticatedUser parent, ChildProfile child, AuthenticatedUser kid) {}

    private Fixture seed(int points) {
        Family family = familyRepository.save(Family.builder()
                .name("Test Family").familyCode(UUID.randomUUID().toString().substring(0, 8).toUpperCase())
                .currency("EUR").timezone("Europe/Madrid").language("ca").active(true).build());
        User parentUser = userRepository.save(User.builder()
                .family(family).username("p" + UUID.randomUUID()).passwordHash("x").role(UserRole.PARENT).active(true).build());
        User childUser = userRepository.save(User.builder()
                .family(family).username("kid" + UUID.randomUUID()).passwordHash("x").role(UserRole.CHILD).active(true).build());
        ChildProfile child = childProfileRepository.save(ChildProfile.builder()
                .user(childUser).displayName("Kid").birthDate(LocalDate.of(2016, 1, 1))
                .allowanceEnabled(true).screenTimeEnabled(true).canLogExpenses(true).active(true).build());
        if (points > 0) {
            pointsTransactionRepository.save(PointsTransaction.builder()
                    .child(child).transactionType(TransactionType.CREDIT).points(points)
                    .sourceType(PointsSourceType.TASK).createdBy(parentUser).build());
        }
        return new Fixture(family,
                new AuthenticatedUser(parentUser.getId(), family.getId(), UserRole.PARENT, null), child,
                new AuthenticatedUser(childUser.getId(), family.getId(), UserRole.CHILD, child.getId()));
    }

    private void authenticateAs(AuthenticatedUser user) {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                user, null, List.of(new SimpleGrantedAuthority("ROLE_" + user.role().name()))));
    }

    @AfterEach
    void clearAuthentication() {
        SecurityContextHolder.clearContext();
    }

    private UUID addItem(Fixture f, String name, RedemptionItemType type, int cost, String money, Integer minutes) {
        authenticateAs(f.parent);
        return catalogController.create(f.family.getId(), new RedemptionCatalogRequest(
                name, null, type, cost, money != null ? new BigDecimal(money) : null, minutes), f.parent).id();
    }

    private RedemptionResponse redeem(Fixture f, UUID... ids) {
        authenticateAs(f.kid);
        return redemptionController.redeem(f.child.getId(), new RedeemRequest(List.of(ids)), f.kid);
    }

    @Test
    @Transactional
    void redeem_debitsPointsOnce_splitsMoneyAsUsual_creditsScreen_andLeavesActivityPending() {
        Fixture f = seed(200);
        authenticateAs(f.parent);
        childManagementController.updateAllowance(f.child.getId(), new AllowanceRuleUpdateRequest(
                new BigDecimal("10.00"), new BigDecimal("80"), new BigDecimal("20")), f.parent);
        SavingsGoal goal = savingsGoalRepository.save(SavingsGoal.builder()
                .child(f.child).name("Bici").targetAmount(new BigDecimal("2.00"))
                .allocationPercentage(new BigDecimal("20")).status(SavingsGoalStatus.ACTIVE).build());
        UUID money = addItem(f, "10 €", RedemptionItemType.MONEY, 50, "10.00", null);
        UUID screen = addItem(f, "10 min", RedemptionItemType.SCREEN_TIME, 30, null, 10);
        UUID cinema = addItem(f, "Cine", RedemptionItemType.ACTIVITY, 100, null, null);

        RedemptionResponse result = redeem(f, money, screen, cinema);

        assertThat(result.totalPoints()).isEqualTo(180);
        assertThat(result.balance()).isEqualTo(20);
        assertThat(result.createdAt()).isNotNull();
        assertThat(pointsController.points(f.child.getId(), f.kid).balance()).isEqualTo(20);
        var debits = pointsTransactionRepository.findAll().stream()
                .filter(t -> t.getChild().getId().equals(f.child.getId()) && t.getTransactionType() == TransactionType.DEBIT).toList();
        assertThat(debits).hasSize(1);
        assertThat(debits.get(0).getPoints()).isEqualTo(180);
        assertThat(debits.get(0).getCreatedBy().getId()).isEqualTo(f.kid.userId());

        // 10 €: 60% gastar (80 - 20 de l'objectiu), 20% estalvi, 20% objectiu, que es completa sol.
        assertThat(moneyTransactionRepository.balanceFor(f.child.getId(), WalletType.SPENDING)).isEqualByComparingTo("6.00");
        assertThat(moneyTransactionRepository.balanceFor(f.child.getId(), WalletType.SAVINGS)).isEqualByComparingTo("2.00");
        assertThat(moneyTransactionRepository.goalProgress(goal.getId())).isEqualByComparingTo("2.00");
        assertThat(savingsGoalRepository.findById(goal.getId()).orElseThrow().getStatus()).isEqualTo(SavingsGoalStatus.COMPLETED);
        assertThat(moneyTransactionRepository.findByChildIdOrderByCreatedAtDesc(f.child.getId()))
                .filteredOn(t -> t.getWalletType() != WalletType.GOAL)
                .allMatch(t -> t.getSourceType() == MoneySourceType.REDEMPTION);

        var screenRows = screenTimeTransactionRepository.findByChildIdOrderByCreatedAtDesc(f.child.getId());
        assertThat(screenRows).hasSize(1);
        assertThat(screenRows.get(0).getMinutes()).isEqualTo(10);
        assertThat(screenRows.get(0).getSourceType()).isEqualTo(ScreenSourceType.REDEMPTION);

        // L'activitat queda "a agendar" fins que un pare la marca com a feta, un sol cop.
        authenticateAs(f.parent);
        List<PendingActivityResponse> pending = redemptionController.pendingActivities(f.family.getId(), f.parent);
        assertThat(pending).extracting(PendingActivityResponse::name).containsExactly("Cine");
        assertThat(pending.get(0).childDisplayName()).isEqualTo("Kid");
        redemptionController.complete(pending.get(0).id(), f.parent);
        assertThat(redemptionController.pendingActivities(f.family.getId(), f.parent)).isEmpty();
        assertThatThrownBy(() -> redemptionController.complete(pending.get(0).id(), f.parent))
                .hasFieldOrPropertyWithValue("code", "REDEMPTION_ITEM_ALREADY_RESOLVED");
        assertThat(redemptionController.history(f.child.getId(), f.kid).get(0).items())
                .hasSize(3).allMatch(i -> i.status() == RedemptionItemStatus.DONE);
    }

    @Test
    @Transactional
    void redeem_withoutEnoughPoints_movesNothing() {
        Fixture f = seed(40);
        UUID item = addItem(f, "5 €", RedemptionItemType.MONEY, 50, "5.00", null);

        assertThatThrownBy(() -> redeem(f, item))
                .isInstanceOf(DomainException.class).hasFieldOrPropertyWithValue("code", "INSUFFICIENT_POINTS");

        assertThat(pointsTransactionRepository.balanceFor(f.child.getId())).isEqualTo(40);
        assertThat(moneyTransactionRepository.existsByChildId(f.child.getId())).isFalse();
        assertThat(redemptionController.history(f.child.getId(), f.kid)).isEmpty();
    }

    @Test
    @Transactional
    void redeem_isOnlyForTheChild_andOnlyFromTheirOwnFamilyCatalog() {
        Fixture f = seed(100);
        Fixture other = seed(100);
        UUID own = addItem(f, "Cine", RedemptionItemType.ACTIVITY, 10, null, null);
        UUID foreign = addItem(other, "Bitlles", RedemptionItemType.ACTIVITY, 10, null, null);

        assertThatThrownBy(() -> redeem(f, own, foreign)).hasFieldOrPropertyWithValue("code", "REDEMPTION_ITEM_NOT_FOUND");
        authenticateAs(f.parent);
        assertThatThrownBy(() -> redemptionController.redeem(f.child.getId(), new RedeemRequest(List.of(own)), f.parent))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> catalogController.deactivate(foreign, f.parent)).hasFieldOrPropertyWithValue("code", "ACCESS_DENIED");
        authenticateAs(f.kid);
        assertThatThrownBy(() -> catalogController.list(f.family.getId(), f.kid)).isInstanceOf(AccessDeniedException.class);

        // Una activitat pendent d'una altra família tampoc es pot marcar com a feta.
        redeem(other, foreign);
        authenticateAs(other.parent);
        UUID pendingId = redemptionController.pendingActivities(other.family.getId(), other.parent).get(0).id();
        authenticateAs(f.parent);
        assertThatThrownBy(() -> redemptionController.complete(pendingId, f.parent)).hasFieldOrPropertyWithValue("code", "ACCESS_DENIED");
    }

    @Test
    @Transactional
    void catalog_startsEmpty_validatesByType_andDeactivatingKeepsTheHistorySnapshot() {
        Fixture f = seed(100);
        authenticateAs(f.parent);
        assertThat(catalogController.list(f.family.getId(), f.parent)).isEmpty();
        assertThatThrownBy(() -> addItem(f, "Diners", RedemptionItemType.MONEY, 10, "0", null))
                .hasFieldOrPropertyWithValue("code", "INVALID_REDEMPTION_ITEM");
        assertThatThrownBy(() -> addItem(f, "Pantalla", RedemptionItemType.SCREEN_TIME, 10, "5.00", null))
                .hasFieldOrPropertyWithValue("code", "INVALID_REDEMPTION_ITEM");

        UUID cinema = addItem(f, "Cine", RedemptionItemType.ACTIVITY, 40, null, null);
        redeem(f, cinema);
        authenticateAs(f.parent);
        catalogController.update(cinema, new RedemptionCatalogRequest(
                "Cine car", null, RedemptionItemType.ACTIVITY, 90, null, null), f.parent);
        catalogController.deactivate(cinema, f.parent);

        assertThat(redemptionController.catalog(f.child.getId(), f.kid)).isEmpty();
        RedemptionResponse.Item snapshot = redemptionController.history(f.child.getId(), f.kid).get(0).items().get(0);
        assertThat(snapshot.name()).isEqualTo("Cine");
        assertThat(snapshot.pointsCost()).isEqualTo(40);
        assertThatThrownBy(() -> redeem(f, cinema)).hasFieldOrPropertyWithValue("code", "REDEMPTION_ITEM_NOT_FOUND");
    }

    /** Sense @Transactional: calen dues transaccions reals que competeixin pel mateix saldo. */
    @Test
    void redeem_twiceAtOnce_neverSpendsTheSamePointsTwice() throws Exception {
        Fixture f = seed(50);
        UUID item = addItem(f, "Cine", RedemptionItemType.ACTIVITY, 50, null, null);
        Callable<Boolean> attempt = () -> {
            try {
                redeem(f, item);
                return true;
            } catch (DomainException e) {
                return false;
            } finally {
                SecurityContextHolder.clearContext();
            }
        };
        try (var pool = Executors.newFixedThreadPool(2)) {
            var results = pool.invokeAll(List.of(attempt, attempt));
            assertThat(List.of(results.get(0).get(), results.get(1).get())).containsExactlyInAnyOrder(true, false);
        }
        assertThat(pointsTransactionRepository.balanceFor(f.child.getId())).isZero();
    }
}
