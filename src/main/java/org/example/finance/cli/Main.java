package org.example.finance.cli;

import java.io.Console;
import java.io.IOException;
import java.io.PrintStream;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Scanner;
import java.util.Set;
import org.example.finance.core.FinanceService;
import org.example.finance.core.Wallet;
import org.example.finance.infra.JsonStorage;

public final class Main {
    private final FinanceService finance;
    private final JsonStorage storage;
    private final PrintStream out;

    Main(FinanceService finance, JsonStorage storage, PrintStream out) {
        this.finance = finance;
        this.storage = storage;
        this.out = out;
    }

    public static void main(String[] args) {
        JsonStorage storage = new JsonStorage(Path.of("data", "finance.json"));
        try (Scanner scanner = new Scanner(System.in)) {
            new Main(new FinanceService(storage), storage, System.out).run(scanner, System.console());
        } catch (IOException e) {
            System.err.println("Ошибка файла " + e.getMessage());
        }
    }

    void run(Scanner scanner, Console console) throws IOException {
        out.println("Личные финансы, введи help для списка команд");
        while (true) {
            String line = readLine(scanner, console, "> ");
            if (line == null || line.strip().equals("exit")) {
                finance.save();
                out.println("Данные сохранены");
                return;
            }
            if (line.isBlank()) {
                continue;
            }

            String[] command = line.strip().split("\\s+", 2);
            String arg = command.length == 2 ? command[1].strip() : "";
            try {
                if (command[0].equals("register") || command[0].equals("login")) {
                    if (arg.isEmpty()) {
                        throw new IllegalArgumentException("Укажи логин после команды");
                    }
                    char[] password = console == null ? readPassword(scanner)
                            : console.readPassword("Пароль ");
                    if (password == null) {
                        finance.save();
                        out.println("Данные сохранены");
                        return;
                    }
                    try {
                        if (command[0].equals("register")) {
                            finance.register(arg, password);
                            out.println("Пользователь создан, войди через login " + arg);
                        } else {
                            finance.login(arg, password);
                            out.println("Вход выполнен");
                        }
                    } finally {
                        Arrays.fill(password, '\0');
                    }
                } else {
                    execute(command[0], arg);
                }
            } catch (DateTimeParseException e) {
                out.println("Введи дату в формате ГГГГ-ММ-ДД");
            } catch (IllegalArgumentException | IllegalStateException | IOException e) {
                out.println("Ошибка " + e.getMessage());
            }
        }
    }

    private void execute(String command, String arg) throws IOException {
        switch (command) {
            case "help" -> help();
            case "logout" -> {
                finance.logout();
                out.println("Выход из профиля выполнен");
            }
            case "category" -> {
                finance.wallet().addCategory(arg);
                out.println("Категория создана");
            }
            case "rename" -> {
                String[] values = fields(arg, 2, 2);
                finance.wallet().renameCategory(values[0], values[1]);
                out.println("Категория переименована");
            }
            case "income" -> addOperation(Wallet.Type.INCOME, arg);
            case "expense" -> addOperation(Wallet.Type.EXPENSE, arg);
            case "budget" -> {
                String[] values = fields(arg, 2, 2);
                Wallet wallet = finance.wallet();
                wallet.setBudget(values[0], amount(values[1]));
                out.println("Бюджет сохранён");
                wallet.warnings(values[0]).forEach(out::println);
            }
            case "summary" -> {
                String report = summary(finance.wallet());
                if (arg.isEmpty()) {
                    out.print(report);
                } else {
                    storage.exportSummary(path(arg), report);
                    out.println("Сводка сохранена");
                }
            }
            case "filter" -> filter(finance.wallet(), arg);
            case "export" -> {
                storage.exportWallet(path(arg), finance.wallet());
                out.println("Кошелёк экспортирован");
            }
            case "import" -> {
                finance.wallet();
                finance.replaceWallet(storage.importWallet(path(arg)));
                out.println("Кошелёк заменён данными из файла");
            }
            case "transfer" -> {
                String[] values = fields(arg, 2, 3);
                finance.transfer(values[0], amount(values[1]), date(values));
                out.println("Перевод выполнен");
                finance.wallet().warnings("Переводы").forEach(out::println);
            }
            default -> out.println("Неизвестная команда введи help");
        }
    }

