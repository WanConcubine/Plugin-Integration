package dev.pi.module.economy;

import dev.pi.api.economy.EconomyService;
import dev.pi.api.message.MessageService;
import dev.pi.api.event.PiEconomyPostTransactionEvent;
import dev.pi.api.event.PiEconomyPreTransactionEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.util.List;
import java.util.UUID;

public final class VirtualEconomyService implements EconomyService {

    private static final String PROVIDER = "virtual";
    private static final String MODULE = "economy";

    private final EconomySettings settings;
    private final EconomyStore store;
    private final MessageService messages;
    private final ThreadLocal<Boolean> mutating = ThreadLocal.withInitial(() -> false);
    private volatile boolean enabled;

    public VirtualEconomyService(EconomySettings settings, EconomyStore store, MessageService messages) {
        this.settings = settings;
        this.store = store;
        this.messages = messages;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    @Override
    public boolean isAvailable() {
        return enabled;
    }

    @Override
    public String providerId() {
        return PROVIDER;
    }

    @Override
    public CurrencyInfo currency() {
        return settings.currency();
    }

    @Override
    public long balance(UUID account) {
        if (!enabled || account == null) {
            return 0;
        }
        try {
            return store.balance(account);
        } catch (RuntimeException ex) {
            return 0;
        }
    }

    @Override
    public EconomyResult withdraw(UUID account, long amount, String reason, String reference) {
        return execute(EconomyStore.Operation.WITHDRAW, account, null, amount, reason, reference);
    }

    @Override
    public EconomyResult deposit(UUID account, long amount, String reason, String reference) {
        return execute(EconomyStore.Operation.DEPOSIT, null, account, amount, reason, reference);
    }

    @Override
    public EconomyResult transfer(UUID from, UUID to, long amount, String reason, String reference) {
        return execute(EconomyStore.Operation.TRANSFER, from, to, amount, reason, reference);
    }

    @Override
    public List<BalanceEntry> top(int limit) {
        if (!enabled) {
            return List.of();
        }
        try {
            return store.top(limit);
        } catch (RuntimeException ex) {
            return List.of();
        }
    }

    private EconomyResult execute(EconomyStore.Operation operation, UUID from, UUID to,
                                  long amount, String reason, String reference) {
        if (!enabled) {
            return new EconomyResult(Status.UNAVAILABLE, 0, messages.get("economy.unavailable"));
        }
        if (amount <= 0) {
            return new EconomyResult(Status.REJECTED, 0, messages.get("economy.amount.positive"));
        }
        if (mutating.get()) {
            return new EconomyResult(Status.REJECTED, 0, messages.get("economy.reentry"));
        }

        mutating.set(true);
        try {
            PiEconomyPreTransactionEvent pre = new PiEconomyPreTransactionEvent(
                    from, to, amount, reason, reference, MODULE, PROVIDER);
            NeoForge.EVENT_BUS.post(pre);
            if (pre.isCanceled()) {
                long fromAfter = from == null ? 0 : store.balance(from);
                long toAfter = to == null ? 0 : store.balance(to);
                post(from, to, amount, reason, reference, Status.REJECTED, fromAfter, toAfter);
                return new EconomyResult(Status.REJECTED, fromAfter, messages.get("economy.cancelled"));
            }

            EconomyStore.Change change = store.apply(operation, from, null, to, null,
                    amount, reason, reference, MODULE, PROVIDER,
                    settings.allowNegative(), settings.maxBalance());
            post(from, to, amount, reason, reference, change.status(),
                    change.fromBalanceAfter(), change.toBalanceAfter());
            return new EconomyResult(change.status(),
                    change.toBalanceAfter() != 0 ? change.toBalanceAfter() : change.fromBalanceAfter(),
                    change.message());
        } catch (RuntimeException ex) {
            post(from, to, amount, reason, reference, Status.ERROR, 0, 0);
            return new EconomyResult(Status.ERROR, 0,
                    ex.getMessage() == null ? messages.get("economy.storage_failed") : ex.getMessage());
        } finally {
            mutating.set(false);
        }
    }

    private void post(UUID from, UUID to, long amount, String reason, String reference,
                      Status status, long fromAfter, long toAfter) {
        NeoForge.EVENT_BUS.post(new PiEconomyPostTransactionEvent(
                from, to, amount, reason, reference, MODULE, PROVIDER, status, fromAfter, toAfter));
    }
}