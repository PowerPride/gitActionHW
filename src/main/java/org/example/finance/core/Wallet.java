package org.example.finance.core;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

public final class Wallet {
    public enum Type {INCOME, EXPENSE}

    public record Operation(Type type, String category, BigDecimal amount, LocalDate date) {
        public Operation {
            Objects.requireNonNull(type);
            Objects.requireNonNull(date);
            category = name(category);
            amount = money(amount, false);
        }
    }

    public record Snapshot(List<String> categories, List<Operation> operations,
                           Map<String, BigDecimal> budgets) {
        public Snapshot {
            categories = List.copyOf(categories);
            operations = List.copyOf(operations);
            budgets = Map.copyOf(budgets);
        }
    }

    public record Totals(BigDecimal income, BigDecimal expense) {
        public BigDecimal balance() {
            return income.subtract(expense);
        }
    }

    private final Set<String> categories = new LinkedHashSet<>();
    private final List<Operation> operations = new ArrayList<>();
    private final Map<String, BigDecimal> budgets = new LinkedHashMap<>();

    public static Wallet restore(Snapshot snapshot) {
        Wallet wallet = new Wallet();
        snapshot.categories().forEach(wallet::addCategory);
        snapshot.operations().forEach(wallet::add);
        snapshot.budgets().forEach(wallet::setBudget);
        return wallet;
    }

    public Snapshot snapshot() {
        return new Snapshot(List.copyOf(categories), operations, budgets);
    }

    public void addCategory(String category) {
        if (!categories.add(name(category))) {
            throw new IllegalArgumentException("Категория уже существует");
        }
    }

    public void renameCategory(String oldName, String newName) {
        requireCategory(oldName);
        String replacement = name(newName);
        if (oldName.equals(replacement)) {
            return;
        }
        addCategory(replacement);
        categories.remove(oldName);
        operations.replaceAll(op -> op.category().equals(oldName)
                ? new Operation(op.type(), replacement, op.amount(), op.date()) : op);
        BigDecimal budget = budgets.remove(oldName);
        if (budget != null) {
            budgets.put(replacement, budget);
        }
    }

    public void add(Operation operation) {
        requireCategory(operation.category());
        operations.add(operation);
    }

    public void setBudget(String category, BigDecimal limit) {
        requireCategory(category);
        budgets.put(category, money(limit, true));
    }

    public Set<String> categories() {
        return Set.copyOf(categories);
    }

    public Map<String, BigDecimal> budgets() {
        return Map.copyOf(budgets);
    }

    public BigDecimal remaining(String category) {
        BigDecimal limit = budgets.get(category);
        if (limit == null) {
            throw new IllegalArgumentException("У категории нет бюджета");
        }
        return limit.subtract(totals(Set.of(category), null, null).expense());
    }

    public Totals totals(Set<String> selected, LocalDate from, LocalDate to) {
        selected.forEach(this::requireCategory);
        if (from != null && to != null && from.isAfter(to)) {
            throw new IllegalArgumentException("Дата начала позже даты окончания");
        }
        BigDecimal income = BigDecimal.ZERO;
        BigDecimal expense = BigDecimal.ZERO;
        for (Operation op : operations) {
            if ((!selected.isEmpty() && !selected.contains(op.category()))
                    || (from != null && op.date().isBefore(from))
                    || (to != null && op.date().isAfter(to))) {
                continue;
            }
            if (op.type() == Type.INCOME) {
                income = income.add(op.amount());
            } else {
                expense = expense.add(op.amount());
            }
        }
        return new Totals(income, expense);
    }

    public List<String> warnings(String category) {
        List<String> messages = new ArrayList<>();
        BigDecimal limit = budgets.get(category);
        if (limit != null) {
            BigDecimal left = remaining(category);
            if (left.signum() < 0) {
                messages.add("Бюджет категории «" + category + "» превышен на " + left.negate());
            } else if (left.signum() == 0) {
                messages.add("Бюджет категории «" + category + "» исчерпан");
            } else if (limit.subtract(left).compareTo(limit.multiply(new BigDecimal("0.8"))) >= 0) {
                messages.add("Израсходовано не менее 80% бюджета категории «" + category + "»");
            }
        }
        int balance = totals(Set.of(), null, null).balance().signum();
        if (balance < 0) {
            messages.add("Расходы превысили доходы");
        } else if (balance == 0) {
            messages.add("Текущий баланс равен нулю");
        }
        return messages;
    }

    private void requireCategory(String category) {
        if (!categories.contains(category)) {
            throw new IllegalArgumentException("Категория не найдена " + category);
        }
    }

    private static String name(String category) {
        if (category == null || category.isBlank() || category.contains("|") || category.contains(",")
                || category.codePoints().anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException("Введи название категории без запятых и символа |");
        }
        return category.strip();
    }

    private static BigDecimal money(BigDecimal value, boolean allowZero) {
        if (value == null || (allowZero ? value.signum() < 0 : value.signum() <= 0)
                || value.stripTrailingZeros().scale() > 2
                || (long) value.precision() - value.scale() > 18) {
            throw new IllegalArgumentException(allowZero
                    ? "Бюджет должен быть неотрицательным, до 18 цифр до точки и двух после"
                    : "Сумма должна быть больше нуля, до 18 цифр до точки и двух после");
        }
        return value.setScale(2);
    }
}