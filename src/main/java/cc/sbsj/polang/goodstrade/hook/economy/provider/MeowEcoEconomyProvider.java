package cc.sbsj.polang.goodstrade.hook.economy.provider;

import cc.sbsj.polang.goodstrade.hook.economy.EconomyTransactionResult;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.util.UUID;
import java.util.function.Supplier;

/** 按币种接入 MeowEco，支持 26.7.4 的普通存取款和新版交易凭据。 */
public final class MeowEcoEconomyProvider extends ReflectiveEconomyProvider {
    private static final double MAX_SAFE_BALANCE = 0x1.fffffffffffffp52;

    private final String currencyId;
    private final Method getCurrency;
    private final Method getDecimalPlaces;
    private final Method getSpendableBalance;
    private final Method debitWithReceipt;
    private final Method refundReceipt;
    private final Method getReceiptState;
    private final Method withdraw;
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
        debitWithReceipt = findReceiptDebit(type);
        boolean legacy = debitWithReceipt == null;
        getSpendableBalance = type.getMethod(legacy ? "getAvailableBalance" : "getTransferableBalance", UUID.class, String.class);
        withdraw = type.getMethod(legacy ? "withdraw" : "withdrawForPlayerTrade", UUID.class, String.class, double.class);
        refundReceipt = legacy ? null : type.getMethod("refundReceipt", UUID.class, String.class, String.class);
        getReceiptState = legacy ? null : type.getMethod("getReceiptState", UUID.class, String.class, String.class);
        deposit = type.getMethod("deposit", UUID.class, String.class, double.class);
        if (currency() == null) throw new IllegalArgumentException("不存在币种: " + currencyId);
    }

    private Method findReceiptDebit(Class<?> type) throws NoSuchMethodException {
        try {
            return type.getMethod("debitWithReceipt", UUID.class, String.class, double.class, String.class, boolean.class);
        } catch (NoSuchMethodException exception) {
            // 只兼容已核对的旧接口，避免新版接口不完整时绕过赠金限制。
            if ("26.7.4".equals(plugin.getDescription().getVersion())) return null;
            throw exception;
        }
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
        double available = ((Number) invoke(getSpendableBalance, api, player.getUniqueId(), currencyId)).doubleValue();
        return available >= amount.doubleValue();
    }

    @Override public EconomyTransactionResult debit(Player player, BigDecimal amount, String reference) {
        if (debitWithReceipt == null) return withdraw(player, amount);
        UUID id = player.getUniqueId();
        return receiptResult(id, reference, "DEBITED",
                () -> invoke(debitWithReceipt, api, id, currencyId, amount.doubleValue(), reference, true));
    }

    @Override public EconomyTransactionResult refund(Player player, BigDecimal amount, String reference) {
        if (refundReceipt == null) return deposit(player, amount);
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
        return writeBalance(withdraw, player, amount);
    }

    @Override public EconomyTransactionResult deposit(Player player, BigDecimal amount) {
        return writeBalance(deposit, player, amount);
    }

    private EconomyTransactionResult writeBalance(Method operation, Player player, BigDecimal amount) {
        try {
            return result(invoke(operation, api, player.getUniqueId(), currencyId, amount.doubleValue()));
        } catch (RuntimeException | LinkageError exception) {
            // 普通存取款没有凭据，调用异常时交由结算层报告待核对。
            return EconomyTransactionResult.unknown(exception.toString());
        }
    }
}
