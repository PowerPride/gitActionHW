package org.example.finance.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Set;
import org.junit.jupiter.api.Test;

class WalletTest {
    private static final LocalDate DATE = LocalDate.of(2026, 11, 1);
    private final Wallet wallet = new Wallet();

    @Test
    void rejectZeroAmount() {
        assertThrows(IllegalArgumentException.class, () -> expense("Еда", "0"));
    }

    @Test
    void rejectNegativeAmount() {
        assertThrows(IllegalArgumentException.class, () -> expense("Еда", "-1"));
    }

    @Test
    void rejectTooManyDecimals() {
        assertThrows(IllegalArgumentException.class, () -> expense("Еда", "1.001"));
    }

    @Test
    void rejectLargeAmount() {
        assertThrows(IllegalArgumentException.class, () -> expense("Еда", "1000000000000000000"));
    }

    @Test
    void rejectExpenseWithoutCategory() {
        assertThrows(IllegalArgumentException.class, () -> wallet.add(expense("Еда", "1")));
    }

    @Test
    void rejectUnknownFilterCategory() {
        assertThrows(IllegalArgumentException.class,
                () -> wallet.totals(Set.of("Нет такой"), null, null));
    }

    @Test
    void rejectReversDate() {
        assertThrows(IllegalArgumentException.class,
                () -> wallet.totals(Set.of(), DATE, DATE.minusDays(1)));
    }

    @Test
    void addCentExactly() {
        wallet.addCategory("Еда");
        wallet.add(expense("Еда", "0.10"));
        wallet.add(expense("Еда", "0.20"));

        assertEquals(new BigDecimal("0.30"), wallet.totals(Set.of(), null, null).expense());
    }

    @Test
    void filterByCategoryAndDate() {
        wallet.addCategory("Еда");
        wallet.addCategory("Такси");
        wallet.addCategory("Зарплата");
        wallet.add(expense("Еда", "1"));
        wallet.add(expense("Такси", "2"));
        wallet.add(new Wallet.Operation(Wallet.Type.INCOME, "Зарплата", BigDecimal.TEN, DATE));
        wallet.add(new Wallet.Operation(Wallet.Type.EXPENSE, "Еда", BigDecimal.TEN, DATE.minusDays(1)));

        Wallet.Totals totals = wallet.totals(Set.of("Еда", "Такси"), DATE, DATE);

        assertEquals(new BigDecimal("3.00"), totals.expense());
        assertEquals(0, totals.income().signum());
    }

    @Test
    void keepBudgetAfterRename() {
        wallet.addCategory("Такси");
        wallet.setBudget("Такси", BigDecimal.TEN);
        wallet.add(expense("Такси", "2"));

        wallet.renameCategory("Такси", "Транспорт");

        assertEquals(Set.of("Транспорт"), wallet.categories());
        assertEquals(new BigDecimal("10.00"), wallet.budgets().get("Транспорт"));
        assertEquals(new BigDecimal("8.00"), wallet.remaining("Транспорт"));
    }

    @Test
    void warnAt80Percent() {
        wallet.addCategory("Еда");
        wallet.setBudget("Еда", BigDecimal.TEN);
        wallet.add(expense("Еда", "8"));

        assertTrue(wallet.warnings("Еда").contains("Израсходовано не менее 80% бюджета категории «Еда»"));
    }

    @Test
    void warnOverBudget() {
        wallet.addCategory("Еда");
        wallet.setBudget("Еда", BigDecimal.TEN);
        wallet.add(expense("Еда", "11"));

        assertEquals(new BigDecimal("-1.00"), wallet.remaining("Еда"));
        assertTrue(wallet.warnings("Еда").contains("Бюджет категории «Еда» превышен на 1.00"));
    }

    @Test
    void warnOnNegativeBalance() {
        wallet.addCategory("Еда");
        wallet.add(expense("Еда", "1"));

        assertTrue(wallet.warnings("Еда").contains("Расходы превысили доходы"));
    }

    private static Wallet.Operation expense(String category, String amount) {
        return new Wallet.Operation(Wallet.Type.EXPENSE, category, new BigDecimal(amount), DATE);
    }
}
