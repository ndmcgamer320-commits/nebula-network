package net.nebula.core;

import java.util.*;
import org.bukkit.*;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;

public final class NebulaHudEditor implements Listener {
    private static final String SCORE = ChatColor.DARK_PURPLE + "SCOREBOARD EDITOR";
    private static final String TAB = ChatColor.DARK_PURPLE + "TAB EDITOR";
    private static final List<ChatColor> COLORS = List.of(ChatColor.BLACK, ChatColor.DARK_BLUE, ChatColor.DARK_GREEN,
            ChatColor.DARK_AQUA, ChatColor.DARK_RED, ChatColor.DARK_PURPLE, ChatColor.GOLD, ChatColor.GRAY,
            ChatColor.DARK_GRAY, ChatColor.BLUE, ChatColor.GREEN, ChatColor.AQUA, ChatColor.RED,
            ChatColor.LIGHT_PURPLE, ChatColor.YELLOW, ChatColor.WHITE);
    private final JavaPlugin plugin;
    private final NebulaHud hud;
    private final Map<UUID, String> prompts = new HashMap<>();

    public NebulaHudEditor(JavaPlugin plugin, NebulaHud hud) {
        this.plugin = plugin;
        this.hud = hud;
    }

    public void enable() { Bukkit.getPluginManager().registerEvents(this, plugin); }

    private boolean isAdmin(CommandSender sender) {
        if (sender.hasPermission("nebulacore.admin")) return true;
        if (!(sender instanceof Player p)) return true;
        String rank = plugin.getConfig().getString("ranks." + p.getUniqueId(), "MEMBER");
        return rank.equalsIgnoreCase("OWNER") || rank.equalsIgnoreCase("ADMIN");
    }

    public boolean handleCommand(CommandSender sender, String command, String[] args) {
        if (!isAdmin(sender)) { sender.sendMessage(ChatColor.RED + "Admin or Owner rank required."); return true; }
        if (!(sender instanceof Player p)) { sender.sendMessage("Players only."); return true; }
        if (args.length != 1 || !args[0].equalsIgnoreCase("edit")) {
            p.sendMessage(ChatColor.GRAY + "Usage: /" + command + " edit");
            return true;
        }
        if (command.equalsIgnoreCase("scoreboard")) openScore(p);
        else openTab(p);
        return true;
    }

    private ItemStack item(Material type, String name, String lore) {
        ItemStack stack = new ItemStack(type);
        ItemMeta meta = stack.getItemMeta();
        meta.setDisplayName(name);
        meta.setLore(List.of(ChatColor.GRAY + lore, ChatColor.YELLOW + "Click to change"));
        stack.setItemMeta(meta);
        return stack;
    }

    private ChatColor color(String path, ChatColor fallback) {
        try { return ChatColor.valueOf(plugin.getConfig().getString(path, fallback.name()).toUpperCase(Locale.ROOT)); }
        catch (IllegalArgumentException ex) { return fallback; }
    }

    private void openScore(Player p) {
        Inventory inv = Bukkit.createInventory(null, 27, SCORE);
        inv.setItem(10, item(Material.NAME_TAG, color("hud.scoreboard.title-color", ChatColor.DARK_PURPLE) + "Title color",
                "Current: " + color("hud.scoreboard.title-color", ChatColor.DARK_PURPLE).name()));
        inv.setItem(11, item(Material.PAPER, color("hud.scoreboard.label-color", ChatColor.GRAY) + "Label color",
                "Current: " + color("hud.scoreboard.label-color", ChatColor.GRAY).name()));
        inv.setItem(12, item(Material.AMETHYST_SHARD, color("hud.scoreboard.accent-color", ChatColor.AQUA) + "Value color",
                "Current: " + color("hud.scoreboard.accent-color", ChatColor.AQUA).name()));
        inv.setItem(14, item(Material.WRITABLE_BOOK, ChatColor.GREEN + "Edit title text", "Enter a new sidebar title in chat"));
        inv.setItem(16, item(Material.BARRIER, ChatColor.RED + "Reset colors", "Restore default colors"));
        p.openInventory(inv);
    }

