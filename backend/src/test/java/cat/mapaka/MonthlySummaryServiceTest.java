package cat.mapaka;

import cat.mapaka.allowance.MonthlyAllowanceRepository;
import cat.mapaka.child.ChildProfile;
import cat.mapaka.child.ChildProfileRepository;
import cat.mapaka.common.TransactionType;
import cat.mapaka.family.Family;
import cat.mapaka.family.FamilyRepository;
import cat.mapaka.money.MoneySourceType;
import cat.mapaka.money.MoneyTransaction;
import cat.mapaka.money.MoneyTransactionRepository;
import cat.mapaka.money.WalletType;
import cat.mapaka.settlement.MonthlySummaryResponse;
import cat.mapaka.settlement.MonthlySummaryService;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Sense base de dades: només la classificació de les files del ledger. */
class MonthlySummaryServiceTest {

    private final UUID familyId = UUID.randomUUID();
    private final ChildProfile child = ChildProfile.builder()
            .id(UUID.randomUUID()).displayName("Kid").birthDate(LocalDate.of(2016, 1, 1)).build();
    private final Instant now = Instant.now();

    private MoneyTransaction row(WalletType wallet, MoneySourceType source, String amount, String description) {
        return MoneyTransaction.builder().child(child).walletType(wallet).transactionType(TransactionType.CREDIT)
                .amount(new BigDecimal(amount)).sourceType(source).description(description).createdAt(now).build();
    }

    @Test
    void redeemedMoney_isItsOwnConcept_includingThePartThatWentToAGoal() {
        List<MoneyTransaction> ledger = List.of(
                row(WalletType.SPENDING, MoneySourceType.REDEMPTION, "6.00", "10 euros"),
                row(WalletType.SAVINGS, MoneySourceType.REDEMPTION, "2.00", "10 euros"),
                row(WalletType.GOAL, MoneySourceType.GOAL_CONTRIBUTION, "2.00", "10 euros"),
                row(WalletType.SPENDING, MoneySourceType.BONUS, "5.00", "Aniversari"));

        FamilyRepository families = mock(FamilyRepository.class);
        when(families.findById(familyId)).thenReturn(Optional.of(Family.builder().timezone("Europe/Madrid").build()));
        ChildProfileRepository children = mock(ChildProfileRepository.class);
        when(children.findAllActiveByFamilyIdFetchUser(familyId)).thenReturn(List.of(child));
        MoneyTransactionRepository money = mock(MoneyTransactionRepository.class);
        // Com la consulta real: només torna les files dels orígens que demana el servei.
        when(money.findByFamilyIdAndSourceTypes(eq(familyId), any())).thenAnswer(call -> {
            Collection<MoneySourceType> sources = call.getArgument(1);
            return ledger.stream().filter(t -> sources.contains(t.getSourceType())).toList();
        });

        MonthlySummaryResponse s = new MonthlySummaryService(families, children, money, mock(MonthlyAllowanceRepository.class))
                .forFamily(familyId).get(0);

        assertThat(s.redemptions()).isEqualByComparingTo("10.00");
        assertThat(s.bonuses()).isEqualByComparingTo("5.00");
        assertThat(s.extraEarnings()).isEqualByComparingTo("0.00");
        assertThat(s.total()).isEqualByComparingTo("15.00");
        assertThat(Stream.of(s.spending(), s.savings(), s.goals()).reduce(BigDecimal.ZERO, BigDecimal::add))
                .isEqualByComparingTo(s.total());
    }
}
