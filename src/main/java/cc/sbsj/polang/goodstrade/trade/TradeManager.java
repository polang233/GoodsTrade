package cc.sbsj.polang.goodstrade.trade;

import cc.sbsj.polang.goodstrade.GoodsTrade;
import cc.sbsj.polang.goodstrade.compat.ServerCompatibility;
import cc.sbsj.polang.goodstrade.gui.view.TradeView;
import cc.sbsj.polang.goodstrade.util.TradeSounds;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;

import java.util.*;


public class TradeManager {
    private static final Map<UUID, TradeSession> sessions = new HashMap<>();
    static final PendingTradeRequests pendingRequests = new PendingTradeRequests();
    private static final RequestCooldown requestCooldown = new RequestCooldown();


    //创建交易
    public static TradeSession createSession(Player sender, Player target, TradeView view) {
        cancelAllRequests(sender);
        cancelAllRequests(target);
        TradeSession session = new TradeSession(sender, target, view);

        sessions.put(sender.getUniqueId(), session);
        sessions.put(target.getUniqueId(), session);
        return session;
    }

    public static TradeSession createTestSession(Player administrator, String virtualPlayerName, TradeView view) {
        cancelAllRequests(administrator);
        TradeSession session = TradeSession.createTest(administrator, virtualPlayerName, view);
        sessions.put(administrator.getUniqueId(), session);
        return session;
    }

    //获取交易状态
    public static TradeSession getSession(Player player) {
        return sessions.get(player.getUniqueId());
    }

    public static TradeSession getSession(Player player, Inventory inventory) {
        TradeSession session = getSession(player);
        return session != null && session.getView().ownsInventory(inventory) ? session : null;
    }

    //删除双方交易状态
    public static void removeSession(Player player) {
        if (!isTrade(player)) return;
        TradeSession session = sessions.get(player.getUniqueId());
        if (session.isTestMode()) {
            sessions.remove(player.getUniqueId());
            return;
        }
        Player otherPlayer = getOtherPlayer(player, session);
        sessions.remove(otherPlayer.getUniqueId());
        //移除发起关闭的人
        sessions.remove(player.getUniqueId());
    }

    //获取另一个在交易的玩家
    public static Player getOtherPlayer(Player player, TradeSession session) {
        if (session.getSenderPlayer().equals(player)) {
            // 返回被发起人
            return session.getTargetPlayer();
        } else {
            //返回发起人
            return session.getSenderPlayer();
        }
    }

    //判断玩家是否在交易中
    public static boolean isTrade(Player player) {
        return sessions.containsKey(player.getUniqueId());
    }

    public static void cancelTrade(Player player) {
        TradeSession session = getSession(player);
        if (session == null || session.isConfirmed()) return;
        TradeView view = session.getView();
        removeSession(player);
        view.stopCountdown();
        view.backPlayerItems(player);

        if (session.isTestMode()) {
            player.sendMessage(GoodsTrade.getPrefix() + GoodsTrade.lang.getString("trade-status.test-cancelled"));
            TradeSounds.cancelled(player);
            return;
        }

        Player other = getOtherPlayer(player, session);
        view.backPlayerItems(other);
        player.sendMessage(GoodsTrade.getPrefix() + GoodsTrade.lang.getString("trade-status.cancelled-by-self"));
        other.sendMessage(GoodsTrade.getPrefix() + GoodsTrade.lang.getString("trade-status.cancelled-by-other"));
        TradeSounds.cancelled(player);
        TradeSounds.cancelled(other);
        view.closeFor(other);
    }

    public static List<TradeRequest> getPendingRequests(Player target) {
        return pendingRequests.receivedBy(target.getUniqueId());
    }

    public static boolean hasPendingRequest(Player sender, Player target) {
        return pendingRequests.contains(sender.getUniqueId(), target.getUniqueId());
    }

    /**
     * 蹲下右键玩家：若开启快捷接受且对方已向自己发过未过期请求则直接接受，
     * 否则在开启快捷发起时发出新请求。
     */
    public static void handleShiftClickTrade(Player clicker, Player clicked) {
        if (GoodsTrade.config.isEnabledShiftClickAccept() && hasPendingRequest(clicked, clicker)) {
            acceptTrade(clicked, clicker);
            return;
        }
        if (GoodsTrade.config.isEnabledShiftClick()) {
            sendTradeRequest(clicker, clicked);
        }
    }

