package cc.sbsj.polang.goodstrade.gui.view;

import cc.sbsj.polang.goodstrade.GoodsTrade;
import cc.sbsj.polang.goodstrade.config.ViewConfig;
import cc.sbsj.polang.goodstrade.compat.ServerCompatibility;
import cc.sbsj.polang.goodstrade.gui.Gui;
import cc.sbsj.polang.goodstrade.gui.GuiButton;
import cc.sbsj.polang.goodstrade.trade.TradeManager;
import cc.sbsj.polang.goodstrade.trade.TradeSession;
import cc.sbsj.polang.goodstrade.trade.EconomyTradeService;
import cc.sbsj.polang.goodstrade.trade.MoneyTrade;
import cc.sbsj.polang.goodstrade.hook.economy.TradeCurrency;
import cc.sbsj.polang.goodstrade.util.Utils;
import cc.sbsj.polang.goodstrade.util.ItemBlackList;
import cc.sbsj.polang.goodstrade.util.TradeSounds;
import com.cryptomorin.xseries.XSound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
    ~~~~@~~~~
    ~~~~@~~~~
    ~~~~@~~~~
    ~~~~@~~~~
    MMMM@MMMM
    #FFF#TTT#

    ~=操作格
    #=背景物品
    @=中间提示物品
    M=各自选中的币种金额调整按钮
    F=交易发起者的确认状态
    T=交易接受者的确认状态
*/
public class TradeView extends View {
    TradeSession session;
    private Gui gui;
    private BukkitTask countdown;
    Player cancelledPlayer = null;  // 记录谁取消了等待状态

    public TradeView() {
    }

    public void open(Player sender, Player target) {
        if (!TradeManager.checkStartLocations(sender, target)) return;
        // 创建交易会话
        session = TradeManager.createSession(sender, target, this);
        initializeGui(sender, sender.getName(), target.getName());
        // 给发送者打开界面
        gui.open(sender);
        TradeSounds.opened(sender);
        // 接收者打开界面
        gui.open(target);
        TradeSounds.opened(target);
    }

    public void openTest(Player administrator, String virtualPlayerName) {
        if (!TradeManager.checkStartLocations(administrator, administrator)) return;
        session = TradeManager.createTestSession(administrator, virtualPlayerName, this);
        initializeGui(administrator, administrator.getName(), virtualPlayerName);
        gui.open(administrator);
        TradeSounds.opened(administrator);
        administrator.sendMessage(GoodsTrade.getPrefix() + GoodsTrade.lang.getString("trade-status.test-opening"));
    }

    private void initializeGui(Player owner, String senderName, String targetName) {
        // 创建 GUI 界面，使用玩家名称作为标题
        gui = new Gui(owner, Utils.createTwoPlayerTitle(senderName, targetName), 6);
        //添加背景格
        gui.addAllBackGround();
        //添加交易物品格
        addTradeSlots();
        //添加控制按钮
        addControlButtons();
    }


    private void addTradeSlots() {
        for (int slot : View.senderTradeSlots) {
            setTradeItemButton(slot, true);
        }
        for (int slot : View.targetTradeSlots) {
            setTradeItemButton(slot, false);
        }
    }

    public void setTradeItemButton(int slot, boolean senderSide) {
        GuiButton button = new GuiButton(null);
        button.setOnClick(event -> {
            Player user = (Player) event.getWhoClicked();
            if (!session.canControlSide(user, senderSide)) {
                user.sendMessage(GoodsTrade.getPrefix() + GoodsTrade.lang.getString("trade-gui.self-operation"));
                TradeSounds.denied(user);
                event.setCancelled(true);
                return;
            } else {
                event.setCancelled(false);
            }
            if (senderSide) {
                if (session.isSenderReady()) {
                    event.setCancelled(true);
                    user.sendMessage(GoodsTrade.getPrefix() + GoodsTrade.lang.getString("trade-gui.items-locked"));
                    TradeSounds.denied(user);
                    return;
                }
            } else {
                if (session.isTargetReady()) {
                    event.setCancelled(true);
                    user.sendMessage(GoodsTrade.getPrefix() + GoodsTrade.lang.getString("trade-gui.items-locked"));
                    TradeSounds.denied(user);
                    return;
                }
            }

        });
        gui.addButton(slot, button);

    }


