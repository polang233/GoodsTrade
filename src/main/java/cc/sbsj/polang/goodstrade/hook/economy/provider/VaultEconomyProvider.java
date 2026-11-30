package cc.sbsj.polang.goodstrade.hook.economy.provider;

import cc.sbsj.polang.goodstrade.GoodsTrade;
import net.milkbowl.vault.economy.Economy;
import net.milkbowl.vault.economy.EconomyResponse;
import cc.sbsj.polang.goodstrade.hook.economy.EconomyProvider;
import cc.sbsj.polang.goodstrade.hook.economy.EconomyTransactionResult;

import org.bukkit.entity.Player;
import org.bukkit.plugin.RegisteredServiceProvider;

import java.math.BigDecimal;

public final class VaultEconomyProvider implements EconomyProvider {
    private final Economy economy;
    private final org.bukkit.plugin.Plugin owner;

    VaultEconomyProvider(Economy economy, org.bukkit.plugin.Plugin owner) {
        this.economy = economy;
        this.owner = owner;
    }

    public static VaultEconomyProvider hook(GoodsTrade plugin, boolean meowEcoConfigured) {
        RegisteredServiceProvider<Economy> registration = plugin.getServer()
                .getServicesManager().getRegistration(Economy.class);
        if (registration == null || registration.getProvider() == null) return null;
        if (meowEcoConfigured && "MeowEco".equalsIgnoreCase(registration.getPlugin().getName())) {
            throw new IllegalStateException("Vault 指向 MeowEco，请用 meoweco 条目配置需要交易的币种");
        }
        return new VaultEconomyProvider(registration.getProvider(), registration.getPlugin());
    }

    @Override public boolean isAvailable() { return owner.isEnabled() && economy.isEnabled(); }

    @Override
    public boolean has(Player player, BigDecimal amount) {
        return economy.has(player, amount.doubleValue());
    }

    @Override
    public EconomyTransactionResult withdraw(Player player, BigDecimal amount) {
        return convert(economy.withdrawPlayer(player, amount.doubleValue()));
    }

    @Override
    public EconomyTransactionResult deposit(Player player, BigDecimal amount) {
        return convert(economy.depositPlayer(player, amount.doubleValue()));
    }

    @Override
    public String format(BigDecimal amount) {
        return economy.format(amount.doubleValue());
    }

    @Override
    public String getName() {
        return economy.getName();
    }

    private EconomyTransactionResult convert(EconomyResponse response) {
        if (response == null || response.type == null) return EconomyTransactionResult.unknown("Vault 返回空响应或空状态");
        if (response.transactionSuccess()) {
            return EconomyTransactionResult.success();
        }
        return EconomyTransactionResult.failure(response.errorMessage);
    }
}
