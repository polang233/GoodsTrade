package cc.sbsj.polang.goodstrade.hook.economy.provider;

import net.milkbowl.vault.economy.Economy;
import org.junit.Test;

import java.lang.reflect.Proxy;
import java.math.BigDecimal;

import static org.junit.Assert.assertTrue;

public class VaultEconomyProviderTest {
    @Test public void missingDepositAndWithdrawalAcknowledgementsAreUnknown() {
        Economy backend = (Economy) Proxy.newProxyInstance(Economy.class.getClassLoader(), new Class<?>[]{Economy.class},
                (proxy, method, args) -> {
                    if (method.getName().equals("withdrawPlayer") || method.getName().equals("depositPlayer")) return null;
                    throw new UnsupportedOperationException(method.getName());
                });
        VaultEconomyProvider provider = new VaultEconomyProvider(backend, null);
        assertTrue(provider.withdraw(null, BigDecimal.ONE).isOutcomeUnknown());
        assertTrue(provider.deposit(null, BigDecimal.ONE).isOutcomeUnknown());
    }
}