    // 添加控制按钮
    private void addControlButtons() {
        //添加控制按钮
        setControlButtons();
        //左
        changeButtons(senderReadyButton, 48, 47, 46);
        //右
        changeButtons(targetReadyButton, 50, 51, 52);
        //添加中间提示按钮
        changeButtons(infoButton, 4, 13, 22, 31, 40);
        if (!session.getCurrencies().isEmpty()) {
            addMoneyButtons(true);
            addMoneyButtons(false);
            updateMoneyInfo();
        }
    }

    private void setControlButtons() {
        senderReadyButton.setOnClick(event -> {
            Player player = (Player) event.getWhoClicked();
            if (session.canControlSide(player, true)) {

                if (!checkItemOffer(player, true)) return;
                if (!checkMoneyBeforeConfirm(player)) return;
                session.setSenderReady(true);
                changeButtons(senderReadyButtonYes, 48, 47, 46);
                if (session.bothReady()) {
                    prepareTrade(session);
                }
                player.sendMessage(GoodsTrade.getPrefix() + GoodsTrade.lang.getString("trade-gui.confirm"));
                TradeSounds.confirmed(player);
            }
        });
        senderReadyButtonYes.setOnClick(event -> {
            Player player = (Player) event.getWhoClicked();
            if (session.canControlSide(player, true)) {
                session.setSenderReady(false);
                changeButtons(senderReadyButton, 48, 47, 46);
                player.sendMessage(GoodsTrade.getPrefix() + GoodsTrade.lang.getString("trade-gui.unconfirm"));
                TradeSounds.cancelled(player);

            }
        });
        senderReadyButtonWait.setOnClick(event -> {
            Player player = (Player) event.getWhoClicked();
            if (session.canControlSide(player, true)) {
                stopCountdown();
                //设置为对方取消
                session.setTargetReady(false);
                session.setSenderReady(false);
                //设置自己的按钮
                changeButtons(senderReadyButton, 48, 47, 46);

                //设置对方按钮
                changeButtons(cancelReadyButton, 50, 51, 52);

                //记录是发送者取消的
                cancelledPlayer = session.getTargetPlayer();
                player.sendMessage(GoodsTrade.getPrefix() + GoodsTrade.lang.getString("trade-gui.cancel-ready"));
                TradeSounds.cancelled(player);
            }
        });
        targetReadyButton.setOnClick(event -> {
            Player player = (Player) event.getWhoClicked();
            if (session.canControlSide(player, false)) {

                if (!checkItemOffer(player, false)) return;
                if (!checkMoneyBeforeConfirm(player)) return;

                session.setTargetReady(true);
                changeButtons(targetReadyButtonYes, 50, 51, 52);
                if (session.bothReady()) {
                    prepareTrade(session);
                }
                player.sendMessage(GoodsTrade.getPrefix() + GoodsTrade.lang.getString("trade-gui.confirm"));
                TradeSounds.confirmed(player);
            }
        });
        targetReadyButtonYes.setOnClick(event -> {
            Player player = (Player) event.getWhoClicked();
            if (session.canControlSide(player, false)) {
                session.setTargetReady(false);
                changeButtons(targetReadyButton, 50, 51, 52);
                player.sendMessage(GoodsTrade.getPrefix() + GoodsTrade.lang.getString("trade-gui.unconfirm"));
                TradeSounds.cancelled(player);
            }
        });

        targetReadyButtonWait.setOnClick(event -> {
            Player player = (Player) event.getWhoClicked();
            if (session.canControlSide(player, false)) {
                stopCountdown();
                //设置为对方取消
                session.setSenderReady(false);
                session.setTargetReady(false);

                //设置自己的按钮
                changeButtons(targetReadyButton, 50, 51, 52);

                //设置对方按钮
                changeButtons(cancelReadyButton, 48, 47, 46);

                //记录是接受者取消的
                cancelledPlayer = session.getSenderPlayer();

                player.sendMessage(GoodsTrade.getPrefix() + GoodsTrade.lang.getString("trade-gui.cancel-ready"));
                TradeSounds.cancelled(player);
            }
        });
        cancelReadyButton.setOnClick(event -> {
            Player player = (Player) event.getWhoClicked();

            if (session.isTestMode() && session.getSenderPlayer().equals(player)) {
                session.setSenderReady(false);
                session.setTargetReady(false);
                changeButtons(senderReadyButton, 48, 47, 46);
                changeButtons(targetReadyButton, 50, 51, 52);
                cancelledPlayer = null;
                player.sendMessage(GoodsTrade.getPrefix() + GoodsTrade.lang.getString("trade-gui.trade-cancelled"));
                TradeSounds.cancelled(player);
                return;
            }

            //只有被取消的那一方才能点击这个按钮
            if (player.equals(cancelledPlayer)) {
                if (player == session.getSenderPlayer()) {
                    session.setSenderReady(false);
                    changeButtons(senderReadyButton, 48, 47, 46);
                } else {
                    session.setTargetReady(false);
                    changeButtons(targetReadyButton, 50, 51, 52);
                }
                //清除记录
                cancelledPlayer = null;

                player.sendMessage(GoodsTrade.getPrefix() + GoodsTrade.lang.getString("trade-gui.trade-cancelled"));
                TradeSounds.cancelled(player);
            }
        });
    }

