package net.nebula.core;

import me.libraryaddict.disguise.DisguiseAPI;
import me.libraryaddict.disguise.disguisetypes.DisguiseType;
import me.libraryaddict.disguise.disguisetypes.MobDisguise;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Difficulty;
import org.bukkit.GameMode;
import org.bukkit.GameRule;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.WorldBorder;
import org.bukkit.WorldCreator;
import org.bukkit.WorldType;
import org.bukkit.Registry;
import org.bukkit.generator.structure.Structure;
import org.bukkit.util.StructureSearchResult;
import org.bukkit.attribute.Attribute;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Directional;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Fireball;
import org.bukkit.entity.SmallFireball;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Villager;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.potion.PotionType;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.io.File;
import java.io.IOException;
import java.util.stream.Collectors;

/**
 * Combat hide-and-seek mode. Hiders are visually disguised as real mobs and
 * fight the hunter with normal Minecraft damage plus mob-specific abilities.
 */
public final class MobHuntGame implements Listener {
    private static final String WORLD_NAME = "mob_hunt";
    private static final String PRACTICE_WORLD_NAME = "mob_hunt_practice";
    private static final String MENU_TITLE = ChatColor.DARK_PURPLE + "Mob Hunt";
    private static final String PICK_TITLE = ChatColor.DARK_PURPLE + "Choose 2 Hunt Tools";
    private static final String PREFIX = ChatColor.DARK_PURPLE + "" + ChatColor.BOLD
            + "NEBULA " + ChatColor.LIGHT_PURPLE + "» " + ChatColor.GRAY;
    private static final int MIN_PLAYERS = 2;
    private static final int MAX_PLAYERS = 8;
    private static final int ROUNDS = 3;
    private static final int ROUND_SECONDS = 300;
    private static final int HUNTER_LIVES = 3;
    private static final int MOB_PICK_SECONDS = 30;
    private static final int CAMP_LOW_LIMIT = 5;
    private static final int CAMP_HIGH_LIMIT = 20;
    private static final String MOB_PICK_TITLE = ChatColor.DARK_GREEN + "Choose Your Mob";
    private static final String MOB_SEARCH_TITLE = ChatColor.DARK_AQUA + "Mob Search";
    private static final String ABILITY_TITLE = ChatColor.DARK_PURPLE + "Mob Ability Cooldowns";
    private static final String SETTINGS_TITLE = ChatColor.DARK_AQUA + "Mob Hunt Settings";
    private static final String ROLE_TAG_TITLE = ChatColor.DARK_PURPLE + "Mob Hunt Role Tags";
    private static final String STATS_TITLE = ChatColor.DARK_GREEN + "Mob Hunt Statistics";
    private static final int HUNTER_HIDE_SECONDS = 30;
    private static final List<String> MOB_TYPES = List.of(
            // One entry per base mob. Variant forms (Husk, Drowned, Parched, etc.)
            // are consolidated; fish are intentionally excluded.
            "PIG", "COW", "SHEEP", "CHICKEN", "WOLF", "CAT", "FOX", "RABBIT", "VILLAGER",
            "IRON_GOLEM", "SNOW_GOLEM", "HORSE", "DONKEY", "MULE", "LLAMA", "POLAR_BEAR",
            "OCELOT", "MOOSHROOM", "SPIDER", "ENDERMAN", "CREEPER", "ZOMBIE", "SKELETON",
            "SLIME", "MAGMA_CUBE", "GHAST", "WARDEN", "GOAT", "PANDA", "BEE", "FROG", "TURTLE",
            "AXOLOTL", "CAMEL", "SNIFFER", "ALLAY", "ARMADILLO", "BLAZE", "PHANTOM",
            "PILLAGER", "VINDICATOR", "EVOKER", "PIGLIN", "HOGLIN", "STRIDER",
            "DOLPHIN", "SHULKER", "BREEZE", "WITCH", "RAVAGER", "VEX", "BAT",
            "SILVERFISH", "ENDERMITE", "SQUID", "GLOW_SQUID", "GUARDIAN",
            "HAPPY_GHAST", "NAUTILUS", "WANDERING_TRADER", "WITHER", "ENDER_DRAGON",
            "TADPOLE", "ILLUSIONER", "COPPER_GOLEM", "CREAKING"
    );
    private static final List<Material> DEFAULT_HUNTER_TOOLS = List.of(
            Material.GOLDEN_APPLE, Material.ENCHANTED_GOLDEN_APPLE, Material.POTION,
            Material.SPLASH_POTION, Material.SHIELD, Material.TOTEM_OF_UNDYING,
            Material.SPYGLASS, Material.MAP, Material.RECOVERY_COMPASS, Material.CLOCK,
            Material.GOAT_HORN, Material.LEAD, Material.SADDLE, Material.OAK_BOAT,
            Material.LADDER, Material.SCAFFOLDING, Material.TORCH, Material.LANTERN,
            Material.WATER_BUCKET, Material.MILK_BUCKET, Material.HAY_BLOCK,
            Material.OAK_TRAPDOOR, Material.OAK_DOOR, Material.BELL, Material.COBWEB,
            Material.POWDER_SNOW_BUCKET, Material.COMPASS, Material.FEATHER, Material.HONEYCOMB
    );

    private final JavaPlugin plugin;
    private Location lobby;
    private final NamespacedKey npcKey;
    private final Random random = new Random();
    private final LinkedHashSet<UUID> queue = new LinkedHashSet<>();
    private World world;
    private World practiceWorld;
    private final List<Arena> arenas = new ArrayList<>();
    private final Map<UUID, Match> practiceSessions = new HashMap<>();
    private final Map<UUID, PlayerSnapshot> practiceSnapshots = new HashMap<>();
    private BukkitTask queueTask;
    private int queueSeconds;
    private boolean queueAccelerated;
    private Match match;
    private boolean ready;
    private int arenaBaseY;
    private int arenaCenterX;
    private int arenaCenterZ;
    private final Set<UUID> searchingMob = new LinkedHashSet<>();
    private final Map<UUID, String> mobPickerFilters = new HashMap<>();
    private final Map<UUID, Integer> mobPickerPages = new HashMap<>();
    private final Map<UUID, String> pendingRoleTagEdits = new java.util.concurrent.ConcurrentHashMap<>();
    private final Map<UUID, String> pendingFlyHeightEdits = new java.util.concurrent.ConcurrentHashMap<>();
    private final File statsFile;
    private final org.bukkit.configuration.file.YamlConfiguration stats;
    private final Map<UUID, Integer> spectatorTargets = new HashMap<>();

    public MobHuntGame(JavaPlugin plugin, Location lobby) {
        this.plugin = plugin;
        this.lobby = lobby.clone();
        this.npcKey = new NamespacedKey(plugin, "nebula_mobhunt_npc");
        this.statsFile = new File(plugin.getDataFolder(), "mobhunt-stats.yml");
        this.stats = org.bukkit.configuration.file.YamlConfiguration.loadConfiguration(statsFile);
    }

    public void enable() {
        plugin.getConfig().set("mobhunt.active-role", null);
        plugin.saveConfig();
        Bukkit.getPluginManager().registerEvents(this, plugin);
        if (!Bukkit.getPluginManager().isPluginEnabled("LibsDisguises")) {
            plugin.getLogger().warning("Mob Hunt is unavailable: LibsDisguises did not load.");
            return;
        }
        world = Bukkit.getWorld(WORLD_NAME);
        if (world == null) {
            WorldCreator creator = new WorldCreator(WORLD_NAME);
            creator.type(WorldType.NORMAL);
            creator.seed(8675309123456789L);
            creator.generateStructures(true);
            world = Bukkit.createWorld(creator);
        }
        if (world == null) {
            plugin.getLogger().severe("Mob Hunt world could not be created.");
            return;
        }
        buildVillage();
        createPracticeWorld();
        spawnLobbyNpc();
        Bukkit.getScheduler().runTaskTimer(plugin, this::tickMobTraits, 20L, 20L);
        ready = true;
        plugin.getLogger().info("Mob Hunt is ready. Village arena: " + WORLD_NAME);
    }

    /** Update the lobby anchor and recreate this mode's NPC at the new saved spawn. */
    public void updateLobby(Location newLobby) {
        if (newLobby == null || newLobby.getWorld() == null) return;
        this.lobby = newLobby.clone();
        if (ready) spawnLobbyNpc();
    }

    public void openMenu(Player player) {
        if (!ready) {
            player.sendMessage(PREFIX + ChatColor.RED + "Mob Hunt is currently unavailable. Please tell an admin.");
            return;
        }
        Inventory inv = Bukkit.createInventory(null, 27, MENU_TITLE);
        inv.setItem(11, named(Material.COMPASS, ChatColor.GREEN + "Join Mob Hunt",
                "Queue with at least 2 players", "20-second start countdown", "3+ players: 10-second countdown", "Round 2-3 mob choice: 10 seconds"));
        inv.setItem(13, named(Material.PLAYER_HEAD, ChatColor.AQUA + "Match Information",
                "3 rounds • Random hunter each round", "5-minute combat survival", "3 hunter lives • Choose mobs in rounds 2-3"));
        inv.setItem(15, named(Material.BARRIER, ChatColor.RED + "Leave Queue",
                "Click to leave the waiting queue"));
        player.openInventory(inv);
    }

    public void handleDisableCommand(Player player, String[] args) {
        if (!player.isOp() && !player.hasPermission("nebulacore.admin")) {
            player.sendMessage(PREFIX + ChatColor.RED + "Only admins can manage the Mob Hunt mob list.");
            return;
        }
        if (args.length == 0 || args[0].equalsIgnoreCase("list")) {
            List<String> disabled = plugin.getConfig().getStringList("mobhunt.disabled-mobs");
            player.sendMessage(PREFIX + ChatColor.AQUA + "Disabled Mob Hunt mobs: "
                    + (disabled.isEmpty() ? "none" : String.join(", ", disabled)));
            player.sendMessage(PREFIX + ChatColor.GRAY + "Use /mobdisable <mob> to toggle a mob on/off.");
            return;
        }
        String mob = String.join("_", args).toUpperCase(java.util.Locale.ROOT).replace('-', '_');
        if (!allMobTypes().contains(mob)) {
            player.sendMessage(PREFIX + ChatColor.RED + "Unknown mob. Use /mobdisable list to see the available list in the mob picker.");
            return;
        }
        List<String> disabled = new ArrayList<>(plugin.getConfig().getStringList("mobhunt.disabled-mobs"));
        if (disabled.removeIf(value -> value.equalsIgnoreCase(mob))) {
            plugin.getConfig().set("mobhunt.disabled-mobs", disabled);
            plugin.saveConfig();
            player.sendMessage(PREFIX + ChatColor.GREEN + pretty(mob) + " is enabled in Mob Hunt.");
        } else {
            long enabledCount = allMobTypes().stream().filter(candidate -> disabled.stream()
                    .noneMatch(value -> value.equalsIgnoreCase(candidate))).count();
            if (enabledCount <= 1) {
                player.sendMessage(PREFIX + ChatColor.RED + "At least one Mob Hunt mob must remain enabled.");
                return;
            }
            disabled.add(mob);
            plugin.getConfig().set("mobhunt.disabled-mobs", disabled);
            plugin.saveConfig();
            player.sendMessage(PREFIX + ChatColor.YELLOW + pretty(mob) + " is disabled in Mob Hunt.");
        }
    }

    private List<String> allMobTypes() {
        LinkedHashSet<String> all = new LinkedHashSet<>();
        for (String candidate : MOB_TYPES) { try { EntityType.valueOf(candidate); DisguiseType.valueOf(candidate); all.add(candidate); } catch (IllegalArgumentException ignored) { } }
        for (String extra : plugin.getConfig().getStringList("mobhunt.extra-mobs")) {
            try {
                String mob = EntityType.valueOf(extra.toUpperCase(java.util.Locale.ROOT)).name();
                DisguiseType.valueOf(mob);
                all.add(mob);
            } catch (IllegalArgumentException ignored) { }
        }
        return new ArrayList<>(all);
    }

    public void handleAdminCommand(CommandSender sender, String[] args) {
        if (!(sender.hasPermission("nebulacore.admin") || (sender instanceof Player p && p.isOp()))) {
            sender.sendMessage(PREFIX + ChatColor.RED + "Admin permission required.");
            return;
        }
        if (args.length == 0 || args[0].equalsIgnoreCase("help")) {
            sender.sendMessage(PREFIX + ChatColor.LIGHT_PURPLE + "Mob Hunt Admin Controls");
            sender.sendMessage(ChatColor.GRAY + "/adminmobhunt set <hide-time|round-time|pick-time|hunter-lives|flyhigh> <number>");
            sender.sendMessage(ChatColor.GRAY + "/adminmobhunt ability <all|mob> <on|off>");
            sender.sendMessage(ChatColor.GRAY + "/adminmobhunt mob <add|remove|enable|disable> <mob>");
            sender.sendMessage(ChatColor.GRAY + "/adminmobhunt item <add|remove|enable|disable> <material>");
            sender.sendMessage(ChatColor.GRAY + "/adminmobhunt status");
            sender.sendMessage(ChatColor.GRAY + "/mobhunt flyhigh set <blocks>");
            return;
        }
        String group = args[0].toLowerCase(java.util.Locale.ROOT);
        if (group.equals("status")) {
            sender.sendMessage(PREFIX + ChatColor.AQUA + "Hide: " + mobHideSeconds() + "s | Round: " + mobRoundSeconds()
                    + "s | Pick: " + mobPickSeconds() + "s | Hunter lives: " + hunterLives()
                    + " | Fly height: " + flyHighLimit() + " blocks");
            sender.sendMessage(ChatColor.GRAY + "Abilities: " + (plugin.getConfig().getBoolean("mobhunt.abilities-enabled", true) ? "ON" : "OFF")
                    + " | Hunter tools: " + hunterTools().size() + " | Available mobs: " + availableMobTypes().size());
            return;
        }
        if (group.equals("set") || group.equals("flyhigh")) {
            String setting = group.equals("set") ? (args.length > 1 ? args[1].toLowerCase(java.util.Locale.ROOT) : "") : "flyhigh";
            if (args.length < 3) {
                sender.sendMessage(PREFIX + ChatColor.RED + "Usage: /adminmobhunt set <hide-time|round-time|pick-time|hunter-lives|flyhigh> <number>");
                return;
            }
            Integer value = parseInteger(args[2]);
            if (value == null) { sender.sendMessage(PREFIX + ChatColor.RED + "Enter a whole number."); return; }
            String path;
            int min, max;
            switch (setting) {
                case "hide-time", "hide", "hunter-hide" -> { path = "mobhunt.hide-seconds"; min = 5; max = 120; }
                case "round-time", "round" -> { path = "mobhunt.round-seconds"; min = 60; max = 900; }
                case "pick-time", "pick" -> { path = "mobhunt.pick-seconds"; min = 5; max = 60; }
                case "hunter-lives", "lives" -> { path = "mobhunt.hunter-lives"; min = 1; max = 10; }
                case "flyhigh", "fly-high" -> { path = "mobhunt.fly-high-limit"; min = 5; max = 100; }
                default -> { sender.sendMessage(PREFIX + ChatColor.RED + "Unknown setting."); return; }
            }
            if (value < min || value > max) {
                sender.sendMessage(PREFIX + ChatColor.RED + "Choose a value from " + min + " to " + max + ".");
                return;
            }
            plugin.getConfig().set(path, value);
            plugin.saveConfig();
            sender.sendMessage(PREFIX + ChatColor.GREEN + setting + " set to " + value + ".");
            return;
        }
        if (group.equals("ability") || group.equals("abilities")) {
            if (args.length != 3) { sender.sendMessage(PREFIX + "Usage: /adminmobhunt ability <all|mob> <on|off>"); return; }
            Boolean enabled = parseToggle(args[2]);
            if (enabled == null) { sender.sendMessage(PREFIX + ChatColor.RED + "Use on or off."); return; }
            String target = args[1].toUpperCase(java.util.Locale.ROOT);
            if (target.equals("ALL")) {
                plugin.getConfig().set("mobhunt.abilities-enabled", enabled);
            } else if (allMobTypes().contains(target)) {
                List<String> disabled = new ArrayList<>(plugin.getConfig().getStringList("mobhunt.disabled-abilities"));
                if (enabled) disabled.removeIf(v -> v.equalsIgnoreCase(target));
                else if (disabled.stream().noneMatch(v -> v.equalsIgnoreCase(target))) disabled.add(target);
                plugin.getConfig().set("mobhunt.disabled-abilities", disabled);
            } else { sender.sendMessage(PREFIX + ChatColor.RED + "Unknown mob: " + target); return; }
            plugin.saveConfig();
            sender.sendMessage(PREFIX + ChatColor.GREEN + "Abilities for " + target + " are " + (enabled ? "enabled." : "disabled."));
            return;
        }
        if (group.equals("mob") && args.length == 3) {
            String action = args[1].toLowerCase(java.util.Locale.ROOT);
            String mobName = args[2].toUpperCase(java.util.Locale.ROOT).replace('-', '_');
            List<String> extra = new ArrayList<>(plugin.getConfig().getStringList("mobhunt.extra-mobs"));
            List<String> disabled = new ArrayList<>(plugin.getConfig().getStringList("mobhunt.disabled-mobs"));
            if (action.equals("add")) {
                try {
                    String name = EntityType.valueOf(mobName).name();
                    DisguiseType.valueOf(name);
                    if (!extra.contains(name) && !MOB_TYPES.contains(name)) extra.add(name);
                    disabled.removeIf(v -> v.equalsIgnoreCase(name));
                    plugin.getConfig().set("mobhunt.extra-mobs", extra);
                    plugin.getConfig().set("mobhunt.disabled-mobs", disabled);
                    plugin.saveConfig();
                    sender.sendMessage(PREFIX + ChatColor.GREEN + name + " added/enabled.");
                } catch (IllegalArgumentException ex) {
                    sender.sendMessage(PREFIX + ChatColor.RED + "That mob is not supported by this server's disguise library.");
                }
                return;
            }
            if (!allMobTypes().contains(mobName)) { sender.sendMessage(PREFIX + ChatColor.RED + "Unknown mob."); return; }
            if (action.equals("enable")) disabled.removeIf(v -> v.equalsIgnoreCase(mobName));
            else if (action.equals("disable") || action.equals("remove")) {
                if (disabled.stream().noneMatch(v -> v.equalsIgnoreCase(mobName))) disabled.add(mobName);
                if (action.equals("remove")) extra.removeIf(v -> v.equalsIgnoreCase(mobName));
            } else { sender.sendMessage(PREFIX + "Use add/remove/enable/disable."); return; }
            plugin.getConfig().set("mobhunt.extra-mobs", extra);
            plugin.getConfig().set("mobhunt.disabled-mobs", disabled);
            plugin.saveConfig();
            sender.sendMessage(PREFIX + ChatColor.GREEN + mobName + " " + (action.equals("enable") ? "enabled." : "disabled/removed."));
            return;
        }
        if (group.equals("item") && args.length == 3) {
            String action = args[1].toLowerCase(java.util.Locale.ROOT);
            Material material;
            try { material = Material.valueOf(args[2].toUpperCase(java.util.Locale.ROOT)); }
            catch (IllegalArgumentException ex) { sender.sendMessage(PREFIX + ChatColor.RED + "Unknown material."); return; }
            if (!material.isItem() || material.isAir() || !isHunterUtilityItem(material)) {
                sender.sendMessage(PREFIX + ChatColor.RED + "Only supported utility, tracking, defensive and recovery items can be added.");
                return;
            }
            List<String> configured = new ArrayList<>(plugin.getConfig().getStringList("mobhunt.hunter-tools"));
            if (configured.isEmpty()) configured = DEFAULT_HUNTER_TOOLS.stream().map(Enum::name).collect(Collectors.toCollection(ArrayList::new));
            List<String> disabled = new ArrayList<>(plugin.getConfig().getStringList("mobhunt.disabled-hunter-tools"));
            if (action.equals("add") || action.equals("enable")) {
                if (!configured.contains(material.name())) configured.add(material.name());
                disabled.removeIf(v -> v.equalsIgnoreCase(material.name()));
            } else if (action.equals("remove")) {
                configured.removeIf(v -> v.equalsIgnoreCase(material.name()));
                disabled.removeIf(v -> v.equalsIgnoreCase(material.name()));
            } else if (action.equals("disable")) {
                if (disabled.stream().noneMatch(v -> v.equalsIgnoreCase(material.name()))) disabled.add(material.name());
            } else { sender.sendMessage(PREFIX + "Use add/remove/enable/disable."); return; }
            plugin.getConfig().set("mobhunt.hunter-tools", configured);
            plugin.getConfig().set("mobhunt.disabled-hunter-tools", disabled);
            plugin.saveConfig();
            sender.sendMessage(PREFIX + ChatColor.GREEN + material.name() + " updated for the hunter tool menu.");
            return;
        }
        sender.sendMessage(PREFIX + ChatColor.RED + "Unknown command. Use /adminmobhunt help.");
    }