    private void openTab(Player p) {
        Inventory inv = Bukkit.createInventory(null, 27, TAB);
        inv.setItem(10, item(Material.NAME_TAG, color("hud.tab.header-color", ChatColor.DARK_PURPLE) + "Header color",
                "Current: " + color("hud.tab.header-color", ChatColor.DARK_PURPLE).name()));
        inv.setItem(11, item(Material.PAPER, color("hud.tab.footer-color", ChatColor.GRAY) + "Footer color",
                "Current: " + color("hud.tab.footer-color", ChatColor.GRAY).name()));
        inv.setItem(13, item(Material.WRITABLE_BOOK, ChatColor.GREEN + "Edit header text", "Use %online% or %ram% only in footer"));
        inv.setItem(14, item(Material.WRITABLE_BOOK, ChatColor.GREEN + "Edit footer text", "Use %online% and %ram% placeholders"));
        inv.setItem(16, item(Material.BARRIER, ChatColor.RED + "Reset colors and text", "Restore default TAB display"));
        p.openInventory(inv);
    }

    private void cycle(Player p, String path, ChatColor fallback) {
        ChatColor current = color(path, fallback);
        int index = COLORS.indexOf(current);
        plugin.getConfig().set(path, COLORS.get((index + 1 + COLORS.size()) % COLORS.size()).name());
        plugin.saveConfig();
        refreshAll();
    }

    private void refreshAll() {
        for (Player online : Bukkit.getOnlinePlayers()) hud.refreshPlayer(online);
    }

    @EventHandler public void onClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player p)) return;
        String title = event.getView().getTitle();
        if (!title.equals(SCORE) && !title.equals(TAB)) return;
        event.setCancelled(true);
        if (event.getClickedInventory() == null || event.getClickedInventory() != event.getView().getTopInventory()) return;
        int slot = event.getRawSlot();
        if (title.equals(SCORE)) {
            switch (slot) {
                case 10 -> cycle(p, "hud.scoreboard.title-color", ChatColor.DARK_PURPLE);
                case 11 -> cycle(p, "hud.scoreboard.label-color", ChatColor.GRAY);
                case 12 -> cycle(p, "hud.scoreboard.accent-color", ChatColor.AQUA);
                case 14 -> prompt(p, "hud.scoreboard.title", "Type the new scoreboard title in chat.");
                case 16 -> {
                    plugin.getConfig().set("hud.scoreboard.title-color", "DARK_PURPLE");
                    plugin.getConfig().set("hud.scoreboard.label-color", "GRAY");
                    plugin.getConfig().set("hud.scoreboard.accent-color", "AQUA");
                    plugin.getConfig().set("hud.scoreboard.title", "NEBULA");
                    plugin.saveConfig(); refreshAll();
                }
                default -> { return; }
            }
            openScore(p);
        } else {
            switch (slot) {
                case 10 -> cycle(p, "hud.tab.header-color", ChatColor.DARK_PURPLE);
                case 11 -> cycle(p, "hud.tab.footer-color", ChatColor.GRAY);
                case 13 -> prompt(p, "hud.tab.header", "Type the new TAB header in chat. Use \\n for a new line.");
                case 14 -> prompt(p, "hud.tab.footer", "Type the new TAB footer in chat. %online% and %ram% are supported.");
                case 16 -> {
                    plugin.getConfig().set("hud.tab.header-color", "DARK_PURPLE");
                    plugin.getConfig().set("hud.tab.footer-color", "GRAY");
                    plugin.getConfig().set("hud.tab.header", "✦ NEBULA NETWORK ✦\\nSurvival  •  Games  •  Community");
                    plugin.getConfig().set("hud.tab.footer", "Online: %online%  |  RAM: %ram%\\nHave a great time!");
                    plugin.saveConfig(); refreshAll();
                }
                default -> { return; }
            }
            openTab(p);
        }
    }

    private void prompt(Player p, String path, String message) {
        prompts.put(p.getUniqueId(), path);
        p.closeInventory();
        p.sendMessage(ChatColor.LIGHT_PURPLE + message + ChatColor.GRAY + " Type 'cancel' to stop.");
    }

    @EventHandler public void onDrag(InventoryDragEvent event) {
        String title = event.getView().getTitle();
        if (title.equals(SCORE) || title.equals(TAB)) event.setCancelled(true);
    }

    @EventHandler public void onChat(AsyncPlayerChatEvent event) {
        String path = prompts.remove(event.getPlayer().getUniqueId());
        if (path == null) return;
        event.setCancelled(true);
        String value = event.getMessage().trim();
        Player player = event.getPlayer();
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (value.equalsIgnoreCase("cancel")) {
                player.sendMessage(ChatColor.GRAY + "Edit cancelled.");
                return;
            }
            if (value.isBlank() || value.length() > 80) {
                player.sendMessage(ChatColor.RED + "Text must be between 1 and 80 characters.");
                return;
            }
            plugin.getConfig().set(path, value.replace("\\n", "\n"));
            plugin.saveConfig();
            refreshAll();
            player.sendMessage(ChatColor.GREEN + "HUD text saved.");
        });
    }
}