    public void changeButtons(GuiButton button, int... slots) {
        for (int slot : slots) {
            gui.addButton(slot, button);
        }
    }

    private void addMoneyButtons(boolean senderSide) {
        TradeCurrency currency = session.getCurrency(senderSide);
        List<BigDecimal> amounts = currency.getAmounts();
        int[] slots = senderSide ? new int[]{36, 37, 38, 39} : new int[]{44, 43, 42, 41};
        for (int index = 0; index < slots.length; index++) {
            GuiButton button = index < amounts.size()
                    ? createMoneyButton(currency, amounts.get(index), index, senderSide)
                    : new GuiButton(View.backGround.clone());
            gui.addButton(slots[index], button);
        }
    }

    private GuiButton createMoneyButton(TradeCurrency currency, BigDecimal step, int index, boolean senderSide) {
        List<ItemStack> items = View.currencyMoneyButtonItems.getOrDefault(currency.getId(), View.moneyButtonItems);
        ItemStack item = items.get(index).clone();
        replaceAmountPlaceholder(item, EconomyTradeService.format(currency, step), currencyName(currency));
        GuiButton button = new GuiButton(item);
        button.setOnClick(event -> handleMoneyClick((Player) event.getWhoClicked(), currency, step,
                event.isLeftClick(), event.isRightClick(), senderSide));
        return button;
    }