    public static boolean acceptTrade(Player sender, Player target) {
        if (!hasPendingRequest(sender, target)) {
            target.sendMessage(GoodsTrade.getPrefix() + GoodsTrade.lang.getString("trade-request.no-pending"));
            TradeSounds.denied(target);
            return false;
        }
        return startTrade(sender, target);
    }

    public static boolean startTrade(Player senderPlayer, Player targetPlayer) {
        if (!checkStartLocations(senderPlayer, targetPlayer)) {
            TradeSounds.denied(senderPlayer);
            if (!senderPlayer.equals(targetPlayer)) TradeSounds.denied(targetPlayer);
            return false;
        }
        if (senderPlayer.equals(targetPlayer)) {
            senderPlayer.sendMessage(GoodsTrade.getPrefix() + GoodsTrade.lang.getString("player.different-players"));
            TradeSounds.denied(senderPlayer);
            return false;
        }
        if (isTrade(senderPlayer) || isTrade(targetPlayer)) {
            senderPlayer.sendMessage(GoodsTrade.getPrefix() + GoodsTrade.lang.getString("trade-status.already-trading"));
            targetPlayer.sendMessage(GoodsTrade.getPrefix() + GoodsTrade.lang.getString("trade-status.already-trading"));
            TradeSounds.denied(senderPlayer);
            TradeSounds.denied(targetPlayer);
            return false;
        }
        senderPlayer.sendMessage(GoodsTrade.getPrefix() + GoodsTrade.lang.getString("trade-status.opening"));
        targetPlayer.sendMessage(GoodsTrade.getPrefix() + GoodsTrade.lang.getString("trade-status.opening"));
        TradeView gui = new TradeView();
        gui.open(senderPlayer, targetPlayer);
        return true;
    }

    public static void sendTradeRequest(Player senderPlayer, Player targetPlayer) {
        if (!checkStartLocations(senderPlayer, targetPlayer)) {
            TradeSounds.denied(senderPlayer);
            return;
        }
        if (senderPlayer.equals(targetPlayer)) {
            senderPlayer.sendMessage(GoodsTrade.getPrefix() + GoodsTrade.lang.getString("player.self-trade"));
            TradeSounds.denied(senderPlayer);
            return;
        }
        if (isTrade(senderPlayer) || isTrade(targetPlayer)) {
            senderPlayer.sendMessage(GoodsTrade.getPrefix() + GoodsTrade.lang.getString("trade-status.already-trading"));
            TradeSounds.denied(senderPlayer);
            return;
        }
        // 检查目标玩家是否接受交易请求
        if (!GoodsTrade.playerDataManager.isTradeAccept(targetPlayer.getUniqueId())) {
            senderPlayer.sendMessage(GoodsTrade.getPrefix() + GoodsTrade.lang.getString("trade-request.target-closed"));
            TradeSounds.denied(senderPlayer);
            return;
        }

        if (requestCooldown.remaining(senderPlayer.getUniqueId()) > 0) {
            senderPlayer.sendMessage(GoodsTrade.getPrefix() + GoodsTrade.lang.getString("trade-request.cooldown"));
            TradeSounds.denied(senderPlayer);
            return;
        }

        if (hasPendingRequest(senderPlayer, targetPlayer)) {
            senderPlayer.sendMessage(GoodsTrade.getPrefix() + GoodsTrade.lang.getString("trade-request.already-pending"));
            TradeSounds.denied(senderPlayer);
            return;
        }
        addRequest(senderPlayer, targetPlayer);
        requestCooldown.record(senderPlayer.getUniqueId(), GoodsTrade.config.getRequestCooldownMillis());

        String receivedMsg = GoodsTrade.lang.replacePlaceholders(
                GoodsTrade.lang.getString("trade-request.received"),
                "%player%", senderPlayer.getName()
        );
        String hoverMsg = GoodsTrade.lang.getString("trade-request.hover");
        if (GoodsTrade.config.isEnabledShiftClickAccept()) {
            receivedMsg += GoodsTrade.lang.getString("trade-request.received-shift-hint");
            hoverMsg = GoodsTrade.lang.getString("trade-request.hover-shift");
        }
        // 不支持 BungeeChat 的服务端会由兼容层降级为普通文本消息。
        ServerCompatibility.sendClickableMessage(
                targetPlayer,
                GoodsTrade.getPrefix() + receivedMsg,
                "/goodstrade accept " + senderPlayer.getName(),
                hoverMsg
        );
        String sentMsg = GoodsTrade.lang.replacePlaceholders(
                GoodsTrade.lang.getString("trade-request.sent"),
                "%target%", targetPlayer.getName()
        );
        senderPlayer.sendMessage(GoodsTrade.getPrefix() + sentMsg);
        TradeSounds.requestSent(senderPlayer, targetPlayer);
    }

