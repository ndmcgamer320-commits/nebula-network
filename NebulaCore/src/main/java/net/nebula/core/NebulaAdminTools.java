package net.nebula.core;

import java.io.File;
import java.io.IOException;
import java.util.*;
import java.util.stream.Collectors;
import org.bukkit.*;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

public final class NebulaAdminTools implements Listener {
    private static final String PREFIX = ChatColor.DARK_PURPLE + "" + ChatColor.BOLD + "NEBULA " + ChatColor.LIGHT_PURPLE + "» " + ChatColor.GRAY;
    private static final String ADMIN_MENU = ChatColor.DARK_PURPLE + "" + ChatColor.BOLD + "NEBULA ADMIN";
    private static final String PLAYER_MENU = ChatColor.DARK_PURPLE + "PLAYER EDITOR";
    private static final String PLAYER_LIST = ChatColor.DARK_PURPLE + "SELECT PLAYER";
    private static final String WORLDS_MENU = ChatColor.DARK_PURPLE + "ADMIN WORLDS";
    private static final String PILLARS_MENU = ChatColor.DARK_PURPLE + "LUCKY PILLARS SETUP";
    private final JavaPlugin plugin;
    private final File statsFile;
    private final NamespacedKey playerKey;
    private final NamespacedKey displayKey;
    private final NamespacedKey displayTypeKey;
    private final Set<UUID> arenaEditors = new HashSet<>();
    private final Set<UUID> lobbyFlyGranted = new HashSet<>();

    public NebulaAdminTools(JavaPlugin plugin) {
        this.plugin = plugin;
        this.statsFile = new File(plugin.getDataFolder(), "network-data.yml");
        this.playerKey = new NamespacedKey(plugin, "admin_player_uuid");
        this.displayKey = new NamespacedKey(plugin, "admin_display");
        this.displayTypeKey = new NamespacedKey(plugin, "admin_display_type");
    }

    public void enable() {
        Bukkit.getPluginManager().registerEvents(this, plugin);
    }

    private boolean isAdmin(CommandSender sender) {
        if (sender.hasPermission("nebulacore.admin")) return true;
        if (!(sender instanceof Player player)) return true;
        String rank = plugin.getConfig().getString("ranks." + player.getUniqueId(), "MEMBER");
        return "OWNER".equalsIgnoreCase(rank) || "ADMIN".equalsIgnoreCase(rank);
    }

    private boolean requireAdmin(CommandSender sender) {
        if (isAdmin(sender)) return true;
        sender.sendMessage(PREFIX + ChatColor.RED + "Admin or Owner rank required.");
        return false;
    }