    private void addOperation(Wallet.Type type, String arg) {
        String[] values = fields(arg, 2, 3);
        Wallet wallet = finance.wallet();
        wallet.add(new Wallet.Operation(type, values[0], amount(values[1]), date(values)));
        out.println("Операция добавлена");
        wallet.warnings(values[0]).forEach(out::println);
    }

    private String summary(Wallet wallet) {
        var report = new StringBuilder(formatTotals(wallet.totals(Set.of(), null, null)));
        report.append("%-22s %12s %12s %12s %12s%n".formatted(
                "Категория", "Доход", "Расход", "Бюджет", "Остаток"));
        var budgets = wallet.budgets();
        for (String category : wallet.categories().stream().sorted().toList()) {
            Wallet.Totals totals = wallet.totals(Set.of(category), null, null);
            boolean hasBudget = budgets.containsKey(category);
            report.append("%-22s %12s %12s %12s %12s%n".formatted(category,
                    totals.income().toPlainString(), totals.expense().toPlainString(),
                    hasBudget ? budgets.get(category).toPlainString() : "-",
                    hasBudget ? wallet.remaining(category).toPlainString() : "-"));
        }
        return report.toString();
    }

    private void filter(Wallet wallet, String arg) {
        String[] values = fields(arg, 1, 3);
        Set<String> categories = new LinkedHashSet<>();
        if (!values[0].equals("*")) {
            for (String name : values[0].split(",", -1)) {
                categories.add(name.strip());
            }
        }
        LocalDate from = values.length > 1 ? LocalDate.parse(values[1]) : null;
        LocalDate to = values.length > 2 ? LocalDate.parse(values[2]) : null;
        Wallet.Totals totals = wallet.totals(categories, from, to);
        if (totals.income().signum() == 0 && totals.expense().signum() == 0) {
            out.println("За выбранный период и по заданным категориям операций нет");
        }
        out.print(formatTotals(totals));
    }

    private static String formatTotals(Wallet.Totals totals) {
        return "Общий доход: %s%nОбщие расходы: %s%nБаланс: %s%n".formatted(
                totals.income().toPlainString(), totals.expense().toPlainString(),
                totals.balance().toPlainString());
    }

    private void help() {
        out.println("""
                register anna / login anna / logout
                category Коммунальные услуги
                rename Такси | Транспорт
                income Зарплата | 20000 [| 2026-11-01]
                expense Еда | 300 [| 2026-11-01]
                budget Еда | 4000
                summary / summary summary.txt
                filter Еда,Такси [| 2026-11-01 [| 2026-11-30]]
                filter * | 2026-11-01 | 2026-11-30
                export report.json / import report.json (заменяет текущий кошелёк)
                transfer boris | 100 [| 2026-11-01]
                help / exit
                Квадратные скобки обозначают необязательные параметры.
                Категорию нужно создать перед первой операцией.
                """);
    }

    private char[] readPassword(Scanner scanner) {
        String password = readLine(scanner, null, "Пароль ");
        return password == null ? null : password.toCharArray();
    }

    private String readLine(Scanner scanner, Console console, String prompt) {
        if (console != null) {
            return console.readLine("%s", prompt);
        }
        out.print(prompt);
        return scanner.hasNextLine() ? scanner.nextLine() : null;
    }

    private static Path path(String value) {
        if (value.isBlank()) {
            throw new IllegalArgumentException("Укажи путь к файлу");
        }
        return Path.of(value);
    }

    private static LocalDate date(String[] values) {
        return values.length == 3 ? LocalDate.parse(values[2]) : LocalDate.now();
    }

    private static BigDecimal amount(String value) {
        if (!value.matches("[0-9]{1,18}([.,][0-9]{1,2})?")) {
            throw new IllegalArgumentException("Введи сумму, например 125.50");
        }
        return new BigDecimal(value.replace(',', '.'));
    }

    private static String[] fields(String value, int min, int max) {
        String[] parts = value.split("\\|", -1);
        if (parts.length < min || parts.length > max) {
            throw new IllegalArgumentException("Проверь параметры команды через help");
        }
        for (int i = 0; i < parts.length; i++) {
            parts[i] = parts[i].strip();
            if (parts[i].isEmpty()) {
                throw new IllegalArgumentException("Параметры команды не должны быть пустыми");
            }
        }
        return parts;
    }
}