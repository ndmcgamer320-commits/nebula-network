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
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.help.HelpTopic;
import org.bukkit.OfflinePlayer;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.event.player.PlayerQuitEvent;

public final class NebulaAdminTools implements Listener {
    private static final String PREFIX = ChatColor.DARK_PURPLE + "" + ChatColor.BOLD + "NEBULA " + ChatColor.LIGHT_PURPLE + "» " + ChatColor.GRAY;
    private static final String ADMIN_MENU = ChatColor.DARK_PURPLE + "" + ChatColor.BOLD + "NEBULA ADMIN";
    private static final String PLAYER_MENU = ChatColor.DARK_PURPLE + "PLAYER EDITOR";
    private static final String PLAYER_LIST = ChatColor.DARK_PURPLE + "SELECT PLAYER";
    private static final String WORLDS_MENU = ChatColor.DARK_PURPLE + "ADMIN WORLDS";
    private static final String PILLARS_MENU = ChatColor.DARK_PURPLE + "LUCKY PILLARS SETUP";
    private static final String RANK_SELECT_MENU = "RANK PERMISSIONS";
    private static final String RANK_PERMS_PREFIX = "RANKPERMS ";
    private static final String OPS_LIST_PREFIX = "OPS LIST ";
    private static final String OPS_ADD_PREFIX = "OPS ADD ";
    private static final String RANK_CHANGE_MENU = "NEBULA RANK MANAGER";
    private static final String RANK_CHANGE_PREFIX = "RANK EDIT ";
    private static final String RANK_CHANGE_PLAYERS = "RANK PLAYERS ";
    private static final String RANK_CHANGE_TARGET = "RANK TARGET ";
    private static final List<String> NETWORK_RANKS = List.of("OWNER", "ADMIN", "MVP", "VIP", "FRIENDS", "MEMBER");
    private static final int PAGE_SIZE = 45;
    private final JavaPlugin plugin;
    private final File statsFile;
    private final NamespacedKey playerKey;
    private final NamespacedKey displayKey;
    private final NamespacedKey displayTypeKey;
    private final NamespacedKey rankItemKey;
    private final NamespacedKey commandItemKey;
    private final NamespacedKey opsPlayerKey;
    private final NamespacedKey rankChangeRankKey;
    private final NamespacedKey rankChangePlayerKey;
    private final Map<UUID, String> rankPrompts = new java.util.concurrent.ConcurrentHashMap<>();
    private final Set<UUID> arenaEditors = new HashSet<>();
    private final Map<UUID, World> arenaEditWorlds = new HashMap<>();
    private final Map<UUID, GameMode> arenaPreviousModes = new HashMap<>();
    private final Map<UUID, Boolean> arenaPreviousFlight = new HashMap<>();
    private final Map<UUID, BukkitTask> arenaSaveTasks = new HashMap<>();
    private final Set<UUID> lobbyFlyGranted = new HashSet<>();

    public NebulaAdminTools(JavaPlugin plugin) {
        this.plugin = plugin;
        this.statsFile = new File(plugin.getDataFolder(), "network-data.yml");
        this.playerKey = new NamespacedKey(plugin, "admin_player_uuid");
        this.displayKey = new NamespacedKey(plugin, "admin_display");
        this.displayTypeKey = new NamespacedKey(plugin, "admin_display_type");
        this.rankItemKey = new NamespacedKey(plugin, "rankperms_rank");
        this.commandItemKey = new NamespacedKey(plugin, "rankperms_command");
        this.opsPlayerKey = new NamespacedKey(plugin, "opslist_player_uuid");
        this.rankChangeRankKey = new NamespacedKey(plugin, "rankchange_rank");
        this.rankChangePlayerKey = new NamespacedKey(plugin, "rankchange_player");
        ensureDefaultRankDefinitions();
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
            case "rankschange" -> {
                if (!requireAdmin(sender)) return true;
                if (!(sender instanceof Player player)) { sender.sendMessage("Players only."); return true; }
                openRankManager(player);
                return true;
            }
            case "rankperms" -> {
                if (!requireOwner(sender)) return true;
                if (!(sender instanceof Player player)) { sender.sendMessage("Players only."); return true; }
                openRankSelectMenu(player);
                return true;
            }
            case "opslist" -> {
                if (!requireOwner(sender)) return true;
                if (!(sender instanceof Player player)) { sender.sendMessage("Players only."); return true; }
                openOpsList(player, 0);
                return true;
            }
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
                    UUID id = player.getUniqueId();
                    saveArenaEdit(id);
                    arenaEditors.remove(id);
                    GameMode previousMode = arenaPreviousModes.remove(id);
                    Boolean previousFlight = arenaPreviousFlight.remove(id);
                    if (player.isFlying()) player.setFlying(false);
                    player.setAllowFlight(Boolean.TRUE.equals(previousFlight));
                    player.setGameMode(previousMode == null ? GameMode.ADVENTURE : previousMode);
                    player.sendMessage(PREFIX + ChatColor.GREEN + "Arena changes flushed to disk. Edit mode disabled.");
                } else {
                    World target = args.length > 1 ? Bukkit.getWorld(args[1]) : player.getWorld();
                    if (target == null) player.sendMessage(PREFIX + "World not found. Use /adminworlds to view loaded worlds.");
                    else {
                        Location spawn = target.getSpawnLocation().clone().add(0.5, 1, 0.5);
                        UUID id = player.getUniqueId();
                        saveArenaEdit(id);
                        arenaPreviousModes.put(id, player.getGameMode());
                        arenaPreviousFlight.put(id, player.getAllowFlight());
                        player.teleport(spawn);
                        player.setGameMode(GameMode.CREATIVE);
                        player.setAllowFlight(true);
                        player.setFlying(true);
                        arenaEditors.add(id);
                        arenaEditWorlds.put(id, target);
                        BukkitTask task = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
                            if (!player.isOnline() || !arenaEditors.contains(id)) {
                                saveArenaEdit(id);
                                return;
                            }
                            World editing = arenaEditWorlds.get(id);
                            if (editing != null) editing.save();
                        }, 200L, 200L);
                        arenaSaveTasks.put(id, task);
                        player.sendMessage(PREFIX + ChatColor.GREEN + "Edit mode enabled in " + target.getName()
                                + ". Arena chunks auto-save every 10 seconds. Use /arena edit off to flush and exit.");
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