    public boolean handleCommand(CommandSender sender, Command command, String[] args) {
        String name = command.getName().toLowerCase(Locale.ROOT);
        switch (name) {
            case "adminmenu" -> {
                if (!requireAdmin(sender)) return true;
                if (!(sender instanceof Player player)) { sender.sendMessage("Players only."); return true; }
                openAdminMenu(player);
                return true;
            }
            case "player" -> {
                if (!requireAdmin(sender)) return true;
                if (!(sender instanceof Player player)) { sender.sendMessage("Players only."); return true; }
                if (args.length == 0 || !args[0].equalsIgnoreCase("edit")) {
                    player.sendMessage(PREFIX + "Usage: /player edit [online-player]");
                } else if (args.length >= 2) {
                    Player target = Bukkit.getPlayerExact(args[1]);
                    if (target == null) player.sendMessage(PREFIX + "That player is not online.");
                    else openPlayerEditor(player, target);
                } else openPlayerList(player);
                return true;
            }
            case "adminworlds" -> {
                if (!requireAdmin(sender)) return true;
                if (!(sender instanceof Player player)) { sender.sendMessage("Players only."); return true; }
                if (args.length == 0) openWorldMenu(player);
                else teleportWorld(player, args[0]);
                return true;
            }
            case "arena" -> {
                if (!requireAdmin(sender)) return true;
                if (!(sender instanceof Player player)) { sender.sendMessage("Players only."); return true; }
                if (args.length == 0 || !args[0].equalsIgnoreCase("edit")) {
                    player.sendMessage(PREFIX + "Usage: /arena edit [world|off]");
                } else if (args.length > 1 && args[1].equalsIgnoreCase("off")) {
                    arenaEditors.remove(player.getUniqueId());
                    player.setAllowFlight(false);
                    player.setFlying(false);
                    player.setGameMode(GameMode.ADVENTURE);
                    player.sendMessage(PREFIX + "Arena edit mode disabled.");
                } else {
                    World target = args.length > 1 ? Bukkit.getWorld(args[1]) : player.getWorld();
                    if (target == null) player.sendMessage(PREFIX + "World not found. Use /adminworlds to view loaded worlds.");
                    else {
                        Location spawn = target.getSpawnLocation().clone().add(0.5, 1, 0.5);
                        player.teleport(spawn);
                        player.setGameMode(GameMode.CREATIVE);
                        player.setAllowFlight(true);
                        player.setFlying(true);
                        arenaEditors.add(player.getUniqueId());
                        player.sendMessage(PREFIX + ChatColor.GREEN + "Edit mode enabled in " + target.getName()
                                + ". Changes are saved to that world. Use /arena edit off when finished.");
                    }
                }
                return true;
            }
            case "pillars" -> {
                if (!requireAdmin(sender)) return true;
                if (!(sender instanceof Player player)) { sender.sendMessage("Players only."); return true; }
                if (args.length == 0 || args[0].equalsIgnoreCase("menu")) openPillarsMenu(player);
                else if (args[0].equalsIgnoreCase("interval") && args.length == 2) {
                    try {
                        int seconds = Integer.parseInt(args[1]);
                        if (seconds < 1 || seconds > 120) throw new NumberFormatException();
                        plugin.getConfig().set("pillars.interval-seconds", seconds);
                        plugin.saveConfig();
                        player.sendMessage(PREFIX + ChatColor.GREEN + "Lucky Pillars interval set to " + seconds + " seconds.");
                    } catch (NumberFormatException ex) {
                        player.sendMessage(PREFIX + "Use /pillars interval <1-120>. Default is 6 seconds.");
                    }
                } else if (args[0].equalsIgnoreCase("setspawn") && args.length == 2) {
                    try {
                        int index = Integer.parseInt(args[1]);
                        if (index < 1 || index > 8) throw new NumberFormatException();
                        savePillarSpawn(player, index);
                    } catch (NumberFormatException ex) {
                        player.sendMessage(PREFIX + "Use /pillars setspawn <1-8>.");
                    }
                } else if (args[0].equalsIgnoreCase("info")) {
                    player.sendMessage(PREFIX + "Interval: " + plugin.getConfig().getInt("pillars.interval-seconds", 6) + " seconds.");
                    player.sendMessage(PREFIX + "Set each platform with /pillars setspawn 1 through 8.");
                } else player.sendMessage(PREFIX + "Usage: /pillars [menu|interval <seconds>|setspawn <1-8>|info]");
                return true;
            }
            case "display" -> {
                if (!requireAdmin(sender)) return true;
                if (!(sender instanceof Player player)) { sender.sendMessage("Players only."); return true; }
                if (args.length != 1 || !Set.of("leaderboard", "elo", "rank").contains(args[0].toLowerCase(Locale.ROOT))) {
                    player.sendMessage(PREFIX + "Usage: /display <leaderboard|elo|rank>");
                } else createDisplay(player, args[0].toLowerCase(Locale.ROOT));
                return true;
            }
            default -> { return false; }
        }
    }

    private ItemStack item(Material material, String name, String... lore) {
        ItemStack stack = new ItemStack(material);
        ItemMeta meta = stack.getItemMeta();
        meta.setDisplayName(ChatColor.LIGHT_PURPLE + name);
        meta.setLore(Arrays.stream(lore).map(line -> ChatColor.GRAY + line).toList());
        stack.setItemMeta(meta);
        return stack;
    }

