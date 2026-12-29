package cat.mapaka;

import cat.mapaka.adjustment.*;
import cat.mapaka.allowance.AllowanceGenerationController;
import cat.mapaka.allowance.AllowanceRuleUpdateRequest;
import cat.mapaka.allowance.MonthlyAllowanceResponse;
import cat.mapaka.child.*;
import cat.mapaka.common.DomainException;
import cat.mapaka.expense.*;
import cat.mapaka.family.*;
import cat.mapaka.settlement.MonthlySummaryController;
import cat.mapaka.settlement.MonthlySummaryResponse;
import cat.mapaka.money.FamilyMoneyTransactionResponse;
import cat.mapaka.money.MoneyController;
import cat.mapaka.money.MoneyTransactionRepository;
import cat.mapaka.money.MoneyTransactionResponse;
import cat.mapaka.money.WalletType;
import cat.mapaka.points.PointsTransactionRepository;
import cat.mapaka.savings.SavingsGoal;
import cat.mapaka.savings.SavingsGoalRepository;
import cat.mapaka.savings.SavingsGoalStatus;
import cat.mapaka.screentime.*;
import cat.mapaka.security.AuthenticatedUser;
import cat.mapaka.task.*;
import cat.mapaka.user.User;
import cat.mapaka.user.UserRepository;
import cat.mapaka.user.UserRole;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
class ParentScreensIntegrationTest {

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
    @Autowired TaskRepository taskRepository;
    @Autowired PointsTransactionRepository pointsTransactionRepository;
    @Autowired TaskAssignmentRepository taskAssignmentRepository;
    @Autowired TaskCompletionRepository taskCompletionRepository;
    @Autowired ScreenTagRepository screenTagRepository;
    @Autowired ScreenSessionRepository screenSessionRepository;
    @Autowired ScreenSessionParticipantRepository screenSessionParticipantRepository;
    @Autowired MoneyTransactionRepository moneyTransactionRepository;
    @Autowired SavingsGoalRepository savingsGoalRepository;

    @Autowired FamilySummaryController familySummaryController;
    @Autowired PendingApprovalsController pendingApprovalsController;
    @Autowired ApprovalController approvalController;
    @Autowired FamilySettingsController familySettingsController;
    @Autowired ChildManagementController childManagementController;
    @Autowired ScreenTimeController screenTimeController;
    @Autowired AllowanceGenerationController allowanceGenerationController;
    @Autowired TaskController taskController;
    @Autowired TaskManagementController taskManagementController;
    @Autowired ExpenseController expenseController;
    @Autowired AdjustmentController adjustmentController;
    @Autowired MoneyController moneyController;
    @Autowired MonthlySummaryController monthlySummaryController;

