package cc.sbsj.polang.goodstrade.hook.economy.provider;

import cc.sbsj.polang.goodstrade.hook.economy.EconomyTransactionResult;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.util.UUID;
import java.util.function.Supplier;

/** MeowEco 26.11.0 起提供的玩家交易与退款接口。 */
public final class MeowEcoEconomyProvider extends ReflectiveEconomyProvider {
    private static final double MAX_SAFE_BALANCE = 0x1.fffffffffffffp52;

    private final String currencyId;
    private final Method getCurrency;
    private final Method getDecimalPlaces;
    private final Method getTransferableBalance;
    private final Method debitWithReceipt;
    private final Method refundReceipt;
    private final Method getReceiptState;
    private final Method withdrawForPlayerTrade;
    private final Method deposit;

    public MeowEcoEconomyProvider(Plugin plugin, String currencyId) throws ReflectiveOperationException {
        this(plugin, loadApi(plugin), currencyId);
    }

    MeowEcoEconomyProvider(Plugin plugin, Object api, String currencyId) throws ReflectiveOperationException {
        super(plugin, api);
        this.currencyId = currencyId;
        Class<?> type = api.getClass();
        getCurrency = type.getMethod("getCurrency", String.class);
        getDecimalPlaces = getCurrency.getReturnType().getMethod("getDecimalPlaces");
        getTransferableBalance = type.getMethod("getTransferableBalance", UUID.class, String.class);
        debitWithReceipt = type.getMethod("debitWithReceipt", UUID.class, String.class, double.class,
                String.class, boolean.class);
        refundReceipt = type.getMethod("refundReceipt", UUID.class, String.class, String.class);
        getReceiptState = type.getMethod("getReceiptState", UUID.class, String.class, String.class);
        withdrawForPlayerTrade = type.getMethod("withdrawForPlayerTrade", UUID.class, String.class, double.class);
        deposit = type.getMethod("deposit", UUID.class, String.class, double.class);
        if (currency() == null) throw new IllegalArgumentException("不存在币种: " + currencyId);
    }

    private static Object loadApi(Plugin plugin) throws ReflectiveOperationException {
        Class<?> apiType = Class.forName("com.xiaoyiluck.meoweco.api.MeowEcoAPI", false,
                plugin.getClass().getClassLoader());
        return apiType.getMethod("get").invoke(null);
    }

    private Object currency() { return invoke(getCurrency, api, currencyId); }

    @Override public String getName() { return plugin.getName() + ":" + currencyId; }

    @Override public boolean isAvailable() { return super.isAvailable() && currency() != null; }

    @Override public boolean supports(BigDecimal amount) {
        if (!super.supports(amount) || !super.isAvailable()) return false;
        Object currency = currency();
        if (currency == null) return false;
        int decimals = Math.max(0, ((Number) invoke(getDecimalPlaces, currency)).intValue());
        double value = amount.doubleValue();
        return amount.stripTrailingZeros().scale() <= decimals && value <= MAX_SAFE_BALANCE
                && BigDecimal.valueOf(value).compareTo(amount) == 0;
    }

    @Override public boolean has(Player player, BigDecimal amount) {
        double transferable = ((Number) invoke(getTransferableBalance, api, player.getUniqueId(), currencyId)).doubleValue();
        return transferable >= amount.doubleValue();
    }

    @Override public EconomyTransactionResult debit(Player player, BigDecimal amount, String reference) {
        UUID id = player.getUniqueId();
        return receiptResult(id, reference, "DEBITED",
                () -> invoke(debitWithReceipt, api, id, currencyId, amount.doubleValue(), reference, true));
    }

    @Override public EconomyTransactionResult refund(Player player, BigDecimal amount, String reference) {
        UUID id = player.getUniqueId();
        return receiptResult(id, reference, "REFUNDED", () -> invoke(refundReceipt, api, id, currencyId, reference));
    }

    private EconomyTransactionResult receiptResult(UUID id, String reference, String expectedState,
                                                   Supplier<Object> operation) {
        String reason = "MeowEco 拒绝操作";
        try {
            if (Boolean.TRUE.equals(operation.get())) return EconomyTransactionResult.success();
        } catch (RuntimeException | LinkageError exception) {
            reason = exception.toString();
        }
        try {
            String state = (String) invoke(getReceiptState, api, id, currencyId, reference);
            if (expectedState.equals(state)) return EconomyTransactionResult.success();
            if ("MISSING".equals(state) || "DEBITED".equals(state) || "REFUNDED".equals(state)) {
                return EconomyTransactionResult.failure(reason + ", 凭据状态=" + state);
            }
            return EconomyTransactionResult.unknown(reason + ", 凭据状态=" + state);
        } catch (RuntimeException | LinkageError exception) {
            return EconomyTransactionResult.unknown(reason + ", 无法读取凭据: " + exception);
        }
    }

    @Override public EconomyTransactionResult withdraw(Player player, BigDecimal amount) {
        return result(invoke(withdrawForPlayerTrade, api, player.getUniqueId(), currencyId, amount.doubleValue()));
    }

    @Override public EconomyTransactionResult deposit(Player player, BigDecimal amount) {
        try {
            return result(invoke(deposit, api, player.getUniqueId(), currencyId, amount.doubleValue()));
        } catch (RuntimeException | LinkageError exception) {
            // 入账没有凭据。状态不明时贸然退款可能产生重复资金。
            return EconomyTransactionResult.unknown(exception.toString());
        }
    }
}