    private void openAdminMenu(Player player) {
        Inventory inv = Bukkit.createInventory(null, 54, ADMIN_MENU);
        inv.setItem(10, item(Material.PLAYER_HEAD, "Player Editor", "/player edit"));
        inv.setItem(12, item(Material.COMPASS, "World Selector", "/adminworlds"));
        inv.setItem(14, item(Material.IRON_PICKAXE, "Arena Edit Mode", "/arena edit"));
        inv.setItem(16, item(Material.END_CRYSTAL, "Lucky Pillars Setup", "/pillars menu"));
        inv.setItem(28, item(Material.GOLD_BLOCK, "Display Leaderboard", "/display leaderboard"));
        inv.setItem(30, item(Material.DIAMOND, "Display ELO", "/display elo"));
        inv.setItem(32, item(Material.NAME_TAG, "Display Rank", "/display rank"));
        inv.setItem(34, item(Material.FEATHER, "Lobby Fly", "Owner/Admin only while in the lobby"));
        inv.setItem(49, item(Material.BARRIER, "Close"));
        player.openInventory(inv);
    }

    private void openPlayerList(Player viewer) {
        Inventory inv = Bukkit.createInventory(null, 54, PLAYER_LIST);
        int slot = 0;
        for (Player target : Bukkit.getOnlinePlayers()) {
            if (slot >= 45) break;
            ItemStack head = new ItemStack(Material.PLAYER_HEAD);
            SkullMeta meta = (SkullMeta) head.getItemMeta();
            meta.setOwningPlayer(target);
            meta.setDisplayName(ChatColor.AQUA + target.getName());
            meta.setLore(List.of(ChatColor.GRAY + "Click to view kills, deaths, ELO and rank."));
            meta.getPersistentDataContainer().set(playerKey, PersistentDataType.STRING, target.getUniqueId().toString());
            head.setItemMeta(meta);
            inv.setItem(slot++, head);
        }
        if (slot == 0) inv.setItem(22, item(Material.BARRIER, "No players online"));
        viewer.openInventory(inv);
    }

    private void openPlayerEditor(Player viewer, Player target) {
        UUID id = target.getUniqueId();
        // Read the shared stats file at display time rather than using a
        // snapshot captured when the plugin was enabled.
        YamlConfiguration stats = YamlConfiguration.loadConfiguration(statsFile);
        int kills = stats.getInt("players." + id + ".kills", target.getStatistic(Statistic.PLAYER_KILLS));
        int deaths = stats.getInt("players." + id + ".deaths", target.getStatistic(Statistic.DEATHS));
        int elo = stats.getInt("players." + id + ".elo", 1000);
        String rank = plugin.getConfig().getString("ranks." + id, "MEMBER");
        Inventory inv = Bukkit.createInventory(null, 27, PLAYER_MENU);
        inv.setItem(4, playerHead(target));
        inv.setItem(10, item(Material.IRON_SWORD, "Kills: " + kills));
        inv.setItem(12, item(Material.SKELETON_SKULL, "Deaths: " + deaths));
        inv.setItem(14, item(Material.EXPERIENCE_BOTTLE, "ELO: " + elo));
        inv.setItem(16, item(Material.NAME_TAG, "Rank: " + rank));
        inv.setItem(22, item(Material.ARROW, "Back to player list"));
        viewer.openInventory(inv);
    }

    private ItemStack playerHead(Player target) {
        ItemStack head = new ItemStack(Material.PLAYER_HEAD);
        SkullMeta meta = (SkullMeta) head.getItemMeta();
        meta.setOwningPlayer(target);
        meta.setDisplayName(ChatColor.AQUA + target.getName());
        head.setItemMeta(meta);
        return head;
    }

    private void openWorldMenu(Player player) {
        Inventory inv = Bukkit.createInventory(null, 54, WORLDS_MENU);
        int slot = 0;
        for (World world : Bukkit.getWorlds()) {
            if (slot >= 45) break;
            inv.setItem(slot++, item(Material.GRASS_BLOCK, world.getName(),
                    "Players: " + world.getPlayers().size(), "Click to teleport to this world's spawn."));
        }
        inv.setItem(49, item(Material.BARRIER, "Close"));
        player.openInventory(inv);
    }

