package cc.sbsj.polang.goodstrade.util;

import org.bukkit.Material;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.junit.Test;

import java.util.Collections;
import java.lang.reflect.Proxy;

import static org.junit.Assert.assertEquals;

public class ItemBlackListTest {
    @Test public void unavailableNbtInspectionRequiresTradeToStop() {
        YamlConfiguration config = new YamlConfiguration();
        config.set("Trade.Item-BlackList.Enable", true);
        ItemStack item = new ItemStack(Material.GOLD_INGOT) {
            @Override public Material getType() {
                throw new IllegalStateException("item data unavailable");
            }
        };

        Inventory inventory = inventoryWith(item);
        assertEquals(ItemBlackList.Result.CLEAR, ItemBlackList.fromConfig(config).check(inventory, Collections.singletonList(0)));
        config.set("Trade.Item-BlackList.NBT", Collections.singletonList("customTag"));
        assertEquals(ItemBlackList.Result.UNREADABLE, ItemBlackList.fromConfig(config).check(inventory, Collections.singletonList(0)));
    }

    @Test public void failureReadingMetadataRequiresTradeToStop() {
        YamlConfiguration config = new YamlConfiguration();
        config.set("Trade.Item-BlackList.Enable", true);
        config.set("Trade.Item-BlackList.Name", Collections.singletonList("blocked"));
        ItemStack item = new ItemStack(Material.GOLD_INGOT) {
            @Override public ItemMeta getItemMeta() {
                throw new IllegalStateException("item metadata unavailable");
            }
        };
        assertEquals(ItemBlackList.Result.UNREADABLE,
                ItemBlackList.fromConfig(config).check(inventoryWith(item), Collections.singletonList(0)));
    }

    private static Inventory inventoryWith(ItemStack item) {
        return (Inventory) Proxy.newProxyInstance(Inventory.class.getClassLoader(), new Class<?>[]{Inventory.class},
                (proxy, method, args) -> {
                    if (method.getName().equals("getItem")) return item;
                    throw new UnsupportedOperationException(method.getName());
                });
    }
}