    private boolean isOwner(CommandSender sender) {
        if (!(sender instanceof Player player)) return true; // console is trusted
        return player.hasPermission("nebulacore.owner")
                || "OWNER".equalsIgnoreCase(plugin.getConfig().getString("ranks." + player.getUniqueId(), "MEMBER"));
    }

    private boolean requireOwner(CommandSender sender) {
        if (isOwner(sender)) return true;
        sender.sendMessage(PREFIX + ChatColor.RED + "Only the Owner can manage rank permissions and operators.");
        return false;
    }

    private ItemStack taggedItem(Material material, String title, NamespacedKey key, String value, String... lore) {
        ItemStack stack = item(material, title, lore);
        ItemMeta meta = stack.getItemMeta();
        meta.getPersistentDataContainer().set(key, PersistentDataType.STRING, value);
        stack.setItemMeta(meta);
        return stack;
    }

    private void openRankSelectMenu(Player player) {
        Inventory inv = Bukkit.createInventory(null, 27, RANK_SELECT_MENU);
        Material[] icons = {Material.GOLD_BLOCK, Material.REDSTONE_BLOCK, Material.AMETHYST_SHARD,
                Material.DIAMOND, Material.EMERALD, Material.IRON_INGOT};
        int[] slots = {10, 11, 12, 14, 15, 16};
        for (int i = 0; i < NETWORK_RANKS.size(); i++) {
            String rank = NETWORK_RANKS.get(i);
            inv.setItem(slots[i], taggedItem(icons[i], rank, rankItemKey, rank,
                    "Click to edit this rank's command access."));
        }
        inv.setItem(22, item(Material.BARRIER, "Close"));
        player.openInventory(inv);
    }

    private List<String> availableCommandRoots() {
        Set<String> roots = new TreeSet<>();
        for (HelpTopic topic : Bukkit.getHelpMap().getHelpTopics()) {
            addCommandRoot(roots, topic.getName());
        }
        for (org.bukkit.plugin.Plugin installed : Bukkit.getPluginManager().getPlugins()) {
            Map<String, Map<String, Object>> commands = installed.getDescription().getCommands();
            if (commands == null) continue;
            for (Map.Entry<String, Map<String, Object>> entry : commands.entrySet()) {
                addCommandRoot(roots, entry.getKey());
                Object aliases = entry.getValue() == null ? null : entry.getValue().get("aliases");
                if (aliases instanceof List<?> list) {
                    for (Object alias : list) if (alias != null) addCommandRoot(roots, alias.toString());
                } else if (aliases instanceof String aliasText) {
                    for (String alias : aliasText.split(",")) addCommandRoot(roots, alias);
                }
            }
        }
        return List.copyOf(roots);
    }

    private void addCommandRoot(Set<String> roots, String raw) {
        if (raw == null) return;
        String root = raw.trim().toLowerCase(Locale.ROOT);
        if (root.startsWith("/")) root = root.substring(1);
        root = root.split("\\s+", 2)[0];
        int namespace = root.lastIndexOf(':');
        if (namespace >= 0) root = root.substring(namespace + 1);
        if (root.matches("[a-z0-9_-]{1,48}")) roots.add(root);
    }