    private void authenticateAs(AuthenticatedUser user) {
        var authorities = List.of(new SimpleGrantedAuthority("ROLE_" + user.role().name()));
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(user, null, authorities));
    }

    private record Fixture(Family family, User parentUser, ChildProfile child) {}

    private Fixture seed() {
        Family family = familyRepository.save(Family.builder()
                .name("Test Family").familyCode(UUID.randomUUID().toString().substring(0, 8).toUpperCase())
                .currency("EUR").timezone("Europe/Madrid").language("ca").active(true)
                .taskApprovalRequired(true).allowSavingsTransfer(true)
                .build());
        User parentUser = userRepository.save(User.builder()
                .family(family).username("p" + UUID.randomUUID())
                .passwordHash(new BCryptPasswordEncoder().encode("x")).role(UserRole.PARENT).active(true)
                .build());
        User childUser = userRepository.save(User.builder()
                .family(family).username("kid" + UUID.randomUUID())
                .passwordHash(new BCryptPasswordEncoder().encode("1234")).role(UserRole.CHILD).active(true)
                .build());
        ChildProfile child = childProfileRepository.save(ChildProfile.builder()
                .user(childUser).displayName("Kid").birthDate(LocalDate.of(2016, 1, 1))
                .allowanceEnabled(true).screenTimeEnabled(true).canLogExpenses(true).active(true)
                .build());
        return new Fixture(family, parentUser, child);
    }

    private AuthenticatedUser asParent(Fixture f) {
        return new AuthenticatedUser(f.parentUser.getId(), f.family.getId(), UserRole.PARENT, null);
    }

    private ChildProfile seedSibling(Family family, String name) {
        User siblingUser = userRepository.save(User.builder()
                .family(family).username("kid" + UUID.randomUUID())
                .passwordHash(new BCryptPasswordEncoder().encode("1234")).role(UserRole.CHILD).active(true)
                .build());
        return childProfileRepository.save(ChildProfile.builder()
                .user(siblingUser).displayName(name).birthDate(LocalDate.of(2015, 1, 1))
                .allowanceEnabled(true).screenTimeEnabled(true).canLogExpenses(true).active(true)
                .build());
    }

    private AuthenticatedUser asChild(ChildProfile child) {
        return new AuthenticatedUser(child.getUser().getId(), child.getUser().getFamily().getId(), UserRole.CHILD, child.getId());
    }

    @Test
    @Transactional
    void approve_creditsOnlyPoints_reject_generatesNone() {
        Fixture f = seed();
        AuthenticatedUser parent = asParent(f);
        authenticateAs(parent);

        Task task = saveTask(f, "Rentar cotxe", RecurrenceType.WEEKLY, 20, 0, f.child);
        TaskCompletion completion = savePending(task, f.child, 20);

        List<PendingApprovalResponse> pending = pendingApprovalsController.pendingApprovals(f.family.getId(), parent);
        assertThat(pending).hasSize(1);
        assertThat(pending.get(0).rewardPoints()).isEqualTo(20);

        approvalController.approve(completion.getId(), parent);

        ChildFamilySummary summary = familySummaryController.summary(f.family.getId(), parent).get(0);
        assertThat(summary.points()).isEqualTo(20);
        assertThat(summary.pendingApprovalsCount()).isZero();
        // Una tasca ja no reparteix diners ni minuts directament.
        assertThat(summary.totalBalance()).isEqualByComparingTo("0.00");
        assertThat(summary.screenMinutes()).isZero();

        // Ja resolta: una segona aprovació ha de fallar (RN-03).
        assertThatThrownBy(() -> approvalController.approve(completion.getId(), parent))
                .isInstanceOf(DomainException.class);

        // Una tasca nova, rebutjada: no genera cap moviment.
        TaskCompletion second = savePending(task, f.child, 20);
        approvalController.reject(second.getId(), parent);
        assertThat(pointsTransactionRepository.findByChildIdOrderByCreatedAtDesc(f.child.getId())).hasSize(1);
    }

    private Task saveTask(Fixture f, String name, RecurrenceType recurrence, int points, int penaltyPoints, ChildProfile... assigned) {
        Task task = taskRepository.save(Task.builder()
                .family(f.family).name(name).points(points).penaltyPoints(penaltyPoints)
                .active(true).requiresApproval(true).repeatable(true)
                .recurrenceType(recurrence).createdBy(f.parentUser).build());
        for (ChildProfile child : assigned) {
            taskAssignmentRepository.save(TaskAssignment.builder().task(task).child(child).active(true).build());
        }
        return task;
    }

    private TaskCompletion savePending(Task task, ChildProfile child, int points) {
        return taskCompletionRepository.save(TaskCompletion.builder()
                .task(task).child(child).completedAt(java.time.Instant.now())
                .status(TaskCompletionStatus.PENDING).rewardPoints(points).build());
    }

    private AuthenticatedUser asChild(Fixture f) {
        return new AuthenticatedUser(f.child.getUser().getId(), f.family.getId(), UserRole.CHILD, f.child.getId());
    }

    @Test
    @Transactional
    void familySettings_roundTrip() {
        Fixture f = seed();
        AuthenticatedUser parent = asParent(f);
        authenticateAs(parent);

        var updated = familySettingsController.updateSettings(
                f.family.getId(), new FamilySettingsUpdateRequest(false, false), parent);

        assertThat(updated.taskApprovalRequired()).isFalse();
        assertThat(updated.allowSavingsTransfer()).isFalse();

        var fetched = familySettingsController.settings(f.family.getId(), parent);
        assertThat(fetched).isEqualTo(updated);
    }

    @Test
    @Transactional
    void childManagement_updatingRulesReplacesPreviousOneAndKeepsHistory() {
        Fixture f = seed();
        AuthenticatedUser parent = asParent(f);
        authenticateAs(parent);

        childManagementController.updateAllowance(
                f.child.getId(), new AllowanceRuleUpdateRequest(new BigDecimal("10.00"), new BigDecimal("70"), new BigDecimal("30")), parent);
        childManagementController.updateScreenTime(f.child.getId(), new ScreenTimeRuleUpdateRequest(45), parent);

        List<ChildDetailResponse> details = childManagementController.details(f.family.getId(), parent);
        assertThat(details.get(0).allowanceMonthlyAmount()).isEqualByComparingTo("10.00");
        assertThat(details.get(0).screenBaseMinutes()).isEqualTo(45);

        // Actualitzar de nou no ha de deixar dues regles actives simultànies.
        childManagementController.updateAllowance(
                f.child.getId(), new AllowanceRuleUpdateRequest(new BigDecimal("15.00"), new BigDecimal("60"), new BigDecimal("40")), parent);

        List<ChildDetailResponse> after = childManagementController.details(f.family.getId(), parent);
        assertThat(after.get(0).allowanceMonthlyAmount()).isEqualByComparingTo("15.00");
    }

    @Test
    @Transactional
    void negativeBalanceNfcSessions_areSurfacedForParent() {
        Fixture f = seed();
        AuthenticatedUser parent = asParent(f);
        authenticateAs(parent);

        ScreenTag tag = screenTagRepository.save(ScreenTag.builder().family(f.family).token("t-" + UUID.randomUUID()).active(true).build());
        ScreenSession session = screenSessionRepository.save(ScreenSession.builder()
                .screenTag(tag).family(f.family).startedAt(java.time.Instant.now().minusSeconds(60))
                .endedAt(java.time.Instant.now()).elapsedSeconds(60).status(ScreenSessionStatus.CLOSED)
                .build());
        screenSessionParticipantRepository.save(ScreenSessionParticipant.builder()
                .session(session).child(f.child).assignedSeconds(60).resultingBalanceNegative(true).build());

        List<NegativeBalanceSessionResponse> result = screenTimeController.negativeBalanceSessions(f.family.getId(), parent);
        assertThat(result).hasSize(1);
        assertThat(result.get(0).childName()).isEqualTo("Kid");
    }

    @Test
    @Transactional
    void sharedTask_collaborationBlocksOthersAndSplitsPointsOnGroupApproval() {
        Fixture f = seed();
        AuthenticatedUser parent = asParent(f);
        ChildProfile sibling = seedSibling(f.family, "Sibling");
        ChildProfile outsider = seedSibling(f.family, "Outsider");
        ChildProfile notAssigned = seedSibling(f.family, "NotAssigned");

        // 25 punts entre 2 = 12 cadascú: divisió entera, el residu es descarta.
        Task task = saveTask(f, "Rentar el cotxe", RecurrenceType.WEEKLY, 25, 0, f.child, sibling, outsider);

        authenticateAs(asChild(f.child));
        ChildTaskResponse view = taskController.tasks(f.child.getId(), asChild(f.child)).get(0);
        assertThat(view.collaborative()).isTrue();
        assertThat(view.coAssignees()).extracting(ChildTaskResponse.CoAssignee::childId)
                .containsExactlyInAnyOrder(sibling.getId(), outsider.getId());
        // Qui no la té assignada ja no la veu, ni pot constar com a col·laborador.
        assertThat(taskController.tasks(notAssigned.getId(), asChild(notAssigned))).isEmpty();
        assertThatThrownBy(() -> taskController.complete(
                task.getId(), new CompleteTaskRequest(List.of(notAssigned.getId())), asChild(f.child)))
                .isInstanceOf(DomainException.class)
                .hasFieldOrPropertyWithValue("code", "INVALID_COLLABORATOR");

        // f.child la reclama amb l'ajuda de sibling.
        taskController.complete(task.getId(), new CompleteTaskRequest(List.of(sibling.getId())), asChild(f.child));

        // outsider, que no hi participa, la veu com a ja reclamada — i no la pot marcar.
        assertThat(taskController.tasks(outsider.getId(), asChild(outsider)).get(0).status())
                .isEqualTo(ChildTaskStatus.CLAIMED_BY_OTHERS);
        assertThatThrownBy(() -> taskController.complete(
                task.getId(), new CompleteTaskRequest(List.of()), asChild(outsider)))
                .isInstanceOf(DomainException.class);

        ChildTaskResponse siblingView = taskController.tasks(sibling.getId(), asChild(sibling)).get(0);
        assertThat(siblingView.status()).isEqualTo(ChildTaskStatus.PENDING);
        assertThat(siblingView.participantNames()).containsExactlyInAnyOrder("Kid", "Sibling");

        authenticateAs(parent);
        List<PendingApprovalResponse> pending = pendingApprovalsController.pendingApprovals(f.family.getId(), parent);
        assertThat(pending).hasSize(2);
        UUID groupId = pending.get(0).completionGroupId();
        assertThat(pending).allMatch(p -> p.completionGroupId().equals(groupId));

        approvalController.approveGroup(groupId, parent);

        assertThat(pointsTransactionRepository.balanceFor(f.child.getId())).isEqualTo(12);
        assertThat(pointsTransactionRepository.balanceFor(sibling.getId())).isEqualTo(12);
        assertThat(pointsTransactionRepository.balanceFor(outsider.getId())).isZero();
    }

    @Test
    @Transactional
    void sharedTask_onePointBetweenTwo_isApprovedWithoutAnyMovement() {
        Fixture f = seed();
        ChildProfile sibling = seedSibling(f.family, "Sibling");
        Task task = saveTask(f, "Poca cosa", RecurrenceType.WEEKLY, 1, 0, f.child, sibling);
        authenticateAs(asChild(f.child));
        taskController.complete(task.getId(), new CompleteTaskRequest(List.of(sibling.getId())), asChild(f.child));

        AuthenticatedUser parent = asParent(f);
        authenticateAs(parent);
        UUID groupId = pendingApprovalsController.pendingApprovals(f.family.getId(), parent).get(0).completionGroupId();
        approvalController.approveGroup(groupId, parent);

        assertThat(pendingApprovalsController.pendingApprovals(f.family.getId(), parent)).isEmpty();
        assertThat(pointsTransactionRepository.existsByChildId(f.child.getId())).isFalse();
    }

    @Test
    @Transactional
    void incomplete_listsOnlyTasksWithPenalty_andApplyingItDebitsPoints() {
        Fixture f = seed();
        AuthenticatedUser parent = asParent(f);
        authenticateAs(parent);

        Task withPenalty = saveTask(f, "Fer el llit", RecurrenceType.DAILY, 15, 5, f.child);
        Task without = saveTask(f, "Parar taula", RecurrenceType.DAILY, 10, 0, f.child);

        List<IncompleteTaskResponse> incomplete = taskManagementController.incomplete(null, parent);
        assertThat(incomplete).hasSize(1);
        assertThat(incomplete.get(0).taskId()).isEqualTo(withPenalty.getId());
        assertThat(incomplete.get(0).penaltyPoints()).isEqualTo(5);

        taskManagementController.applyPenalty(withPenalty.getId(), f.child.getId(), parent);
        ChildFamilySummary summary = familySummaryController.summary(f.family.getId(), parent).get(0);
        assertThat(summary.points()).isEqualTo(-5);
        assertThat(summary.totalBalance()).isEqualByComparingTo("0.00");
        assertThat(summary.screenMinutes()).isZero();

        assertThatThrownBy(() -> taskManagementController.applyPenalty(without.getId(), f.child.getId(), parent))
                .isInstanceOf(DomainException.class)
                .hasFieldOrPropertyWithValue("code", "INVALID_TASK_PENALTY");
    }

    @Test
    @Transactional
    void deletedTask_disappearsForEveryone_butKeepsEarnedPoints() {
        Fixture f = seed();
        AuthenticatedUser parent = asParent(f);
        authenticateAs(parent);
        Task task = saveTask(f, "Fer el llit", RecurrenceType.DAILY, 15, 5, f.child);
        approvalController.approve(savePending(task, f.child, 15).getId(), parent);

        taskManagementController.deactivate(task.getId(), parent);

        assertThat(taskManagementController.list(true, null, parent)).isEmpty();
        assertThat(taskManagementController.incomplete(null, parent)).isEmpty();
        assertThat(pointsTransactionRepository.balanceFor(f.child.getId())).isEqualTo(15);
        authenticateAs(asChild(f.child));
        assertThat(taskController.tasks(f.child.getId(), asChild(f.child))).isEmpty();
    }

    @Test
    @Transactional
    void incomplete_sharedTaskDoneByOneChild_doesNotListTheOthers() {
        Fixture f = seed();
        AuthenticatedUser parent = asParent(f);
        authenticateAs(parent);
        ChildProfile sibling = seedSibling(f.family, "Sibling");
        Task task = saveTask(f, "Treure el gos", RecurrenceType.DAILY, 10, 5, f.child, sibling);
        assertThat(taskManagementController.incomplete(null, parent)).hasSize(2);

        approvalController.approve(savePending(task, f.child, 10).getId(), parent);

        assertThat(taskManagementController.incomplete(null, parent)).isEmpty();
    }

    @Test
    @Transactional
    void taskManagement_createsAndEditsPointsPenaltyAndAssignment() {
        Fixture f = seed();
        AuthenticatedUser parent = asParent(f);
        authenticateAs(parent);
        ChildProfile sibling = seedSibling(f.family, "Sibling");

        TaskManagementResponse created = taskManagementController.create(
                new CreateTaskRequest("Fer el llit", null, "bed", true, RecurrenceType.DAILY, 15, 0, List.of(f.child.getId())),
                parent).getBody();
        assertThat(created).isNotNull();
        assertThat(created.points()).isEqualTo(15);
        assertThat(created.penaltyPoints()).isZero();

        TaskManagementResponse updated = taskManagementController.update(created.id(),
                new CreateTaskRequest("Fer el llit", null, "bed", true, RecurrenceType.DAILY, 20, 5, List.of(sibling.getId())),
                parent);
        assertThat(updated.points()).isEqualTo(20);
        assertThat(updated.penaltyPoints()).isEqualTo(5);
        assertThat(updated.assignedChildren()).extracting(TaskManagementResponse.AssignedChild::childId)
                .containsExactly(sibling.getId());
    }

    @Test
    @Transactional
    void confirmAllowance_creditsMoneyAndScreenTimeInTheSameAct() {
        // Prompt 16 (punt 14/24): abans el temps de pantalla es generava per separat i
        // diàriament; ara "Generar la paga del mes" ha de crear els dos moviments alhora,
        // en confirmar, i no abans.
        Fixture f = seed();
        AuthenticatedUser parent = asParent(f);
        authenticateAs(parent);

        childManagementController.updateAllowance(
                f.child.getId(), new AllowanceRuleUpdateRequest(new BigDecimal("10.00"), new BigDecimal("70"), new BigDecimal("30")), parent);
        childManagementController.updateScreenTime(f.child.getId(), new ScreenTimeRuleUpdateRequest(240), parent);

        List<MonthlyAllowanceResponse> drafts = allowanceGenerationController.generate(parent);
        assertThat(drafts).hasSize(1);

        // Generar només crea el DRAFT — cap moviment encara, ni de diners ni de pantalla.
        List<ChildFamilySummary> beforeConfirm = familySummaryController.summary(f.family.getId(), parent);
        assertThat(beforeConfirm.get(0).totalBalance()).isEqualByComparingTo("0.00");
        assertThat(screenTimeController.today(f.child.getId(), asChild(f.child)).availableMinutes()).isZero();

        allowanceGenerationController.confirm(drafts.get(0).id(), parent);

        List<ChildFamilySummary> afterConfirm = familySummaryController.summary(f.family.getId(), parent);
        assertThat(afterConfirm.get(0).spendingBalance()).isEqualByComparingTo("7.00");
        assertThat(afterConfirm.get(0).savingsBalance()).isEqualByComparingTo("3.00");
        assertThat(screenTimeController.today(f.child.getId(), asChild(f.child)).availableMinutes()).isEqualTo(240);

        // Confirmar-la un segon cop ha de fallar (RN-03, ja no és DRAFT) — i no duplica res.
        assertThatThrownBy(() -> allowanceGenerationController.confirm(drafts.get(0).id(), parent))
                .isInstanceOf(DomainException.class);
        assertThat(screenTimeController.today(f.child.getId(), asChild(f.child)).availableMinutes()).isEqualTo(240);
    }

    @Test
    @Transactional
    void pendingAllowances_surfacesDraftsFromAnEarlierSessionAndClearsOnceConfirmed() {
        // Bug real: comparar l'enum natiu de Postgres (status) amb un literal a la JPQL
        // ("a.status = ...AllowanceStatus.DRAFT") generava un cast SQL amb el nom de la
        // classe Java (::AllowanceStatus) en lloc del tipus real de Postgres
        // (allowance_status), i Postgres el rebutjava — verificat contra Postgres real, no
        // una base de dades en memòria, perquè és precisament aquí on fallava.
        Fixture f = seed();
        AuthenticatedUser parent = asParent(f);
        authenticateAs(parent);

        childManagementController.updateAllowance(
                f.child.getId(), new AllowanceRuleUpdateRequest(new BigDecimal("10.00"), new BigDecimal("70"), new BigDecimal("30")), parent);

        assertThat(allowanceGenerationController.pending(parent)).isEmpty();

        List<MonthlyAllowanceResponse> drafts = allowanceGenerationController.generate(parent);
        assertThat(drafts).hasSize(1);

        // Simula una sessió nova (app tancada/reinstal·lada abans de confirmar): el DRAFT
        // ha de seguir sent recuperable encara que ja no hi hagi la resposta original de
        // generate() en memòria.
        assertThat(allowanceGenerationController.pending(parent)).hasSize(1);

        allowanceGenerationController.confirm(drafts.get(0).id(), parent);

        assertThat(allowanceGenerationController.pending(parent)).isEmpty();
    }

    @Test
    @Transactional
    void deactivateChild_hidesFromFamilySummary_preservesHistory_andReactivateBringsBack() {
        Fixture f = seed();
        AuthenticatedUser parent = asParent(f);
        authenticateAs(parent);

        childManagementController.updateAllowance(
                f.child.getId(), new AllowanceRuleUpdateRequest(new BigDecimal("10.00"), new BigDecimal("70"), new BigDecimal("30")), parent);
        List<MonthlyAllowanceResponse> drafts = allowanceGenerationController.generate(parent);
        allowanceGenerationController.confirm(drafts.get(0).id(), parent);

        assertThat(familySummaryController.summary(f.family.getId(), parent)).hasSize(1);

        childManagementController.deactivate(f.child.getId(), parent);
        assertThat(familySummaryController.summary(f.family.getId(), parent)).isEmpty();

        // Desactivar no esborra ni un cèntim de l'històric — el fill només queda fora
        // de l'ús actiu, mai perd el que ja s'havia guardat.
        assertThat(moneyTransactionRepository.balanceFor(f.child.getId(), cat.mapaka.money.WalletType.SPENDING))
                .isEqualByComparingTo("7.00");

        childManagementController.reactivate(f.child.getId(), parent);
        assertThat(familySummaryController.summary(f.family.getId(), parent)).hasSize(1);
    }

    @Test
    @Transactional
    void deleteChild_succeedsWhenNeverUsed_butRefusesOnceThereIsHistory() {
        Fixture f = seed();
        AuthenticatedUser parent = asParent(f);
        authenticateAs(parent);

        // Un fill que mai ha tingut cap activitat real es pot esborrar de debò — la
        // configuració (regla de paga) no compta com a "activitat", és configuració.
        childManagementController.updateAllowance(
                f.child.getId(), new AllowanceRuleUpdateRequest(new BigDecimal("10.00"), new BigDecimal("70"), new BigDecimal("30")), parent);
        childManagementController.delete(f.child.getId(), parent);
        assertThat(childManagementController.details(f.family.getId(), parent)).isEmpty();

        // Un fill amb activitat real (paga confirmada) mai es pot esborrar de debò.
        ChildProfile other = seedSibling(f.family, "HasHistory");
        childManagementController.updateAllowance(
                other.getId(), new AllowanceRuleUpdateRequest(new BigDecimal("10.00"), new BigDecimal("70"), new BigDecimal("30")), parent);
        List<MonthlyAllowanceResponse> drafts = allowanceGenerationController.generate(parent);
        allowanceGenerationController.confirm(drafts.get(0).id(), parent);

        assertThatThrownBy(() -> childManagementController.delete(other.getId(), parent))
                .isInstanceOf(DomainException.class)
                .hasFieldOrPropertyWithValue("code", "CHILD_HAS_HISTORY");
        assertThat(childManagementController.details(f.family.getId(), parent)).hasSize(1);
    }

    @Test
    @Transactional
    void expenses_parentImmediate_childPendingUntilApproved_disabledFlagBlocksChild() {
        Fixture f = seed();
        AuthenticatedUser parent = asParent(f);
        authenticateAs(parent);

        // El pare reflecteix un gasto directament -> efecte immediat, sense pas per aprovació.
        ExpenseResponse parentExpense = expenseController.create(
                f.child.getId(), new CreateExpenseRequest(new BigDecimal("5.00"), "Excursió"), parent).getBody();
        assertThat(parentExpense).isNotNull();
        assertThat(parentExpense.status()).isEqualTo(ExpenseStatus.APPROVED);
        assertThat(familySummaryController.summary(f.family.getId(), parent).get(0).spendingBalance())
                .isEqualByComparingTo("-5.00");

        // El fill en registra un altre -> PENDING, sense efecte al saldo encara.
        authenticateAs(asChild(f.child));
        ExpenseResponse childExpense = expenseController.create(
                f.child.getId(), new CreateExpenseRequest(new BigDecimal("3.00"), "Chuches"), asChild(f.child)).getBody();
        assertThat(childExpense).isNotNull();
        assertThat(childExpense.status()).isEqualTo(ExpenseStatus.PENDING);

        authenticateAs(parent);
        assertThat(familySummaryController.summary(f.family.getId(), parent).get(0).spendingBalance())
                .isEqualByComparingTo("-5.00");
        assertThat(expenseController.pending(f.family.getId(), parent)).hasSize(1);

        // El pare l'aprova -> ara sí descompta.
        expenseController.approve(childExpense.id(), parent);
        assertThat(familySummaryController.summary(f.family.getId(), parent).get(0).spendingBalance())
                .isEqualByComparingTo("-8.00");
        assertThat(expenseController.pending(f.family.getId(), parent)).isEmpty();

        // Un altre gasto del fill, rebutjat -> cap efecte al saldo, ni segona resolució possible.
        authenticateAs(asChild(f.child));
        ExpenseResponse rejected = expenseController.create(
                f.child.getId(), new CreateExpenseRequest(new BigDecimal("2.00"), "Cromos"), asChild(f.child)).getBody();
        authenticateAs(parent);
        expenseController.reject(rejected.id(), parent);
        assertThat(familySummaryController.summary(f.family.getId(), parent).get(0).spendingBalance())
                .isEqualByComparingTo("-8.00");
        assertThatThrownBy(() -> expenseController.approve(rejected.id(), parent))
                .isInstanceOf(DomainException.class)
                .hasFieldOrPropertyWithValue("code", "EXPENSE_ALREADY_RESOLVED");

        // Desactivar el permís bloqueja el fill — el pare sempre pot seguir reflectint gastos.
        childManagementController.updateCanLogExpenses(f.child.getId(), new UpdateCanLogExpensesRequest(false), parent);
        authenticateAs(asChild(f.child));
        assertThatThrownBy(() -> expenseController.create(
                f.child.getId(), new CreateExpenseRequest(new BigDecimal("1.00"), "No permès"), asChild(f.child)))
                .isInstanceOf(DomainException.class)
                .hasFieldOrPropertyWithValue("code", "CHILD_EXPENSES_DISABLED");

        authenticateAs(parent);
        assertThat(expenseController.create(
                f.child.getId(), new CreateExpenseRequest(new BigDecimal("1.00"), "Permès pel pare"), parent).getBody().status())
                .isEqualTo(ExpenseStatus.APPROVED);
    }

    private ChildFamilySummary summaryOf(Fixture f, AuthenticatedUser parent) {
        return familySummaryController.summary(f.family.getId(), parent).get(0);
    }

    private void bonus(Fixture f, AuthenticatedUser parent, String amount, AdjustmentDestination destination, String spendingAmount) {
        adjustmentController.moneyAdjustment(
                f.child.getId(),
                new MoneyAdjustmentRequest(
                        AdjustmentType.BONUS, new BigDecimal(amount), "Regal de l'àvia", destination,
                        spendingAmount == null ? null : new BigDecimal(spendingAmount)),
                parent);
    }

    @Test
    @Transactional
    void moneyBonus_destination_sendsTheAmountToTheChosenWalletAndSkipsGoals() {
        Fixture f = seed();
        AuthenticatedUser parent = asParent(f);
        authenticateAs(parent);
        savingsGoalRepository.save(SavingsGoal.builder()
                .child(f.child).name("Bici").targetAmount(new BigDecimal("100.00"))
                .allocationPercentage(new BigDecimal("20")).status(SavingsGoalStatus.ACTIVE).build());

        bonus(f, parent, "10.00", AdjustmentDestination.SPENDING, null);
        assertThat(summaryOf(f, parent).spendingBalance()).isEqualByComparingTo("10.00");
        assertThat(summaryOf(f, parent).savingsBalance()).isEqualByComparingTo("0.00");

        bonus(f, parent, "4.00", AdjustmentDestination.SAVINGS, null);
        assertThat(summaryOf(f, parent).spendingBalance()).isEqualByComparingTo("10.00");
        assertThat(summaryOf(f, parent).savingsBalance()).isEqualByComparingTo("4.00");

        bonus(f, parent, "10.00", AdjustmentDestination.CUSTOM, "3.50");
        assertThat(summaryOf(f, parent).spendingBalance()).isEqualByComparingTo("13.50");
        assertThat(summaryOf(f, parent).savingsBalance()).isEqualByComparingTo("10.50");

        // Un destí explícit mai passa pels objectius, encara que n'hi hagi un d'actiu.
        assertThat(moneyTransactionRepository.balanceFor(f.child.getId(), WalletType.GOAL)).isEqualByComparingTo("0.00");
    }

    @Test
    @Transactional
    void moneyBonus_defaultDestination_followsTheUsualSplit_andMatchesThePreview() {
        Fixture f = seed();
        AuthenticatedUser parent = asParent(f);
        authenticateAs(parent);
        childManagementController.updateAllowance(
                f.child.getId(), new AllowanceRuleUpdateRequest(new BigDecimal("10.00"), new BigDecimal("80"), new BigDecimal("20")), parent);
        savingsGoalRepository.save(SavingsGoal.builder()
                .child(f.child).name("Bici").targetAmount(new BigDecimal("100.00"))
                .allocationPercentage(new BigDecimal("20")).status(SavingsGoalStatus.ACTIVE).build());

        MoneySplitPreviewResponse preview = adjustmentController.previewMoneyAdjustment(f.child.getId(), new BigDecimal("10.00"), parent);
        assertThat(preview.parts()).extracting(MoneySplitPreviewResponse.Part::wallet)
                .containsExactly(WalletType.SPENDING, WalletType.GOAL, WalletType.SAVINGS);
        assertThat(preview.parts()).extracting(MoneySplitPreviewResponse.Part::amount)
                .usingComparatorForType(BigDecimal::compareTo, BigDecimal.class)
                .containsExactly(new BigDecimal("6.00"), new BigDecimal("2.00"), new BigDecimal("2.00"));
        assertThat(preview.parts().get(1).goalName()).isEqualTo("Bici");

        // Sense destí (o amb RULE) es desa exactament el que ha prometut la vista prèvia.
        bonus(f, parent, "10.00", null, null);
        assertThat(summaryOf(f, parent).spendingBalance()).isEqualByComparingTo("6.00");
        assertThat(summaryOf(f, parent).savingsBalance()).isEqualByComparingTo("2.00");
        assertThat(moneyTransactionRepository.balanceFor(f.child.getId(), WalletType.GOAL)).isEqualByComparingTo("2.00");
    }

    @Test
    @Transactional
    void monthlySummary_showsWhatCameInThisMonth_withGoalPartsInsideEachConcept() {
        Fixture f = seed();
        AuthenticatedUser parent = asParent(f);
        authenticateAs(parent);
        childManagementController.updateAllowance(
                f.child.getId(), new AllowanceRuleUpdateRequest(new BigDecimal("10.00"), new BigDecimal("80"), new BigDecimal("20")), parent);
        savingsGoalRepository.save(SavingsGoal.builder()
                .child(f.child).name("Bici").targetAmount(new BigDecimal("100.00"))
                .allocationPercentage(new BigDecimal("20")).status(SavingsGoalStatus.ACTIVE).build());

        List<MonthlyAllowanceResponse> drafts = allowanceGenerationController.generate(parent);

        // El mes en curs surt sempre; amb la paga per confirmar encara no hi ha res d'ingressat.
        MonthlySummaryResponse beforeConfirm = monthlySummaryController.list(parent).get(0);
        assertThat(beforeConfirm.current()).isTrue();
        assertThat(beforeConfirm.allowancePending()).isTrue();
        assertThat(beforeConfirm.total()).isEqualByComparingTo("0.00");

        allowanceGenerationController.confirm(drafts.get(0).id(), parent);
        bonus(f, parent, "2.00", AdjustmentDestination.SAVINGS, null);
        bonus(f, parent, "5.00", AdjustmentDestination.RULE, null);
        adjustmentController.moneyAdjustment(
                f.child.getId(),
                new MoneyAdjustmentRequest(AdjustmentType.PENALTY, new BigDecimal("1.50"), "Càstig", null, null),
                parent);

        List<MonthlySummaryResponse> summaries = monthlySummaryController.list(parent);
        assertThat(summaries).hasSize(1);
        MonthlySummaryResponse s = summaries.get(0);
        assertThat(s.allowancePending()).isFalse();
        // Paga base = la paga sencera (10), també la part que ha anat a l'objectiu.
        assertThat(s.baseAllowance()).isEqualByComparingTo("10.00");
        assertThat(s.extraEarnings()).isEqualByComparingTo("0.00");
        // 2 (a estalvi) + 5 (repartiment habitual: 3 gastar, 1 objectiu, 1 estalvi).
        assertThat(s.bonuses()).isEqualByComparingTo("7.00");
        assertThat(s.penalties()).isEqualByComparingTo("1.50");
        assertThat(s.total()).isEqualByComparingTo("15.50");
        // Les tres parts sumen el total: la penalització surt sempre de gastar.
        assertThat(s.spending()).isEqualByComparingTo("7.50");
        assertThat(s.savings()).isEqualByComparingTo("5.00");
        assertThat(s.goals()).isEqualByComparingTo("3.00");
    }

    @Test
    @Transactional
    void moneyAdjustment_invalidDestination_isRejectedWithoutMovingMoney() {
        Fixture f = seed();
        AuthenticatedUser parent = asParent(f);
        authenticateAs(parent);

        assertThatThrownBy(() -> bonus(f, parent, "10.00", AdjustmentDestination.CUSTOM, null))
                .isInstanceOf(DomainException.class)
                .hasFieldOrPropertyWithValue("code", "INVALID_ADJUSTMENT_DESTINATION");
        assertThatThrownBy(() -> bonus(f, parent, "10.00", AdjustmentDestination.CUSTOM, "11.00"))
                .isInstanceOf(DomainException.class)
                .hasFieldOrPropertyWithValue("code", "INVALID_ADJUSTMENT_DESTINATION");
        assertThatThrownBy(() -> bonus(f, parent, "10.00", AdjustmentDestination.CUSTOM, "-1.00"))
                .isInstanceOf(DomainException.class)
                .hasFieldOrPropertyWithValue("code", "INVALID_ADJUSTMENT_DESTINATION");
        assertThatThrownBy(() -> adjustmentController.moneyAdjustment(
                f.child.getId(),
                new MoneyAdjustmentRequest(AdjustmentType.PENALTY, new BigDecimal("5.00"), "Càstig", AdjustmentDestination.SAVINGS, null),
                parent))
                .isInstanceOf(DomainException.class)
                .hasFieldOrPropertyWithValue("code", "INVALID_ADJUSTMENT_DESTINATION");

        assertThat(summaryOf(f, parent).spendingBalance()).isEqualByComparingTo("0.00");
        assertThat(summaryOf(f, parent).savingsBalance()).isEqualByComparingTo("0.00");
    }

    @Test
    @Transactional
    void movements_nameTheGoalOnlyOnGoalRows_inFamilyAndChildLists() {
        Fixture f = seed();
        AuthenticatedUser parent = asParent(f);
        authenticateAs(parent);
        childManagementController.updateAllowance(
                f.child.getId(), new AllowanceRuleUpdateRequest(new BigDecimal("10.00"), new BigDecimal("80"), new BigDecimal("20")), parent);
        savingsGoalRepository.save(SavingsGoal.builder()
                .child(f.child).name("Bici").targetAmount(new BigDecimal("100.00"))
                .allocationPercentage(new BigDecimal("20")).status(SavingsGoalStatus.ACTIVE).build());
        bonus(f, parent, "10.00", null, null);

        List<FamilyMoneyTransactionResponse> family =
                familySummaryController.movements(f.family.getId(), null, null, null, 0, 50, parent);
        assertThat(family).hasSize(3);
        assertThat(family).filteredOn(m -> m.walletType() == WalletType.GOAL)
                .extracting(FamilyMoneyTransactionResponse::goalName).containsExactly("Bici");
        assertThat(family).filteredOn(m -> m.walletType() != WalletType.GOAL)
                .extracting(FamilyMoneyTransactionResponse::goalName).containsOnlyNulls();

        List<MoneyTransactionResponse> own = moneyController.transactions(f.child.getId(), parent);
        assertThat(own).hasSize(3);
        assertThat(own).filteredOn(m -> m.walletType() == WalletType.GOAL)
                .extracting(MoneyTransactionResponse::goalName).containsExactly("Bici");
        assertThat(own).filteredOn(m -> m.walletType() != WalletType.GOAL)
                .extracting(MoneyTransactionResponse::goalName).containsOnlyNulls();
    }

    @Test
    @Transactional
    void familySummary_showsScreenMinutesBalance_andNullWhenScreenTimeIsDisabled() {
        Fixture f = seed();
        AuthenticatedUser parent = asParent(f);
        authenticateAs(parent);

        User offUser = userRepository.save(User.builder()
                .family(f.family).username("off" + UUID.randomUUID())
                .passwordHash(new BCryptPasswordEncoder().encode("1234")).role(UserRole.CHILD).active(true)
                .build());
        ChildProfile screenTimeOff = childProfileRepository.save(ChildProfile.builder()
                .user(offUser).displayName("SensePantalla").birthDate(LocalDate.of(2018, 1, 1))
                .allowanceEnabled(true).screenTimeEnabled(false).canLogExpenses(true).active(true)
                .build());

        adjustmentController.screenTimeAdjustment(
                f.child.getId(), new ScreenTimeAdjustmentRequest(AdjustmentType.BONUS, 90, "Premi"), parent);
        adjustmentController.screenTimeAdjustment(
                f.child.getId(), new ScreenTimeAdjustmentRequest(AdjustmentType.PENALTY, 120, "Càstig"), parent);

        List<ChildFamilySummary> summary = familySummaryController.summary(f.family.getId(), parent);
        ChildFamilySummary withScreenTime = summary.stream().filter(c -> c.childId().equals(f.child.getId())).findFirst().orElseThrow();
        ChildFamilySummary withoutScreenTime = summary.stream().filter(c -> c.childId().equals(screenTimeOff.getId())).findFirst().orElseThrow();

        // El saldo és la suma del ledger i pot ser negatiu: 90 - 120 = -30.
        assertThat(withScreenTime.screenMinutes()).isEqualTo(-30);
        assertThat(withoutScreenTime.screenMinutes()).isNull();
    }

    @Test
    @Transactional
    void familySummary_listsTheEldestChildFirst() {
        Fixture f = seed();                                   // Kid, 2016
        AuthenticatedUser parent = asParent(f);
        authenticateAs(parent);
        ChildProfile eldest = seedSibling(f.family, "Gran");  // 2015
        User youngestUser = userRepository.save(User.builder()
                .family(f.family).username("young" + UUID.randomUUID())
                .passwordHash(new BCryptPasswordEncoder().encode("1234")).role(UserRole.CHILD).active(true)
                .build());
        ChildProfile youngest = childProfileRepository.save(ChildProfile.builder()
                .user(youngestUser).displayName("Petit").birthDate(LocalDate.of(2019, 6, 1))
                .allowanceEnabled(true).screenTimeEnabled(true).canLogExpenses(true).active(true)
                .build());

        List<ChildFamilySummary> summary = familySummaryController.summary(f.family.getId(), parent);

        assertThat(summary).extracting(ChildFamilySummary::childId)
                .containsExactly(eldest.getId(), f.child.getId(), youngest.getId());
    }

    @Test
    @Transactional
    void moneyPenalty_alwaysDebitsTheSpendingWalletOnly() {
        Fixture f = seed();
        AuthenticatedUser parent = asParent(f);
        authenticateAs(parent);
        childManagementController.updateAllowance(
                f.child.getId(), new AllowanceRuleUpdateRequest(new BigDecimal("10.00"), new BigDecimal("80"), new BigDecimal("20")), parent);
        savingsGoalRepository.save(SavingsGoal.builder()
                .child(f.child).name("Bici").targetAmount(new BigDecimal("100.00"))
                .allocationPercentage(new BigDecimal("20")).status(SavingsGoalStatus.ACTIVE).build());
        bonus(f, parent, "20.00", AdjustmentDestination.SPENDING, null);
        bonus(f, parent, "6.00", AdjustmentDestination.SAVINGS, null);

        adjustmentController.moneyAdjustment(
                f.child.getId(),
                new MoneyAdjustmentRequest(AdjustmentType.PENALTY, new BigDecimal("5.00"), "Càstig", null, null),
                parent);

        // La penalització surt només de "per gastar": ni estalvi ni objectius es toquen.
        assertThat(summaryOf(f, parent).spendingBalance()).isEqualByComparingTo("15.00");
        assertThat(summaryOf(f, parent).savingsBalance()).isEqualByComparingTo("6.00");
        assertThat(moneyTransactionRepository.balanceFor(f.child.getId(), WalletType.GOAL)).isEqualByComparingTo("0.00");

        // Pot deixar "per gastar" en negatiu, com un gasto: el ledger ho permet.
        adjustmentController.moneyAdjustment(
                f.child.getId(),
                new MoneyAdjustmentRequest(AdjustmentType.PENALTY, new BigDecimal("20.00"), "Un altre càstig", null, null),
                parent);
        assertThat(summaryOf(f, parent).spendingBalance()).isEqualByComparingTo("-5.00");
        assertThat(summaryOf(f, parent).savingsBalance()).isEqualByComparingTo("6.00");
    }
}