    private void teleportWorld(Player player, String name) {
        String requested = name.toLowerCase(Locale.ROOT);
        name = switch (requested) {
            case "survival" -> "survival_1";
            case "survival2" -> "survival_2";
            case "pvp", "duel" -> "duel_arena";
            case "bedwars" -> "bedwars_1";
            case "pillars", "lucky-pillars" -> "pillars_1";
            default -> name;
        };
        World world = Bukkit.getWorld(name);
        if (world == null) {
            player.sendMessage(PREFIX + "World not loaded. Loaded worlds: " + Bukkit.getWorlds().stream().map(World::getName).collect(Collectors.joining(", ")));
            return;
        }
        player.teleport(world.getSpawnLocation().clone().add(0.5, 1, 0.5));
        player.sendMessage(PREFIX + "Teleported to world " + world.getName() + ".");
    }

    private void openPillarsMenu(Player player) {
        Inventory inv = Bukkit.createInventory(null, 27, PILLARS_MENU);
        int interval = plugin.getConfig().getInt("pillars.interval-seconds", 6);
        inv.setItem(4, item(Material.CLOCK, "Round interval: " + interval + " seconds", "Change with /pillars interval <seconds>."));
        for (int i = 1; i <= 8; i++) {
            String path = "pillars.spawns." + i;
            boolean saved = plugin.getConfig().contains(path + ".world");
            inv.setItem(9 + i - 1, item(saved ? Material.LIME_WOOL : Material.GRAY_WOOL,
                    "Spawn " + i + (saved ? " (saved)" : " (not set)"),
                    "Stand at the desired platform and run /pillars setspawn " + i));
        }
        inv.setItem(22, item(Material.BARRIER, "Close"));
        player.openInventory(inv);
    }

    private void savePillarSpawn(Player player, int index) {
        Location loc = player.getLocation();
        String path = "pillars.spawns." + index;
        plugin.getConfig().set(path + ".world", loc.getWorld().getName());
        plugin.getConfig().set(path + ".x", loc.getX());
        plugin.getConfig().set(path + ".y", loc.getY());
        plugin.getConfig().set(path + ".z", loc.getZ());
        plugin.getConfig().set(path + ".yaw", loc.getYaw());
        plugin.getConfig().set(path + ".pitch", loc.getPitch());
        plugin.saveConfig();
        player.sendMessage(PREFIX + ChatColor.GREEN + "Lucky Pillars spawn " + index + " saved in " + loc.getWorld().getName() + ".");
    }

    private void createDisplay(Player player, String type) {
        // Reload the shared stats file so displays reflect kills/ELO recorded
        // after plugin startup by NebulaNetworkFeatures.
        YamlConfiguration stats = YamlConfiguration.loadConfiguration(statsFile);
        World world = player.getWorld();
        for (Entity entity : world.getEntities()) {
            if (entity instanceof TextDisplay && type.equals(entity.getPersistentDataContainer().get(displayTypeKey, PersistentDataType.STRING))) {
                entity.remove();
            }
        }
        String text;
        if (type.equals("rank")) {
            String rank = plugin.getConfig().getString("ranks." + player.getUniqueId(), "MEMBER");
            text = ChatColor.LIGHT_PURPLE + player.getName() + ChatColor.GRAY + " — " + ChatColor.GOLD + rank;
        } else if (type.equals("elo")) {
            int elo = stats.getInt("players." + player.getUniqueId() + ".elo", 1000);
            text = ChatColor.AQUA + player.getName() + ChatColor.GRAY + " — ELO " + ChatColor.WHITE + elo;
        } else {
            List<String> lines = new ArrayList<>();
            lines.add(ChatColor.LIGHT_PURPLE + "" + ChatColor.BOLD + "NEBULA ELO LEADERBOARD");
            List<String> ids = new ArrayList<>();
            if (stats.getConfigurationSection("players") != null) ids.addAll(stats.getConfigurationSection("players").getKeys(false));
            ids.sort((a,b) -> Integer.compare(stats.getInt("players." + b + ".elo", 1000), stats.getInt("players." + a + ".elo", 1000)));
            int rank = 1;
            for (String id : ids) {
                if (rank > 10) break;
                lines.add(ChatColor.GOLD + "#" + rank++ + " " + ChatColor.WHITE
                        + stats.getString("players." + id + ".name", "Unknown")
                        + ChatColor.GRAY + " — " + ChatColor.AQUA + stats.getInt("players." + id + ".elo", 1000));
            }
            text = String.join("\n", lines);
        }
        TextDisplay display = world.spawn(player.getLocation().add(0, 2.2, 0), TextDisplay.class);
        display.setText(text);
        display.setBillboard(Display.Billboard.CENTER);
        display.setSeeThrough(true);
        display.setShadowed(true);
        display.setBackgroundColor(Color.fromRGB(24, 8, 40));
        display.setPersistent(true);
        display.getPersistentDataContainer().set(displayKey, PersistentDataType.BYTE, (byte) 1);
        display.getPersistentDataContainer().set(displayTypeKey, PersistentDataType.STRING, type);
        player.sendMessage(PREFIX + ChatColor.GREEN + type + " display created at your location.");
    }

