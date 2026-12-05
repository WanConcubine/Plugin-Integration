package dev.pi.api.economy;

import java.util.List;
import java.util.UUID;

public interface EconomyService {

    boolean isAvailable();

    String providerId();

    CurrencyInfo currency();

    long balance(UUID account);

    EconomyResult withdraw(UUID account, long amount, String reason, String reference);

    EconomyResult deposit(UUID account, long amount, String reason, String reference);

    EconomyResult transfer(UUID from, UUID to, long amount, String reason, String reference);

    List<BalanceEntry> top(int limit);

    record CurrencyInfo(String id, String name, String symbol, int decimals) {
    }

    record EconomyResult(Status status, long balanceAfter, String message) {
    }

    enum Status {
        SUCCESS,
        INSUFFICIENT_FUNDS,
        ACCOUNT_MISSING,
        UNAVAILABLE,
        REJECTED,
        ERROR
    }

    record BalanceEntry(UUID account, String name, long balance) {
    }
}