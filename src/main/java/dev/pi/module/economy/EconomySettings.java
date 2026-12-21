package dev.pi.module.economy;

import dev.pi.api.economy.EconomyService.CurrencyInfo;
import dev.pi.api.message.MessageService;
import dev.pi.api.module.ModuleConfig;

import java.math.BigDecimal;
import java.util.Map;

public record EconomySettings(
        String provider,
        boolean mirrorTransactions,
        String currencyId,
        String currencyName,
        String currencySymbol,
        int decimals,
        long startingBalance,
        long maxBalance,
        boolean allowNegative,
        long payMin,
        long payMax
) {

    public static EconomySettings from(ModuleConfig config, MessageService messages) {
        return new EconomySettings(
                config.getString("provider", "auto").toLowerCase(),
                config.getBoolean("mirror_transactions", true),
                config.getString("currency.id", "virtual"),
                config.getString("currency.name", messages.get("defaults.currency.name")),
                config.getString("currency.symbol", "G"),
                clamp(config.getInt("currency.decimals", 2), 0, 6),
                longValue(config, "starting_balance", 100L),
                longValue(config, "max_balance", Long.MAX_VALUE),
                config.getBoolean("allow_negative", false),
                Math.max(1, longValue(config, "pay.min", 1L)),
                Math.max(1, longValue(config, "pay.max", 1_000_000L))
        );
    }

    public CurrencyInfo currency() {
        return new CurrencyInfo(currencyId, currencyName, currencySymbol, decimals);
    }

    public String format(long amount) {
        String number = decimals > 0
                ? BigDecimal.valueOf(amount, decimals).toPlainString()
                : Long.toString(amount);
        return number + " " + currencySymbol;
    }

    public long parseAmount(String raw) {
        return parseAmount(raw, false);
    }

    public long parseAmount(String raw, boolean allowZero) {
        if (raw == null || raw.isBlank()) {
            throw new AmountException("economy.amount.empty");
        }
        BigDecimal value;
        try {
            value = new BigDecimal(raw.trim());
        } catch (NumberFormatException ex) {
            throw new AmountException("economy.amount.invalid", raw);
        }
        if (value.signum() < 0 || (value.signum() == 0 && !allowZero)) {
            throw new AmountException("economy.amount.positive");
        }
        if (value.stripTrailingZeros().scale() > decimals) {
            throw new AmountException("economy.amount.decimals", decimals);
        }
        try {
            return value.movePointRight(decimals).longValueExact();
        } catch (ArithmeticException ex) {
            throw new AmountException("economy.amount.overflow");
        }
    }

    public static final class AmountException extends IllegalArgumentException {
        private final String key;
        private final Object[] args;

        public AmountException(String key, Object... args) {
            super(key);
            this.key = key;
            this.args = args;
        }

        public String key() {
            return key;
        }

        public Object[] args() {
            return args;
        }
    }

    private static long longValue(ModuleConfig config, String path, long fallback) {
        Object node = config.raw();
        for (String segment : path.split("\\.")) {
            if (!(node instanceof Map<?, ?> map)) {
                return fallback;
            }
            node = map.get(segment);
        }
        if (node instanceof Number number) {
            return number.longValue();
        }
        if (node == null) {
            return fallback;
        }
        try {
            return Long.parseLong(node.toString().trim());
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}