    private void handleMoneyClick(Player player, TradeCurrency currency, BigDecimal step,
                                  boolean leftClick, boolean rightClick, boolean senderSide) {
        if (!session.canControlSide(player, senderSide)) {
            rejectTradeChange(player, "trade-gui.self-operation");
            return;
        }
        if ((!leftClick && !rightClick) || currency != session.getCurrency(senderSide)) return;
        if (isSideReady(senderSide)) {
            rejectTradeChange(player, "trade-gui.money-locked");
            return;
        }

        BigDecimal current = session.getOffer(currency, senderSide);
        BigDecimal adjusted = MoneyTrade.adjust(
                current,
                step,
                leftClick,
                GoodsTrade.config.isNegativeEconomyAllowed()
        );
        if (adjusted.compareTo(current) == 0) {
            rejectTradeChange(player, "trade-gui.money-minimum");
            return;
        }

        BigDecimal senderOffer = senderSide ? adjusted : session.getOffer(currency, true);
        BigDecimal targetOffer = senderSide ? session.getOffer(currency, false) : adjusted;
        if (session.isTestMode()) {
            MoneyTrade.PaymentPlan plan = MoneyTrade.calculate(senderOffer, targetOffer);
            if (!plan.isFinite() || !currency.getProvider().supports(plan.getSenderPayment())
                    || !currency.getProvider().supports(plan.getTargetPayment())) {
                rejectTradeChange(player, "trade-gui.money-invalid");
                return;
            }
        } else {
            EconomyTradeService.BalanceCheck check = EconomyTradeService.checkBalances(
                    currency, session.getSenderPlayer(), session.getTargetPlayer(), senderOffer, targetOffer);
            if (!check.isSuccess()) {
                sendMoneyCheckFailure(player, check);
                return;
            }
        }

        session.setOffer(currency, senderSide, adjusted);
        resetConfirmationsAfterOfferChange(player, senderSide, "trade-gui.money-offer-changed");
        updateMoneyInfo();
        String changed = GoodsTrade.lang.replacePlaceholders(
                GoodsTrade.lang.getString("trade-gui.money-changed"),
                "%amount%", EconomyTradeService.format(currency, adjusted)
        );
        player.sendMessage(GoodsTrade.getPrefix() + changed);
        player.playSound(player.getLocation(), XSound.BLOCK_NOTE_BLOCK_PLING.get(), 1.0f, 1.2f);
    }

    public void onItemOfferChange(Player changer) {
        resetConfirmationsAfterOfferChange(changer, session.isPlayerSender(changer), "trade-gui.items-offer-changed");
    }

    private void resetConfirmationsAfterOfferChange(Player changer, boolean senderSide, String messageKey) {
        if (!session.isSenderReady() && !session.isTargetReady() && cancelledPlayer == null) return;
        stopCountdown();
        session.setSenderReady(false);
        session.setTargetReady(false);
        session.setConfirmed(false);
        cancelledPlayer = null;
        changeButtons(senderReadyButton, 48, 47, 46);
        changeButtons(targetReadyButton, 50, 51, 52);

        String message = GoodsTrade.lang.replacePlaceholders(
                GoodsTrade.lang.getString(messageKey),
                "%player%", senderSide ? session.getSenderDisplayName() : session.getTargetDisplayName()
        );
        Player other = session.isTestMode() ? changer : TradeManager.getOtherPlayer(changer, session);
        other.sendMessage(GoodsTrade.getPrefix() + message);
        TradeSounds.denied(other);
    }

    private boolean checkItemOffer(Player player, boolean senderSide) {
        String reason = itemOfferFailure(senderSide);
        if (reason == null) return true;
        rejectTradeChange(player, reason);
        return false;
    }

    private String itemOfferFailure(boolean senderSide) {
        ItemBlackList.Result result = GoodsTrade.config.getItemBlackList().check(gui.getInventory(),
                senderSide ? View.senderTradeSlots : View.targetTradeSlots);
        if (result == ItemBlackList.Result.UNREADABLE) return "trade-gui.blacklist-check-failed";
        return result == ItemBlackList.Result.BLOCKED ? "trade-gui.blacklist-hit" : null;
    }

    private boolean checkMoneyBeforeConfirm(Player player) {
        if (session.isTestMode()) return true;
        EconomyTradeService.BalanceCheck check = EconomyTradeService.checkBalances(session);
        if (check.isSuccess()) return true;
        sendMoneyCheckFailure(player, check);
        return false;
    }