    private boolean isRankCommandEnabled(String rank, String command) {
        return plugin.getConfig().getBoolean("rank-command-settings." + rank + "." + command, true);
    }

    private void setRankCommandEnabled(String rank, String command, boolean enabled) {
        plugin.getConfig().set("rank-command-settings." + rank + "." + command, enabled);
        plugin.saveConfig();
    }

    private void openRankCommandMenu(Player player, String rank, int requestedPage) {
        List<String> commands = availableCommandRoots();
        int pages = Math.max(1, (commands.size() + PAGE_SIZE - 1) / PAGE_SIZE);
        int page = Math.max(0, Math.min(requestedPage, pages - 1));
        Inventory inv = Bukkit.createInventory(null, 54, RANK_PERMS_PREFIX + rank + " " + (page + 1));
        int start = page * PAGE_SIZE;
        int end = Math.min(commands.size(), start + PAGE_SIZE);
        for (int index = start; index < end; index++) {
            String command = commands.get(index);
            boolean enabled = isRankCommandEnabled(rank, command);
            inv.setItem(index - start, taggedItem(enabled ? Material.LIME_DYE : Material.REDSTONE,
                    "/" + command + (enabled ? " [ON]" : " [OFF]"), commandItemKey, command,
                    enabled ? "Allowed by this rank's command filter." : "Blocked for this rank.",
                    "Click to toggle."));
        }
        if (page > 0) inv.setItem(45, item(Material.ARROW, "Previous page"));
        inv.setItem(48, item(Material.BARRIER, "Close"));
        inv.setItem(49, item(Material.BOOK, "Back to ranks", "Choose another rank."));
        inv.setItem(50, item(Material.PAPER, "Page " + (page + 1) + "/" + pages,
                commands.size() + " command roots found."));
        if (page + 1 < pages) inv.setItem(53, item(Material.ARROW, "Next page"));
        player.openInventory(inv);
    }

    private List<OfflinePlayer> operators() {
        return Bukkit.getOperators().stream()
                .sorted(Comparator.comparing(p -> Optional.ofNullable(p.getName()).orElse("").toLowerCase(Locale.ROOT)))
                .toList();
    }

    private List<OfflinePlayer> availablePlayersToOp() {
        return Arrays.stream(Bukkit.getOfflinePlayers())
                .filter(p -> p.getName() != null && !p.isOp())
                .sorted(Comparator.comparing(p -> p.getName().toLowerCase(Locale.ROOT)))
                .toList();
    }

    private ItemStack offlinePlayerItem(OfflinePlayer target, boolean operator) {
        ItemStack stack = new ItemStack(Material.PLAYER_HEAD);
        SkullMeta meta = (SkullMeta) stack.getItemMeta();
        meta.setOwningPlayer(target);
        String name = Optional.ofNullable(target.getName()).orElse(target.getUniqueId().toString());
        meta.setDisplayName((operator ? ChatColor.GREEN : ChatColor.AQUA) + name
                + (operator ? ChatColor.GREEN + " [OP]" : ""));
        meta.setLore(List.of(ChatColor.GRAY + (operator ? "Click to remove operator access." : "Click to grant operator access.")));
        meta.getPersistentDataContainer().set(opsPlayerKey, PersistentDataType.STRING, target.getUniqueId().toString());
        stack.setItemMeta(meta);
        return stack;
    }

    private void openOpsList(Player player, int requestedPage) {
        List<OfflinePlayer> ops = operators();
        int pages = Math.max(1, (ops.size() + PAGE_SIZE - 1) / PAGE_SIZE);
        int page = Math.max(0, Math.min(requestedPage, pages - 1));
        Inventory inv = Bukkit.createInventory(null, 54, OPS_LIST_PREFIX + (page + 1));
        int start = page * PAGE_SIZE;
        int end = Math.min(ops.size(), start + PAGE_SIZE);
        for (int index = start; index < end; index++) {
            inv.setItem(index - start, offlinePlayerItem(ops.get(index), true));
        }
        if (ops.isEmpty()) inv.setItem(22, item(Material.BARRIER, "No operators found"));
        if (page > 0) inv.setItem(45, item(Material.ARROW, "Previous page"));
        inv.setItem(48, item(Material.BARRIER, "Close"));
        inv.setItem(49, item(Material.EMERALD, "Add operator", "Choose a known player to grant OP."));
        inv.setItem(50, item(Material.PAPER, "Page " + (page + 1) + "/" + pages,
                ops.size() + " current operators."));
        if (page + 1 < pages) inv.setItem(53, item(Material.ARROW, "Next page"));
        player.openInventory(inv);
    }