    private Integer parseInteger(String raw) {
        try { return Integer.parseInt(raw); }
        catch (NumberFormatException ex) { return null; }
    }

    private Boolean parseToggle(String raw) {
        if (raw.equalsIgnoreCase("on") || raw.equalsIgnoreCase("enable") || raw.equalsIgnoreCase("true")) return true;
        if (raw.equalsIgnoreCase("off") || raw.equalsIgnoreCase("disable") || raw.equalsIgnoreCase("false")) return false;
        return null;
    }

    private List<String> availableMobTypes() {
        List<String> disabled = plugin.getConfig().getStringList("mobhunt.disabled-mobs");
        List<String> available = allMobTypes().stream().filter(mob -> disabled.stream()
                .noneMatch(value -> value.equalsIgnoreCase(mob))).toList();
        return available.isEmpty() ? List.of("PIG") : available;
    }

    private int mobHideSeconds() { return Math.max(5, Math.min(120, plugin.getConfig().getInt("mobhunt.hide-seconds", HUNTER_HIDE_SECONDS))); }
    private int mobRoundSeconds() { return Math.max(60, Math.min(900, plugin.getConfig().getInt("mobhunt.round-seconds", ROUND_SECONDS))); }
    private int mobPickSeconds() { return Math.max(5, Math.min(60, plugin.getConfig().getInt("mobhunt.pick-seconds", MOB_PICK_SECONDS))); }
    private int hunterLives() { return Math.max(1, Math.min(10, plugin.getConfig().getInt("mobhunt.hunter-lives", HUNTER_LIVES))); }
    private int flyHighLimit() { return Math.max(5, Math.min(100, plugin.getConfig().getInt("mobhunt.fly-high-limit", CAMP_HIGH_LIMIT))); }

    private boolean abilitiesEnabled(String mob) {
        if (!plugin.getConfig().getBoolean("mobhunt.abilities-enabled", true)) return false;
        List<String> disabled = plugin.getConfig().getStringList("mobhunt.disabled-abilities");
        return disabled.stream().noneMatch(value -> value.equalsIgnoreCase(mob));
    }

    private boolean isHunterUtilityItem(Material material) {
        return DEFAULT_HUNTER_TOOLS.contains(material);
    }

    private List<Material> hunterTools() {
        List<String> configured = plugin.getConfig().getStringList("mobhunt.hunter-tools");
        List<String> disabled = plugin.getConfig().getStringList("mobhunt.disabled-hunter-tools");
        List<Material> source = configured.isEmpty() ? DEFAULT_HUNTER_TOOLS
                : configured.stream().map(value -> {
                    try { return Material.valueOf(value.toUpperCase(java.util.Locale.ROOT)); }
                    catch (IllegalArgumentException ex) { return null; }
                }).filter(java.util.Objects::nonNull).filter(this::isHunterUtilityItem).toList();
        List<Material> result = source.stream().filter(this::isHunterUtilityItem).filter(m -> m.isItem() && m != Material.AIR
                && disabled.stream().noneMatch(value -> value.equalsIgnoreCase(m.name()))).distinct().toList();
        return result.isEmpty() ? List.of(Material.GOLDEN_APPLE) : result;
    }

    public void handleCommand(Player player, String[] args) {
        if (args.length > 0 && args[0].equalsIgnoreCase("flyhigh")) {
            if (args.length == 1) {
                player.sendMessage(PREFIX + "Current maximum flying height: " + flyHighLimit() + " blocks above local ground.");
                player.sendMessage(PREFIX + "Usage: /mobhunt flyhigh set <blocks>");
                return;
            }
            if (args.length >= 2 && args[1].equalsIgnoreCase("set")) {
                if (!player.isOp() && !player.hasPermission("nebulacore.admin")) {
                    player.sendMessage(PREFIX + ChatColor.RED + "Admin permission required.");
                    return;
                }
                if (args.length == 2) {
                    pendingFlyHeightEdits.put(player.getUniqueId(), "true");
                    player.closeInventory();
                    player.sendMessage(PREFIX + ChatColor.YELLOW + "Type the maximum flying height in blocks (5-100), or type cancel.");
                    return;
                }
                Integer value = parseInteger(args[2]);
                if (value == null || value < 5 || value > 100) {
                    player.sendMessage(PREFIX + ChatColor.RED + "Choose a whole number from 5 to 100.");
                    return;
                }
                plugin.getConfig().set("mobhunt.fly-high-limit", value);
                plugin.saveConfig();
                player.sendMessage(PREFIX + ChatColor.GREEN + "Maximum flying height set to " + value + " blocks above local ground.");
                return;
            }
            player.sendMessage(PREFIX + "Usage: /mobhunt flyhigh [set <blocks>]");
            return;
        }
        if (args.length > 0 && args[0].equalsIgnoreCase("tags")) {
            openRoleTagEditor(player);
            return;
        }
        if (!ready) {
            player.sendMessage(PREFIX + ChatColor.RED + "Mob Hunt is unavailable until its disguise dependency loads.");
            return;
        }
        if (args.length == 0) {
            openMenu(player);
            return;
        }
        switch (args[0].toLowerCase()) {
            case "join", "queue" -> joinQueue(player);
            case "leave", "cancel" -> leaveQueue(player);
            case "status" -> sendStatus(player);
            case "settings" -> openSettings(player);
            case "stats" -> openStats(player);
            case "spectate" -> cycleSpectator(player);
            case "practice" -> { if (args.length > 1 && args[1].equalsIgnoreCase("leave")) leavePractice(player); else startPractice(player); }
            default -> player.sendMessage(PREFIX + "Use /mobhunt [join|leave|status|settings|stats|spectate|practice [leave]|tags].");
        }
    }

    @EventHandler
    public void onFlyHeightEditChat(AsyncPlayerChatEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        if (pendingFlyHeightEdits.remove(id) == null) return;
        event.setCancelled(true);
        String input = event.getMessage().trim();
        Bukkit.getScheduler().runTask(plugin, () -> {
            Player player = Bukkit.getPlayer(id);
            if (player == null || !player.isOnline()) return;
            if (!player.isOp() && !player.hasPermission("nebulacore.admin")) {
                player.sendMessage(PREFIX + ChatColor.RED + "Admin permission required.");
                return;
            }
            if (input.equalsIgnoreCase("cancel")) {
                player.sendMessage(PREFIX + "Fly-height edit cancelled.");
                return;
            }
            Integer value = parseInteger(input);
            if (value == null || value < 5 || value > 100) {
                player.sendMessage(PREFIX + ChatColor.RED + "Choose a whole number from 5 to 100.");
                pendingFlyHeightEdits.put(id, "true");
                player.sendMessage(PREFIX + "Type the height again, or cancel.");
                return;
            }
            plugin.getConfig().set("mobhunt.fly-high-limit", value);
            plugin.saveConfig();
            player.sendMessage(PREFIX + ChatColor.GREEN + "Maximum flying height set to " + value + " blocks above local ground.");
        });
    }

    private void sendStatus(Player player) {
        if (match != null) {
            player.sendMessage(PREFIX + ChatColor.AQUA + "Mob Hunt round " + match.round
                    + "/" + ROUNDS + ChatColor.GRAY + " • Players: " + match.players.size());
        } else {
            player.sendMessage(PREFIX + ChatColor.AQUA + "Queue: " + queue.size()
                    + "/" + MAX_PLAYERS + ChatColor.GRAY + " • Minimum: " + MIN_PLAYERS
                    + (queueTask == null ? "" : " • Starts in " + queueSeconds + "s"));
        }
    }

    private void joinQueue(Player player) {
        UUID id = player.getUniqueId();
        if (practiceSessions.containsKey(id)) { player.sendMessage(PREFIX + ChatColor.RED + "Leave practice first with /mobhunt practice leave."); return; }
        if (match != null) {
            player.sendMessage(PREFIX + ChatColor.RED + "A Mob Hunt match is already running.");
            return;
        }
        if (player.getWorld().getName().equals("bedwars_1") || player.getWorld().getName().equals("duel_arena")) {
            player.sendMessage(PREFIX + ChatColor.RED + "Leave your current minigame before joining Mob Hunt.");
            return;
        }
        if (queue.contains(id)) {
            player.sendMessage(PREFIX + "You are already waiting for Mob Hunt.");
            return;
        }
        if (queue.size() >= MAX_PLAYERS) {
            player.sendMessage(PREFIX + ChatColor.RED + "The Mob Hunt queue is full (8 players).");
            return;
        }
        queue.add(id);
        broadcastQueue();
        if (queue.size() >= MIN_PLAYERS && queueTask == null) {
            startQueueCountdown(20);
        } else if (queue.size() >= 3 && queueTask != null && !queueAccelerated) {
            queueSeconds = 10;
            queueAccelerated = true;
            broadcast(ChatColor.GOLD + "3 players joined! Mob Hunt now starts in 10 seconds.");
        }
    }

    private void leaveQueue(Player player) {
        boolean removed = queue.remove(player.getUniqueId());
        if (removed) {
            player.sendMessage(PREFIX + "You left the Mob Hunt queue.");
            broadcastQueue();
        } else if (match != null && match.players.contains(player.getUniqueId())) {
            player.sendMessage(PREFIX + ChatColor.RED + "You cannot leave during a round. Use /spawn after the match.");
        } else {
            player.sendMessage(PREFIX + "You are not in the Mob Hunt queue.");
        }
        if (queue.size() < MIN_PLAYERS) cancelQueueCountdown();
    }

    private void startQueueCountdown(int seconds) {
        cancelQueueCountdown();
        queueSeconds = seconds;
        queueAccelerated = queue.size() >= 3;
        if (queueAccelerated) queueSeconds = 10;
        queueTask = new BukkitRunnable() {
            @Override public void run() {
                queue.removeIf(id -> Bukkit.getPlayer(id) == null || !Bukkit.getPlayer(id).isOnline());
                if (queue.size() < MIN_PLAYERS) {
                    cancelQueueCountdown();
                    broadcast(ChatColor.RED + "Mob Hunt countdown stopped: at least 2 players are required.");
                    return;
                }
                if (queue.size() >= 3 && !queueAccelerated) {
                    queueSeconds = 10;
                    queueAccelerated = true;
                    broadcast(ChatColor.GOLD + "3+ players are waiting. Countdown reduced to 10 seconds.");
                }
                for (UUID id : queue) {
                    Player queued = Bukkit.getPlayer(id);
                    if (queued != null) queued.sendActionBar(ChatColor.LIGHT_PURPLE + "Mob Hunt starts in "
                            + ChatColor.WHITE + queueSeconds + ChatColor.LIGHT_PURPLE + "s • "
                            + ChatColor.AQUA + queue.size() + " players");
                }
                if (queueSeconds <= 0) {
                    cancelQueueCountdown();
                    startMatch();
                    return;
                }
                queueSeconds--;
            }
        }.runTaskTimer(plugin, 0L, 20L);
    }

    private void cancelQueueCountdown() {
        if (queueTask != null) queueTask.cancel();
        queueTask = null;
        queueSeconds = 0;
        queueAccelerated = false;
    }

    private void broadcastQueue() {
        broadcast(ChatColor.AQUA + "Mob Hunt queue: " + queue.size() + "/" + MAX_PLAYERS
                + ChatColor.GRAY + " • Need at least 2 players.");
        for (UUID id : queue) {
            Player player = Bukkit.getPlayer(id);
            if (player != null) player.sendMessage(PREFIX + "Waiting for other players...");
        }
    }

    private void broadcast(String message) {
        for (UUID id : queue) {
            Player player = Bukkit.getPlayer(id);
            if (player != null) player.sendMessage(PREFIX + message);
        }
    }