    private void sendMoneyCheckFailure(Player player, EconomyTradeService.BalanceCheck check) {
        if (check.getFailure() == EconomyTradeService.Failure.INSUFFICIENT_BALANCE
                && check.getPlayer() != null) {
            String message = GoodsTrade.lang.replacePlaceholders(
                    GoodsTrade.lang.getString("trade-gui.money-insufficient"),
                    "%player%", check.getPlayer().getName(),
                    "%amount%", EconomyTradeService.format(check.getCurrency(), check.getAmount())
            );
            player.sendMessage(GoodsTrade.getPrefix() + message);
        } else if (check.getFailure() == EconomyTradeService.Failure.INVALID_AMOUNT) {
            rejectTradeChange(player, "trade-gui.money-invalid");
            return;
        } else {
            rejectTradeChange(player, "trade-gui.money-unavailable");
            return;
        }
        TradeSounds.denied(player);
    }

    private void rejectTradeChange(Player player, String path) {
        player.sendMessage(GoodsTrade.getPrefix() + GoodsTrade.lang.getString(path));
        TradeSounds.denied(player);
    }

    private void updateMoneyInfo() {
        ItemStack item = View.infoItem.clone();
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return;
        String senderName = session.getSenderDisplayName();
        String targetName = session.getTargetDisplayName();
        List<String> senderPayments = new ArrayList<>();
        List<String> targetPayments = new ArrayList<>();
        for (TradeCurrency currency : session.getCurrencies()) {
            MoneyTrade.PaymentPlan plan = MoneyTrade.calculate(session.getOffer(currency, true), session.getOffer(currency, false));
            if (plan.getSenderPayment().signum() > 0) {
                senderPayments.add(paymentLine(senderName, currency, plan.getSenderPayment()));
            }
            if (plan.getTargetPayment().signum() > 0) {
                targetPayments.add(paymentLine(targetName, currency, plan.getTargetPayment()));
            }
        }
        boolean hasPayments = !senderPayments.isEmpty() || !targetPayments.isEmpty();
        String switchHint = currencySwitchHint();
        List<String> lore = new ArrayList<>();
        if (!switchHint.isEmpty()) lore.add(switchHint);
        if (session.isTestMode()) lore.add(GoodsTrade.lang.getString("trade-view.test-mode"));
        if (meta.hasLore()) {
            if (!lore.isEmpty()) lore.add("");
            lore.addAll(meta.getLore());
        }
        if (hasPayments) {
            if (!lore.isEmpty()) lore.add("");
            lore.add(paymentPlayerLine(senderName));
            lore.addAll(senderPayments);
            lore.add(paymentPlayerLine(targetName));
            lore.addAll(targetPayments);
        }
        meta.setLore(lore);
        item.setItemMeta(meta);
        infoButton.buttonItemStack = item;
        infoButton.setOnClick(event -> {
            if (session.getCurrencies().size() < 2) return;
            if (!event.isLeftClick()) return;
            Player player = (Player) event.getWhoClicked();
            boolean senderSide = session.isPlayerSender(player);
            if (!session.canControlSide(player, senderSide)) return;
            if (isSideReady(senderSide)) {
                rejectTradeChange(player, "trade-gui.currency-side-locked");
                return;
            }
            session.nextCurrency(senderSide);
            addMoneyButtons(senderSide);
            updateMoneyInfo();
        });
        changeButtons(infoButton, 4, 13, 22, 31, 40);
    }

    private boolean isSideReady(boolean senderSide) {
        return senderSide ? session.isSenderReady() : session.isTargetReady();
    }

    private String paymentPlayerLine(String playerName) {
        return GoodsTrade.lang.getString("trade-view.payment-player").replace("%player%", playerName);
    }

    private String paymentLine(String playerName, TradeCurrency currency, BigDecimal amount) {
        String customLine = ViewConfig.renderPaymentLine(currency, playerName, amount);
        if (customLine != null) return customLine;
        String template = GoodsTrade.lang.getString("trade-view.payment");
        if ("§6%player% 需支付: §e%amount%".equals(template) || "§6%player% must pay: §e%amount%".equals(template)) {
            template = GoodsTrade.lang.getString("trade-view.payment-detail");
        }
        return GoodsTrade.lang.replacePlaceholders(
                template,
                "%player%", playerName,
                "%amount%", EconomyTradeService.format(currency, amount)
        );
    }

