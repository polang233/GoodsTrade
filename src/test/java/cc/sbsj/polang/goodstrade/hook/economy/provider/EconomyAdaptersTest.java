package cc.sbsj.polang.goodstrade.hook.economy.provider;

import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.PluginDescriptionFile;
import org.junit.Test;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import static org.junit.Assert.*;

/** API 契约替身测试，不代表已经启动第三方插件进行联调。 */
public class EconomyAdaptersTest {
    private final UUID id = UUID.randomUUID();
    private final Player player = (Player) Proxy.newProxyInstance(Player.class.getClassLoader(),
            new Class<?>[]{Player.class}, (p, m, a) -> {
                if (m.getName().equals("getUniqueId")) return id;
                throw new UnsupportedOperationException(m.getName());
            });

    public interface ApiPlugin extends Plugin { Object getAPI(); }

    private Plugin plugin(Object api, boolean enabled) {
        return plugin(api, enabled, "26.11.0");
    }

    private Plugin plugin(Object api, boolean enabled, String version) {
        return (Plugin) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{ApiPlugin.class}, (p, m, a) -> {
            switch (m.getName()) {
                case "getAPI": return api;
                case "isEnabled": return enabled;
                case "getName": return "TestEconomy";
                case "getDescription": return new PluginDescriptionFile("TestEconomy", version, "test.TestEconomy");
                default: throw new UnsupportedOperationException(m.getName());
            }
        });
    }

    @Test public void pointsUseUuidAndRejectFractionalOrOverflowAmounts() throws Exception {
        PointsApi api = new PointsApi();
        api.points.put(id, 100);
        PlayerPointsEconomyProvider provider = new PlayerPointsEconomyProvider(plugin(api, true));
        assertTrue(provider.supports(new BigDecimal("10.0")));
        assertFalse(provider.supports(new BigDecimal("0.5")));
        assertFalse(provider.supports(new BigDecimal("2147483648")));
        assertFalse(provider.supports(new BigDecimal("-1")));
        assertTrue(provider.withdraw(player, BigDecimal.TEN).isSuccess());
        assertEquals(90, api.look(id));
        assertTrue(provider.deposit(player, BigDecimal.TEN).isSuccess());
        assertEquals(100, api.look(id));
        assertFalse(provider.withdraw(player, new BigDecimal("101")).isSuccess());
        api.points.put(id, Integer.MAX_VALUE);
        assertFalse(provider.deposit(player, BigDecimal.ONE).isSuccess());
        assertEquals(Integer.MAX_VALUE, api.look(id));
    }

    @Test public void pointsPropagateRejectedWrites() throws Exception {
        PointsApi api = new PointsApi();
        api.points.put(id, 100);
        api.reject = true;
        PlayerPointsEconomyProvider provider = new PlayerPointsEconomyProvider(plugin(api, true));
        assertFalse(provider.withdraw(player, BigDecimal.ONE).isSuccess());
        assertFalse(provider.deposit(player, BigDecimal.ONE).isSuccess());
        assertEquals(100, api.look(id));
    }

    @Test public void excellentUsesConfiguredCurrencyAndProtectsIntegerAndBalanceLimits() throws Exception {
        ExcellentApi api = new ExcellentApi();
        ExcellentEconomyProvider provider = new ExcellentEconomyProvider(plugin(api, true), "tokens");
        assertFalse(provider.supports(new BigDecimal("0.5")));
        assertTrue(provider.withdraw(player, BigDecimal.TEN).isSuccess());
        assertEquals(90, api.balance, 0);
        assertEquals("tokens", api.lastCurrency);
        assertTrue(provider.deposit(player, BigDecimal.TEN).isSuccess());
        assertFalse(provider.deposit(player, BigDecimal.ONE).isSuccess());
        assertEquals(100, api.balance, 0);
        api.currency.integer = false;
        assertTrue(provider.withdraw(player, new BigDecimal("0.5")).isSuccess());
        assertEquals(99.5, api.balance, 0);
        assertTrue(provider.deposit(player, new BigDecimal("0.5")).isSuccess());
    }

    @Test public void excellentStopsWhenOperationsDisabledOrCurrencyRemoved() throws Exception {
        ExcellentApi api = new ExcellentApi();
        ExcellentEconomyProvider provider = new ExcellentEconomyProvider(plugin(api, true), "tokens");
        api.enabled = false;
        assertFalse(provider.isAvailable());
        assertFalse(provider.withdraw(player, BigDecimal.ONE).isSuccess());
        api.enabled = true;
        api.currency = null;
        assertFalse(provider.isAvailable());
        assertFalse(provider.deposit(player, BigDecimal.ONE).isSuccess());
        assertEquals(100, api.balance, 0);
    }

    @Test(expected = IllegalArgumentException.class)
    public void excellentUnknownCurrencyCannotHook() throws Exception {
        new ExcellentEconomyProvider(plugin(new ExcellentApi(), true), "missing");
    }

    @Test public void meowEcoUsesCurrencyPrecisionAndPlayerTradeReceipts() throws Exception {
        MeowEcoApi api = new MeowEcoApi();
        Plugin plugin = plugin(api, true);
        MeowEcoEconomyProvider coins = new MeowEcoEconomyProvider(plugin, api, "coins");
        MeowEcoEconomyProvider gems = new MeowEcoEconomyProvider(plugin, api, "gems");
        BigDecimal fraction = new BigDecimal("0.5");
        assertTrue(coins.supports(fraction));
        assertFalse(gems.supports(fraction));
        assertFalse(coins.supports(new BigDecimal("9007199254740992")));
        assertFalse(coins.has(player, BigDecimal.TEN));
        assertFalse(coins.debit(player, BigDecimal.TEN, "denied").isSuccess());
        assertTrue(gems.has(player, BigDecimal.TEN));
        assertTrue(gems.debit(player, BigDecimal.TEN, "gems-payment").isSuccess());
        assertEquals(id, api.lastPlayer);
        assertEquals("gems", api.lastCurrency);
        assertTrue(api.playerTrade);
        assertTrue(gems.refund(player, BigDecimal.TEN, "gems-payment").isSuccess());
        assertEquals("gems-payment", api.lastReference);
    }

    @Test public void meowEcoChecksReceiptWhenDebitOrRefundResponseIsLost() throws Exception {
        MeowEcoApi api = new MeowEcoApi();
        MeowEcoEconomyProvider provider = new MeowEcoEconomyProvider(plugin(api, true), api, "gems");
        api.loseResponse = true;
        assertTrue(provider.debit(player, BigDecimal.TEN, "payment").isSuccess());
        assertTrue(provider.refund(player, BigDecimal.TEN, "payment").isSuccess());
        api.receiptsUnavailable = true;
        assertTrue(provider.debit(player, BigDecimal.TEN, "unknown").isOutcomeUnknown());
    }

    @Test public void meowEco2674UsesAvailableBalancesAndOrdinaryRefundsPerCurrency() throws Exception {
        LegacyMeowEcoApi api = new LegacyMeowEcoApi();
        Plugin plugin = plugin(api, true, "26.7.4");
        MeowEcoEconomyProvider coins = new MeowEcoEconomyProvider(plugin, api, "coins");
        MeowEcoEconomyProvider gems = new MeowEcoEconomyProvider(plugin, api, "gems");
        BigDecimal amount = BigDecimal.TEN;

        assertTrue(coins.supports(new BigDecimal("0.5")));
        assertFalse(gems.supports(new BigDecimal("0.5")));
        assertFalse(coins.has(player, amount));
        assertFalse(coins.debit(player, amount, "blocked").isSuccess());
        assertTrue(gems.has(player, amount));
        assertTrue(gems.debit(player, amount, "payment").isSuccess());
        assertEquals(40, api.getAvailableBalance(id, "gems"), 0);
        assertTrue(gems.refund(player, amount, "payment").isSuccess());
        assertEquals(50, api.getAvailableBalance(id, "gems"), 0);
        assertEquals(5, api.getAvailableBalance(id, "coins"), 0);
        assertEquals(id, api.lastPlayer);
    }

    @Test(expected = NoSuchMethodException.class)
    public void meowEcoNewVersionWithMissingReceiptApiDoesNotFallBack() throws Exception {
        LegacyMeowEcoApi api = new LegacyMeowEcoApi();
        new MeowEcoEconomyProvider(plugin(api, true), api, "coins");
    }

    @Test(expected = IllegalArgumentException.class)
    public void meowEcoUnknownCurrencyCannotHook() throws Exception {
        MeowEcoApi api = new MeowEcoApi();
        new MeowEcoEconomyProvider(plugin(api, true), api, "missing");
    }

    public static class PointsApi {
        final Map<UUID, Integer> points = new HashMap<>();
        boolean reject;
        public int look(UUID id) { return points.getOrDefault(id, 0); }
        public boolean take(UUID id, int amount) { return give(id, -amount); }
        public boolean give(UUID id, int amount) {
            if (reject) return false;
            points.put(id, look(id) + amount);
            return true;
        }
    }

    public static class Currency {
        boolean integer = true;
        public boolean isInteger() { return integer; }
        public boolean isUnderLimit(double amount) { return amount <= 100; }
    }

    public static class ExcellentApi {
        Currency currency = new Currency();
        double balance = 100;
        boolean enabled = true;
        String lastCurrency;
        public Currency getCurrency(String id) { return id.equals("tokens") ? currency : null; }
        public boolean canPerformOperations() { return enabled; }
        public double getBalance(Player player, String id) { lastCurrency = id; return balance; }
        public boolean withdraw(Player player, String id, double amount) { lastCurrency = id; balance -= amount; return true; }
        public boolean deposit(Player player, String id, double amount) { lastCurrency = id; balance += amount; return true; }
    }

    public static class MeowEcoCurrency {
        private final int decimals;
        MeowEcoCurrency(int decimals) { this.decimals = decimals; }
        public int getDecimalPlaces() { return decimals; }
    }

    public static class LegacyMeowEcoApi {
        private final Map<String, Double> balances = new HashMap<>();
        private UUID lastPlayer;

        LegacyMeowEcoApi() {
            balances.put("coins", 5.0);
            balances.put("gems", 50.0);
        }

        public MeowEcoCurrency getCurrency(String id) { return new MeowEcoCurrency(id.equals("coins") ? 2 : 0); }

        public double getAvailableBalance(UUID player, String id) { return balances.get(id); }

        public boolean withdraw(UUID player, String id, double amount) {
            if (getAvailableBalance(player, id) < amount) return false;
            return deposit(player, id, -amount);
        }

        public boolean deposit(UUID player, String id, double amount) {
            lastPlayer = player;
            balances.put(id, getAvailableBalance(player, id) + amount);
            return true;
        }
    }

    public static class MeowEcoApi {
        private final Map<String, String> receipts = new HashMap<>();
        private UUID lastPlayer;
        private String lastCurrency, lastReference;
        private boolean playerTrade, loseResponse, receiptsUnavailable;

        public MeowEcoCurrency getCurrency(String id) {
            if (id.equals("coins")) return new MeowEcoCurrency(2);
            if (id.equals("gems")) return new MeowEcoCurrency(0);
            return null;
        }

        public double getTransferableBalance(UUID player, String id) { return id.equals("gems") ? 50 : 5; }

        public boolean debitWithReceipt(UUID player, String id, double amount, String reference, boolean playerTrade) {
            lastPlayer = player;
            lastCurrency = id;
            this.playerTrade = playerTrade;
            if (playerTrade && amount > getTransferableBalance(player, id)) return false;
            receipts.put(reference, "DEBITED");
            if (loseResponse) throw new IllegalStateException("lost response");
            return true;
        }

        public boolean refundReceipt(UUID player, String id, String reference) {
            lastReference = reference;
            if (!receipts.containsKey(reference)) return false;
            receipts.put(reference, "REFUNDED");
            if (loseResponse) throw new IllegalStateException("lost response");
            return true;
        }

        public String getReceiptState(UUID player, String id, String reference) {
            return receiptsUnavailable ? "UNAVAILABLE" : receipts.getOrDefault(reference, "MISSING");
        }

        public boolean withdrawForPlayerTrade(UUID player, String id, double amount) { return amount <= getTransferableBalance(player, id); }
        public boolean deposit(UUID player, String id, double amount) { return true; }
    }
}
