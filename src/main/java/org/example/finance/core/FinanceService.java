package org.example.finance.core;

import java.io.IOException;
import java.math.BigDecimal;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.LocalDate;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

public final class FinanceService {
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final String TRANSFERS = "Переводы";

    private final Repository repository;
    private final Map<String, String> users;
    private final Map<String, Wallet> wallets = new HashMap<>();
    private String activeUser;

    public FinanceService(Repository repository) throws IOException {
        this.repository = repository;
        users = new HashMap<>(repository.load().users());
    }

    public void register(String login, char[] password) {
        if (!login.matches("[a-zA-Z0-9_.-]{1,40}") || password.length == 0) {
            throw new IllegalArgumentException("Логин до 40 латинских букв, цифр или ._- Пароль обязателен");
        }
        if (users.containsKey(login)) {
            throw new IllegalArgumentException("Логин уже занят");
        }
        byte[] salt = new byte[16];
        RANDOM.nextBytes(salt);
        Base64.Encoder encoder = Base64.getEncoder();
        users.put(login, encoder.encodeToString(salt) + ":" + encoder.encodeToString(hash(password, salt)));
    }

    public void login(String login, char[] password) throws IOException {
        String stored = users.get(login);
        if (stored == null || !verify(password, stored)) {
            throw new IllegalArgumentException("Неверный логин или пароль");
        }
        loadWallet(login);
        activeUser = login;
    }

    public void logout() throws IOException {
        wallet();
        save();
        activeUser = null;
    }

    public Wallet wallet() {
        if (activeUser == null) {
            throw new IllegalStateException("Сначала войди через login");
        }
        return wallets.get(activeUser);
    }

    public void replaceWallet(Wallet replacement) {
        wallet();
        wallets.put(activeUser, replacement);
    }

    public void transfer(String recipient, BigDecimal amount, LocalDate date) throws IOException {
        Wallet sender = wallet();
        if (recipient.equals(activeUser) || !users.containsKey(recipient)) {
            throw new IllegalArgumentException("Укажи логин другого зарегистрированного пользователя");
        }
        var expense = new Wallet.Operation(Wallet.Type.EXPENSE, TRANSFERS, amount, date);
        if (sender.totals(Set.of(), null, null).balance().compareTo(expense.amount()) < 0) {
            throw new IllegalArgumentException("Недостаточно средств для перевода");
        }

        var income = new Wallet.Operation(Wallet.Type.INCOME, TRANSFERS, amount, date);
        Wallet receiver = loadWallet(recipient);
        addTransfer(sender, expense);
        addTransfer(receiver, income);
    }

    public void save() throws IOException {
        Map<String, Wallet.Snapshot> saved = new HashMap<>(repository.load().wallets());
        wallets.forEach((login, wallet) -> saved.put(login, wallet.snapshot()));
        repository.save(new Repository.Data(users, saved));
    }

    private Wallet loadWallet(String login) throws IOException {
        Wallet cached = wallets.get(login);
        if (cached != null) {
            return cached;
        }
        Wallet.Snapshot saved = repository.load().wallets().get(login);
        Wallet wallet = saved == null ? new Wallet() : Wallet.restore(saved);
        wallets.put(login, wallet);
        return wallet;
    }

    private static void addTransfer(Wallet wallet, Wallet.Operation operation) {
        if (!wallet.categories().contains(TRANSFERS)) {
            wallet.addCategory(TRANSFERS);
        }
        wallet.add(operation);
    }

    private static boolean verify(char[] password, String stored) {
        String[] parts = stored.split(":", -1);
        if (parts.length != 2) {
            return false;
        }
        Base64.Decoder decoder = Base64.getDecoder();
        return MessageDigest.isEqual(decoder.decode(parts[1]), hash(password, decoder.decode(parts[0])));
    }

    private static byte[] hash(char[] password, byte[] salt) {
        PBEKeySpec spec = new PBEKeySpec(password, salt, 600_000, 256);
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Не удалось обработать пароль", e);
        } finally {
            spec.clearPassword();
        }
    }
}