    private void openAddOpsMenu(Player player, int requestedPage) {
        List<OfflinePlayer> candidates = availablePlayersToOp();
        int pages = Math.max(1, (candidates.size() + PAGE_SIZE - 1) / PAGE_SIZE);
        int page = Math.max(0, Math.min(requestedPage, pages - 1));
        Inventory inv = Bukkit.createInventory(null, 54, OPS_ADD_PREFIX + (page + 1));
        int start = page * PAGE_SIZE;
        int end = Math.min(candidates.size(), start + PAGE_SIZE);
        for (int index = start; index < end; index++) {
            inv.setItem(index - start, offlinePlayerItem(candidates.get(index), false));
        }
        if (candidates.isEmpty()) inv.setItem(22, item(Material.BARRIER, "No non-operator players found"));
        if (page > 0) inv.setItem(45, item(Material.ARROW, "Previous page"));
        inv.setItem(48, item(Material.BARRIER, "Close"));
        inv.setItem(49, item(Material.ARROW, "Back to operator list"));
        inv.setItem(50, item(Material.PAPER, "Page " + (page + 1) + "/" + pages,
                candidates.size() + " known players available."));
        if (page + 1 < pages) inv.setItem(53, item(Material.ARROW, "Next page"));
        player.openInventory(inv);
    }

    private int menuPage(String title, String prefix) {
        try {
            return Math.max(0, Integer.parseInt(title.substring(prefix.length()).trim()) - 1);
        } catch (RuntimeException ignored) {
            return 0;
        }
    }

    private String rankFromTitle(String title) {
        String[] parts = title.split(" ");
        return parts.length >= 3 ? parts[1].toUpperCase(Locale.ROOT) : "MEMBER";
    }