    public static boolean checkStartLocations(Player sender, Player target) {
        String reason = GoodsTrade.config.checkTradeLocations(sender.getLocation(), target.getLocation(), false);
        if (reason == null) return true;
        String message = GoodsTrade.getPrefix() + GoodsTrade.lang.getString(reason);
        sender.sendMessage(message);
        if (!sender.equals(target)) target.sendMessage(message);
        return false;
    }

    public static boolean validateActiveTrade(TradeSession session) {
        if (getSession(session.getSenderPlayer()) != session) return false;
        String reason = GoodsTrade.config.checkTradeLocations(session.getSenderPlayer().getLocation(),
                session.getTargetPlayer().getLocation(), true);
        if (reason == null) return true;
        abortTrade(session.getSenderPlayer(), reason);
        return false;
    }

    public static void checkActiveTrades() {
        if (sessions.isEmpty()) return;
        for (TradeSession session : getAllSessions()) validateActiveTrade(session);
    }

    /** 由外部事件取消交易，同时关闭双方界面并停止倒计时。 */
    public static void abortTrade(Player player, String reasonKey) {
        TradeSession session = getSession(player);
        if (session == null || session.isConfirmed()) return;
        removeSession(player);
        TradeView view = session.getView();
        view.stopCountdown();
        String message = GoodsTrade.getPrefix() + GoodsTrade.lang.getString(reasonKey);
        Player sender = session.getSenderPlayer();
        Player target = session.getTargetPlayer();
        view.backPlayerItems(sender);
        if (!session.isTestMode()) view.backPlayerItems(target);
        closeAndNotify(view, sender, message);
        if (!session.isTestMode()) closeAndNotify(view, target, message);
    }

    private static void closeAndNotify(TradeView view, Player player, String message) {
        view.closeFor(player);
        player.sendMessage(message);
        TradeSounds.cancelled(player);
    }

    private static void addRequest(Player sender, Player target) {
        pendingRequests.add(new TradeRequest(sender, target, GoodsTrade.config.getRequestExpiryMillis()));
    }

    /**
     * 清理过期的请求
     */
    public static void cleanupExpiredRequests() {
        requestCooldown.cleanup();
        pendingRequests.removeExpired();
    }

    /**
     * 关闭所有正在交易的玩家界面并返还物品（用于 reload 或服务器关闭）
     */
    public static void stopAllTrades() {
        pendingRequests.clear();
        requestCooldown.clear();
        for (TradeSession session : getAllSessions()) {
            try {
                abortTrade(session.getSenderPlayer(), "trade-status.cancelled-by-reload");
            } catch (RuntimeException exception) {
                GoodsTrade.instance.getLogger().log(java.util.logging.Level.WARNING, "关闭交易时发生错误", exception);
            }
        }
        sessions.clear();
    }

    public static Collection<TradeSession> getAllSessions() {
        return Collections.unmodifiableSet(new HashSet<>(sessions.values()));
    }

    public static int getActiveTradeCount() {
        return new HashSet<>(sessions.values()).size();
    }

    public static void cancelAllRequests(Player player) {
        pendingRequests.removeAll(player.getUniqueId());
    }
}
