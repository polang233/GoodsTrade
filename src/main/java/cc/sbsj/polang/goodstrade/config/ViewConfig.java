package cc.sbsj.polang.goodstrade.config;

import cc.sbsj.polang.goodstrade.GoodsTrade;
import cc.sbsj.polang.goodstrade.hook.economy.TradeCurrency;
import cc.sbsj.polang.goodstrade.gui.view.View;
import cc.sbsj.polang.goodstrade.trade.EconomyTradeService;
import com.cryptomorin.xseries.XMaterial;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.io.File;
import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class ViewConfig {
    private static final String VIEW_ITEMS_FILE = "View.yml";
    private static final Map<String, String> paymentLines = new HashMap<>();
    private static final Pattern PAYMENT_PLACEHOLDER = Pattern.compile("%(?:player|amount|value|currency)%");

    public static void load(GoodsTrade plugin) {
        View.resetDefaultItems();

        File viewItemsFile = new File(plugin.getDataFolder(), VIEW_ITEMS_FILE);
        if (!viewItemsFile.exists()) {
            plugin.saveResource(VIEW_ITEMS_FILE, false);
        }

        YamlConfiguration viewItemsConfig = YamlConfiguration.loadConfiguration(viewItemsFile);
        loadPaymentLines(viewItemsConfig);
        if (!viewItemsConfig.isConfigurationSection("button")) {
            plugin.getLogger().warning(VIEW_ITEMS_FILE + " 缺少 button 配置节点，界面物品将使用默认值。");
        }

        View.backGround = loadButtonItem(viewItemsConfig, "#", View.backGround);
        View.infoItem = loadButtonItem(viewItemsConfig, "@", View.infoItem);

        View.senderReadyButtonItem = loadButtonItem(viewItemsConfig, "F", View.senderReadyButtonItem);
        View.senderReadyButtonItemYes = loadButtonItem(viewItemsConfig, "F:Yes", View.senderReadyButtonItemYes);
        View.senderReadyButtonItemWait = loadButtonItem(viewItemsConfig, "Wait", View.senderReadyButtonItemWait);

        View.targetReadyButtonItem = loadButtonItem(viewItemsConfig, "T", View.targetReadyButtonItem);
        View.targetReadyButtonItemYes = loadButtonItem(viewItemsConfig, "T:Yes", View.targetReadyButtonItemYes);
        View.targetReadyButtonItemWait = loadButtonItem(viewItemsConfig, "Wait", View.targetReadyButtonItemWait);

        View.cancelReadyItem = loadButtonItem(viewItemsConfig, "CancelReady", View.cancelReadyItem);

        // 每个币种缓存独立模板，切换时只克隆物品并替换文字。
        for (TradeCurrency currency : GoodsTrade.currencies) {
            List<ItemStack> buttons = new ArrayList<>();
            for (int index = 0; index < View.moneyButtonItems.size(); index++) {
                buttons.add(loadCurrencyButton(viewItemsConfig, currency.getProviderType(), currency.getId(),
                        index, View.moneyButtonItems.get(index)));
            }
            View.currencyMoneyButtonItems.put(currency.getId(), Collections.unmodifiableList(buttons));
        }

        ItemStack baseMoneyButton = loadButtonItem(viewItemsConfig, "Money", View.moneyButtonItems.get(0));
        for (int index = 0; index < View.moneyButtonItems.size(); index++) {
            View.moneyButtonItems.set(index, loadButtonItem(
                    viewItemsConfig,
                    "Money-" + (index + 1),
                    baseMoneyButton.clone()
            ));
        }
    }

    static void loadPaymentLines(YamlConfiguration config) {
        paymentLines.clear();
        ConfigurationSection currencies = config.getConfigurationSection("currency-buttons");
        if (currencies == null) return;
        for (String id : currencies.getKeys(false)) {
            Object template = currencies.get(id + ".payment-line");
            if (template instanceof String && isConfigured((String) template)) {
                paymentLines.put(id, color((String) template));
            }
        }
    }

    public static String renderPaymentLine(TradeCurrency currency, String player, BigDecimal amount) {
        String template = paymentLines.get(currency.getId());
        if (template == null) return null;

        String currencyName = currency.getName().isEmpty() ? currency.getProvider().getName() : currency.getName();
        Map<String, String> values = new HashMap<>();
        values.put("%player%", ChatColor.stripColor(player));
        values.put("%amount%", ChatColor.stripColor(EconomyTradeService.format(currency, amount)));
        values.put("%value%", amount.stripTrailingZeros().toPlainString());
        values.put("%currency%", ChatColor.stripColor(currencyName));

        Matcher matcher = PAYMENT_PLACEHOLDER.matcher(template);
        StringBuffer line = new StringBuffer();
        while (matcher.find()) {
            matcher.appendReplacement(line, Matcher.quoteReplacement(values.get(matcher.group())));
        }
        return matcher.appendTail(line).toString();
    }

    static ItemStack loadButtonItem(YamlConfiguration config, String key, ItemStack defaultItem) {
        return loadItem(config, "button." + key, defaultItem);
    }

    static ItemStack loadCurrencyButton(YamlConfiguration config, String providerType, String currencyId,
                                       int index, ItemStack defaultItem) {
        XMaterial material;
        switch (providerType) {
            case "experience": material = XMaterial.EXPERIENCE_BOTTLE; break;
            case "playerpoints": material = XMaterial.EMERALD; break;
            case "excellenteconomy": material = XMaterial.SUNFLOWER; break;
            default: material = XMaterial.GOLD_INGOT;
        }
        ItemStack item = material.parseItem();
        if (item == null) item = defaultItem.clone();
        item.setItemMeta(defaultItem.getItemMeta());
        item.setAmount(defaultItem.getAmount());
        item = loadItem(config, "currency-defaults." + providerType, item);
        item = loadButtonItem(config, "Money", item);
        item = loadButtonItem(config, "Money-" + (index + 1), item);
        item = loadItem(config, "currency-buttons." + currencyId + ".Money", item);
        return loadItem(config, "currency-buttons." + currencyId + ".Money-" + (index + 1), item);
    }

    private static ItemStack loadItem(YamlConfiguration config, String path, ItemStack defaultItem) {
        if (!config.isConfigurationSection(path)) {
            if (config.get(path) != null) {
                warnConfig(path + " 必须是配置节点，已使用默认值。");
            }
            return defaultItem;
        }

        ConfigurationSection section = config.getConfigurationSection(path);
        ItemStack item = defaultItem.clone();
        String material = section.getString("material");
        if (isConfigured(material)) {
            ItemStack configuredItem = parseMaterialItem(material);
            if (configuredItem != null) {
                if (configuredItem.getItemMeta() == null) {
                    warnConfig(path + ".material 无法显示按钮说明，已保留默认物品。");
                } else {
                    // 换材质时保留基础样式，再由下方的显式配置逐项覆盖。
                    // Money-1 等分档按钮也由此继承 Money 的名称、Lore 和模型数据。
                    configuredItem.setItemMeta(item.getItemMeta());
                    configuredItem.setAmount(item.getAmount());
                    item = configuredItem;
                }
            } else {
                warnConfig(path + ".material 的材质无效: " + material);
            }
        }

        int customModelData = getCustomModelData(section, path);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            if (hasMetaConfig(section, customModelData)) {
                warnConfig(path + " 使用的材质没有可编辑的物品数据，name/lore/custom_model_data 已跳过。");
            }
            return item;
        }

        String name = section.getString("name");
        if (isConfigured(name)) {
            meta.setDisplayName(color(name));
        }

        if (section.contains("lore") || section.contains("description")) {
            List<String> lore = section.contains("lore") ? getStringList(section, "lore") : getStringList(section, "description");
            if (!isDefaultList(lore)) {
                meta.setLore(color(lore));
            }
        }

        if (customModelData > 0) {
            setCustomModelData(meta, customModelData, path);
        }

        item.setItemMeta(meta);
        return item;
    }

    private static ItemStack parseMaterialItem(String material) {
        String materialName = material.trim();
        if (materialName.toLowerCase(Locale.ROOT).startsWith("minecraft:")) {
            materialName = materialName.substring("minecraft:".length());
        }

        Optional<XMaterial> xMaterial = XMaterial.matchXMaterial(materialName.toUpperCase(Locale.ROOT));
        if (xMaterial.isPresent()) {
            ItemStack item = xMaterial.get().parseItem();
            return item == null ? null : item;
        }

        Material bukkitMaterial = Material.matchMaterial(materialName.toUpperCase(Locale.ROOT));
        if (bukkitMaterial != null) {
            return new ItemStack(bukkitMaterial);
        }
        return null;
    }

    private static List<String> getStringList(ConfigurationSection section, String path) {
        if (section.isList(path)) {
            return section.getStringList(path);
        }
        String value = section.getString(path);
        if (value == null) {
            return Collections.emptyList();
        }
        return Collections.singletonList(value);
    }

    private static int getCustomModelData(ConfigurationSection section, String path) {
        if (section.contains("custom_model_data")) {
            return parsePositiveInt(section.get("custom_model_data"), path + ".custom_model_data");
        }
        if (section.contains("custom-model-data")) {
            return parsePositiveInt(section.get("custom-model-data"), path + ".custom-model-data");
        }
        if (section.contains("model")) {
            return parsePositiveInt(section.get("model"), path + ".model");
        }
        return 0;
    }

    private static int parsePositiveInt(Object value, String path) {
        if (value == null) {
            return 0;
        }
        if (value instanceof Number) {
            int number = ((Number) value).intValue();
            if (number < 0) {
                warnConfig(path + " 不能小于 0，已按默认值处理。");
                return 0;
            }
            return number;
        }
        String text = String.valueOf(value).trim();
        if (!isConfigured(text)) {
            return 0;
        }
        try {
            int number = Integer.parseInt(text);
            if (number < 0) {
                warnConfig(path + " 不能小于 0，已按默认值处理。");
                return 0;
            }
            return number;
        } catch (NumberFormatException ignored) {
            warnConfig(path + " 必须是数字，当前值无效: " + text);
            return 0;
        }
    }

    private static void setCustomModelData(ItemMeta meta, int customModelData, String path) {
        try {
            Method method = meta.getClass().getMethod("setCustomModelData", Integer.class);
            method.invoke(meta, customModelData);
        } catch (NoSuchMethodException ignored) {
            warnConfig("当前服务端版本不支持 custom_model_data，已跳过 " + path);
        } catch (Exception e) {
            warnConfig("设置 " + path + " 的 custom_model_data 失败: " + e.getMessage());
        }
    }

    private static boolean hasMetaConfig(ConfigurationSection section, int customModelData) {
        return isConfigured(section.getString("name"))
                || hasConfiguredList(section, "lore")
                || hasConfiguredList(section, "description")
                || customModelData > 0;
    }

    private static boolean hasConfiguredList(ConfigurationSection section, String path) {
        if (!section.contains(path)) {
            return false;
        }
        List<String> values = getStringList(section, path);
        return !values.isEmpty() && !isDefaultList(values);
    }

    private static void warnConfig(String message) {
        GoodsTrade.instance.getLogger().warning(VIEW_ITEMS_FILE + " 中 " + message);
    }

    private static boolean isConfigured(String value) {
        return value != null && !value.trim().isEmpty() && !"@default@".equalsIgnoreCase(value.trim());
    }

    private static boolean isDefaultList(List<String> values) {
        return values.size() == 1 && !isConfigured(values.get(0));
    }

    private static String color(String text) {
        return ChatColor.translateAlternateColorCodes('&', text);
    }

    private static List<String> color(List<String> texts) {
        List<String> colored = new ArrayList<>();
        for (String text : texts) {
            colored.add(color(text == null ? "" : text));
        }
        return colored;
    }
}
