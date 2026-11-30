package cc.sbsj.polang.goodstrade;

import cc.sbsj.polang.goodstrade.gui.Gui;
import cc.sbsj.polang.goodstrade.gui.view.View;
import cc.sbsj.polang.goodstrade.compat.ServerCompatibility;
import cc.sbsj.polang.goodstrade.trade.TradeManager;
import cc.sbsj.polang.goodstrade.trade.TradeSession;
import cc.sbsj.polang.goodstrade.util.TradeSounds;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

public class Events implements Listener {
    @EventHandler(ignoreCancelled = true)
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof Gui)) return;
        if (!(event.getWhoClicked() instanceof Player)) {
            event.setCancelled(true);
            return;
        }
        Player player = (Player) event.getWhoClicked();
        TradeSession session = TradeManager.getSession(player, event.getInventory());
        if (session == null) {
            event.setCancelled(true);
            return;
        }
        boolean outside = event.getClickedInventory() == null ||
                event.getClick() == ClickType.WINDOW_BORDER_RIGHT ||
                event.getClick() == ClickType.WINDOW_BORDER_LEFT;
        int slot = event.getRawSlot();
        boolean topInventory = !outside && slot >= 0 && slot < event.getInventory().getSize();
        if (isBlockedTradeClick(event.getClick(), event.getAction(), topInventory || outside)) {
            event.setCancelled(true);
            return;
        }
        if (outside) return;
        if (session.bothReady() && !View.readySlots.contains(slot)) {
            player.sendMessage(GoodsTrade.getPrefix() + GoodsTrade.lang.getString("trade-gui.confirm-in-progress"));
            event.setCancelled(true);
            return;
        }
        if (!topInventory) return;

        event.setCancelled(true);
        Gui gui = (Gui) event.getInventory().getHolder();
        if (gui.buttons[slot] != null) gui.buttons[slot].onClick(event);
        if (!event.isCancelled() && View.isTradeSlot(slot) && event.getAction() != InventoryAction.NOTHING) {
            session.getView().onItemOfferChange(player);
        }
    }

    static boolean isBlockedTradeClick(ClickType click, InventoryAction action, boolean protectsSlot) {
        if (click == ClickType.SHIFT_LEFT || click == ClickType.SHIFT_RIGHT || click == ClickType.DOUBLE_CLICK
                || click == ClickType.UNKNOWN || action == InventoryAction.COLLECT_TO_CURSOR
                || action == InventoryAction.UNKNOWN || action == InventoryAction.MOVE_TO_OTHER_INVENTORY
                || action == InventoryAction.DROP_ONE_CURSOR || action == InventoryAction.DROP_ALL_CURSOR) return true;
        return protectsSlot && (click == ClickType.DROP || click == ClickType.CONTROL_DROP
                || action == InventoryAction.DROP_ONE_SLOT || action == InventoryAction.DROP_ALL_SLOT);
    }

    @EventHandler(ignoreCancelled = true)
    public void onInventoryDrag(InventoryDragEvent event) {
        if (!(event.getInventory().getHolder() instanceof Gui)) return;
        if (!(event.getWhoClicked() instanceof Player)) {
            event.setCancelled(true);
            return;
        }
        Player player = (Player) event.getWhoClicked();
        TradeSession session = TradeManager.getSession(player, event.getInventory());
        if (session == null) {
            event.setCancelled(true);
            return;
        }
        boolean sender = session.isPlayerSender(player);
        int topSize = event.getInventory().getSize();
        boolean changesOffer = false;
        for (int rawSlot : event.getRawSlots()) {
            if (rawSlot >= topSize) continue;
            changesOffer = true;
            boolean senderSlot = View.isSenderTradeSlot(rawSlot);
            boolean targetSlot = View.isTargetTradeSlot(rawSlot);
            boolean ownTradeSlot = session.isTestMode()
                    ? senderSlot || targetSlot
                    : sender ? senderSlot : targetSlot;
            // 只有玩家自己的交易物品槽允许拖入物品，同时保护
            // 分隔栏、确认按钮和金额按钮，避免它们被拖拽物品替换。
            if (!ownTradeSlot) {
                event.setCancelled(true);
                return;
            }
            boolean locked = senderSlot ? session.isSenderReady() : session.isTargetReady();
            if (locked) {
                event.setCancelled(true);
                player.sendMessage(GoodsTrade.getPrefix() + GoodsTrade.lang.getString("trade-gui.items-locked"));
                TradeSounds.denied(player);
                return;
            }
        }
        if (changesOffer && !event.isCancelled()) session.getView().onItemOfferChange(player);
    }

    @EventHandler
    public void onInventoryClose(InventoryCloseEvent event) {
        if (!(event.getInventory().getHolder() instanceof Gui)) return;
        if (!(event.getPlayer() instanceof Player) || ServerCompatibility.isPluginInventoryClose(event)) return;
        Player player = (Player) event.getPlayer();
        if (TradeManager.getSession(player, event.getInventory()) != null) TradeManager.cancelTrade(player);
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        interactCooldown.remove(player.getUniqueId());
        TradeManager.cancelAllRequests(player);
        TradeManager.abortTrade(player, "trade-status.cancelled-by-disconnect");
    }

    private final Map<UUID, Long> interactCooldown = new HashMap<>();
    private static final long INTERACT_DELAY = TimeUnit.SECONDS.toNanos(1);

    // 1.12–1.21 仍会单独触发 PlayerInteractEntityEvent。
    // Paper 26.x 只再触发子类 PlayerInteractAtEntityEvent，父类监听收不到。
    @EventHandler
    public void onPlayerInteractEntity(PlayerInteractEntityEvent event) {
        handleShiftRightClickTrade(event);
    }

    @EventHandler
    public void onPlayerInteractAtEntity(PlayerInteractAtEntityEvent event) {
        handleShiftRightClickTrade(event);
    }

    private void handleShiftRightClickTrade(PlayerInteractEntityEvent event) {
        if (!(event.getRightClicked() instanceof Player)) return;
        Player targetPlayer = (Player) event.getRightClicked();
        if (targetPlayer.hasMetadata("NPC")) return;

        if (!GoodsTrade.config.isEnabledShiftClick() && !GoodsTrade.config.isEnabledShiftClickAccept()) return;
        if (isOffHandInteract(event)) return;

        Player senderPlayer = event.getPlayer();
        if (!senderPlayer.isSneaking()) return;

        if (senderPlayer.getUniqueId().equals(targetPlayer.getUniqueId())) return;

        UUID playerId = senderPlayer.getUniqueId();
        long currentTime = System.nanoTime();
        Long lastInteractTime = interactCooldown.get(playerId);
        if (lastInteractTime != null && currentTime - lastInteractTime < INTERACT_DELAY) {
            return;
        }
        interactCooldown.put(playerId, currentTime);
        TradeManager.handleShiftClickTrade(senderPlayer, targetPlayer);
    }

    /**
     * 1.9+ 主副手各触发一次。用 name 判断，避免 1.12 的 HAND 与新版本 MAIN_HAND 枚举常量不兼容。
     */
    private static boolean isOffHandInteract(PlayerInteractEntityEvent event) {
        EquipmentSlot hand = event.getHand();
        return hand != null && "OFF_HAND".equals(hand.name());
    }

    // 伤害保护事件
    @EventHandler
    public void onEntityDamage(EntityDamageEvent event) {
        if (!GoodsTrade.config.isSafeDamage()) return;
        if (!(event.getEntity() instanceof Player)) return;

        Player player = (Player) event.getEntity();
        if (TradeManager.isTrade(player)) {
            event.setCancelled(true);
        }
    }

    // 实体伤害保护事件（防止被其他实体伤害）
    @EventHandler
    public void onEntityDamageByEntity(EntityDamageByEntityEvent event) {
        if (!GoodsTrade.config.isSafeDamage()) return;

        // 检查受到伤害的玩家
        if (event.getEntity() instanceof Player) {
            Player player = (Player) event.getEntity();
            if (TradeManager.isTrade(player)) {
                event.setCancelled(true);
                event.getDamager().sendMessage(GoodsTrade.getPrefix() + GoodsTrade.lang.getString("protection.trading"));
                return;
            }
        }

        // 检查造成伤害的玩家，防止交易中的玩家对别人造成伤害（真的会有这种情况吗？）
        if (event.getDamager() instanceof Player) {
            Player damager = (Player) event.getDamager();
            if (TradeManager.isTrade(damager)) {
                event.setCancelled(true);
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamageCloseTrade(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player) || event.getFinalDamage() <= 0
                || !GoodsTrade.config.isCloseOnDamage()) return;
        TradeManager.abortTrade((Player) event.getEntity(), "trade-status.cancelled-by-damage");
    }

    @EventHandler
    public void onWorldChange(PlayerChangedWorldEvent event) {
        Player player = event.getPlayer();
        if (!GoodsTrade.config.isWorldEnabled(player.getWorld().getName())) {
            TradeManager.cancelAllRequests(player);
        }
        TradeSession session = TradeManager.getSession(player);
        if (session != null) TradeManager.validateActiveTrade(session);
    }

    // 移动保护事件
    @EventHandler
    public void onPlayerMove(PlayerMoveEvent event) {
        if (!GoodsTrade.config.isSafeMove()) return;
        Player player = event.getPlayer();

        if (TradeManager.isTrade(player)) {
            // 如果位置发生了变化
            if (event.getFrom().getBlockX() != event.getTo().getBlockX() ||
                    event.getFrom().getBlockZ() != event.getTo().getBlockZ() ||
                    event.getFrom().getBlockY() != event.getTo().getBlockY()) {
                event.setCancelled(true);
            }
        }
    }

}
