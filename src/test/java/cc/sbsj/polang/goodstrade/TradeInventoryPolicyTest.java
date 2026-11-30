package cc.sbsj.polang.goodstrade;

import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class TradeInventoryPolicyTest {
    @Test public void tradeSlotsProtectItemsAndKeepOrdinaryInventoryMoves() {
        assertTrue(Events.isBlockedTradeClick(ClickType.DROP, InventoryAction.DROP_ONE_SLOT, true));
        assertTrue(Events.isBlockedTradeClick(ClickType.CONTROL_DROP, InventoryAction.DROP_ALL_SLOT, true));
        assertTrue(Events.isBlockedTradeClick(ClickType.WINDOW_BORDER_LEFT, InventoryAction.DROP_ALL_CURSOR, true));
        assertTrue(Events.isBlockedTradeClick(ClickType.RIGHT, InventoryAction.DROP_ONE_CURSOR, false));
        assertTrue(Events.isBlockedTradeClick(ClickType.DOUBLE_CLICK, InventoryAction.COLLECT_TO_CURSOR, false));
        assertTrue(Events.isBlockedTradeClick(ClickType.SHIFT_LEFT, InventoryAction.MOVE_TO_OTHER_INVENTORY, false));
        assertFalse(Events.isBlockedTradeClick(ClickType.DROP, InventoryAction.DROP_ONE_SLOT, false));
        assertFalse(Events.isBlockedTradeClick(ClickType.LEFT, InventoryAction.PLACE_ALL, true));
        assertFalse(Events.isBlockedTradeClick(ClickType.NUMBER_KEY, InventoryAction.HOTBAR_SWAP, true));
    }
}