    private String currencyName(TradeCurrency currency) {
        return currency.getName().isEmpty() ? currency.getProvider().getName() : currency.getName();
    }

    private String currencySwitchHint() {
        if (session.getCurrencies().size() < 2) return "";
        return GoodsTrade.lang.getString("trade-view.currency-switch-hint");
    }

    private void replaceAmountPlaceholder(ItemStack item, String amount, String currencyName) {
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return;
        if (meta.hasDisplayName()) {
            String switchSuffix = session.getCurrencies().size() > 1
                    ? GoodsTrade.lang.getString("trade-view.money-button-switch-suffix") : "";
            meta.setDisplayName(meta.getDisplayName().replace("%amount%", amount)
                    .replace("%currency%", currencyName).replace("%switch%", switchSuffix));
        }
        List<String> lore = new ArrayList<>();
        if (meta.hasLore()) {
            for (String line : meta.getLore()) {
                lore.add(line.replace("%amount%", amount).replace("%currency%", currencyName));
            }
        }
        if (!lore.isEmpty()) meta.setLore(lore);
        item.setItemMeta(meta);
    }

    public void prepareTrade(TradeSession session) {
        //等待五秒，进行倒计时，将两边的界面改为等待按钮
        countdown = new BukkitRunnable() {
            int count = GoodsTrade.config.getWaitTime();

            @Override
            public void run() {
                if (count == 0) {
                    stopCountdown();
                    if (session.bothReady()) executeTrade(session);
                } else {
                    //等待
                    session.setConfirmed(false);
                    senderReadyButtonWait.buttonItemStack.setAmount(count);
                    changeButtons(senderReadyButtonWait, 48, 47, 46);
                    session.getSenderPlayer().playSound(session.getSenderPlayer().getLocation(), XSound.BLOCK_NOTE_BLOCK_PLING.get(), 1.0f, 1.0f);

                    targetReadyButtonWait.buttonItemStack.setAmount(count);
                    changeButtons(targetReadyButtonWait, 50, 51, 52);
                    if (!session.isTestMode()) {
                        session.getTargetPlayer().playSound(session.getTargetPlayer().getLocation(), XSound.BLOCK_NOTE_BLOCK_PLING.get(), 1.0f, 1.0f);
                    }

                    count--;

                }
            }

        }.runTaskTimer(GoodsTrade.instance, 1L, 20L);
    }

    public void stopCountdown() {
        if (countdown == null) return;
        countdown.cancel();
        countdown = null;
    }

    public void executeTrade(TradeSession session) {
        if (!TradeManager.validateActiveTrade(session)) return;
        Player sender = session.getSenderPlayer();
        Player receiver = session.getTargetPlayer();

        if (session.isTestMode()) {
            completeTestTrade(sender);
            return;
        }

        String itemFailure = itemOfferFailure(true);
        if (itemFailure == null) itemFailure = itemOfferFailure(false);
        if (itemFailure != null) {
            TradeManager.abortTrade(sender, itemFailure);
            return;
        }

        // 所有币种先校验余额，再逐个结算；失败时撤回先前币种。
        // 余额发生变化或经济接口拒绝结算时，不交换物品。
        EconomyTradeService.SettlementResult settlement = EconomyTradeService.settle(session);
        if (!settlement.isSuccess()) {
            abortFailedMoneyTrade(settlement.getFailure());
            return;
        }

        session.setConfirmed(true);

        // 交换交易物品
        addPlayerTradeItems(sender);
        addPlayerTradeItems(receiver);

        // 重置交易状态
        session.setSenderReady(false);
        session.setTargetReady(false);
        session.setConfirmed(true);

        // 交易成功提示（在关闭界面前发送，确保玩家能看到）
        sender.sendMessage(GoodsTrade.getPrefix() + GoodsTrade.lang.getString("trade-status.success"));
        receiver.sendMessage(GoodsTrade.getPrefix() + GoodsTrade.lang.getString("trade-status.success"));
        sender.playSound(sender.getLocation(), XSound.ENTITY_PLAYER_LEVELUP.get(), 1.0f, 1.5f);
        receiver.playSound(receiver.getLocation(), XSound.ENTITY_PLAYER_LEVELUP.get(), 1.0f, 1.5f);

        // 先移除会话，再关闭界面，防止 onInventoryClose 重复处理
        TradeManager.removeSession(sender);

        // 手动处理光标物品后清空光标，防止 Bukkit closeInventory 内部自动返还导致重复
        closeFor(sender);
        closeFor(receiver);
    }