    private void startMatch() {
        if (arenaRegenerating) {
            broadcast(ChatColor.YELLOW + "The village is being restored. Your queue is saved; the match will start shortly.");
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (match == null && queue.size() >= MIN_PLAYERS) startMatch();
            }, 40L);
            return;
        }
        List<Player> players = queue.stream().map(Bukkit::getPlayer)
                .filter(p -> p != null && p.isOnline()).collect(Collectors.toCollection(ArrayList::new));
        queue.clear();
        if (players.size() < MIN_PLAYERS) {
            for (Player player : players) player.sendMessage(PREFIX + ChatColor.RED + "Not enough players. Queue again.");
            return;
        }
        Arena selectedArena = selectRandomArena();
        if (selectedArena != null) activateArena(selectedArena);
        Match next = new Match();
        next.arenaName = selectedArena == null ? "Village" : selectedArena.name;
        match = next;
        for (Player player : players) {
            next.players.add(player.getUniqueId());
            next.snapshots.put(player.getUniqueId(), new PlayerSnapshot(player));
            next.scores.put(player.getUniqueId(), 0);
            player.closeInventory();
            player.sendMessage(PREFIX + ChatColor.LIGHT_PURPLE + "Mob Hunt match started! Map: " + next.arenaName + ". 3 rounds.");
        }
        startRound(next);
    }

    private void startRound(Match active) {
        if (match != active || active.ending) return;
        active.round++;
        active.roundEnded = false;
        active.lastHiderAnnounced = false;
        if (active.round > ROUNDS) {
            finishMatch(active);
            return;
        }
        active.cancelRoundTasks();
        active.aliveHiders.clear();
        active.tagged.clear();
        active.selectedTools.clear();
        active.mobForms.clear();
        active.mobPickPending.clear();
        active.earlyMorphPending.clear(); active.earlyMorphUsed.clear();
        active.lateMorphPending.clear(); active.lateMorphUsed.clear();
        active.hunterLives = hunterLives();

        List<UUID> candidates = new ArrayList<>(active.players);
        candidates.removeIf(id -> Bukkit.getPlayer(id) == null || !Bukkit.getPlayer(id).isOnline());
        if (candidates.size() < MIN_PLAYERS) {
            finishMatch(active);
            return;
        }
        active.hunter = candidates.get(random.nextInt(candidates.size()));
        active.hunterLocked = true;
        active.secondsLeft = mobRoundSeconds();
        active.hunterLives = HUNTER_LIVES;
        Player hunter = active.hunter == null ? null : Bukkit.getPlayer(active.hunter);
        for (UUID id : candidates) {
            Player player = Bukkit.getPlayer(id);
            if (player == null) continue;
            resetForRound(player);
            plugin.getConfig().set("mobhunt.active-role." + id, id.equals(active.hunter) ? "hunter" : "hider");
            if (id.equals(active.hunter)) {
                player.teleport(randomVillageSpawn());
                player.setWalkSpeed(0.0f);
                player.addPotionEffect(new PotionEffect(PotionEffectType.DARKNESS, HUNTER_HIDE_SECONDS * 20, 0, false, false, true));
                player.sendTitle(ChatColor.RED + "YOU ARE THE HUNTER",
                        ChatColor.GRAY + "You are frozen and blinded for 15 seconds", 5, 45, 10);
                giveHunterBaseKit(player);
                openHunterTools(player);
                player.sendMessage(PREFIX + "Choose exactly 2 utility items before the 15-second release.");
            } else {
                active.aliveHiders.add(id);
                player.teleport(randomVillageSpawn());
                giveHiderKit(player);
                assignMob(active, player, availableMobTypes().get(random.nextInt(availableMobTypes().size())));
                player.getInventory().setItem(5, named(Material.AMETHYST_SHARD, ChatColor.AQUA + "Morph Token",
                        "Right-click once during the first " + mobHideSeconds() + " seconds to change your mob"));
                if (active.round >= 2) player.getInventory().setItem(6, named(Material.ECHO_SHARD,
                        ChatColor.LIGHT_PURPLE + "Last Chance Morph", "Right-click once during the final 60 seconds"));
            }
        }
        plugin.saveConfig();
        refreshRoleTagDisplays();
        if (hunter != null) {
            active.releaseTask = Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (match != active || active.ending || active.roundEnded) return;
                active.hunterLocked = false;
                Player currentHunter = Bukkit.getPlayer(active.hunter);
                if (currentHunter != null) {
                    currentHunter.setWalkSpeed(0.2f);
                    currentHunter.setVelocity(new org.bukkit.util.Vector(0, 0, 0));
                    currentHunter.setFlying(false);
                    currentHunter.setAllowFlight(false);
                    currentHunter.removePotionEffect(PotionEffectType.DARKNESS);
                    Set<Material> chosenTools = active.selectedTools.computeIfAbsent(active.hunter, ignored -> EnumSet.noneOf(Material.class));
                    for (Material fallback : hunterTools()) {
                        if (chosenTools.size() >= 2) break;
                        if (chosenTools.add(fallback)) currentHunter.getInventory().addItem(createHunterTool(fallback));
                    }
                    if (chosenTools.size() == 2) currentHunter.sendMessage(PREFIX + ChatColor.GREEN + "Your 2 tools are ready.");
                    currentHunter.sendTitle(ChatColor.GOLD + "GO!", ChatColor.GRAY + "Defeat the hiders!", 0, 25, 5);
                    currentHunter.sendMessage(PREFIX + "Your tools are ready. Defeat the hiders! You have 3 lives.");
                }
            }, mobHideSeconds() * 20L);
        }
        active.hideEndsAt = System.currentTimeMillis() + mobHideSeconds() * 1000L;
        active.mobPickTask = Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (match != active || active.roundEnded || active.ending) return;
            for (UUID pending : new ArrayList<>(active.mobPickPending)) {
                Player hider = Bukkit.getPlayer(pending);
                if (hider != null) assignMob(active, hider, availableMobTypes().get(random.nextInt(availableMobTypes().size())));
            }
        }, mobPickSeconds() * 20L);
        active.roundTask = new BukkitRunnable() {
            @Override public void run() {
                if (match != active || active.ending || active.roundEnded) {
                    cancel();
                    return;
                }
                if (active.secondsLeft <= 0) {
                    endRound(active, false);
                    cancel();
                    return;
                }
                for (UUID id : active.players) {
                    Player p = Bukkit.getPlayer(id);
                    if (p != null && p.isOnline()) {
                        if (active.mobPickPending.contains(id)) {
                            int remaining = Math.max(0, (int) Math.ceil((active.mobPickEndsAt - System.currentTimeMillis()) / 1000.0));
                            p.sendActionBar(ChatColor.GREEN + "CHOOSE YOUR MOB • " + remaining + "s");
                        } else {
                            p.sendActionBar(ChatColor.LIGHT_PURPLE + "ROUND " + active.round + "/" + ROUNDS
                                    + ChatColor.GRAY + " • " + ChatColor.WHITE + active.secondsLeft + "s left"
                                    + ChatColor.GRAY + " • Hiders: " + ChatColor.AQUA + active.aliveHiders.size()
                                    + ChatColor.GRAY + " • Hunter lives: " + ChatColor.RED + active.hunterLives
                                    + ChatColor.DARK_GRAY + " • " + ChatColor.YELLOW + active.arenaName);
                        }
                    }
                }
                if (active.secondsLeft <= 30) updateHunterCompass(active);
                updateProximityWarnings(active);
                updateAntiCamping(active);
                updateLastHiderMode(active);
                active.secondsLeft--;
            }
        }.runTaskTimer(plugin, 20L, 20L);
        broadcastToMatch(active, ChatColor.LIGHT_PURPLE + "Round " + active.round + "/" + ROUNDS
                + " • A random player is the hunter this round.");
    }

    private void resetForRound(Player player) {
        DisguiseAPI.undisguiseToAll(player);
        player.closeInventory();
        for (PotionEffect effect : player.getActivePotionEffects()) player.removePotionEffect(effect.getType());
        player.setAllowFlight(false);
        player.setFlying(false);
        player.setWalkSpeed(0.2f);
        player.setFlySpeed(0.1f);
        player.setGameMode(GameMode.SURVIVAL);
        player.setFallDistance(0);
        player.setFireTicks(0);
        player.setHealth(player.getAttribute(Attribute.MAX_HEALTH).getValue());
        player.setFoodLevel(20);
        player.setSaturation(20f);
        player.getInventory().clear();
        player.getInventory().setArmorContents(null);
        player.getInventory().setItemInOffHand(null);
    }

    private void giveHunterBaseKit(Player player) {
        player.getInventory().setItem(0, new ItemStack(Material.IRON_AXE));
        player.getInventory().setItem(7, new ItemStack(Material.ENDER_PEARL, 3));
        player.getInventory().setItem(8, new ItemStack(Material.COOKED_BEEF, 5));
    }

    private void giveHiderKit(Player player) {
        player.getInventory().setItem(0, named(Material.CLOCK, ChatColor.LIGHT_PURPLE + "Mob Ability", "Right-click to view ability and cooldown"));
        player.getInventory().setItem(7, new ItemStack(Material.ENDER_PEARL, 2));
        player.getInventory().setItem(8, new ItemStack(Material.COOKED_BEEF, 5));
    }

    private void openHunterTools(Player player) {
        Inventory inv = Bukkit.createInventory(null, 54, PICK_TITLE);
        for (int i = 0; i < hunterTools().size(); i++) {
            Material material = hunterTools().get(i);
            inv.setItem(i, createHunterTool(material));
        }
        inv.setItem(49, named(Material.LIME_DYE, ChatColor.GREEN + "Pick 2 tools",
                "Selected: 0/2", "Click two different items"));
        player.openInventory(inv);
    }

    private ItemStack createHunterTool(Material material) {
        if (material == Material.POTION || material == Material.SPLASH_POTION) {
            ItemStack potion = new ItemStack(material);
            PotionMeta meta = (PotionMeta) potion.getItemMeta();
            meta.setBasePotionType(material == Material.POTION ? PotionType.STRENGTH : PotionType.TURTLE_MASTER);
            if (material == Material.POTION) {
                meta.addCustomEffect(new PotionEffect(PotionEffectType.STRENGTH, 1800, 1, false, true, true), true);
            }
            meta.setDisplayName(ChatColor.GOLD + (material == Material.POTION ? "Strength II Potion" : "Guardian Potion"));
            meta.setLore(List.of(ChatColor.GRAY + (material == Material.POTION
                    ? "Strength II • 1:30" : "Resistance • defensive boost")));
            potion.setItemMeta(meta);
            return potion;
        }
        if (material == Material.SHIELD) {
            return named(material, ChatColor.AQUA + "Invincibility Shield",
                    "Right-click for 5 seconds of strong resistance", "One use");
        }
        if (material == Material.GOLDEN_APPLE) {
            ItemStack apples = new ItemStack(material, 5);
            ItemMeta meta = apples.getItemMeta();
            meta.setDisplayName(ChatColor.GOLD + "Golden Apples");
            meta.setLore(List.of(ChatColor.GRAY + "5 apples • restores health and grants absorption"));
            apples.setItemMeta(meta);
            return apples;
        }
        if (material == Material.ENCHANTED_GOLDEN_APPLE) return named(material, ChatColor.LIGHT_PURPLE + "Enchanted Golden Apple", "One powerful emergency recovery");
        if (material == Material.LADDER) {
            ItemStack ladders = new ItemStack(material, 5);
            ItemMeta meta = ladders.getItemMeta();
            meta.setDisplayName(ChatColor.AQUA + "Ladders");
            meta.setLore(List.of(ChatColor.GRAY + "5 ladders • climb to higher places"));
            ladders.setItemMeta(meta);
            return ladders;
        }
        if (material == Material.TOTEM_OF_UNDYING) return named(material, ChatColor.GOLD + "Second Chance Totem", "Can save you from one fatal hit");
        return named(material, ChatColor.AQUA + pretty(material.name()),
                "Choose this as one of your 2 tools");
    }

    @EventHandler
    public void onHunterPowerup(PlayerInteractEvent event) {
        Match active = match;
        Player player = event.getPlayer();
        if (active == null || active.ending || !player.getUniqueId().equals(active.hunter)
                || active.hunterLocked || !isMatchPlayer(player)) return;
        ItemStack held = event.getItem();
        if (held == null || held.getType() != Material.SHIELD || !held.hasItemMeta()
                || !ChatColor.stripColor(held.getItemMeta().getDisplayName()).equals("Invincibility Shield")) return;
        if (event.getAction() != org.bukkit.event.block.Action.RIGHT_CLICK_AIR
                && event.getAction() != org.bukkit.event.block.Action.RIGHT_CLICK_BLOCK) return;
        event.setCancelled(true);
        player.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, 100, 4, false, true, true));
        held.setAmount(held.getAmount() - 1);
        player.sendMessage(PREFIX + ChatColor.AQUA + "Invincibility activated for 5 seconds!");
    }

    @EventHandler
    public void onHunterToolClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player) || !event.getView().getTitle().equals(PICK_TITLE)) return;
        event.setCancelled(true);
        if (event.getRawSlot() < 0 || event.getRawSlot() >= event.getView().getTopInventory().getSize()) return;
        Match active = match;
        if (active == null || !player.getUniqueId().equals(active.hunter)) return;
        ItemStack clicked = event.getCurrentItem();
        if (clicked == null || clicked.getType().isAir() || !hunterTools().contains(clicked.getType())) return;
        Set<Material> selected = active.selectedTools.computeIfAbsent(player.getUniqueId(),
                ignored -> EnumSet.noneOf(Material.class));
        Material choice = clicked.getType();
        if (selected.contains(choice)) {
            player.sendMessage(PREFIX + ChatColor.RED + "Choose two different items.");
            return;
        }
        if (selected.size() >= 2) {
            player.sendMessage(PREFIX + "You have already picked your two tools.");
            return;
        }
        selected.add(choice);
        player.sendMessage(PREFIX + ChatColor.GREEN + "Selected " + pretty(choice.name())
                + " (" + selected.size() + "/2).");
        if (selected.size() == 2) {
            for (Material material : selected) {
                player.getInventory().addItem(createHunterTool(material));
            }
            player.closeInventory();
        } else {
            event.getView().getTopInventory().setItem(49, named(Material.LIME_DYE,
                    ChatColor.GREEN + "Pick 2 tools", "Selected: 1/2", "Choose one more different item"));
        }
    }

    private void applyDisguise(Player player, String mobName) {
        try {
            DisguiseType type = DisguiseType.valueOf(mobName);
            MobDisguise disguise = new MobDisguise(type, true);
            disguise.setScalePlayerToDisguise(true);
            // Retain the normal player hitbox for tiny and oversized mob models.\n            // This keeps every disguise reasonably hittable in PvP.\n            disguise.setModifyBoundingBox(false);
            // Keep the disguise visible to other players, but hide the self-disguise
            // from the hider's own client. This preserves the normal Steve first-person
            // camera, hand rendering, mouse look and player movement without a mob model
            // clipping through the camera.
            disguise.setSelfDisguiseVisible(false);
            DisguiseAPI.disguiseToAll(player, disguise);
        } catch (IllegalArgumentException ex) {
            MobDisguise fallback = new MobDisguise(DisguiseType.PIG, true);
            fallback.setScalePlayerToDisguise(true);
            fallback.setModifyBoundingBox(true);
            fallback.setSelfDisguiseVisible(false);
            DisguiseAPI.disguiseToAll(player, fallback);
            plugin.getLogger().warning("Mob Hunt disguise type " + mobName + " is unavailable; using PIG.");
        }
    }

    /**
     * Only grant traits that match the actual Minecraft mob. Mobs without a
     * distinct player-reproducible vanilla trait receive no invented power.
     */
    private void applyMobAbility(Player player, String mob) {
        if (!abilitiesEnabled(mob)) return;
        player.setAllowFlight(false);
        player.setFlying(false);
        player.setFlySpeed(0.1f);
        switch (mob) {
            case "ALLAY", "BAT", "BEE", "BLAZE", "GHAST", "PHANTOM", "PARROT", "VEX", "HAPPY_GHAST", "ENDER_DRAGON" -> {
                player.setAllowFlight(true);
                player.setFlying(true);
                player.setFlySpeed(mob.equals("GHAST") ? 0.05f : 0.07f);
                if (mob.equals("BLAZE") || mob.equals("HAPPY_GHAST")) {
                    player.addPotionEffect(new PotionEffect(PotionEffectType.FIRE_RESISTANCE, ROUND_SECONDS * 20, 0, false, false, true));
                }
            }
            case "RABBIT", "FROG", "SLIME", "MAGMA_CUBE", "GOAT", "CAMEL" ->
                    player.addPotionEffect(new PotionEffect(PotionEffectType.JUMP_BOOST, ROUND_SECONDS * 20, 1, false, false, true));
            case "HORSE", "DONKEY", "MULE", "LLAMA", "CAT", "FOX", "OCELOT", "WOLF", "PANDA", "STRIDER" ->
                    player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, ROUND_SECONDS * 20, 0, false, false, true));
            case "TURTLE", "AXOLOTL", "DOLPHIN", "SQUID", "GLOW_SQUID", "NAUTILUS", "GUARDIAN" ->
                    player.addPotionEffect(new PotionEffect(PotionEffectType.WATER_BREATHING, ROUND_SECONDS * 20, 0, false, false, true));
            case "WITHER_SKELETON", "WITHER" ->
                    player.addPotionEffect(new PotionEffect(PotionEffectType.FIRE_RESISTANCE, ROUND_SECONDS * 20, 0, false, false, true));
            case "WARDEN" ->
                    player.addPotionEffect(new PotionEffect(PotionEffectType.NIGHT_VISION, ROUND_SECONDS * 20, 0, false, false, true));
            case "WITCH" -> giveWitchPotions(player);
            default -> { }
        }
        if (mob.equals("DOLPHIN") || mob.equals("NAUTILUS")) {
            player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, ROUND_SECONDS * 20, 0, false, false, true));
        }
        if (mob.equals("STRIDER") || mob.equals("MAGMA_CUBE")) {
            player.addPotionEffect(new PotionEffect(PotionEffectType.FIRE_RESISTANCE, ROUND_SECONDS * 20, 0, false, false, true));
        }
    }

    private void clearWitchPotions(Player player) {
        for (int slot = 0; slot < 36; slot++) {
            ItemStack item = player.getInventory().getItem(slot);
            if (item == null || !item.hasItemMeta() || !item.getItemMeta().hasDisplayName()) continue;
            String name = ChatColor.stripColor(item.getItemMeta().getDisplayName());
            if (name != null && name.startsWith("Witch's ")) player.getInventory().setItem(slot, null);
        }
    }

    private ItemStack witchPotion(PotionEffectType effect, int duration, int amplifier, String name) {
        ItemStack potion = new ItemStack(Material.SPLASH_POTION);
        PotionMeta meta = (PotionMeta) potion.getItemMeta();
        meta.addCustomEffect(new PotionEffect(effect, duration, amplifier, false, true, true), true);
        meta.setDisplayName(ChatColor.DARK_PURPLE + "Witch's " + name);
        meta.setLore(List.of(ChatColor.GRAY + "Splash potion • Use against the hunter"));
        potion.setItemMeta(meta);
        return potion;
    }

    /** Fill every spare inventory slot with witch combat potions. */
    private void giveWitchPotions(Player player) {
        clearWitchPotions(player);
        ItemStack[] potions = {
                witchPotion(PotionEffectType.POISON, 240, 0, "Poison"),
                witchPotion(PotionEffectType.SLOWNESS, 200, 1, "Slowness"),
                witchPotion(PotionEffectType.WEAKNESS, 240, 0, "Weakness"),
                witchPotion(PotionEffectType.INSTANT_DAMAGE, 1, 0, "Harming")
        };
        int index = 0;
        for (int slot = 1; slot < 36; slot++) {
            // Keep the ability/pearl/food slots intact in both live matches and practice.
            if (slot == 7 || slot == 8) continue;
            if (player.getInventory().getItem(slot) == null
                    || player.getInventory().getItem(slot).getType().isAir()) {
                player.getInventory().setItem(slot, potions[index++ % potions.length].clone());
            }
        }
        player.updateInventory();
    }

    @EventHandler
    public void onHiderMorphToken(PlayerInteractEvent event) {
        Match active = match;
        Player player = event.getPlayer();
        if (active == null || active.ending || active.roundEnded || !active.aliveHiders.contains(player.getUniqueId())) return;
        if (event.getAction() != org.bukkit.event.block.Action.RIGHT_CLICK_AIR
                && event.getAction() != org.bukkit.event.block.Action.RIGHT_CLICK_BLOCK) return;
        ItemStack held = event.getItem();
        if (held == null || !held.hasItemMeta()) return;
        String title = ChatColor.stripColor(held.getItemMeta().getDisplayName());
        UUID id = player.getUniqueId();
        if (held.getType() == Material.AMETHYST_SHARD && "Morph Token".equals(title)) {
            event.setCancelled(true);
            if (System.currentTimeMillis() > active.hideEndsAt || active.earlyMorphUsed.contains(id)
                    || active.earlyMorphPending.contains(id)) {
                player.sendMessage(PREFIX + ChatColor.RED + "Your early morph window has expired or was already used."); return;
            }
            active.earlyMorphPending.add(id);
        } else if (held.getType() == Material.ECHO_SHARD && "Last Chance Morph".equals(title)) {
            event.setCancelled(true);
            if (active.round < 2 || active.secondsLeft > 60 || active.lateMorphUsed.contains(id)
                    || active.lateMorphPending.contains(id)) {
                player.sendMessage(PREFIX + ChatColor.RED + "Last Chance Morph is available once in the final 60 seconds of rounds 2 and 3."); return;
            }
            active.lateMorphPending.add(id);
        } else return;
        held.setAmount(held.getAmount() - 1);
        active.mobPickPending.add(id);
        openMobPicker(player, "");
        player.sendMessage(PREFIX + ChatColor.AQUA + "Choose your replacement mob.");
    }

    private void assignMob(Match active, Player player, String mob) {
        UUID id = player.getUniqueId();
        if (active.earlyMorphPending.remove(id)) active.earlyMorphUsed.add(id);
        if (active.lateMorphPending.remove(id)) active.lateMorphUsed.add(id);
        active.mobPickPending.remove(id);
        active.mobForms.put(player.getUniqueId(), mob);
        active.hiderHits.remove(player.getUniqueId());
        clearWitchPotions(player);
        applyDisguise(player, mob);
        applyMobAbility(player, mob);
        player.sendTitle(ChatColor.GREEN + "MOB SELECTED", ChatColor.GRAY + pretty(mob), 3, 30, 8);
        player.sendMessage(PREFIX + ChatColor.GREEN + "Your mob form: " + ChatColor.AQUA + pretty(mob));
    }
    private void openMobPicker(Player player, String filter) {
        final String query = filter == null ? "" : filter.trim().replace(' ', '_');
        UUID id = player.getUniqueId();
        mobPickerFilters.put(id, query);
        int page = Math.max(0, mobPickerPages.getOrDefault(id, 0));
        List<String> matches = availableMobTypes().stream().filter(mob -> matchesMobFilter(mob, query)).toList();
        int pages = Math.max(1, (matches.size() + 44) / 45);
        page = Math.min(page, pages - 1);
        mobPickerPages.put(id, page);
        Inventory inv = Bukkit.createInventory(null, 54, MOB_PICK_TITLE);
        int first = page * 45;
        for (int i = first; i < Math.min(matches.size(), first + 45); i++) {
            String mob = matches.get(i);
            Material icon;
            try { icon = Material.valueOf(mob + "_SPAWN_EGG"); } catch (IllegalArgumentException ex) { icon = Material.PAPER; }
            inv.setItem(i - first, named(icon, ChatColor.GREEN + pretty(mob), "Click to choose this mob", mobDescription(mob), "Passive traits apply automatically"));
        }
        inv.setItem(45, named(Material.GRASS_BLOCK, ChatColor.GREEN + "Passive", "Show peaceful and neutral mobs"));
        inv.setItem(46, named(Material.IRON_SWORD, ChatColor.RED + "Hostile", "Show hostile mobs"));
        inv.setItem(47, named(Material.NETHER_STAR, ChatColor.LIGHT_PURPLE + "Special", "Show rare and utility mobs"));
        inv.setItem(48, named(Material.CHEST, ChatColor.YELLOW + "All Mobs", "Show the full mob list"));
        inv.setItem(49, named(Material.COMPASS, ChatColor.AQUA + "Search mobs", "Click, then type a mob name in chat", "Current filter: " + (query.isBlank() ? "all mobs" : query)));
        inv.setItem(50, named(Material.ARROW, ChatColor.YELLOW + "Previous page", "Go to the previous mob page"));
        inv.setItem(51, named(Material.PAPER, ChatColor.WHITE + "Page " + (page + 1) + "/" + pages, matches.size() + " matching mobs"));
        inv.setItem(52, named(Material.ARROW, ChatColor.YELLOW + "Next page", "Go to the next mob page"));
        inv.setItem(53, named(Material.BARRIER, ChatColor.RED + "Random mob", "Choose a random mob"));
        player.openInventory(inv);
    }

    private String mobDescription(String mob) {
        return switch (mob) {
            case "ALLAY" -> "Echo pulse reveals the hunter • controlled flight";
            case "COPPER_GOLEM" -> "Button pulse reveals the hunter";
            case "CREAKING" -> "Stands firm when watched • vanishes when unseen";
            case "ARMADILLO", "TURTLE" -> "Protective shell grants resistance";
            case "AXOLOTL" -> "Regeneration burst and water survival";
            case "BAT" -> "Echolocation briefly blinds the hunter • flight";
            case "BEE" -> "Poison sting • flight";
            case "PHANTOM" -> "Dive bomb attack • burns in daylight";
            case "BLAZE" -> "Shoots a small fireball • fire resistant";
            case "BREEZE" -> "Wind burst launches the hunter away";
            case "CAMEL" -> "Fast forward dash and leap";
            case "CAT", "OCELOT" -> "Silent pounce • brief speed and invisibility";
            case "CHICKEN" -> "Flutters upward and slows its fall";
            case "COW" -> "Milk cleanse removes harmful effects";
            case "CREEPER" -> "Short-range blast without block damage";
            case "DOLPHIN", "NAUTILUS" -> "Aquatic speed and breathing burst";
            case "DONKEY", "HORSE", "MULE" -> "Mounted-style sprint and jump";
            case "ENDER_DRAGON" -> "Dragon shockwave pushes the hunter away";
            case "ENDERMAN" -> "Short-range safe teleport";
            case "ENDERMITE", "SILVERFISH" -> "Burrow-style vanish and speed burst";
            case "EVOKER" -> "Evoker fang strike";
            case "FOX" -> "Fast pounce and camouflage";
            case "FROG", "RABBIT" -> "High leap • frog can slow the hunter";
            case "GHAST" -> "Shoots a non-incendiary fireball";
            case "GOAT" -> "Ram charge knocks the hunter back";
            case "GUARDIAN" -> "Guardian beam strike";
            case "HAPPY_GHAST" -> "Gliding flight and slow-fall burst";
            case "HOGLIN", "ZOGLIN" -> "Heavy tusk charge";
            case "IRON_GOLEM" -> "Ground slam with strong knockback";
            case "LLAMA" -> "Spit attack weakens the hunter";
            case "MAGMA_CUBE", "SLIME" -> "High bounce • magma cube resists fire";
            case "MOOSHROOM" -> "Mushroom stew healing burst";
            case "PANDA" -> "Rolling charge knocks the hunter away";
            case "PARROT" -> "Fast flight and echo reveal";
            case "PIG" -> "Short sprint burst";
            case "PIGLIN", "ZOMBIFIED_PIGLIN" -> "Aggressive melee surge";
            case "PILLAGER", "SKELETON" -> "Ranged arrow shot";
            case "POLAR_BEAR" -> "Roar briefly slows the hunter";
            case "RAVAGER" -> "Heavy charge with knockback";
            case "SHEEP" -> "Wool guard grants temporary resistance";
            case "SHULKER" -> "Shulker cloud levitates the hunter";
            case "SNIFFER" -> "Scent pulse reveals the hunter";
            case "SNOW_GOLEM" -> "Snowball hit briefly slows the hunter";
            case "SPIDER" -> "Web snare slows the hunter • wall climb";
            case "SQUID", "GLOW_SQUID" -> "Ink cloud blinds the hunter";
            case "STRIDER" -> "Heat rush with fire resistance";
            case "TADPOLE" -> "Small aquatic speed burst";
            case "VEX" -> "Brief ghost dash";
            case "VILLAGER", "WANDERING_TRADER" -> "Bell alarm reveals the hunter";
            case "VINDICATOR", "WITHER_SKELETON" -> "Heavy melee strike";
            case "WARDEN" -> "Sonic boom";
            case "WITCH" -> "Restocks poison, slowness, weakness and harming potions";
            case "WOLF" -> "Bite attack";
            case "WITHER" -> "Wither pulse";
            case "ZOMBIE" -> "Hunger hit • burns in daylight";
            case "ILLUSIONER" -> "Blindness trick and invisibility";
            default -> "Vanilla-inspired mob skill";
        };
    }

    private boolean matchesMobFilter(String mob, String filter) {
        if (filter == null || filter.isBlank() || filter.equalsIgnoreCase("all")) return true;
        String value = mob.toLowerCase(java.util.Locale.ROOT);
        String f = filter.toLowerCase(java.util.Locale.ROOT);
        if (f.equals("passive")) return !Set.of("CREEPER","ZOMBIE","SKELETON","SPIDER","ENDERMAN","BLAZE","PHANTOM","WARDEN","SILVERFISH","ENDERMITE","PILLAGER","VINDICATOR","EVOKER","HOGLIN","MAGMA_CUBE","GHAST","CREAKING").contains(mob);
        if (f.equals("hostile")) return Set.of("CREEPER","ZOMBIE","SKELETON","SPIDER","ENDERMAN","BLAZE","PHANTOM","WARDEN","SILVERFISH","ENDERMITE","PILLAGER","VINDICATOR","EVOKER","HOGLIN","MAGMA_CUBE","GHAST","CREAKING").contains(mob);
        if (f.equals("special")) return Set.of("WARDEN","ALLAY","BREEZE","SHULKER","SNIFFER","ARMADILLO","CAMEL","MOOSHROOM","STRIDER","GOAT","AXOLOTL","DOLPHIN","COPPER_GOLEM","CREAKING").contains(mob);
        return value.contains(f);
    }
    @EventHandler
    public void onMobPickerClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player) || !event.getView().getTitle().equals(MOB_PICK_TITLE)) return;
        event.setCancelled(true);
        Match active = practiceSessions.getOrDefault(player.getUniqueId(), match);
        boolean practice = practiceSessions.containsKey(player.getUniqueId());
        if (active == null || active.roundEnded || (!practice && !active.mobPickPending.contains(player.getUniqueId()))) return;
        int slot = event.getRawSlot();
        if (slot == 45 || slot == 46 || slot == 47 || slot == 48) {
            mobPickerPages.put(player.getUniqueId(), 0);
            String category = slot == 45 ? "passive" : slot == 46 ? "hostile" : slot == 47 ? "special" : "";
            openMobPicker(player, category);
            return;
        }
        if (slot == 50 || slot == 52) {
            int current = mobPickerPages.getOrDefault(player.getUniqueId(), 0);
            mobPickerPages.put(player.getUniqueId(), Math.max(0, current + (slot == 50 ? -1 : 1)));
            openMobPicker(player, mobPickerFilters.getOrDefault(player.getUniqueId(), ""));
            return;
        }
        if (slot == 49) {
            searchingMob.add(player.getUniqueId());
            player.closeInventory();
            player.sendMessage(PREFIX + ChatColor.AQUA + "Type a mob name in chat to search (example: warden). You have 10 seconds total.");
            return;
        }
        if (slot == 53) {
            assignMob(active, player, availableMobTypes().get(random.nextInt(availableMobTypes().size())));
            player.closeInventory();
            return;
        }
        if (slot < 0 || slot >= 45) return;
        ItemStack item = event.getCurrentItem();
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) return;
        String title = ChatColor.stripColor(item.getItemMeta().getDisplayName());
        String chosen = availableMobTypes().stream().filter(m -> pretty(m).equalsIgnoreCase(title)).findFirst().orElse(null);
        if (chosen != null) { assignMob(active, player, chosen); player.closeInventory(); }
    }
    @EventHandler
    public void onMobSearchChat(AsyncPlayerChatEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        if (!searchingMob.remove(id)) return;
        event.setCancelled(true);
        String query = event.getMessage().trim();
        Bukkit.getScheduler().runTask(plugin, () -> {
            Match active = practiceSessions.getOrDefault(id, match);
            Player player = Bukkit.getPlayer(id);
            if (player != null && active != null && (practiceSessions.containsKey(id) || active.mobPickPending.contains(id))) {
                String normalized = query.toUpperCase(java.util.Locale.ROOT).replace(' ', '_');
                boolean found = availableMobTypes().stream().anyMatch(m -> m.contains(normalized));
                if (found) { mobPickerPages.put(id, 0); openMobPicker(player, query); }
                else {
                    player.sendMessage(PREFIX + ChatColor.RED + "No matching mob. Try a name such as wolf, bee, or warden.");
                    openMobPicker(player, "");
                }
            }
        });
    }
    private void updateAntiCamping(Match active) {
        Player hunter = Bukkit.getPlayer(active.hunter);
        for (UUID id : new ArrayList<>(active.aliveHiders)) {
            Player hider = Bukkit.getPlayer(id);
            if (hider == null || !hider.isOnline() || !hider.getWorld().equals(world)) continue;
            // Compare with the terrain directly below this player, not the village centre.
            int localGroundY = world.getHighestBlockYAt(hider.getLocation().getBlockX(), hider.getLocation().getBlockZ());
            if (hider.getLocation().getY() < localGroundY - CAMP_LOW_LIMIT) {
                Location safe = hider.getLocation().clone();
                safe.setY(localGroundY + 1.0);
                hider.teleport(safe);
                hider.sendMessage(PREFIX + ChatColor.RED + "Anti-camping: underground hiding is disabled.");
            } else if (hider.getLocation().getY() > localGroundY + flyHighLimit() && hunter != null) {
                ItemStack bow = named(Material.BOW, ChatColor.GOLD + "Anti-Camp Flame Bow", "Power III • Flame", "Granted while a hider stays above the village.");
                bow.addEnchantment(Enchantment.POWER, 3);
                bow.addEnchantment(Enchantment.FLAME, 1);
                boolean has = Arrays.stream(hunter.getInventory().getContents()).filter(i -> i != null)
                    .anyMatch(i -> i.getType() == Material.BOW && i.hasItemMeta() && ChatColor.stripColor(i.getItemMeta().getDisplayName()).contains("Anti-Camp Flame Bow"));
                if (!has) {
                    hunter.getInventory().addItem(bow);
                    hunter.getInventory().addItem(new ItemStack(Material.ARROW, 16));
                }
            }
        }
    }
    private void updateLastHiderMode(Match active) {
        if (active.aliveHiders.size() != 1 || active.lastHiderAnnounced) return;
        active.lastHiderAnnounced = true;
        UUID id = active.aliveHiders.iterator().next();
        Player last = Bukkit.getPlayer(id);
        broadcastToMatch(active, ChatColor.GOLD + "" + ChatColor.BOLD + "LAST HIDER MODE! " + ChatColor.YELLOW + (last == null ? "One hider remains!" : last.getName() + " is the final hider!"));
        if (last != null) {
            last.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, ROUND_SECONDS * 20, 0, false, false, true));
            last.sendTitle(ChatColor.GOLD + "LAST HIDER", ChatColor.GRAY + "Survive until the timer ends!", 5, 50, 10);
        }
    }

    private String abilityName(String mob) {
        return switch (mob) {
            case "ALLAY", "BAT", "PARROT", "HAPPY_GHAST" -> "Echo Pulse";
            case "ARMADILLO", "TURTLE", "SHEEP" -> "Protective Guard";
            case "AXOLOTL", "COW", "MOOSHROOM" -> "Healing / Cleanse";
            case "BEE" -> "Poison Sting";
            case "BLAZE" -> "Blaze Fireball";
            case "COPPER_GOLEM" -> "Copper Button Pulse";
            case "CREAKING" -> "Creaking Stalk";
            case "PHANTOM" -> "Dive Bomb";
            case "BREEZE" -> "Wind Burst";
            case "CAMEL", "DONKEY", "HORSE", "MULE", "PIG", "PANDA" -> "Mob Dash";
            case "CAT", "OCELOT", "FOX" -> "Silent Pounce";
            case "CHICKEN" -> "Flutter Jump";
            case "CREEPER" -> "Creeper Blast";
            case "DOLPHIN", "NAUTILUS", "TADPOLE" -> "Aquatic Rush";
            case "ENDER_DRAGON" -> "Dragon Shockwave";
            case "ENDERMAN" -> "Short-range Teleport";
            case "ENDERMITE", "SILVERFISH" -> "Burrow Dash";
            case "EVOKER" -> "Fang Strike";
            case "FROG", "RABBIT", "SLIME", "MAGMA_CUBE" -> "High Leap";
            case "GHAST" -> "Ghast Fireball";
            case "GOAT", "HOGLIN", "RAVAGER", "ZOGLIN" -> "Ram Charge";
            case "GUARDIAN" -> "Guardian Beam";
            case "IRON_GOLEM" -> "Ground Slam";
            case "LLAMA", "SNOW_GOLEM" -> "Ranged Spit";
            case "PIGLIN", "VINDICATOR", "WITHER_SKELETON", "ZOMBIFIED_PIGLIN" -> "Heavy Strike";
            case "PILLAGER", "SKELETON" -> "Arrow Shot";
            case "POLAR_BEAR", "WOLF" -> "Roar / Bite";
            case "SHULKER" -> "Levitation Cloud";
            case "SNIFFER" -> "Scent Pulse";
            case "SPIDER" -> "Web Snare";
            case "SQUID", "GLOW_SQUID" -> "Ink Cloud";
            case "STRIDER" -> "Heat Rush";
            case "VEX" -> "Ghost Dash";
            case "VILLAGER", "WANDERING_TRADER" -> "Bell Alarm";
            case "WARDEN" -> "Sonic Boom";
            case "WITCH" -> "Potion Restock";
            case "WITHER" -> "Wither Pulse";
            case "ZOMBIE" -> "Hunger Wave";
            case "ILLUSIONER" -> "Blindness Trick";
            default -> "Vanilla Mob Skill";
        };
    }

    private long abilityCooldown(String mob) {
        return 8000L;
    }
    private void incrementStat(UUID id, String key, int amount) {
        String path = "players." + id;
        stats.set(path + ".name", nameOf(id));
        stats.set(path + "." + key, stats.getInt(path + "." + key, 0) + amount);
        try { stats.save(statsFile); }
        catch (IOException ex) { plugin.getLogger().warning("Could not save Mob Hunt stats: " + ex.getMessage()); }
    }

    private void openStats(Player player) {
        String path = "players." + player.getUniqueId();
        Inventory inv = Bukkit.createInventory(null, 27, STATS_TITLE);
        inv.setItem(10, named(Material.DIAMOND, ChatColor.GREEN + "Match Wins", "Wins: " + stats.getInt(path + ".matchWins", 0)));
        inv.setItem(12, named(Material.IRON_SWORD, ChatColor.RED + "Eliminations", "Eliminations: " + stats.getInt(path + ".eliminations", 0)));
        inv.setItem(14, named(Material.CLOCK, ChatColor.AQUA + "Matches Played", "Matches: " + stats.getInt(path + ".matchesPlayed", 0)));
        inv.setItem(16, named(Material.NETHER_STAR, ChatColor.LIGHT_PURPLE + "Round Wins", "Rounds: " + stats.getInt(path + ".roundWins", 0)));
        player.openInventory(inv);
    }

    private void openSettings(Player player) {
        Inventory inv = Bukkit.createInventory(null, 27, SETTINGS_TITLE);
        String base = "mobhunt.player-settings." + player.getUniqueId() + ".";
        boolean particles = plugin.getConfig().getBoolean(base + "particles", true);
        boolean sounds = plugin.getConfig().getBoolean(base + "sounds", true);
        inv.setItem(11, named(particles ? Material.GLOWSTONE_DUST : Material.GRAY_DYE, ChatColor.YELLOW + "Ability Particles: " + (particles ? "ON" : "OFF"), "Click to toggle ability particles."));
        inv.setItem(13, named(usesSwapHands(player) ? Material.FEATHER : Material.ENDER_PEARL,
                ChatColor.LIGHT_PURPLE + "Ability Trigger: " + (usesSwapHands(player) ? "F / Swap Hands" : "Right Click"),
                "Click to switch between F and right-click."));
        inv.setItem(15, named(sounds ? Material.NOTE_BLOCK : Material.GRAY_DYE, ChatColor.AQUA + "Ability Sounds: " + (sounds ? "ON" : "OFF"), "Click to toggle ability sounds."));
        inv.setItem(22, named(Material.BARRIER, ChatColor.RED + "Close", "Close settings."));
        player.openInventory(inv);
    }

    private void createPracticeWorld() {
        practiceWorld = Bukkit.getWorld(PRACTICE_WORLD_NAME);
        if (practiceWorld == null) {
            WorldCreator creator = new WorldCreator(PRACTICE_WORLD_NAME);
            creator.type(WorldType.FLAT);
            creator.generateStructures(false);
            practiceWorld = Bukkit.createWorld(creator);
        }
        if (practiceWorld == null) {
            plugin.getLogger().warning("Mob Hunt practice world could not be created.");
            return;
        }
        practiceWorld.setGameRule(GameRule.DO_MOB_SPAWNING, false);
        practiceWorld.setGameRule(GameRule.DO_DAYLIGHT_CYCLE, false);
        practiceWorld.setGameRule(GameRule.DO_WEATHER_CYCLE, false);
        practiceWorld.setTime(6000L);
        practiceWorld.setStorm(false);
        int y = Math.max(80, practiceWorld.getMinHeight() + 10);
        for (int x = -18; x <= 18; x++) {
            for (int z = -18; z <= 18; z++) {
                practiceWorld.getBlockAt(x, y - 1, z).setType(Material.SMOOTH_STONE, false);
                for (int h = 0; h < 8; h++) practiceWorld.getBlockAt(x, y + h, z).setType(Material.AIR, false);
            }
        }
        practiceWorld.setSpawnLocation(0, y, 0);
        practiceWorld.getWorldBorder().setCenter(0.5, 0.5);
        practiceWorld.getWorldBorder().setSize(64.0);
    }

    private Location safePracticeSpawn() {
        practiceWorld.getChunkAt(0, 0).load(true);
        int y = Math.max(80, practiceWorld.getMinHeight() + 10);
        for (int x = -2; x <= 2; x++) {
            for (int z = -2; z <= 2; z++) {
                practiceWorld.getBlockAt(x, y - 1, z).setType(Material.SMOOTH_STONE, false);
                for (int dy = 0; dy < 4; dy++) {
                    practiceWorld.getBlockAt(x, y + dy, z).setType(Material.AIR, false);
                }
            }
        }
        practiceWorld.setSpawnLocation(0, y, 0);
        return new Location(practiceWorld, 0.5, y, 0.5);
    }

    private void startPractice(Player player) {
        if (practiceWorld == null) {
            player.sendMessage(PREFIX + ChatColor.RED + "Practice world is unavailable.");
            return;
        }
        if (match != null || queue.contains(player.getUniqueId())) {
            player.sendMessage(PREFIX + ChatColor.RED + "Leave the match queue or wait for the current match to finish first.");
            return;
        }
        UUID id = player.getUniqueId();
        if (practiceSessions.containsKey(id)) {
            openMobPicker(player, "");
            return;
        }
        practiceSnapshots.put(id, new PlayerSnapshot(player));
        Match session = new Match();
        session.players.add(id);
        session.aliveHiders.add(id);
        practiceSessions.put(id, session);
        player.closeInventory();
        Location safePracticeSpawn = safePracticeSpawn();
        player.teleport(safePracticeSpawn);
        player.setFallDistance(0f);
        player.getInventory().clear();
        player.getInventory().setArmorContents(null);
        player.setGameMode(GameMode.SURVIVAL);
        player.setHealth(player.getAttribute(Attribute.MAX_HEALTH).getValue());
        player.setFoodLevel(20);
        player.setAllowFlight(false);
        player.setFlying(false);
        player.getInventory().setItem(8, named(Material.NETHER_STAR, ChatColor.GREEN + "Mob Ability", "Right-click or use your configured key"));
        player.sendTitle(ChatColor.LIGHT_PURPLE + "MOB HUNT PRACTICE", ChatColor.GRAY + "Choose a mob to test its traits", 5, 45, 10);
        openMobPicker(player, "");
    }

    private void leavePractice(Player player) {
        UUID id = player.getUniqueId();
        Match session = practiceSessions.remove(id);
        PlayerSnapshot snapshot = practiceSnapshots.remove(id);
        searchingMob.remove(id);
        DisguiseAPI.undisguiseToAll(player);
        for (PotionEffect effect : player.getActivePotionEffects()) player.removePotionEffect(effect.getType());
        player.setAllowFlight(false);
        player.setFlying(false);
        player.setWalkSpeed(0.2f);
        player.setFlySpeed(0.1f);
        if (snapshot != null) snapshot.restoreAtLobby(player, lobby, plugin);
        else if (plugin instanceof NebulaCore core) core.returnPlayerToLobby(player);
        player.sendMessage(PREFIX + ChatColor.GREEN + "You left Mob Hunt practice.");
    }

    private void openPracticeGuide(Player player) {
        Inventory inv = Bukkit.createInventory(null, 27, ChatColor.DARK_PURPLE + "Mob Hunt Practice");
        inv.setItem(11, named(Material.SPAWNER, ChatColor.GREEN + "Ability Training", "Use /mobhunt join to enter a live test match.", "Abilities are available to hiders during a round.", "Use /mobhunt settings to customize effects."));
        inv.setItem(15, named(Material.BOOK, ChatColor.AQUA + "Vanilla Mob Traits", "Wither Skeleton: hits apply Wither", "Bee: flight and poison sting • Cave Spider: poison", "Enderman: short-range teleport", "Witch: full inventory of splash potions", "Spider: wall climbing • Stray: slowness on hit", "Husk: hunger on hit • Shulker: levitation on hit", "Villager: no special power"));
        player.openInventory(inv);
    }

    private void cycleSpectator(Player player) {
        Match active = match;
        if (active == null || !active.players.contains(player.getUniqueId()) || active.aliveHiders.contains(player.getUniqueId()) || player.getGameMode() != GameMode.SPECTATOR) {
            player.sendMessage(PREFIX + ChatColor.RED + "Spectator cycling is available after you are eliminated.");
            return;
        }
        List<UUID> targets = new ArrayList<>(active.aliveHiders);
        if (targets.isEmpty()) { player.sendMessage(PREFIX + "No active hiders to spectate."); return; }
        int index = (spectatorTargets.getOrDefault(player.getUniqueId(), -1) + 1) % targets.size();
        spectatorTargets.put(player.getUniqueId(), index);
        Player target = Bukkit.getPlayer(targets.get(index));
        if (target != null) {
            player.setSpectatorTarget(target);
            player.sendMessage(PREFIX + ChatColor.AQUA + "Spectating " + target.getName() + " • /mobhunt spectate to switch");
        }
    }

    private void openAbilityGui(Player player) {
        Match active = practiceSessions.getOrDefault(player.getUniqueId(), match);
        if (active == null || (!practiceSessions.containsKey(player.getUniqueId()) && !active.aliveHiders.contains(player.getUniqueId()))) return;
        String mob = active.mobForms.getOrDefault(player.getUniqueId(), "PIG");
        long remain = Math.max(0L, active.abilityReadyAt.getOrDefault(player.getUniqueId(), 0L) - System.currentTimeMillis());
        Inventory inv = Bukkit.createInventory(null, 27, ABILITY_TITLE);
        inv.setItem(11, named(Material.NETHER_STAR, ChatColor.GREEN + "Use " + abilityName(mob), "Mob: " + pretty(mob), remain == 0 ? "Ready now!" : "Cooldown: " + (remain / 1000.0) + "s"));
        inv.setItem(15, named(Material.CLOCK, ChatColor.AQUA + "Cooldown Status", remain == 0 ? "Ability ready" : "Available in " + (remain / 1000.0) + " seconds"));
        player.openInventory(inv);
    }
    private boolean hunterInRange(Player player, Player hunter, double range) {
        return hunter != null && hunter.isOnline() && hunter.getWorld().equals(player.getWorld())
                && hunter.getLocation().distanceSquared(player.getLocation()) <= range * range;
    }

    private void pushHunter(Player player, Player hunter, double range, double damage, double power, double lift) {
        if (!hunterInRange(player, hunter, range)) return;
        if (damage > 0.0) hunter.damage(damage, player);
        org.bukkit.util.Vector push = hunter.getLocation().toVector().subtract(player.getLocation().toVector());
        if (push.lengthSquared() > 0.001) hunter.setVelocity(push.normalize().multiply(power).setY(lift));
    }

    private void useMobAbility(Player player, Match active) {
        UUID id = player.getUniqueId();
        String mob = active.mobForms.getOrDefault(id, "PIG");
        long now = System.currentTimeMillis(), readyAt = active.abilityReadyAt.getOrDefault(id, 0L);
        if (now < readyAt) {
            player.sendMessage(PREFIX + ChatColor.RED + "Ability cooldown: " + ((readyAt - now + 999) / 1000) + "s.");
            openAbilityGui(player);
            return;
        }
        active.abilityReadyAt.put(id, now + abilityCooldown(mob));
        Player hunter = active.hunter == null ? null : Bukkit.getPlayer(active.hunter);
        Location at = player.getLocation();
        boolean close = hunterInRange(player, hunter, 16.0);
        switch (mob) {
            case "ALLAY", "BAT", "PARROT" -> {
                player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 80, 1, true, true, true));
                if (close) hunter.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, 80, 0, true, true, true));
                player.getWorld().spawnParticle(org.bukkit.Particle.END_ROD, at.clone().add(0, 1, 0), 32, 1.0, 0.8, 1.0, 0.04);
            }
            case "HAPPY_GHAST" -> {
                player.setAllowFlight(true);
                player.setFlying(true);
                player.addPotionEffect(new PotionEffect(PotionEffectType.SLOW_FALLING, 100, 0, true, true, true));
                player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 100, 0, true, true, true));
            }
            case "COPPER_GOLEM" -> {
                player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 80, 1, true, true, true));
                if (hunterInRange(player, hunter, 24.0)) hunter.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, 60, 0, true, true, true));
                player.getWorld().playSound(at, org.bukkit.Sound.BLOCK_STONE_BUTTON_CLICK_ON, 0.9f, 1.4f);
                player.getWorld().spawnParticle(org.bukkit.Particle.CRIT, at.clone().add(0, 1, 0), 24, 0.5, 0.5, 0.5, 0.03);
            }
            case "CREAKING" -> {
                player.addPotionEffect(new PotionEffect(PotionEffectType.INVISIBILITY, 60, 0, true, false, true));
                player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 80, 1, true, true, true));
                if (hunterInRange(player, hunter, 10.0)) hunter.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, 40, 0, true, true, true));
                player.getWorld().spawnParticle(org.bukkit.Particle.CLOUD, at.clone().add(0, 1, 0), 24, 0.5, 0.5, 0.5, 0.02);
            }
            case "ARMADILLO", "TURTLE" -> {
                player.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, 100, 1, true, true, true));
                player.getWorld().spawnParticle(org.bukkit.Particle.CLOUD, at, 24, 0.7, 0.3, 0.7, 0.02);
            }
            case "SHEEP" -> {
                player.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, 70, 0, true, true, true));
                player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 50, 1, true, true, true));
                player.getWorld().spawnParticle(org.bukkit.Particle.CLOUD, at, 24, 0.6, 0.4, 0.6, 0.03);
            }
            case "AXOLOTL" -> {
                player.setFireTicks(0);
                player.removePotionEffect(PotionEffectType.POISON);
                player.removePotionEffect(PotionEffectType.WITHER);
                player.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, 100, 1, true, true, true));
                if (close) hunter.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 50, 0, true, true, true));
            }
            case "COW" -> {
                for (PotionEffectType type : List.of(PotionEffectType.POISON, PotionEffectType.WITHER,
                        PotionEffectType.SLOWNESS, PotionEffectType.WEAKNESS, PotionEffectType.BLINDNESS)) {
                    player.removePotionEffect(type);
                }
                player.setFireTicks(0);
                player.getWorld().spawnParticle(org.bukkit.Particle.COMPOSTER, at.clone().add(0, 1, 0), 18, 0.4, 0.5, 0.4, 0.02);
            }
            case "MOOSHROOM" -> {
                player.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, 120, 1, true, true, true));
                player.getWorld().spawnParticle(org.bukkit.Particle.HEART, at.clone().add(0, 1, 0), 8, 0.5, 0.5, 0.5, 0.02);
            }
            case "BEE" -> {
                if (close) {
                    hunter.addPotionEffect(new PotionEffect(PotionEffectType.POISON, 100, 0, true, true, true));
                    hunter.damage(2.0, player);
                } else player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 60, 1, true, true, true));
            }
            case "BLAZE" -> {
                SmallFireball fireball = player.launchProjectile(SmallFireball.class);
                fireball.setIsIncendiary(false);
                fireball.setYield(0f);
                player.getWorld().playSound(at, org.bukkit.Sound.ENTITY_BLAZE_SHOOT, 1f, 1f);
            }
            case "PHANTOM" -> {
                player.addPotionEffect(new PotionEffect(PotionEffectType.SLOW_FALLING, 50, 0, true, true, true));
                player.setVelocity(player.getLocation().getDirection().normalize().multiply(0.9).setY(-0.35));
                pushHunter(player, hunter, 12.0, 4.0, 0.95, 0.35);
                player.getWorld().spawnParticle(org.bukkit.Particle.CLOUD, at.clone().add(0, 1, 0), 28, 0.6, 0.5, 0.6, 0.03);
            }
            case "GHAST" -> {
                Fireball fireball = player.launchProjectile(Fireball.class);
                fireball.setIsIncendiary(false);
                fireball.setYield(0f);
            }
            case "BREEZE" -> {
                pushHunter(player, hunter, 14.0, 2.0, 1.35, 0.55);
                player.getWorld().spawnParticle(org.bukkit.Particle.CLOUD, at.clone().add(0, 1, 0), 45, 1.0, 0.7, 1.0, 0.08);
            }
            case "CAMEL", "DONKEY", "HORSE", "MULE", "PIG", "PANDA" -> {
                org.bukkit.util.Vector dash = player.getLocation().getDirection().normalize().multiply(mob.equals("PANDA") ? 0.9 : 0.75);
                player.setVelocity(dash.setY(0.42));
                player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 50, 1, true, true, true));
                if (mob.equals("PANDA")) pushHunter(player, hunter, 5.0, 2.0, 0.8, 0.25);
            }
            case "CAT", "OCELOT", "FOX" -> {
                player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 100, 1, true, true, true));
                player.addPotionEffect(new PotionEffect(PotionEffectType.INVISIBILITY, 35, 0, true, false, true));
                player.addPotionEffect(new PotionEffect(PotionEffectType.JUMP_BOOST, 60, 1, true, true, true));
            }
            case "CHICKEN" -> {
                player.addPotionEffect(new PotionEffect(PotionEffectType.SLOW_FALLING, 100, 0, true, true, true));
                player.setVelocity(player.getVelocity().setY(0.65));
                player.getWorld().spawnParticle(org.bukkit.Particle.CLOUD, at.clone().add(0, 1, 0), 24, 0.5, 0.5, 0.5, 0.04);
            }
            case "CREEPER" -> {
                if (close) {
                    hunter.damage(5.0, player);
                    pushHunter(player, hunter, 16.0, 0.0, 1.0, 0.35);
                }
                player.getWorld().spawnParticle(org.bukkit.Particle.EXPLOSION, at.clone().add(0, 1, 0), 1);
                player.getWorld().playSound(at, org.bukkit.Sound.ENTITY_GENERIC_EXPLODE, 0.8f, 1.4f);
            }
            case "DOLPHIN", "NAUTILUS", "TADPOLE" -> {
                player.addPotionEffect(new PotionEffect(PotionEffectType.WATER_BREATHING, 120, 0, true, true, true));
                player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 100, mob.equals("TADPOLE") ? 0 : 1, true, true, true));
                player.getWorld().spawnParticle(org.bukkit.Particle.BUBBLE, at.clone().add(0, 1, 0), 24, 0.6, 0.6, 0.6, 0.03);
            }
            case "ENDERMAN" -> {
                Location origin = player.getLocation();
                Location destination = null;
                for (int attempt = 0; attempt < 18; attempt++) {
                    double angle = random.nextDouble() * Math.PI * 2.0;
                    double distance = 5.0 + random.nextDouble() * 5.0;
                    int x = origin.getBlockX() + (int) Math.round(Math.cos(angle) * distance);
                    int z = origin.getBlockZ() + (int) Math.round(Math.sin(angle) * distance);
                    for (int dy = 2; dy >= -2; dy--) {
                        Location candidate = new Location(origin.getWorld(), x + 0.5, origin.getBlockY() + dy, z + 0.5,
                                origin.getYaw(), origin.getPitch());
                        if (candidate.getBlock().isPassable() && candidate.clone().add(0, 1, 0).getBlock().isPassable()
                                && candidate.clone().subtract(0, 1, 0).getBlock().getType().isSolid()) {
                            destination = candidate;
                            break;
                        }
                    }
                    if (destination != null) break;
                }
                if (destination == null) {
                    active.abilityReadyAt.put(id, System.currentTimeMillis());
                    player.sendMessage(PREFIX + ChatColor.RED + "No safe teleport spot nearby.");
                    return;
                }
                player.getWorld().spawnParticle(org.bukkit.Particle.PORTAL, origin.clone().add(0, 1, 0), 28, 0.45, 0.7, 0.45, 0.2);
                player.teleport(destination);
                player.getWorld().playSound(destination, org.bukkit.Sound.ENTITY_ENDERMAN_TELEPORT, 0.9f, 1.1f);
                player.getWorld().spawnParticle(org.bukkit.Particle.PORTAL, destination.clone().add(0, 1, 0), 28, 0.45, 0.7, 0.45, 0.2);
            }
            case "ENDERMITE", "SILVERFISH" -> {
                player.addPotionEffect(new PotionEffect(PotionEffectType.INVISIBILITY, 45, 0, true, false, true));
                player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 100, 1, true, true, true));
                player.getWorld().spawnParticle(org.bukkit.Particle.CRIT, at, 18, 0.4, 0.4, 0.4, 0.03);
            }
            case "EVOKER" -> {
                if (close) {
                    hunter.damage(4.0, player);
                    hunter.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 60, 0, true, true, true));
                }
                player.getWorld().spawnParticle(org.bukkit.Particle.CRIT, at.clone().add(0, 0.2, 0), 30, 0.8, 0.1, 0.8, 0.03);
                player.getWorld().playSound(at, org.bukkit.Sound.ENTITY_EVOKER_CAST_SPELL, 1f, 1f);
            }
            case "ILLUSIONER" -> {
                if (close) hunter.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, 50, 0, true, true, true));
                player.addPotionEffect(new PotionEffect(PotionEffectType.INVISIBILITY, 50, 0, true, false, true));
                player.getWorld().spawnParticle(org.bukkit.Particle.CLOUD, at, 28, 0.6, 0.6, 0.6, 0.02);
            }
            case "FROG", "RABBIT", "SLIME", "MAGMA_CUBE" -> {
                player.addPotionEffect(new PotionEffect(PotionEffectType.JUMP_BOOST, 80, 2, true, true, true));
                player.setVelocity(player.getVelocity().setY(0.82));
                if (mob.equals("MAGMA_CUBE")) player.addPotionEffect(new PotionEffect(PotionEffectType.FIRE_RESISTANCE, 100, 0, true, true, true));
                if (mob.equals("FROG") && close) hunter.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 60, 0, true, true, true));
            }
            case "GOAT", "HOGLIN", "RAVAGER", "ZOGLIN" -> {
                org.bukkit.util.Vector dash = player.getLocation().getDirection().normalize().multiply(0.85);
                player.setVelocity(dash.setY(0.35));
                pushHunter(player, hunter, 7.0, mob.equals("RAVAGER") ? 5.0 : 3.0, mob.equals("RAVAGER") ? 1.3 : 1.0, 0.5);
                player.getWorld().playSound(at, org.bukkit.Sound.ENTITY_GOAT_RAM_IMPACT, 0.9f, 0.8f);
            }
            case "GUARDIAN" -> {
                if (close) {
                    hunter.damage(4.0, player);
                    hunter.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 60, 0, true, true, true));
                    hunter.getWorld().spawnParticle(org.bukkit.Particle.CRIT, hunter.getEyeLocation(), 18, 0.25, 0.25, 0.25, 0.02);
                }
            }
            case "IRON_GOLEM" -> {
                pushHunter(player, hunter, 8.0, 5.0, 1.25, 0.75);
                player.getWorld().spawnParticle(org.bukkit.Particle.CLOUD, at, 35, 1.0, 0.2, 1.0, 0.06);
            }
            case "LLAMA", "SNOW_GOLEM" -> {
                org.bukkit.entity.Snowball spit = player.launchProjectile(org.bukkit.entity.Snowball.class);
                spit.setVelocity(player.getLocation().getDirection().normalize().multiply(1.5));
            }
            case "PIGLIN", "VINDICATOR", "WITHER_SKELETON", "ZOMBIFIED_PIGLIN" -> {
                player.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, 50, 0, true, true, true));
                pushHunter(player, hunter, 5.0, 3.0, 0.8, 0.25);
            }
            case "PILLAGER", "SKELETON" -> {
                org.bukkit.entity.Arrow arrow = player.launchProjectile(org.bukkit.entity.Arrow.class);
                arrow.setDamage(3.0);
                arrow.setPickupStatus(org.bukkit.entity.AbstractArrow.PickupStatus.DISALLOWED);
            }
            case "POLAR_BEAR" -> {
                if (close) hunter.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 80, 1, true, true, true));
                pushHunter(player, hunter, 7.0, 2.0, 0.75, 0.2);
            }
            case "SHULKER" -> {
                if (close) {
                    hunter.addPotionEffect(new PotionEffect(PotionEffectType.LEVITATION, 100, 0, true, true, true));
                    hunter.getWorld().spawnParticle(org.bukkit.Particle.CLOUD, hunter.getLocation().add(0, 1, 0), 45, 0.7, 0.8, 0.7, 0.03);
                    hunter.getWorld().playSound(hunter.getLocation(), org.bukkit.Sound.ENTITY_SHULKER_SHOOT, 1f, 0.8f);
                } else {
                    active.abilityReadyAt.put(id, System.currentTimeMillis());
                    player.sendMessage(PREFIX + ChatColor.RED + "The hunter is too far away.");
                    return;
                }
            }
            case "SNIFFER" -> {
                if (close) hunter.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, 100, 0, true, true, true));
                player.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, 60, 0, true, true, true));
                player.getWorld().spawnParticle(org.bukkit.Particle.COMPOSTER, at.clone().add(0, 1, 0), 28, 0.6, 0.5, 0.6, 0.02);
            }
            case "SPIDER" -> {
                if (close) hunter.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 80, 1, true, true, true));
                player.getWorld().spawnParticle(org.bukkit.Particle.CLOUD, at.clone().add(0, 1, 0), 26, 0.8, 0.5, 0.8, 0.02);
            }
            case "SQUID", "GLOW_SQUID" -> {
                if (close) hunter.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, 60, 0, true, true, true));
                player.getWorld().spawnParticle(org.bukkit.Particle.SQUID_INK, at.clone().add(0, 1, 0), 36, 0.7, 0.8, 0.7, 0.02);
            }
            case "STRIDER" -> {
                player.addPotionEffect(new PotionEffect(PotionEffectType.FIRE_RESISTANCE, 120, 0, true, true, true));
                player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 80, 1, true, true, true));
            }
            case "VEX" -> {
                player.addPotionEffect(new PotionEffect(PotionEffectType.INVISIBILITY, 60, 0, true, false, true));
                player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 80, 1, true, true, true));
                player.setVelocity(player.getLocation().getDirection().normalize().multiply(0.65).setY(0.25));
            }
            case "VILLAGER", "WANDERING_TRADER" -> {
                if (hunterInRange(player, hunter, 24.0)) hunter.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, 100, 0, true, true, true));
                player.getWorld().playSound(at, org.bukkit.Sound.BLOCK_BELL_USE, 1f, 1.4f);
                player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 50, 0, true, true, true));
            }
            case "WARDEN" -> {
                player.getWorld().playSound(at, org.bukkit.Sound.ENTITY_WARDEN_SONIC_CHARGE, 1.2f, 0.8f);
                if (hunterInRange(player, hunter, 10.0)) {
                    Location end = hunter.getEyeLocation();
                    org.bukkit.util.Vector line = end.toVector().subtract(player.getEyeLocation().toVector());
                    double length = line.length();
                    if (length > 0.01) {
                        org.bukkit.util.Vector step = line.normalize().multiply(0.65);
                        Location point = player.getEyeLocation();
                        for (double d = 0; d < length; d += 0.65) {
                            player.getWorld().spawnParticle(org.bukkit.Particle.SONIC_BOOM, point, 1, 0, 0, 0, 0);
                            point.add(step);
                        }
                    }
                    hunter.damage(6.0, player);
                    pushHunter(player, hunter, 10.0, 0.0, 0.8, 0.25);
                }
                player.getWorld().playSound(at, org.bukkit.Sound.ENTITY_WARDEN_SONIC_BOOM, 1f, 1f);
                player.getWorld().spawnParticle(org.bukkit.Particle.SCULK_SOUL, at.clone().add(0, 1, 0), 18, 0.45, 0.5, 0.45, 0.03);
            }
            case "WITCH" -> giveWitchPotions(player);
            case "WOLF" -> {
                if (close) {
                    hunter.damage(3.0, player);
                    hunter.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 40, 0, true, true, true));
                }
                player.getWorld().playSound(at, org.bukkit.Sound.ENTITY_WOLF_GROWL, 0.8f, 1.2f);
            }
            case "WITHER" -> {
                if (close) {
                    hunter.addPotionEffect(new PotionEffect(PotionEffectType.WITHER, 100, 0, true, true, true));
                    hunter.damage(4.0, player);
                }
                player.getWorld().spawnParticle(org.bukkit.Particle.SMOKE, at.clone().add(0, 1, 0), 28, 0.7, 0.7, 0.7, 0.03);
            }
            case "ENDER_DRAGON" -> {
                pushHunter(player, hunter, 16.0, 6.0, 1.35, 0.65);
                player.getWorld().spawnParticle(org.bukkit.Particle.DRAGON_BREATH, at.clone().add(0, 1, 0), 30, 0.8, 0.6, 0.8, 0.02);
            }
            case "ZOMBIE" -> {
                if (close) hunter.addPotionEffect(new PotionEffect(PotionEffectType.HUNGER, 120, 0, true, true, true));
                player.getWorld().spawnParticle(org.bukkit.Particle.SMOKE, at.clone().add(0, 1, 0), 18, 0.5, 0.5, 0.5, 0.02);
            }
            default -> {
                player.sendMessage(PREFIX + ChatColor.RED + "This mob's vanilla ability is not available in this build.");
                active.abilityReadyAt.put(id, System.currentTimeMillis());
                return;
            }
        }
        if (plugin.getConfig().getBoolean("mobhunt.player-settings." + id + ".particles", true)) {
            player.getWorld().spawnParticle(org.bukkit.Particle.ENCHANT, player.getLocation().add(0, 1, 0), 14, 0.45, 0.5, 0.45, 0.16);
        }
        if (plugin.getConfig().getBoolean("mobhunt.player-settings." + id + ".sounds", true)) {
            player.playSound(player.getLocation(), org.bukkit.Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.55f, 1.4f);
        }
        player.sendMessage(PREFIX + ChatColor.GREEN + abilityName(mob) + " used!");
    }

    private boolean usesSwapHands(Player player) {
        return plugin.getConfig().getString("mobhunt.player-settings." + player.getUniqueId() + ".trigger", "RIGHT_CLICK")
                .equalsIgnoreCase("SWAP_HANDS");
    }

    @EventHandler
    public void onAbilityKey(PlayerSwapHandItemsEvent event) {
        Player player = event.getPlayer();
        Match active = practiceSessions.getOrDefault(player.getUniqueId(), match);
        if (active == null || (!practiceSessions.containsKey(player.getUniqueId()) && !active.aliveHiders.contains(player.getUniqueId())) || !usesSwapHands(player)) return;
        event.setCancelled(true);
        useMobAbility(player, active);
    }

    @EventHandler
    public void onAbilityItem(PlayerInteractEvent event) {
        ItemStack item = event.getItem();
        Player player = event.getPlayer();
        Match active = practiceSessions.getOrDefault(player.getUniqueId(), match);
        if (active == null || (!practiceSessions.containsKey(player.getUniqueId()) && !active.aliveHiders.contains(player.getUniqueId()))
                || !event.getAction().isRightClick() || usesSwapHands(player)) return;
        boolean blankHand = item == null || item.getType().isAir();
        boolean abilityItem = item != null && item.hasItemMeta()
                && item.getItemMeta().getDisplayName() != null
                && ChatColor.stripColor(item.getItemMeta().getDisplayName()).equals("Mob Ability");
        if (!blankHand && !abilityItem) return;
        event.setCancelled(true);
        useMobAbility(player, active);
    }
    @EventHandler
    public void onAbilityGuiClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player) || !event.getView().getTitle().equals(ABILITY_TITLE)) return;
        event.setCancelled(true);
        if (event.getRawSlot() != 11) return;
        Match active = practiceSessions.getOrDefault(player.getUniqueId(), match);
        if (active == null || (!practiceSessions.containsKey(player.getUniqueId()) && !active.aliveHiders.contains(player.getUniqueId()))) return;
        player.closeInventory(); useMobAbility(player, active);
    }

    private void updateProximityWarnings(Match active) {
        Player hunter = Bukkit.getPlayer(active.hunter);
        if (hunter == null || !hunter.isOnline() || !hunter.getWorld().equals(world)) return;
        for (UUID id : active.aliveHiders) {
            Player hider = Bukkit.getPlayer(id);
            if (hider == null || !hider.isOnline() || !hider.getWorld().equals(world)) continue;
            double distance = hunter.getLocation().distanceSquared(hider.getLocation());
            if (distance <= 12.25) {
                hider.sendActionBar(ChatColor.RED + "" + ChatColor.BOLD + "HUNTER VERY CLOSE!");
                if (plugin.getConfig().getBoolean("mobhunt.player-settings." + id + ".sounds", true))
                    hider.playSound(hider.getLocation(), org.bukkit.Sound.BLOCK_NOTE_BLOCK_BASS, 0.35f, 0.65f);
            } else if (distance <= 100) hider.sendActionBar(ChatColor.GOLD + "Hunter is nearby...");
        }
    }

    private void updateHunterCompass(Match active) {
        Player hunter = Bukkit.getPlayer(active.hunter);
        if (hunter == null || !hunter.isOnline() || !hunter.getWorld().equals(world) || active.secondsLeft > 30) return;
        ItemStack tracker = named(Material.COMPASS, ChatColor.AQUA + "Hider Tracker",
                "Points toward the nearest hider • Final 30 seconds");
        hunter.getInventory().setItem(1, tracker);
        Player nearest = null;
        double distance = Double.MAX_VALUE;
        for (UUID id : active.aliveHiders) {
            Player hider = Bukkit.getPlayer(id);
            if (hider == null || !hider.isOnline() || !hider.getWorld().equals(world)) continue;
            double d = hunter.getLocation().distanceSquared(hider.getLocation());
            if (d < distance) { distance = d; nearest = hider; }
        }
        if (nearest != null) hunter.setCompassTarget(nearest.getLocation());
    }

    private void endRound(Match active, boolean hunterWon) {
        if (match != active || active.roundEnded || active.ending) return;
        active.roundEnded = true;
        active.cancelRoundTasks();
        if (hunterWon) {
            active.scores.merge(active.hunter, 1, Integer::sum);
            incrementStat(active.hunter, "roundWins", 1);
            broadcastToMatch(active, ChatColor.GOLD + nameOf(active.hunter) + " eliminated every hider and wins the round!");
        } else {
            for (UUID id : active.aliveHiders) { active.scores.merge(id, 1, Integer::sum); incrementStat(id, "roundWins", 1); }
            broadcastToMatch(active, ChatColor.GREEN + "Time is up! Every hider who stayed hidden earns a point.");
        }
        for (UUID id : active.players) {
            Player player = Bukkit.getPlayer(id);
            if (player != null && player.isOnline()) {
                DisguiseAPI.undisguiseToAll(player);
                player.setAllowFlight(false);
                player.setFlying(false);
                player.closeInventory();
                player.sendMessage(PREFIX + ChatColor.AQUA + "Scores: " + scoreLine(active));
            }
        }
        if (active.round >= ROUNDS) {
            finishMatch(active);
        } else {
            broadcastToMatch(active, ChatColor.LIGHT_PURPLE + "Next round begins in 5 seconds...");
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (match == active && !active.ending && active.roundEnded) startRound(active);
            }, 100L);
        }
    }

    private void finishMatch(Match active) {
        if (active.ending) return;
        active.ending = true;
        active.cancelRoundTasks();
        clearMatchRoleTags(active);
        int high = active.scores.values().stream().mapToInt(Integer::intValue).max().orElse(0);
        List<UUID> winners = active.scores.entrySet().stream()
                .filter(entry -> entry.getValue() == high).map(Map.Entry::getKey).toList();
        String winnerNames = winners.stream().map(this::nameOf).collect(Collectors.joining(", "));
        for (UUID id : active.players) incrementStat(id, "matchesPlayed", 1);
        for (UUID id : winners) incrementStat(id, "matchWins", 1);
        broadcastToMatch(active, ChatColor.GOLD + "" + ChatColor.BOLD + "MOB HUNT WINNER: "
                + ChatColor.YELLOW + (winnerNames.isBlank() ? "No winner" : winnerNames)
                + ChatColor.GRAY + " • " + high + " point(s)");
        for (UUID id : active.players) {
            Player player = Bukkit.getPlayer(id);
            if (player == null || !player.isOnline()) continue;
            DisguiseAPI.undisguiseToAll(player);
            // Clear all temporary match state before restoring the lobby snapshot.
            for (PotionEffect effect : player.getActivePotionEffects()) player.removePotionEffect(effect.getType());
            player.setAllowFlight(false);
            player.setFlying(false);
            player.setWalkSpeed(0.2f);
            player.setFlySpeed(0.1f);
            if (plugin instanceof NebulaCore core) {
                // Use the network lobby flow, then verify the teleport actually
                // completed. The hunter gets the same guaranteed return as hiders.
                core.returnPlayerToLobby(player);
                UUID returningId = id;
                Bukkit.getScheduler().runTaskLater(plugin, () -> {
                    Player returning = Bukkit.getPlayer(returningId);
                    if (returning == null || !returning.isOnline()) return;
                    if (!returning.getWorld().equals(lobby.getWorld())
                            || returning.getLocation().distanceSquared(lobby) > 16.0) {
                        returning.teleport(lobby);
                        returning.sendMessage(PREFIX + ChatColor.GREEN + "You have been returned to the lobby.");
                    }
                    returning.setWalkSpeed(0.2f);
                    returning.setFlySpeed(0.1f);
                    returning.setAllowFlight(false);
                    returning.setFlying(false);
                    returning.updateInventory();
                }, 5L);
            } else {
                PlayerSnapshot snapshot = active.snapshots.get(id);
                if (snapshot != null) snapshot.restoreAtLobby(player, lobby, plugin);
                else player.teleport(lobby);
                player.updateInventory();
            }
            player.sendTitle(ChatColor.GOLD + "MOB HUNT OVER",
                    ChatColor.GRAY + "Winner: " + (winnerNames.isBlank() ? "No winner" : winnerNames), 5, 70, 15);
        }
        active.ending = true;
        match = null;
        // Keep the manually maintained village and player edits persistent between matches.
    }

    // Mob Hunt arenas are persistent player maps and are never regenerated
    // when a round or match ends.
    private void abortMatch(Match active, String reason) {
        if (active == null || active.ending) return;
        broadcastToMatch(active, ChatColor.RED + reason);
        finishMatch(active);
    }

    private void broadcastToMatch(Match active, String message) {
        for (UUID id : active.players) {
            Player player = Bukkit.getPlayer(id);
            if (player != null && player.isOnline()) player.sendMessage(PREFIX + message);
        }
    }

    private String scoreLine(Match active) {
        return active.players.stream().map(id -> nameOf(id) + ": " + active.scores.getOrDefault(id, 0))
                .collect(Collectors.joining("  |  "));
    }

    private String nameOf(UUID id) {
        Player player = Bukkit.getPlayer(id);
        return player == null ? "Disconnected player" : player.getName();
    }

    private Location randomVillageSpawn() {
        for (int attempt = 0; attempt < 40; attempt++) {
            int x = arenaCenterX + random.nextInt(73) - 36;
            int z = arenaCenterZ + random.nextInt(73) - 36;
            int y = world.getHighestBlockYAt(x, z) + 1;
            Block floor = world.getBlockAt(x, y - 1, z);
            if (floor.getType().isSolid() && !floor.isLiquid()
                    && world.getBiome(x, y, z).name().equals("PLAINS")
                    && world.getBlockAt(x, y, z).isEmpty()
                    && world.getBlockAt(x, y + 1, z).isEmpty()) {
                return new Location(world, x + 0.5, y, z + 0.5);
            }
        }
        return new Location(world, arenaCenterX + 0.5, arenaBaseY + 1.0, arenaCenterZ + 0.5);
    }

    private boolean canEditRoleTags(Player player) {
        String rank = plugin.getConfig().getString("ranks." + player.getUniqueId(), "MEMBER");
        return player.isOp() || player.hasPermission("nebulacore.admin") || player.hasPermission("nebula.admin")
                || "OWNER".equalsIgnoreCase(rank) || "ADMIN".equalsIgnoreCase(rank);
    }

    private void openRoleTagEditor(Player player) {
        if (!canEditRoleTags(player)) {
            player.sendMessage(PREFIX + ChatColor.RED + "Only Admins and the Owner can edit Mob Hunt role tags.");
            return;
        }
        String hiderName = plugin.getConfig().getString("mobhunt.role-tags.hider.name", "HIDER");
        String hunterName = plugin.getConfig().getString("mobhunt.role-tags.hunter.name", "HUNTER");
        String hiderColor = plugin.getConfig().getString("mobhunt.role-tags.hider.color", "&b");
        String hunterColor = plugin.getConfig().getString("mobhunt.role-tags.hunter.color", "&c");
        Inventory inv = Bukkit.createInventory(null, 27, ROLE_TAG_TITLE);
        inv.setItem(10, named(Material.NAME_TAG, NebulaHud.formatRankText(hiderColor) + "Hider name: " + hiderName,
                "Click to edit the Hider tag text"));
        inv.setItem(12, named(Material.CYAN_DYE, NebulaHud.formatRankText(hiderColor) + "Hider colour: " + hiderColor,
                "Click to cycle the Hider tag colour"));
        inv.setItem(14, named(Material.NAME_TAG, NebulaHud.formatRankText(hunterColor) + "Hunter name: " + hunterName,
                "Click to edit the Hunter tag text"));
        inv.setItem(16, named(Material.RED_DYE, NebulaHud.formatRankText(hunterColor) + "Hunter colour: " + hunterColor,
                "Click to cycle the Hunter tag colour"));
        inv.setItem(22, named(Material.BARRIER, ChatColor.RED + "Reset role tags", "Restore HIDER and HUNTER defaults"));
        player.openInventory(inv);
    }

    private void cycleRoleTagColor(Player player, String role) {
        List<String> colors = List.of("&0", "&1", "&2", "&3", "&4", "&5", "&6", "&7", "&8", "&9", "&a", "&b", "&c", "&d", "&e", "&f");
        String path = "mobhunt.role-tags." + role + ".color";
        String current = plugin.getConfig().getString(path, role.equals("hunter") ? "&c" : "&b");
        int index = colors.indexOf(current.toLowerCase(java.util.Locale.ROOT));
        plugin.getConfig().set(path, colors.get((index + 1) % colors.size()));
        plugin.saveConfig();
        refreshRoleTagDisplays();
        openRoleTagEditor(player);
    }

    private void refreshRoleTagDisplays() {
        if (plugin instanceof NebulaCore core) {
            for (Player online : Bukkit.getOnlinePlayers()) core.refreshRankDisplay(online);
        }
    }

    private void clearMatchRoleTags(Match active) {
        for (UUID id : active.players) plugin.getConfig().set("mobhunt.active-role." + id, null);
        plugin.saveConfig();
        refreshRoleTagDisplays();
    }

    @EventHandler
    public void onRoleTagChat(AsyncPlayerChatEvent event) {
        Player player = event.getPlayer();
        String role = pendingRoleTagEdits.remove(player.getUniqueId());
        if (role == null) return;
        event.setCancelled(true);
        String input = event.getMessage().trim();
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!canEditRoleTags(player)) {
                player.sendMessage(PREFIX + ChatColor.RED + "You no longer have permission to edit role tags.");
                return;
            }
            if (input.equalsIgnoreCase("cancel")) {
                player.sendMessage(PREFIX + "Role-tag edit cancelled.");
                openRoleTagEditor(player);
                return;
            }
            if (input.length() < 1 || input.length() > 12 || !input.matches("[A-Za-z0-9 _-]+")) {
                player.sendMessage(PREFIX + ChatColor.RED + "Use 1-12 letters, numbers, spaces, _ or -. Type again, or cancel.");
                pendingRoleTagEdits.put(player.getUniqueId(), role);
                return;
            }
            plugin.getConfig().set("mobhunt.role-tags." + role + ".name", input);
            plugin.saveConfig();
            refreshRoleTagDisplays();
            player.sendMessage(PREFIX + ChatColor.GREEN + role.toUpperCase(java.util.Locale.ROOT) + " tag name updated.");
            openRoleTagEditor(player);
        });
    }

    @EventHandler
    public void onRoleTagMenuDrag(org.bukkit.event.inventory.InventoryDragEvent event) {
        if (event.getView().getTitle().equals(ROLE_TAG_TITLE)) event.setCancelled(true);
    }

    @EventHandler
    public void onMenuClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        String title = event.getView().getTitle();
        if (title.equals(ROLE_TAG_TITLE)) {
            event.setCancelled(true);
            if (!(event.getWhoClicked() instanceof Player editor) || !canEditRoleTags(editor)) return;
            if (event.getRawSlot() == 10 || event.getRawSlot() == 14) {
                String role = event.getRawSlot() == 10 ? "hider" : "hunter";
                pendingRoleTagEdits.put(editor.getUniqueId(), role);
                editor.closeInventory();
                editor.sendMessage(PREFIX + "Type the new " + role.toUpperCase(java.util.Locale.ROOT) + " tag name in chat (1-12 characters). Type cancel to stop.");
            } else if (event.getRawSlot() == 12) cycleRoleTagColor(editor, "hider");
            else if (event.getRawSlot() == 16) cycleRoleTagColor(editor, "hunter");
            else if (event.getRawSlot() == 22) {
                plugin.getConfig().set("mobhunt.role-tags.hider.name", "HIDER");
                plugin.getConfig().set("mobhunt.role-tags.hider.color", "&b");
                plugin.getConfig().set("mobhunt.role-tags.hunter.name", "HUNTER");
                plugin.getConfig().set("mobhunt.role-tags.hunter.color", "&c");
                plugin.saveConfig();
                refreshRoleTagDisplays();
                openRoleTagEditor(editor);
            }
            return;
        }
        if (title.equals(SETTINGS_TITLE)) {
            event.setCancelled(true);
            String base = "mobhunt.player-settings." + player.getUniqueId() + ".";
            if (event.getRawSlot() == 11) plugin.getConfig().set(base + "particles", !plugin.getConfig().getBoolean(base + "particles", true));
            else if (event.getRawSlot() == 13) plugin.getConfig().set(base + "trigger",
                    usesSwapHands(player) ? "RIGHT_CLICK" : "SWAP_HANDS");
            else if (event.getRawSlot() == 15) plugin.getConfig().set(base + "sounds", !plugin.getConfig().getBoolean(base + "sounds", true));
            else if (event.getRawSlot() == 22) { player.closeInventory(); return; }
            plugin.saveConfig();
            openSettings(player);
            return;
        }
        if (title.equals(STATS_TITLE) || title.equals(ChatColor.DARK_PURPLE + "Mob Hunt Practice")) { event.setCancelled(true); return; }
        if (!title.equals(MENU_TITLE)) return;
        event.setCancelled(true);
        int slot = event.getRawSlot();
        if (slot == 11) {
            player.closeInventory();
            joinQueue(player);
        } else if (slot == 15) {
            player.closeInventory();
            leaveQueue(player);
        }
    }

    @EventHandler
    public void onNpcInteract(PlayerInteractEntityEvent event) {
        if (!(event.getRightClicked() instanceof Villager villager)) return;
        String id = villager.getPersistentDataContainer().get(npcKey, PersistentDataType.STRING);
        if (!"MOB_HUNT".equals(id)) return;
        event.setCancelled(true);
        openMenu(event.getPlayer());
    }

    @EventHandler
    public void onSpiderWallClimb(PlayerMoveEvent event) {
        Player player = event.getPlayer();
        Match active = practiceSessions.getOrDefault(player.getUniqueId(), match);
        if (active == null || active.roundEnded || !active.aliveHiders.contains(player.getUniqueId())) return;
        String mob = active.mobForms.get(player.getUniqueId());
        if (!"SPIDER".equals(mob) && !"CAVE_SPIDER".equals(mob)) return;
        Block feet = player.getLocation().getBlock();
        boolean touchingWall = false;
        for (BlockFace face : List.of(BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST)) {
            if (feet.getRelative(face).getType().isSolid()
                    || feet.getRelative(face).getRelative(BlockFace.UP).getType().isSolid()) {
                touchingWall = true;
                break;
            }
        }
        if (!touchingWall) return;
        org.bukkit.util.Vector velocity = player.getVelocity();
        if (velocity.getY() < 0.22) velocity.setY(0.22);
        player.setVelocity(velocity);
        if (random.nextInt(4) == 0) {
            player.getWorld().spawnParticle(org.bukkit.Particle.BLOCK,
                    player.getLocation().add(0, 0.7, 0), 3, 0.2, 0.25, 0.2,
                    feet.getRelative(BlockFace.DOWN).getBlockData());
        }
    }

    @EventHandler
    public void onHunterFreeze(PlayerMoveEvent event) {
        Match active = match;
        if (active == null || active.ending || !active.hunterLocked
                || !event.getPlayer().getUniqueId().equals(active.hunter)) return;
        Location from = event.getFrom();
        Location to = event.getTo();
        if (to == null) return;
        if (from.getX() != to.getX() || from.getY() != to.getY() || from.getZ() != to.getZ()) {
            event.setTo(new Location(from.getWorld(), from.getX(), from.getY(), from.getZ(), to.getYaw(), to.getPitch()));
        }
    }

    /**
     * Mob Hunt uses real Minecraft combat. The hunter can damage living hiders,
     * and hiders can damage the hunter with fists, weapons and projectiles.
     * Only friendly-fire and attacks from eliminated players are blocked.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onMobHuntCombatDamage(EntityDamageByEntityEvent event) {
        Match active = match;
        if (active == null || active.ending || active.roundEnded
                || !(event.getEntity() instanceof Player victim)) return;

        Player attacker = null;
        if (event.getDamager() instanceof Player player) attacker = player;
        else if (event.getDamager() instanceof Projectile projectile
                && projectile.getShooter() instanceof Player shooter) attacker = shooter;
        if (attacker == null || attacker.getUniqueId().equals(victim.getUniqueId())) return;

        UUID attackerId = attacker.getUniqueId();
        UUID victimId = victim.getUniqueId();
        if (!active.players.contains(attackerId) || !active.players.contains(victimId)) return;

        boolean hunterAttackingHider = attackerId.equals(active.hunter)
                && active.aliveHiders.contains(victimId);
        boolean hiderAttackingHunter = active.aliveHiders.contains(attackerId)
                && victimId.equals(active.hunter);

        if (hiderAttackingHunter) {
            applyVanillaMobHit(attacker, victim, active.mobForms.getOrDefault(attackerId, "PIG"));
            return; // Keep the normal vanilla damage value.
        }
        if (!hunterAttackingHider) {
            event.setCancelled(true); // No friendly fire or attacks by eliminated players.
        }
        // Hunter-to-hider hits are intentionally left uncancelled so armor,
        // weapon enchantments, knockback and normal health damage all work.
    }

    /**
     * Witch splash potions are combat items. During a match, let them affect
     * only the opposing hunter; they must not poison or harm other hiders.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onWitchPotionSplash(org.bukkit.event.entity.PotionSplashEvent event) {
        Match active = match;
        if (active == null || active.ending || active.roundEnded) return;
        if (!(event.getPotion().getShooter() instanceof Player thrower)
                || !active.aliveHiders.contains(thrower.getUniqueId())) return;
        for (org.bukkit.entity.LivingEntity affected : event.getAffectedEntities()) {
            if (!(affected instanceof Player target) || !target.getUniqueId().equals(active.hunter)) {
                event.setIntensity(affected, 0.0);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onMobHuntShulkerHit(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Player hider)) return;
        Player hunter = null;
        if (event.getDamager() instanceof Player direct) hunter = direct;
        else if (event.getDamager() instanceof Projectile projectile && projectile.getShooter() instanceof Player shooter) hunter = shooter;
        Match active = practiceSessions.getOrDefault(hider.getUniqueId(), match);
        if (hunter == null || active == null || active.ending || active.roundEnded
                || active.hunter == null || !active.hunter.equals(hunter.getUniqueId())
                || !active.aliveHiders.contains(hider.getUniqueId())
                || !hunter.getWorld().equals(hider.getWorld())) return;
        UUID id = hider.getUniqueId();
        if (!"SHULKER".equals(active.mobForms.getOrDefault(id, "PIG")) || !abilitiesEnabled("SHULKER")) return;
        long now = System.currentTimeMillis();
        if (now < active.abilityReadyAt.getOrDefault(id, 0L)) return;
        active.abilityReadyAt.put(id, now + 8000L);
        Location origin = hider.getLocation();
        org.bukkit.util.Vector away = origin.toVector().subtract(hunter.getLocation().toVector());
        if (away.lengthSquared() > 0.01) {
            away.normalize().multiply(2.5);
            Location escape = origin.clone().add(away);
            if (escape.getBlock().isPassable() && escape.clone().add(0, 1, 0).getBlock().isPassable()
                    && escape.clone().subtract(0, 1, 0).getBlock().getType().isSolid()) hider.teleport(escape);
        }
        hunter.addPotionEffect(new PotionEffect(PotionEffectType.LEVITATION, 100, 0, true, true, true));
        hunter.getWorld().spawnParticle(org.bukkit.Particle.CLOUD, hunter.getLocation().add(0, 1, 0), 40, 0.7, 0.8, 0.7, 0.03);
        hunter.getWorld().playSound(hunter.getLocation(), org.bukkit.Sound.ENTITY_SHULKER_SHOOT, 1f, 0.8f);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onMobHuntProjectileHit(org.bukkit.event.entity.ProjectileHitEvent event) {
        if (!(event.getEntity().getShooter() instanceof Player hider)
                || !(event.getHitEntity() instanceof Player hunter)) return;
        Match active = practiceSessions.getOrDefault(hider.getUniqueId(), match);
        if (active == null || active.ending || active.roundEnded || active.hunter == null
                || !active.hunter.equals(hunter.getUniqueId())
                || !active.aliveHiders.contains(hider.getUniqueId())) return;
        String mob = active.mobForms.getOrDefault(hider.getUniqueId(), "PIG");
        if (mob.equals("SNOW_GOLEM")) {
            hunter.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 60, 0, true, true, true));
        } else if (mob.equals("LLAMA")) {
            hunter.addPotionEffect(new PotionEffect(PotionEffectType.WEAKNESS, 60, 0, true, true, true));
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onMobHuntSunlight(PlayerMoveEvent event) {
        Location to = event.getTo();
        if (to == null || (event.getFrom().getBlockX() == to.getBlockX()
                && event.getFrom().getBlockY() == to.getBlockY()
                && event.getFrom().getBlockZ() == to.getBlockZ())) return;
        applySunlightBurn(event.getPlayer());
    }

    private void tickMobTraits() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            applySunlightBurn(player);
            applyCreakingTrait(player);
        }
    }

    private void applySunlightBurn(Player player) {
        Match active = practiceSessions.getOrDefault(player.getUniqueId(), match);
        if (active == null || active.ending || active.roundEnded
                || !active.aliveHiders.contains(player.getUniqueId()) || player.getFireTicks() > 0) return;
        String mob = active.mobForms.getOrDefault(player.getUniqueId(), "PIG");
        if ((!mob.equals("ZOMBIE") && !mob.equals("PHANTOM")) || !abilitiesEnabled(mob)) return;
        World currentWorld = player.getWorld();
        long time = currentWorld.getTime();
        Location location = player.getLocation();
        boolean exposedToSky = currentWorld.getHighestBlockYAt(location) <= location.getBlockY()
                && location.getBlock().getLightFromSky() >= 14;
        boolean daylight = time < 12300L && time > 0L && exposedToSky;
        ItemStack helmet = player.getInventory().getHelmet();
        boolean protectedHead = helmet != null && !helmet.getType().isAir();
        if (daylight && !protectedHead && !currentWorld.hasStorm() && !currentWorld.isThundering()) {
            player.setFireTicks(40);
            currentWorld.playSound(location, org.bukkit.Sound.ENTITY_ZOMBIE_AMBIENT, 0.35f, 1.5f);
        }
    }

    private boolean hunterIsLookingAt(Player hunter, Player hider) {
        if (hunter == null || !hunter.isOnline() || !hunter.getWorld().equals(hider.getWorld())
                || hunter.getLocation().distanceSquared(hider.getLocation()) > 24.0 * 24.0
                || !hunter.hasLineOfSight(hider)) return false;
        org.bukkit.util.Vector toTarget = hider.getEyeLocation().toVector().subtract(hunter.getEyeLocation().toVector());
        if (toTarget.lengthSquared() < 0.001) return true;
        return hunter.getEyeLocation().getDirection().normalize().dot(toTarget.normalize()) >= 0.94;
    }

    private void applyCreakingTrait(Player player) {
        Match active = practiceSessions.getOrDefault(player.getUniqueId(), match);
        if (active == null || active.ending || active.roundEnded
                || !active.aliveHiders.contains(player.getUniqueId())
                || !"CREAKING".equals(active.mobForms.get(player.getUniqueId()))
                || !abilitiesEnabled("CREAKING")) return;
        Player hunter = active.hunter == null ? null : Bukkit.getPlayer(active.hunter);
        if (hunterIsLookingAt(hunter, player)) {
            player.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, 40, 0, true, false, true));
            player.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 40, 2, true, false, true));
        } else {
            player.addPotionEffect(new PotionEffect(PotionEffectType.INVISIBILITY, 40, 0, true, false, true));
            player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 40, 0, true, false, true));
        }
    }

    private void applyVanillaMobHit(Player mobPlayer, Player target, String mob) {
        if (!abilitiesEnabled(mob)) return;
        PotionEffect effect = switch (mob) {
            case "WITHER_SKELETON", "WITHER" -> new PotionEffect(PotionEffectType.WITHER, 100, 0, true, true, true);
            case "BEE" -> new PotionEffect(PotionEffectType.POISON, 80, 0, true, true, true);
            case "ZOMBIE" -> new PotionEffect(PotionEffectType.HUNGER, 120, 0, true, true, true);
            case "SHULKER" -> new PotionEffect(PotionEffectType.LEVITATION, 100, 0, true, true, true);
            case "GUARDIAN" -> new PotionEffect(PotionEffectType.SLOWNESS, 60, 0, true, true, true);
            default -> null;
        };
        if (effect != null) {
            target.addPotionEffect(effect);
            mobPlayer.getWorld().playSound(target.getLocation(), org.bukkit.Sound.ENTITY_PLAYER_HURT, 0.7f, 1.2f);
        }
    }

    @EventHandler
    public void onMobHuntDeath(PlayerDeathEvent event) {
        Match active = match;
        Player player = event.getEntity();
        if (active == null || !active.players.contains(player.getUniqueId()) || active.roundEnded) return;
        event.setKeepInventory(true);
        event.getDrops().clear();
        event.setDroppedExp(0);
        event.setDeathMessage(null);
        Player killer = player.getKiller();
        String cause = "";
        EntityDamageEvent lastDamage = player.getLastDamageCause();
        if (lastDamage instanceof EntityDamageByEntityEvent byEntity) {
            Entity damager = byEntity.getDamager();
            if (damager instanceof Projectile projectile) cause = " with " + pretty(projectile.getType().name());
            else if (damager instanceof Player attacker) {
                ItemStack weapon = attacker.getInventory().getItemInMainHand();
                cause = " with " + (weapon.getType().isAir() ? "fists" : pretty(weapon.getType().name()));
            }
        }
        broadcastToMatch(active, ChatColor.RED + (killer == null ? player.getName() : killer.getName()) + ChatColor.GRAY + " eliminated " + ChatColor.YELLOW + player.getName() + ChatColor.GRAY + cause + "!");
        if (killer != null && active.players.contains(killer.getUniqueId())) incrementStat(killer.getUniqueId(), "eliminations", 1);
        UUID id = player.getUniqueId();
        if (id.equals(active.hunter)) {
            active.hunterLives--;
            if (active.hunterLives <= 0) endRound(active, false);
            else broadcastToMatch(active, ChatColor.GOLD + "Hunter has " + active.hunterLives + " lives remaining.");
        } else if (active.aliveHiders.remove(id)) {
            active.tagged.add(id);
            DisguiseAPI.undisguiseToAll(player);
            updateLastHiderMode(active);
            if (active.aliveHiders.isEmpty()) endRound(active, true);
        }
    }
    @EventHandler
    public void onMobHuntRespawn(PlayerRespawnEvent event) {
        Match active = match;
        Player player = event.getPlayer();
        if (active == null || !active.players.contains(player.getUniqueId())) return;
        event.setRespawnLocation(randomVillageSpawn());
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (match != active || active.ending) return;
            player.closeInventory();
            player.getInventory().clear();
            player.getInventory().setArmorContents(null);
            player.getInventory().setItemInOffHand(null);
            if (match != active || active.roundEnded || active.ending) return;
            if (player.getUniqueId().equals(active.hunter)) {
                player.setGameMode(GameMode.SURVIVAL);
                player.setHealth(player.getAttribute(Attribute.MAX_HEALTH).getValue());
                giveHunterBaseKit(player);
                player.sendTitle(ChatColor.RED + "HUNTER RESPAWN", ChatColor.GRAY + "" + active.hunterLives + " lives left", 5, 35, 10);
            } else {
                player.setGameMode(GameMode.SPECTATOR);
                player.sendTitle(ChatColor.GRAY + "SPECTATING", ChatColor.DARK_GRAY + "You are out this round.", 5, 35, 10);
            }
        });
    }

    @EventHandler
    public void onDrop(PlayerDropItemEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        if (isMatchPlayer(event.getPlayer()) || practiceSessions.containsKey(id)) event.setCancelled(true);
    }

    @EventHandler
    public void onTeleportOut(PlayerTeleportEvent event) {
        Player player = event.getPlayer();
        UUID id = player.getUniqueId();
        Match active = match;
        if (active != null && !active.ending && active.players.contains(id)
                && event.getFrom().getWorld().equals(world) && event.getTo() != null
                && !event.getTo().getWorld().equals(world)) {
            event.setCancelled(true);
            player.sendMessage(PREFIX + ChatColor.RED + "Finish the Mob Hunt match before leaving.");
            return;
        }

        // Practice is solo, so leaving its world should clean up the session
        // and restore the player's saved inventory instead of leaving a stale
        // practice session attached to them.
        if (practiceSessions.containsKey(id) && practiceWorld != null
                && event.getFrom().getWorld().equals(practiceWorld) && event.getTo() != null
                && !event.getTo().getWorld().equals(practiceWorld)) {
            event.setCancelled(true);
            leavePractice(player);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        UUID id = player.getUniqueId();
        if (queue.remove(id) && queue.size() < MIN_PLAYERS) cancelQueueCountdown();
        plugin.getConfig().set("mobhunt.active-role." + id, null);
        plugin.saveConfig();
        refreshRoleTagDisplays();

        // PlayerQuitEvent fires before Bukkit saves player data. Restore the
        // pre-game snapshot now so disconnecting cannot save a temporary kit.
        PlayerSnapshot practiceSnapshot = practiceSnapshots.remove(id);
        if (practiceSessions.remove(id) != null && practiceSnapshot != null) {
            practiceSnapshot.restoreBeforeQuit(player, plugin);
            DisguiseAPI.undisguiseToAll(player);
        }

        Match active = match;
        if (active == null || !active.players.contains(id)) return;
        PlayerSnapshot matchSnapshot = active.snapshots.remove(id);
        if (matchSnapshot != null) {
            matchSnapshot.restoreBeforeQuit(player, plugin);
            DisguiseAPI.undisguiseToAll(player);
        }
        active.players.remove(id);
        active.aliveHiders.remove(id);
        if (active.players.size() < MIN_PLAYERS) {
            abortMatch(active, "Not enough players remain. The match has ended.");
        } else if (id.equals(active.hunter)) {
            if (!active.aliveHiders.isEmpty()) endRound(active, false);
        } else if (active.aliveHiders.isEmpty()) {
            endRound(active, true);
        }
    }

    private boolean isMatchPlayer(Player player) {
        return match != null && match.players.contains(player.getUniqueId());
    }

    private ItemStack named(Material material, String title, String... lore) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(title);
        meta.setLore(Arrays.stream(lore).map(s -> ChatColor.GRAY + s).toList());
        item.setItemMeta(meta);
        return item;
    }

    private String pretty(String name) {
        String[] words = name.toLowerCase().split("_");
        StringBuilder result = new StringBuilder();
        for (String word : words) {
            if (result.length() > 0) result.append(' ');
            result.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
        }
        return result.toString();
    }

    private void spawnLobbyNpc() {
        for (World loadedWorld : Bukkit.getWorlds()) {
            for (Entity entity : loadedWorld.getEntities()) {
                if (entity.getPersistentDataContainer().has(npcKey, PersistentDataType.STRING)) entity.remove();
            }
        }
        Location spot = lobby.clone().add(8, 0, 0);
        Villager npc = (Villager) lobby.getWorld().spawnEntity(spot, EntityType.VILLAGER);
        npc.setAI(false);
        npc.setInvulnerable(true);
        npc.setSilent(true);
        npc.setCollidable(false);
        npc.setPersistent(true);
        npc.setCustomName(ChatColor.AQUA + "" + ChatColor.BOLD + "Mob Hunt");
        npc.setCustomNameVisible(true);
        npc.setProfession(Villager.Profession.LIBRARIAN);
        npc.setVillagerLevel(5);
        npc.getPersistentDataContainer().set(npcKey, PersistentDataType.STRING, "MOB_HUNT");
    }

    private Arena selectRandomArena() {
        if (arenas.isEmpty()) return null;
        return arenas.get(random.nextInt(arenas.size()));
    }

    private void activateArena(Arena arena) {
        arenaCenterX = arena.x;
        arenaCenterZ = arena.z;
        world.getChunkAt(arenaCenterX >> 4, arenaCenterZ >> 4).load(true);
        arenaBaseY = world.getHighestBlockYAt(arenaCenterX, arenaCenterZ);
        world.setSpawnLocation(arenaCenterX, arenaBaseY + 1, arenaCenterZ);
        WorldBorder border = world.getWorldBorder();
        border.setCenter(arenaCenterX + 0.5, arenaCenterZ + 0.5);
        border.setSize(160.0);
        border.setDamageBuffer(0.0);
        border.setDamageAmount(0.0);
        border.setWarningDistance(8);
    }

    private void buildVillage() {
        world.setDifficulty(Difficulty.NORMAL);
        world.setTime(6000L);
        world.setStorm(false);
        world.setThundering(false);
        world.setGameRule(GameRule.DO_DAYLIGHT_CYCLE, false);
        world.setGameRule(GameRule.DO_WEATHER_CYCLE, false);
        world.setGameRule(GameRule.DO_MOB_SPAWNING, false);
        world.setGameRule(GameRule.KEEP_INVENTORY, true);

        // Discover existing naturally generated villages only. No chunks are
        // regenerated or cleared, so player-built map edits remain untouched.
        List<int[]> searchOrigins = List.of(
                new int[]{0, 0}, new int[]{3600, 0}, new int[]{0, 3600},
                new int[]{-3600, 0}, new int[]{0, -3600}, new int[]{3600, 3600},
                new int[]{-3600, -3600}, new int[]{7200, 0}, new int[]{0, 7200},
                new int[]{-7200, 0}, new int[]{0, -7200});
        Structure plainsVillage = Registry.STRUCTURE.get(NamespacedKey.minecraft("village_plains"));
        Structure desertVillage = Registry.STRUCTURE.get(NamespacedKey.minecraft("village_desert"));
        arenas.clear();
        Map<String, Structure> villageTypes = new LinkedHashMap<>();
        if (plainsVillage != null) villageTypes.put("Plains Village", plainsVillage);
        if (desertVillage != null) villageTypes.put("Desert Village", desertVillage);

        for (Map.Entry<String, Structure> villageType : villageTypes.entrySet()) {
            int foundForType = 0;
            for (int[] point : searchOrigins) {
                Location origin = new Location(world, point[0], 80, point[1]);
                StructureSearchResult result = world.locateNearestStructure(origin, villageType.getValue(), 160, false);
                if (result == null) continue;
                Location found = result.getLocation();
                boolean duplicate = false;
                for (Arena existing : arenas) {
                    double dx = existing.x - found.getBlockX();
                    double dz = existing.z - found.getBlockZ();
                    if (dx * dx + dz * dz < 1800.0 * 1800.0) { duplicate = true; break; }
                }
                if (!duplicate) {
                    foundForType++;
                    arenas.add(new Arena(villageType.getKey() + " " + foundForType, found.getBlockX(), found.getBlockZ()));
                }
                if (foundForType >= 5) break;
            }
        }
        if (arenas.isEmpty()) throw new IllegalStateException("No vanilla-generated plains or desert village found; refusing to build a fake village.");
        activateArena(arenas.get(0));
        long plainsCount = arenas.stream().filter(arena -> arena.name.startsWith("Plains")).count();
        long desertCount = arenas.stream().filter(arena -> arena.name.startsWith("Desert")).count();
        plugin.getLogger().info("Discovered " + plainsCount + " plains and " + desertCount
                + " desert Mob Hunt village maps. Existing map blocks were not regenerated.");
    }

    private static final class Arena {
        final String name;
        final int x;
        final int z;
        Arena(String name, int x, int z) {
            this.name = name;
            this.x = x;
            this.z = z;
        }
    }

    private static final class Match {
        String arenaName = "Village";
        final Set<UUID> players = new LinkedHashSet<>();
        final Set<UUID> aliveHiders = new LinkedHashSet<>();
        final Set<UUID> tagged = new LinkedHashSet<>();
        final Map<UUID, PlayerSnapshot> snapshots = new HashMap<>();
        final Map<UUID, Integer> scores = new HashMap<>();
        final Map<UUID, String> mobForms = new HashMap<>();
        final Map<UUID, Integer> hiderHits = new HashMap<>();
        final Map<UUID, Set<Material>> selectedTools = new HashMap<>();
        UUID hunter;
        int round;
        int secondsLeft;
        boolean hunterLocked;
        boolean roundEnded;
        boolean ending;
        BukkitTask releaseTask;
        BukkitTask roundTask;
        final Set<UUID> mobPickPending = new LinkedHashSet<>();
        final Set<UUID> earlyMorphPending = new LinkedHashSet<>();
        final Set<UUID> earlyMorphUsed = new LinkedHashSet<>();
        final Set<UUID> lateMorphPending = new LinkedHashSet<>();
        final Set<UUID> lateMorphUsed = new LinkedHashSet<>();
        long hideEndsAt;
        final Map<UUID, Long> abilityReadyAt = new HashMap<>();
        int hunterLives = HUNTER_LIVES;
        BukkitTask mobPickTask;
        long mobPickEndsAt;
        boolean lastHiderAnnounced;
        void cancelRoundTasks() {
            if (releaseTask != null) releaseTask.cancel();
            if (roundTask != null) roundTask.cancel();
            if (mobPickTask != null) mobPickTask.cancel();
            releaseTask = null;
            roundTask = null;
            mobPickTask = null;
        }
    }

    private static final class PlayerSnapshot {
        private final ItemStack[] contents;
        private final ItemStack[] armor;
        private final ItemStack offhand;
        private final GameMode gameMode;
        private final Location location;
        private final int food;
        private final float saturation;
        private final double health;
        private final boolean allowFlight;
        private final boolean flying;
        private final float walkSpeed;
        private final float flySpeed;
        private final int level;
        private final float exp;
        private final List<PotionEffect> effects;

        PlayerSnapshot(Player player) {
            PlayerInventory inv = player.getInventory();
            contents = cloneItems(inv.getContents());
            armor = cloneItems(inv.getArmorContents());
            offhand = inv.getItemInOffHand() == null ? null : inv.getItemInOffHand().clone();
            gameMode = player.getGameMode();
            location = player.getLocation().clone();
            food = player.getFoodLevel();
            saturation = player.getSaturation();
            health = player.getHealth();
            allowFlight = player.getAllowFlight();
            flying = player.isFlying();
            walkSpeed = player.getWalkSpeed();
            flySpeed = player.getFlySpeed();
            level = player.getLevel();
            exp = player.getExp();
            effects = new ArrayList<>(player.getActivePotionEffects());
        }

        void restoreAtLobby(Player player, Location lobby, JavaPlugin plugin) {
            player.closeInventory();
            player.teleport(lobby);
            // Restore on the next tick so lobby/world listeners cannot overwrite
            // the saved hotbar while the teleport event is still being processed.
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (player.isOnline()) restoreState(player);
            });
        }

        void restoreBeforeQuit(Player player, JavaPlugin plugin) {
            if (location != null && location.getWorld() != null) player.teleport(location);
            restoreState(player);
            if (plugin instanceof NebulaCore core) core.recordLogoutLocation(player, location);
        }

        private void restoreState(Player player) {
            PlayerInventory inv = player.getInventory();
            inv.clear();
            inv.setContents(cloneItems(contents));
            inv.setArmorContents(cloneItems(armor));
            inv.setItemInOffHand(offhand == null ? null : offhand.clone());
            player.setGameMode(gameMode);
            player.setFoodLevel(food);
            player.setSaturation(saturation);
            double max = player.getAttribute(Attribute.MAX_HEALTH).getValue();
            player.setHealth(Math.max(1.0, Math.min(health, max)));
            player.setLevel(level);
            player.setExp(exp);
            for (PotionEffect effect : player.getActivePotionEffects()) player.removePotionEffect(effect.getType());
            for (PotionEffect effect : effects) player.addPotionEffect(effect);
            player.setWalkSpeed(walkSpeed);
            player.setFlySpeed(flySpeed);
            player.setAllowFlight(allowFlight);
            player.setFlying(allowFlight && flying);
            player.updateInventory();
        }

        private static ItemStack[] cloneItems(ItemStack[] input) {
            ItemStack[] output = new ItemStack[input.length];
            for (int i = 0; i < input.length; i++) output[i] = input[i] == null ? null : input[i].clone();
            return output;
        }
    }
}