    @EventHandler
    public void onMenuClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        String title = event.getView().getTitle();
        if (!Set.of(ADMIN_MENU, PLAYER_LIST, PLAYER_MENU, WORLDS_MENU, PILLARS_MENU).contains(title)) return;
        event.setCancelled(true);
        ItemStack clicked = event.getCurrentItem();
        if (clicked == null || clicked.getType().isAir()) return;
        if (title.equals(ADMIN_MENU)) {
            switch (event.getRawSlot()) {
                case 10 -> openPlayerList(player);
                case 12 -> openWorldMenu(player);
                case 14 -> player.performCommand("arena edit");
                case 16 -> openPillarsMenu(player);
                case 28 -> createDisplay(player, "leaderboard");
                case 30 -> createDisplay(player, "elo");
                case 32 -> createDisplay(player, "rank");
                case 34 -> player.sendMessage(PREFIX + "Lobby flight is available to Owner/Admin while inside the lobby.");
                default -> { }
            }
        } else if (title.equals(PLAYER_LIST)) {
            ItemMeta meta = clicked.getItemMeta();
            if (meta != null && meta.getPersistentDataContainer().has(playerKey, PersistentDataType.STRING)) {
                String raw = meta.getPersistentDataContainer().get(playerKey, PersistentDataType.STRING);
                try {
                    Player target = Bukkit.getPlayer(UUID.fromString(raw));
                    if (target != null) openPlayerEditor(player, target);
                } catch (IllegalArgumentException ignored) { }
            }
        } else if (title.equals(PLAYER_MENU) && event.getRawSlot() == 22) {
            openPlayerList(player);
        } else if (title.equals(WORLDS_MENU)) {
            teleportWorld(player, ChatColor.stripColor(clicked.getItemMeta().getDisplayName()));
            player.closeInventory();
        } else if (title.equals(PILLARS_MENU)) {
            player.sendMessage(PREFIX + "Use /pillars setspawn 1-8 while standing on each desired platform.");
        }
    }

    @EventHandler
    public void onWorldChange(PlayerChangedWorldEvent event) {
        updateLobbyFlight(event.getPlayer());
    }

    @EventHandler
    public void onMove(PlayerMoveEvent event) {
        if (event.getTo() == null || event.getFrom().getWorld().equals(event.getTo().getWorld())) return;
        updateLobbyFlight(event.getPlayer());
    }

    private void updateLobbyFlight(Player player) {
        String lobbyWorld = plugin.getConfig().getString("lobby.world", "lobby");
        String rank = plugin.getConfig().getString("ranks." + player.getUniqueId(), "MEMBER");
        boolean admin = rank.equalsIgnoreCase("OWNER") || rank.equalsIgnoreCase("ADMIN") || player.hasPermission("nebulacore.admin");
        if (admin && player.getWorld().getName().equals(lobbyWorld)) {
            if (!player.getAllowFlight()) {
                player.setAllowFlight(true);
                lobbyFlyGranted.add(player.getUniqueId());
                player.sendMessage(PREFIX + ChatColor.AQUA + "Lobby flight enabled.");
            }
        } else if (lobbyFlyGranted.remove(player.getUniqueId()) || arenaEditors.remove(player.getUniqueId())) {
            player.setFlying(false);
            player.setAllowFlight(false);
        }
    }
}