    private void toggleOperator(Player viewer, UUID id, boolean add, int page) {
        OfflinePlayer target = Bukkit.getOfflinePlayer(id);
        target.setOp(add);
        Player online = Bukkit.getPlayer(id);
        String name = Optional.ofNullable(target.getName()).orElse(id.toString());
        if (online != null) {
            online.sendMessage(PREFIX + (add
                    ? ChatColor.GREEN + "You have been granted operator access."
                    : ChatColor.YELLOW + "Your operator access has been removed."));
        }
        viewer.sendMessage(PREFIX + (add ? ChatColor.GREEN + "Added " : ChatColor.YELLOW + "Removed ")
                + name + (add ? " to the operator list." : " from the operator list."));
        openOpsList(viewer, page);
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
        inv.setItem(36, item(Material.NAME_TAG, "Ranks Manager", "Create ranks, edit prefixes and assign players."));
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
        boolean rankChangeMenu = title.equals(RANK_CHANGE_MENU) || title.startsWith(RANK_CHANGE_PREFIX)
                || title.startsWith(RANK_CHANGE_PLAYERS) || title.startsWith(RANK_CHANGE_TARGET);
        if (rankChangeMenu) { handleRankChangeClick(event, player, title); return; }
        boolean rankMenu = title.equals(RANK_SELECT_MENU) || title.startsWith(RANK_PERMS_PREFIX);
        boolean opsMenu = title.startsWith(OPS_LIST_PREFIX) || title.startsWith(OPS_ADD_PREFIX);
        if (!rankMenu && !opsMenu
                && !Set.of(ADMIN_MENU, PLAYER_LIST, PLAYER_MENU, WORLDS_MENU, PILLARS_MENU).contains(title)) return;
        event.setCancelled(true);
        if ((rankMenu || opsMenu) && !isOwner(player)) {
            player.closeInventory();
            player.sendMessage(PREFIX + ChatColor.RED + "Only the Owner can manage rank permissions and operators.");
            return;
        }
        if (event.getRawSlot() < 0 || event.getRawSlot() >= event.getView().getTopInventory().getSize()) return;
        ItemStack clicked = event.getCurrentItem();
        if (clicked == null || clicked.getType().isAir()) return;

        if (title.equals(RANK_SELECT_MENU)) {
            if (event.getRawSlot() == 22) { player.closeInventory(); return; }
            ItemMeta meta = clicked.getItemMeta();
            if (meta != null) {
                String rank = meta.getPersistentDataContainer().get(rankItemKey, PersistentDataType.STRING);
                if (rank != null && NETWORK_RANKS.contains(rank)) openRankCommandMenu(player, rank, 0);
            }
        } else if (title.startsWith(RANK_PERMS_PREFIX)) {
            String rank = rankFromTitle(title);
            int page = menuPage(title, RANK_PERMS_PREFIX + rank + " ");
            if (event.getRawSlot() == 45) openRankCommandMenu(player, rank, page - 1);
            else if (event.getRawSlot() == 48) player.closeInventory();
            else if (event.getRawSlot() == 49) openRankSelectMenu(player);
            else if (event.getRawSlot() == 53) openRankCommandMenu(player, rank, page + 1);
            else {
                ItemMeta meta = clicked.getItemMeta();
                String commandRoot = meta == null ? null
                        : meta.getPersistentDataContainer().get(commandItemKey, PersistentDataType.STRING);
                if (commandRoot != null) {
                    boolean enabled = !isRankCommandEnabled(rank, commandRoot);
                    setRankCommandEnabled(rank, commandRoot, enabled);
                    player.sendMessage(PREFIX + (enabled ? ChatColor.GREEN + "Enabled " : ChatColor.YELLOW + "Disabled ")
                            + "/" + commandRoot + " for " + rank + ".");
                    openRankCommandMenu(player, rank, page);
                }
            }
        } else if (title.startsWith(OPS_LIST_PREFIX)) {
            int page = menuPage(title, OPS_LIST_PREFIX);
            if (event.getRawSlot() == 45) openOpsList(player, page - 1);
            else if (event.getRawSlot() == 48) player.closeInventory();
            else if (event.getRawSlot() == 49) openAddOpsMenu(player, 0);
            else if (event.getRawSlot() == 53) openOpsList(player, page + 1);
            else {
                ItemMeta meta = clicked.getItemMeta();
                String rawId = meta == null ? null
                        : meta.getPersistentDataContainer().get(opsPlayerKey, PersistentDataType.STRING);
                if (rawId != null) {
                    try { toggleOperator(player, UUID.fromString(rawId), false, page); }
                    catch (IllegalArgumentException ignored) { player.sendMessage(PREFIX + ChatColor.RED + "Invalid operator entry."); }
                }
            }
        } else if (title.startsWith(OPS_ADD_PREFIX)) {
            int page = menuPage(title, OPS_ADD_PREFIX);
            if (event.getRawSlot() == 45) openAddOpsMenu(player, page - 1);
            else if (event.getRawSlot() == 48) player.closeInventory();
            else if (event.getRawSlot() == 49) openOpsList(player, 0);
            else if (event.getRawSlot() == 53) openAddOpsMenu(player, page + 1);
            else {
                ItemMeta meta = clicked.getItemMeta();
                String rawId = meta == null ? null
                        : meta.getPersistentDataContainer().get(opsPlayerKey, PersistentDataType.STRING);
                if (rawId != null) {
                    try { toggleOperator(player, UUID.fromString(rawId), true, 0); }
                    catch (IllegalArgumentException ignored) { player.sendMessage(PREFIX + ChatColor.RED + "Invalid player entry."); }
                }
            }
        } else if (title.equals(ADMIN_MENU)) {
            switch (event.getRawSlot()) {
                case 10 -> openPlayerList(player);
                case 12 -> openWorldMenu(player);
                case 14 -> player.performCommand("arena edit");
                case 16 -> openPillarsMenu(player);
                case 28 -> createDisplay(player, "leaderboard");
                case 30 -> createDisplay(player, "elo");
                case 32 -> createDisplay(player, "rank");
                case 34 -> player.sendMessage(PREFIX + "Lobby flight is available to Owner/Admin while inside the lobby.");
                case 36 -> openRankManager(player);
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
    public void onMenuDrag(InventoryDragEvent event) {
        String title = event.getView().getTitle();
        if (title.equals(RANK_CHANGE_MENU) || title.startsWith(RANK_CHANGE_PREFIX)
                || title.startsWith(RANK_CHANGE_PLAYERS) || title.startsWith(RANK_CHANGE_TARGET)
                || title.equals(RANK_SELECT_MENU) || title.startsWith(RANK_PERMS_PREFIX)
                || title.startsWith(OPS_LIST_PREFIX) || title.startsWith(OPS_ADD_PREFIX)) {
            event.setCancelled(true);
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
        } else if (lobbyFlyGranted.remove(player.getUniqueId())) {
            player.setFlying(false);
            player.setAllowFlight(false);
        }
    }

    private void saveArenaEdit(UUID id) {
        BukkitTask task = arenaSaveTasks.remove(id);
        if (task != null) task.cancel();
        World world = arenaEditWorlds.remove(id);
        if (world != null) {
            try {
                world.save();
                plugin.getLogger().info("Flushed arena edits for world " + world.getName() + " (editor " + id + ").");
            } catch (RuntimeException ex) {
                plugin.getLogger().severe("Could not save arena edits for " + world.getName() + ": " + ex.getMessage());
            }
        }
    }

    @EventHandler
    public void onArenaEditorQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        if (arenaEditors.remove(id)) saveArenaEdit(id);
        arenaPreviousModes.remove(id);
        arenaPreviousFlight.remove(id);
    }

    public void shutdown() {
        for (UUID id : new ArrayList<>(arenaEditWorlds.keySet())) saveArenaEdit(id);
    }

    private void ensureDefaultRankDefinitions() {
        String[][] defaults = {
            {"OWNER", "&6&l[OWNER] ", "&6&lOWNER"},
            {"ADMIN", "&c&l[ADMIN] ", "&c&lADMIN"},
            {"MVP", "&d&l[MVP] ", "&dMVP"},
            {"VIP", "&b&l[VIP] ", "&bVIP"},
            {"FRIENDS", "&a[FRIENDS] ", "&aFRIENDS"},
            {"MEMBER", "&7[MEMBER] ", "&7MEMBER"}
        };
        boolean changed = false;
        for (String[] row : defaults) {
            String path = "rank-settings." + row[0];
            if (!plugin.getConfig().contains(path + ".prefix")) {
                plugin.getConfig().set(path + ".prefix", formatRankText(row[1]));
                changed = true;
            }
            if (!plugin.getConfig().contains(path + ".display")) {
                plugin.getConfig().set(path + ".display", formatRankText(row[2]));
                changed = true;
            }
        }
        if (changed) plugin.saveConfig();
    }

    private String formatRankText(String input) {
        java.util.regex.Matcher matcher = java.util.regex.Pattern.compile("(?i)(?:&#|#)([0-9a-f]{6})").matcher(input);
        StringBuffer out = new StringBuffer();
        while (matcher.find()) {
            String hex = matcher.group(1);
            StringBuilder legacy = new StringBuilder("§x");
            for (char c : hex.toCharArray()) legacy.append('§').append(c);
            matcher.appendReplacement(out, java.util.regex.Matcher.quoteReplacement(legacy.toString()));
        }
        matcher.appendTail(out);
        return ChatColor.translateAlternateColorCodes('&', out.toString());
    }

    private List<String> configuredRanks() {
        var section = plugin.getConfig().getConfigurationSection("rank-settings");
        List<String> ranks = new ArrayList<>();
        if (section != null) ranks.addAll(section.getKeys(false));
        if (ranks.isEmpty()) ranks.addAll(NETWORK_RANKS);
        ranks.sort(String.CASE_INSENSITIVE_ORDER);
        return ranks;
    }

    private String rankPrefix(String rank) {
        String custom = plugin.getConfig().getString("rank-settings." + rank + ".prefix");
        if (custom != null) return custom;
        return ChatColor.GRAY + "[" + rank + "] ";
    }

    private String rankDisplay(String rank) {
        return plugin.getConfig().getString("rank-settings." + rank + ".display", rank);
    }

    private void openRankManager(Player player) {
        Inventory inv = Bukkit.createInventory(null, 54, RANK_CHANGE_MENU);
        int slot = 0;
        for (String rank : configuredRanks()) {
            if (slot >= 45) break;
            ItemStack stack = new ItemStack(Material.NAME_TAG);
            ItemMeta meta = stack.getItemMeta();
            meta.setDisplayName(rankPrefix(rank) + rankDisplay(rank));
            meta.setLore(List.of(ChatColor.GRAY + "ID: " + rank, ChatColor.YELLOW + "Click to edit this rank"));
            meta.getPersistentDataContainer().set(rankChangeRankKey, PersistentDataType.STRING, rank);
            stack.setItemMeta(meta);
            inv.setItem(slot++, stack);
        }
        inv.setItem(49, item(Material.EMERALD, "Create new rank", "Create a custom rank ID."));
        inv.setItem(53, item(Material.BARRIER, "Close"));
        player.openInventory(inv);
    }

    private void openRankEditor(Player player, String rank) {
        Inventory inv = Bukkit.createInventory(null, 27, RANK_CHANGE_PREFIX + rank);
        inv.setItem(4, item(Material.NAME_TAG, rankPrefix(rank) + rankDisplay(rank),
                "Rank ID: " + rank, "Preview of the current prefix and display."));
        inv.setItem(10, item(Material.PAPER, "Change prefix / colour",
                "Type a prefix in chat.", "Supports & formatting, § codes and RGB: &#RRGGBB"));
        inv.setItem(12, item(Material.WRITABLE_BOOK, "Change display name", "Type the display name in chat."));
        inv.setItem(14, item(Material.PLAYER_HEAD, "Assign this rank to a player", "Choose an online player."));
        inv.setItem(16, item(Material.PAINTING, "Change rank colour", "Type a colour in chat.", "RGB: &#RRGGBB or #RRGGBB", "Legacy: &a, &c, &l, &n, &o, &m, &r"));
        inv.setItem(22, item(Material.TNT, "Delete rank", "Owner only. Built-in ranks are protected."));
        inv.setItem(26, item(Material.ARROW, "Back"));
        player.openInventory(inv);
    }

    private void openRankPlayers(Player player, String rank) {
        Inventory inv = Bukkit.createInventory(null, 54, RANK_CHANGE_PLAYERS + rank);
        int slot = 0;
        for (Player target : Bukkit.getOnlinePlayers()) {
            if (slot >= 45) break;
            ItemStack head = new ItemStack(Material.PLAYER_HEAD);
            SkullMeta meta = (SkullMeta) head.getItemMeta();
            meta.setOwningPlayer(target);
            meta.setDisplayName(ChatColor.AQUA + target.getName());
            meta.setLore(List.of(ChatColor.GRAY + "Current rank: "
                    + plugin.getConfig().getString("ranks." + target.getUniqueId(), "MEMBER"),
                    ChatColor.YELLOW + "Click to choose a rank."));
            meta.getPersistentDataContainer().set(rankChangePlayerKey, PersistentDataType.STRING,
                    target.getUniqueId().toString());
            head.setItemMeta(meta);
            inv.setItem(slot++, head);
        }
        inv.setItem(49, item(Material.ARROW, "Back"));
        inv.setItem(53, item(Material.BARRIER, "Close"));
        player.openInventory(inv);
    }

    private void openRankTarget(Player viewer, UUID targetId) {
        Player target = Bukkit.getPlayer(targetId);
        if (target == null) { viewer.sendMessage(PREFIX + ChatColor.RED + "That player is no longer online."); return; }
        Inventory inv = Bukkit.createInventory(null, 54, RANK_CHANGE_TARGET + targetId);
        inv.setItem(4, playerHead(target));
        int slot = 9;
        for (String rank : configuredRanks()) {
            if (slot >= 45) break;
            ItemStack stack = new ItemStack(Material.NAME_TAG);
            ItemMeta meta = stack.getItemMeta();
            meta.setDisplayName(rankPrefix(rank) + rankDisplay(rank));
            meta.setLore(List.of(ChatColor.GRAY + "Assign " + target.getName() + " this rank."));
            meta.getPersistentDataContainer().set(rankChangeRankKey, PersistentDataType.STRING, rank);
            stack.setItemMeta(meta);
            inv.setItem(slot++, stack);
        }
        inv.setItem(49, item(Material.BARRIER, "Remove custom rank", "Set player back to MEMBER."));
        inv.setItem(53, item(Material.ARROW, "Back"));
        viewer.openInventory(inv);
    }

    private void handleRankChangeClick(InventoryClickEvent event, Player player, String title) {
        event.setCancelled(true);
        if (!requireAdmin(player)) { player.closeInventory(); return; }
        int slot = event.getRawSlot();
        if (slot < 0 || slot >= event.getView().getTopInventory().getSize()) return;
        ItemStack clicked = event.getCurrentItem();
        if (clicked == null || clicked.getType().isAir()) return;
        if (title.equals(RANK_CHANGE_MENU)) {
            if (slot == 49) { beginRankPrompt(player, "CREATE", ""); return; }
            if (slot == 53) { player.closeInventory(); return; }
            ItemMeta meta = clicked.getItemMeta();
            String rank = meta == null ? null : meta.getPersistentDataContainer()
                    .get(rankChangeRankKey, PersistentDataType.STRING);
            if (rank != null) openRankEditor(player, rank);
        } else if (title.startsWith(RANK_CHANGE_PREFIX)) {
            String rank = title.substring(RANK_CHANGE_PREFIX.length());
            if (slot == 10) beginRankPrompt(player, "PREFIX", rank);
            else if (slot == 12) beginRankPrompt(player, "DISPLAY", rank);
            else if (slot == 14) openRankPlayers(player, rank);
            else if (slot == 16) beginRankPrompt(player, "COLOR", rank);
            else if (slot == 22) {
                if (!isOwner(player)) { player.sendMessage(PREFIX + ChatColor.RED + "Only the Owner can delete ranks."); return; }
                if (Set.of("OWNER", "ADMIN", "MEMBER").contains(rank.toUpperCase(Locale.ROOT))) {
                    player.sendMessage(PREFIX + ChatColor.RED + "Built-in core ranks cannot be deleted."); return;
                }
                plugin.getConfig().set("rank-settings." + rank, null);
                var assignments = plugin.getConfig().getConfigurationSection("ranks");
                if (assignments != null) for (String id : assignments.getKeys(false)) {
                    if (rank.equalsIgnoreCase(plugin.getConfig().getString("ranks." + id))) {
                        plugin.getConfig().set("ranks." + id, "MEMBER");
                    }
                }
                plugin.saveConfig();
                player.sendMessage(PREFIX + ChatColor.GREEN + "Deleted rank " + rank + "; assigned players were moved to MEMBER.");
                openRankManager(player);
            } else if (slot == 26) openRankManager(player);
        } else if (title.startsWith(RANK_CHANGE_PLAYERS)) {
            String rank = title.substring(RANK_CHANGE_PLAYERS.length());
            if (slot == 49) { openRankEditor(player, rank); return; }
            if (slot == 53) { player.closeInventory(); return; }
            ItemMeta meta = clicked.getItemMeta();
            String raw = meta == null ? null : meta.getPersistentDataContainer()
                    .get(rankChangePlayerKey, PersistentDataType.STRING);
            if (raw != null) try { openRankTarget(player, UUID.fromString(raw)); }
            catch (IllegalArgumentException ignored) { player.sendMessage(PREFIX + ChatColor.RED + "Invalid player entry."); }
        } else if (title.startsWith(RANK_CHANGE_TARGET)) {
            UUID targetId;
            try { targetId = UUID.fromString(title.substring(RANK_CHANGE_TARGET.length())); }
            catch (IllegalArgumentException ex) { player.closeInventory(); return; }
            Player target = Bukkit.getPlayer(targetId);
            if (target == null) { player.closeInventory(); player.sendMessage(PREFIX + ChatColor.RED + "Player went offline."); return; }
            if (slot == 53) { openRankManager(player); return; }
            if (slot == 49) {
                plugin.getConfig().set("ranks." + targetId, "MEMBER");
                plugin.saveConfig();
                ((NebulaCore) plugin).refreshRankDisplay(target);
                player.sendMessage(PREFIX + ChatColor.GREEN + "Removed custom rank from " + target.getName() + ".");
                openRankManager(player);
                return;
            }
            ItemMeta meta = clicked.getItemMeta();
            String rank = meta == null ? null : meta.getPersistentDataContainer()
                    .get(rankChangeRankKey, PersistentDataType.STRING);
            if (rank != null && configuredRanks().contains(rank)) {
                plugin.getConfig().set("ranks." + targetId, rank);
                plugin.saveConfig();
                ((NebulaCore) plugin).refreshRankDisplay(target);
                target.sendMessage(PREFIX + ChatColor.GREEN + "Your network rank is now " + rankDisplay(rank) + ChatColor.GRAY + ".");
                player.sendMessage(PREFIX + ChatColor.GREEN + "Set " + target.getName() + "'s rank to " + rank + ".");
                openRankManager(player);
            }
        }
    }

    private void beginRankPrompt(Player player, String type, String rank) {
        rankPrompts.put(player.getUniqueId(), type + "|" + rank);
        player.closeInventory();
        player.sendMessage(PREFIX + ChatColor.YELLOW + switch (type) {
            case "CREATE" -> "Type a new rank ID (letters, numbers, underscore; 2-16 chars).";
            case "PREFIX" -> "Type the prefix. Example: &#FF00FF&l[VIP] &r";
            case "DISPLAY" -> "Type the display name for this rank.";
            case "COLOR" -> "Type the rank colour, e.g. &#A855F7 or &d. Formatting codes are supported too.";
            default -> "Type the new rank ID.";
        } + ChatColor.GRAY + " Type cancel to stop.");
    }

    @EventHandler
    public void onRankPromptChat(AsyncPlayerChatEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        String prompt = rankPrompts.remove(id);
        if (prompt == null) return;
        event.setCancelled(true);
        String message = event.getMessage();
        Bukkit.getScheduler().runTask(plugin, () -> {
            Player player = Bukkit.getPlayer(id);
            if (player == null || !player.isOnline()) return;
            if (message.trim().equalsIgnoreCase("cancel")) { player.sendMessage(PREFIX + "Cancelled."); openRankManager(player); return; }
            String[] parts = prompt.split("\\|", 2);
            String type = parts[0], rank = parts.length > 1 ? parts[1] : "";
            if (type.equals("CREATE")) {
                String key = message.trim().toUpperCase(Locale.ROOT);
                if (!key.matches("[A-Z0-9_]{2,16}") || plugin.getConfig().contains("rank-settings." + key)) {
                    player.sendMessage(PREFIX + ChatColor.RED + "Invalid or existing rank ID."); openRankManager(player); return;
                }
                plugin.getConfig().set("rank-settings." + key + ".display", key);
                plugin.getConfig().set("rank-settings." + key + ".prefix", ChatColor.GRAY + "[" + key + "] ");
                plugin.saveConfig();
                player.sendMessage(PREFIX + ChatColor.GREEN + "Created rank " + key + ".");
                openRankEditor(player, key);
            } else if (type.equals("PREFIX") || type.equals("DISPLAY") || type.equals("COLOR")) {
                if (message.length() > 64 || message.isBlank()) { player.sendMessage(PREFIX + ChatColor.RED + "Text must be 1-64 characters."); openRankEditor(player, rank); return; }
                String setting = switch (type) {
                    case "PREFIX" -> "prefix";
                    case "DISPLAY" -> "display";
                    default -> "color";
                };
                plugin.getConfig().set("rank-settings." + rank + "." + setting, formatRankText(message));
                plugin.saveConfig();
                for (Player online : Bukkit.getOnlinePlayers()) ((NebulaCore) plugin).refreshRankDisplay(online);
                player.sendMessage(PREFIX + ChatColor.GREEN + "Updated " + rank + " " + setting + ".");
                openRankEditor(player, rank);
            }
        });
    }


}