package org.example.finance.cli;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.Scanner;
import java.util.Set;
import org.example.finance.core.FinanceService;
import org.example.finance.core.Wallet;
import org.example.finance.infra.JsonStorage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class FinanceTest {
    private static final LocalDate DATE = LocalDate.of(2026, 11, 1);

    @TempDir
    Path directory;

    @Test
    void savesAndLoadsJson() throws IOException {
        Wallet wallet = new Wallet();
        wallet.addCategory("Еда");
        wallet.setBudget("Еда", BigDecimal.TEN);
        wallet.add(new Wallet.Operation(Wallet.Type.EXPENSE, "Еда", new BigDecimal("1.50"), DATE));

        JsonStorage storage = storage();
        Path report = directory.resolve("report.json");
        storage.exportWallet(report, wallet);
        Wallet loaded = storage.importWallet(report);

        assertEquals(wallet.snapshot(), loaded.snapshot());
    }

    @Test
    void readsWalletJson() throws IOException {
        Path report = directory.resolve("report.json");
        Files.writeString(report, """
                {
                  "categories": ["Еда"],
                  "operations": [
                    {"type": "EXPENSE", "category": "Еда", "amount": 1.50, "date": "2026-11-01"}
                  ],
                  "budgets": {"Еда": 10.00}
                }
                """);

        JsonStorage storage = storage();
        Wallet wallet = storage.importWallet(report);

        assertEquals(DATE, wallet.snapshot().operations().getFirst().date());
        assertEquals(new BigDecimal("8.50"), wallet.remaining("Еда"));

        storage.exportWallet(report, wallet);
        assertTrue(Files.readString(report).contains("\"2026-11-01\""));
    }

    @Test
    void rejectsExtraJson() throws IOException {
        Path report = directory.resolve("report.json");
        Files.writeString(report, """
                {"categories": [], "operations": [], "budgets": {}} {}
                """);

        JsonStorage storage = storage();
        assertThrows(IOException.class, () -> storage.importWallet(report));
    }

    @Test
    void keepsWalletsSeparate() throws IOException {
        JsonStorage storage = storage();
        FinanceService finance = new FinanceService(storage);
        finance.register("anna", password());
        finance.register("nikita", password());
        assertThrows(IllegalArgumentException.class, () -> finance.login("anna", "wrong".toCharArray()));
        finance.login("anna", password());
        finance.wallet().addCategory("Еда");
        finance.save();

        FinanceService restarted = new FinanceService(storage);
        restarted.login("nikita", password());
        assertTrue(restarted.wallet().categories().isEmpty());
        restarted.login("anna", password());
        assertEquals(Set.of("Еда"), restarted.wallet().categories());
        assertFalse(Files.readString(directory.resolve("state.json")).contains("example-password"));
    }

    @Test
    void transfersMoney() throws IOException {
        JsonStorage storage = storage();
        FinanceService finance = new FinanceService(storage);
        finance.register("anna", password());
        finance.register("nikita", password());
        finance.login("anna", password());
        finance.wallet().addCategory("Зарплата");
        finance.wallet().add(new Wallet.Operation(Wallet.Type.INCOME, "Зарплата", BigDecimal.TEN, DATE));

        finance.transfer("nikita", new BigDecimal("7"), DATE);
        assertThrows(IllegalArgumentException.class, () -> finance.transfer("nikita", new BigDecimal("7"), DATE));
        assertEquals(new BigDecimal("7.00"), finance.wallet().totals(Set.of(), null, null).expense());
        assertEquals(new BigDecimal("3.00"), finance.wallet().totals(Set.of(), null, null).balance());
        finance.save();

        FinanceService restarted = new FinanceService(storage);
        restarted.login("nikita", password());
        assertEquals(new BigDecimal("7.00"), restarted.wallet().totals(Set.of(), null, null).income());
    }

    @Test
    void showsTotalsAndSaves() throws IOException {
        String output = runCli("""
                register anna
                example-password
                login anna
                example-password
                category Еда
                category Развлечения
                category Коммунальные услуги
                category Такси
                category Зарплата
                category Бонус
                income Зарплата | 20000
                income Зарплата | 40000
                income Бонус | 3000
                budget Еда | 4000
                budget Развлечения | 3000
                budget Коммунальные услуги | 2500
                expense Еда | 300
                expense Еда | 500
                expense Развлечения | 3000
                expense Коммунальные услуги | 3000
                expense Такси | 1500
                summary
                exit
                """);

        assertTrue(output.contains("Общий доход: 63000.00"));
        assertTrue(output.contains("Общие расходы: 8300.00"));
        assertTrue(output.contains("Баланс: 54700.00"));
        assertTrue(output.contains("превышен на 500.00"));
        assertTrue(output.contains("Данные сохранены"));

        FinanceService restarted = new FinanceService(storage());
        restarted.login("anna", password());
        Wallet wallet = restarted.wallet();
        assertEquals(new BigDecimal("-500.00"), wallet.remaining("Коммунальные услуги"));
        assertEquals(new BigDecimal("3200.00"), wallet.remaining("Еда"));
        assertEquals(new BigDecimal("0.00"), wallet.remaining("Развлечения"));
    }

    @Test
    void showsInputErrors() throws IOException {
        String output = runCli("""
                register anna
                example-password
                login anna
                example-password
                category Еда
                expense Еда | abc
                expense Еда | 10 | 2026-02-30
                filter Неизвестная
                """);

        assertTrue(output.contains("Введи сумму"));
        assertTrue(output.contains("Введи дату"));
        assertTrue(output.contains("Категория не найдена"));
        assertTrue(output.contains("Данные сохранены"));
        assertTrue(Files.exists(directory.resolve("state.json")));
    }

    @Test
    void writesSummaryFile() throws IOException {
        Path report = directory.resolve("summary.txt");
        Path data = directory.resolve("state.json");
        String output = runCli("""
                register anna
                example-password
                login anna
                example-password
                category Еда
                budget Еда | 10
                expense Еда | 2
                summary %s
                summary %s
                exit
                """.formatted(report, data));

        assertTrue(output.contains("Сводка сохранена"));
        assertTrue(output.contains("Укажи путь к отчёту, отличный от файла приложения"));
        String summary = Files.readString(report);
        assertTrue(summary.contains("Общие расходы: 2.00"));
        assertTrue(summary.contains("Еда"));
        assertTrue(summary.contains("8.00"));
        assertTrue(storage().load().users().containsKey("anna"));
    }

    private String runCli(String commands) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (Scanner scanner = new Scanner(commands);
             PrintStream console = new PrintStream(output, true, StandardCharsets.UTF_8)) {
            JsonStorage storage = storage();
            Main app = new Main(new FinanceService(storage), storage, console);
            app.run(scanner, null);
        }
        return output.toString(StandardCharsets.UTF_8);
    }

    private JsonStorage storage() {
        return new JsonStorage(directory.resolve("state.json"));
    }

    private static char[] password() {
        return "example-password".toCharArray();
    }
}
