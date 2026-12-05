package dev.pi.module.economy;

import dev.pi.api.ErrorCode;
import dev.pi.api.PiException;
import dev.pi.api.PiResult;
import dev.pi.api.economy.EconomyService;
import dev.pi.api.storage.Storage;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

public final class EconomyStore {

    private final Storage.StorageNamespace namespace;
    private final String accounts;
    private final String transactions;

    public EconomyStore(Storage.StorageNamespace namespace) {
        this.namespace = namespace;
        this.accounts = namespace.table("accounts");
        this.transactions = namespace.table("transactions");
    }

    public CompletableFuture<Void> init() {
        return namespace.execute("""
                        CREATE TABLE IF NOT EXISTS %s (
                            account_uuid TEXT PRIMARY KEY,
                            name         TEXT,
                            balance      BIGINT  NOT NULL,
                            updated_at   BIGINT  NOT NULL,
                            version      INTEGER NOT NULL DEFAULT 0
                        )
                        """.formatted(accounts))
                .thenCompose(ignored -> namespace.execute(
                        "CREATE INDEX IF NOT EXISTS " + namespace.table("balance_idx")
                                + " ON " + accounts + "(balance)"))
                .thenCompose(ignored -> namespace.execute("""
                        CREATE TABLE IF NOT EXISTS %s (
                            id                 INTEGER PRIMARY KEY AUTOINCREMENT,
                            ts                 BIGINT  NOT NULL,
                            from_uuid          TEXT,
                            to_uuid            TEXT,
                            amount             BIGINT  NOT NULL,
                            reason             TEXT    NOT NULL,
                            reference          TEXT,
                            module_id          TEXT,
                            provider_id        TEXT,
                            from_balance_after BIGINT,
                            to_balance_after   BIGINT,
                            status             TEXT    NOT NULL
                        )
                        """.formatted(transactions)))
                .thenCompose(ignored -> namespace.execute(
                        "CREATE INDEX IF NOT EXISTS " + namespace.table("tx_ts_idx")
                                + " ON " + transactions + "(ts)"))
                .thenCompose(ignored -> namespace.execute(
                        "CREATE INDEX IF NOT EXISTS " + namespace.table("tx_from_idx")
                                + " ON " + transactions + "(from_uuid, ts)"))
                .thenCompose(ignored -> namespace.execute(
                        "CREATE INDEX IF NOT EXISTS " + namespace.table("tx_to_idx")
                                + " ON " + transactions + "(to_uuid, ts)"))
                .thenCompose(ignored -> namespace.execute("""
                        CREATE TABLE IF NOT EXISTS pi_schema_version (
                            module TEXT PRIMARY KEY,
                            version INTEGER NOT NULL,
                            applied_at INTEGER NOT NULL
                        )
                        """))
                .thenCompose(ignored -> namespace.execute(
                        "INSERT OR IGNORE INTO pi_schema_version(module, version, applied_at) VALUES('economy', 1, ?)",
                        System.currentTimeMillis()))
                .thenApply(ignored -> null);
    }

    public Optional<Account> account(UUID account) {
        if (account == null) {
            return Optional.empty();
        }
        List<Storage.Row> rows = namespace.query(
                "SELECT name, balance, version FROM " + accounts + " WHERE account_uuid=?",
                account.toString()).join();
        if (rows.isEmpty()) {
            return Optional.empty();
        }
        Storage.Row row = rows.get(0);
        return Optional.of(new Account(account, row.getString("name"),
                row.getLong("balance"), row.getInt("version")));
    }

    public long balance(UUID account) {
        return account(account).map(Account::balance).orElse(0L);
    }

    public void ensureAccount(UUID account, String name, long startingBalance) {
        if (account == null) {
            return;
        }
        long now = System.currentTimeMillis();
        namespace.execute(
                "INSERT OR IGNORE INTO " + accounts
                        + "(account_uuid, name, balance, updated_at, version) VALUES(?,?,?,?,0)",
                account.toString(), name, startingBalance, now).join();
        if (name != null && !name.isBlank()) {
            namespace.execute(
                    "UPDATE " + accounts + " SET name=? WHERE account_uuid=? AND (name IS NULL OR name<>?)",
                    name, account.toString(), name).join();
        }
    }

    public void updateName(UUID account, String name) {
        if (account == null || name == null || name.isBlank()) {
            return;
        }
        namespace.execute(
                "UPDATE " + accounts + " SET name=? WHERE account_uuid=? AND (name IS NULL OR name<>?)",
                name, account.toString(), name).join();
    }

    public List<EconomyService.BalanceEntry> top(int limit) {
        List<Storage.Row> rows = namespace.query(
                "SELECT account_uuid, name, balance FROM " + accounts
                        + " ORDER BY balance DESC LIMIT ?",
                Math.max(1, Math.min(100, limit))).join();
        List<EconomyService.BalanceEntry> entries = new ArrayList<>(rows.size());
        for (Storage.Row row : rows) {
            UUID id;
            try {
                id = UUID.fromString(row.getString("account_uuid"));
            } catch (RuntimeException ex) {
                continue;
            }
            String name = row.getString("name");
            entries.add(new EconomyService.BalanceEntry(id, name == null ? id.toString() : name,
                    row.getLong("balance")));
        }
        return entries;
    }