    private void completeTestTrade(Player administrator) {
        backPlayerItems(administrator);
        session.setSenderReady(false);
        session.setTargetReady(false);
        session.setConfirmed(true);
        administrator.sendMessage(GoodsTrade.getPrefix() + GoodsTrade.lang.getString("trade-status.test-success"));
        administrator.playSound(administrator.getLocation(), XSound.ENTITY_PLAYER_LEVELUP.get(), 1.0f, 1.5f);
        TradeManager.removeSession(administrator);
        closeFor(administrator);
    }

    private void abortFailedMoneyTrade(EconomyTradeService.Failure failure) {
        Player sender = session.getSenderPlayer();
        Player target = session.getTargetPlayer();
        session.setSenderReady(false);
        session.setTargetReady(false);
        session.setConfirmed(false);
        backPlayerItems(sender);
        backPlayerItems(target);

        String path = failure == EconomyTradeService.Failure.ROLLBACK_FAILED
                ? "trade-status.money-rollback-failed"
                : failure == EconomyTradeService.Failure.INSUFFICIENT_BALANCE
                ? "trade-status.money-balance-changed"
                : "trade-status.money-settlement-failed";
        sender.sendMessage(GoodsTrade.getPrefix() + GoodsTrade.lang.getString(path));
        target.sendMessage(GoodsTrade.getPrefix() + GoodsTrade.lang.getString(path));
        TradeSounds.cancelled(sender);
        TradeSounds.cancelled(target);
        TradeManager.removeSession(sender);
        closeFor(sender);
        closeFor(target);
    }

    /**
     * 手动将光标物品放入玩家背包并清空光标，防止 closeInventory 内部重复返还
     */
    public void closeFor(Player player) {
        if (gui == null || !gui.getInventory().getViewers().contains(player)) return;
        ItemStack cursor = player.getItemOnCursor();
        if (Utils.isItemStackNotEmpty(cursor)) {
            Utils.addItems(player, cursor);
        }
        player.setItemOnCursor(null);
        ServerCompatibility.closeInventory(player);
    }

    public boolean ownsInventory(Inventory inventory) {
        return gui != null && inventory.getHolder() == gui;
    }

    public void addPlayerTradeItems(Player player) {
        List<ItemStack> items = new ArrayList<>();
        collectTradeItems(items, session.isPlayerSender(player) ? View.targetTradeSlots : View.senderTradeSlots);
        if (!items.isEmpty()) Utils.addItems(player, items.toArray(new ItemStack[0]));
    }

    public void backPlayerItems(Player player) {
        List<ItemStack> items = new ArrayList<>();
        if (session.isTestMode()) {
            collectTradeItems(items, View.senderTradeSlots);
            collectTradeItems(items, View.targetTradeSlots);
        } else {
            collectTradeItems(items, session.isPlayerSender(player) ? View.senderTradeSlots : View.targetTradeSlots);
        }
        if (!items.isEmpty()) Utils.addItems(player, items.toArray(new ItemStack[0]));
    }

    private void collectTradeItems(List<ItemStack> itemsList, List<Integer> slots) {
        for (int slot : slots) {
            ItemStack item = gui.getInventory().getItem(slot);
            if (Utils.isItemStackNotEmpty(item)) {
                itemsList.add(item);
                gui.getInventory().setItem(slot, air);
            }
        }
    }
}
