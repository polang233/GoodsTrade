package cc.sbsj.polang.goodstrade.util;

import cc.sbsj.polang.goodstrade.GoodsTrade;
import org.bukkit.configuration.Configuration;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

public class ItemBlackList {
    public enum Result { CLEAR, BLOCKED, UNREADABLE }

    private final boolean enabled;
    private final List<String> loreRules;
    private final List<String> nameRules;
    private final NbtBlackList nbtBlackList;
    private Long lastReadWarning;

    private ItemBlackList(boolean enabled, List<String> loreRules, List<String> nameRules, NbtBlackList nbtBlackList) {
        this.enabled = enabled;
        this.loreRules = loreRules;
        this.nameRules = nameRules;
        this.nbtBlackList = nbtBlackList;
    }

    public static ItemBlackList fromConfig(Configuration config) {
        return new ItemBlackList(
                config.getBoolean("Trade.Item-BlackList.Enable", false),
                safeList(config.getStringList("Trade.Item-BlackList.Lore")),
                safeList(config.getStringList("Trade.Item-BlackList.Name")),
                NbtBlackList.fromConfig(config.getStringList("Trade.Item-BlackList.NBT"))
        );
    }

    public Result check(Inventory inventory, List<Integer> slots) {
        if (!enabled || (nameRules.isEmpty() && loreRules.isEmpty() && nbtBlackList.isEmpty())) return Result.CLEAR;
        try {
            for (int slot : slots) {
                ItemStack item = inventory.getItem(slot);
                if (Utils.isItemStackNotEmpty(item) && isBlocked(item)) return Result.BLOCKED;
            }
            return Result.CLEAR;
        } catch (RuntimeException | LinkageError exception) {
            long now = System.nanoTime();
            if (lastReadWarning == null || now - lastReadWarning >= TimeUnit.MINUTES.toNanos(1)) {
                lastReadWarning = now;
                Logger logger = GoodsTrade.instance == null ? Logger.getLogger("GoodsTrade") : GoodsTrade.instance.getLogger();
                logger.log(Level.WARNING, "无法读取交易物品数据，已阻止确认或结算。", exception);
            }
            return Result.UNREADABLE;
        }
    }

    private boolean isBlocked(ItemStack item) {
        if (!nameRules.isEmpty() || !loreRules.isEmpty()) {
            ItemMeta meta = item.getItemMeta();
            if (meta != null && (isNameBlackList(meta) || isLoreBlackList(meta))) return true;
        }
        return nbtBlackList.contains(item);
    }

    private boolean isNameBlackList(ItemMeta meta) {
        if (nameRules.isEmpty() || !meta.hasDisplayName()) return false;
        String displayName = meta.getDisplayName();
        for (String rule : nameRules) {
            if (displayName.contains(rule)) return true;
        }
        return false;
    }

    private boolean isLoreBlackList(ItemMeta meta) {
        if (loreRules.isEmpty() || !meta.hasLore()) return false;
        for (String lore : meta.getLore()) {
            for (String rule : loreRules) {
                if (lore.contains(rule)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static List<String> safeList(List<String> list) {
        if (list == null || list.isEmpty()) return Collections.emptyList();
        return list;
    }
}