    public Change apply(Operation operation,
                        UUID from,
                        String fromName,
                        UUID to,
                        String toName,
                        long amount,
                        String reason,
                        String reference,
                        String moduleId,
                        String providerId,
                        boolean allowNegative,
                        long maxBalance) {
        if (operation != Operation.DEPOSIT && from == null) {
            return new Change(EconomyService.Status.ACCOUNT_MISSING, 0, 0, "扣款账户不存在");
        }
        if (operation != Operation.WITHDRAW && to == null) {
            return new Change(EconomyService.Status.ACCOUNT_MISSING, 0, 0, "入账账户不存在");
        }
        if (operation == Operation.TRANSFER && from.equals(to)) {
            return new Change(EconomyService.Status.REJECTED, 0, 0, "不能向自己转账");
        }

        for (int attempt = 0; attempt < 3; attempt++) {
            Change[] out = new Change[1];
            PiResult<Void> result = namespace.transaction(tx -> {
                long now = System.currentTimeMillis();
                Account fromAccount = operation == Operation.DEPOSIT ? null : read(tx, from);
                Account toAccount = operation == Operation.WITHDRAW ? null : read(tx, to);
                long fromBalance = fromAccount == null ? 0L : fromAccount.balance();
                long toBalance = toAccount == null ? 0L : toAccount.balance();

                if (operation != Operation.DEPOSIT && fromAccount == null) {
                    out[0] = new Change(EconomyService.Status.ACCOUNT_MISSING, 0, toBalance, "账户不存在");
                    return;
                }
                if (operation == Operation.WITHDRAW && !allowNegative && fromBalance < amount) {
                    out[0] = new Change(EconomyService.Status.INSUFFICIENT_FUNDS, fromBalance, 0, "余额不足");
                    return;
                }
                if (operation == Operation.TRANSFER && !allowNegative && fromBalance < amount) {
                    out[0] = new Change(EconomyService.Status.INSUFFICIENT_FUNDS, fromBalance, toBalance, "余额不足");
                    return;
                }
                if (operation != Operation.WITHDRAW) {
                    if (toBalance > maxBalance - amount) {
                        out[0] = new Change(EconomyService.Status.REJECTED, fromBalance, toBalance, "余额将超过上限");
                        return;
                    }
                }

                long newFrom = fromBalance;
                long newTo = toBalance;
                if (operation != Operation.DEPOSIT) {
                    newFrom = fromBalance - amount;
                    if (!allowNegative && newFrom < 0) {
                        out[0] = new Change(EconomyService.Status.INSUFFICIENT_FUNDS, fromBalance, toBalance, "余额不足");
                        return;
                    }
                    write(tx, from, newFrom, fromAccount.version(), fromName, now);
                }
                if (operation != Operation.WITHDRAW) {
                    newTo = toBalance + amount;
                    if (toAccount == null) {
                        insert(tx, to, toName, newTo, now);
                    } else {
                        write(tx, to, newTo, toAccount.version(), toName, now);
                    }
                }
                tx.insert("INSERT INTO " + transactions
                                + "(ts, from_uuid, to_uuid, amount, reason, reference, module_id, provider_id,"
                                + " from_balance_after, to_balance_after, status) VALUES(?,?,?,?,?,?,?,?,?,?,?)",
                        now,
                        from == null ? null : from.toString(),
                        to == null ? null : to.toString(),
                        amount,
                        reason == null ? "" : reason,
                        reference,
                        moduleId,
                        providerId,
                        newFrom,
                        newTo,
                        EconomyService.Status.SUCCESS.name());
                out[0] = new Change(EconomyService.Status.SUCCESS, newFrom, newTo, "成功");
            }).join();

            if (result.ok()) {
                return out[0];
            }
            boolean conflict = result.error() == ErrorCode.CONFLICT;
            if (!conflict) {
                return new Change(EconomyService.Status.ERROR, 0, 0,
                        result.message() == null ? "经济存储失败" : result.message());
            }
        }
        return new Change(EconomyService.Status.ERROR, 0, 0, "经济存储并发冲突，请重试");
    }

    private Account read(Storage.Transaction tx, UUID account) {
        List<Storage.Row> rows = tx.query(
                "SELECT name, balance, version FROM " + accounts + " WHERE account_uuid=?",
                account.toString());
        if (rows.isEmpty()) {
            return null;
        }
        Storage.Row row = rows.get(0);
        return new Account(account, row.getString("name"), row.getLong("balance"), row.getInt("version"));
    }

    private void write(Storage.Transaction tx, UUID account, long balance, int version,
                       String name, long now) {
        int rows = tx.execute(
                "UPDATE " + accounts + " SET balance=?, updated_at=?, version=version+1,"
                        + " name=COALESCE(?, name) WHERE account_uuid=? AND version=?",
                balance, now, name, account.toString(), version);
        if (rows != 1) {
            throw new PiException(ErrorCode.CONFLICT, "account version conflict");
        }
    }

    private void insert(Storage.Transaction tx, UUID account, String name, long balance, long now) {
        tx.insert("INSERT INTO " + accounts
                        + "(account_uuid, name, balance, updated_at, version) VALUES(?,?,?,?,0)",
                account.toString(), name, balance, now);
    }

    public enum Operation {
        DEPOSIT,
        WITHDRAW,
        TRANSFER
    }

    public record Account(UUID id, String name, long balance, int version) {
    }

    public record Change(EconomyService.Status status, long fromBalanceAfter, long toBalanceAfter,
                         String message) {
    }
}