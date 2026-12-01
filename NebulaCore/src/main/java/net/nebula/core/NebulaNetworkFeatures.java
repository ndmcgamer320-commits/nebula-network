package net.nebula.core;

import java.io.File;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Persistent network stats, simple PvP ELO, rate limits and staff review flags.
 * Review flags are moderation signals, not proof of cheating.
 */
public final class NebulaNetworkFeatures implements Listener {
    private static final String PREFIX = ChatColor.DARK_PURPLE + "" + ChatColor.BOLD + "NEBULA "
            + ChatColor.LIGHT_PURPLE + "» " + ChatColor.GRAY;
    private final JavaPlugin plugin;
    private final File file;
    private final YamlConfiguration data;
    private final Map<UUID, Deque<Long>> chatTimes = new ConcurrentHashMap<>();
    private final Map<UUID, Deque<Long>> commandTimes = new ConcurrentHashMap<>();
    private final Map<UUID, Long> mutedUntil = new ConcurrentHashMap<>();
    private final Map<UUID, Long> reportCooldowns = new ConcurrentHashMap<>();

    public NebulaNetworkFeatures(JavaPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "network-data.yml");
        this.data = YamlConfiguration.loadConfiguration(file);
    }

    public void enable() {
        Bukkit.getPluginManager().registerEvents(this, plugin);
    }

    private String path(UUID id) { return "players." + id; }
    private int number(UUID id, String key, int fallback) {
        return data.getInt(path(id) + "." + key, fallback);
    }
    private void save() {
        try { data.save(file); }
        catch (IOException ex) { plugin.getLogger().severe("Could not save network stats: " + ex.getMessage()); }
    }
    private void touch(Player player) {
        data.set(path(player.getUniqueId()) + ".name", player.getName());
    }
    /**
     * Older builds accidentally stored per-mode ELO underneath the scalar
     * "elo" path. Move those values to sibling keys and restore the overall
     * score as a scalar so getInt("...elo") remains reliable.
     */
    private void migrateLegacyElo(UUID id) {
        String overallPath = path(id) + ".elo";
        if (!data.isConfigurationSection(overallPath)) return;
        int overall = data.getInt(overallPath + ".overall", 1000);
        for (String mode : List.of("duels", "bedwars", "survival")) {
            String legacyPath = overallPath + "." + mode;
            String currentPath = path(id) + ".elo_" + mode;
            if (!data.contains(currentPath) && data.contains(legacyPath)) {
                data.set(currentPath, data.getInt(legacyPath, 1000));
            }
        }
        data.set(overallPath, overall);
    }

    private int getModeElo(UUID id, String mode) {
        migrateLegacyElo(id);
        return data.getInt(path(id) + ".elo_" + mode, 1000);
    }

    public int getElo(UUID id) {
        migrateLegacyElo(id);
        return number(id, "elo", 1000);
    }

    private boolean limited(Player player, Map<UUID, Deque<Long>> buckets, int max, long windowMs, String type) {
        long now = System.currentTimeMillis();
        Deque<Long> q = buckets.computeIfAbsent(player.getUniqueId(), ignored -> new ArrayDeque<>());
        synchronized (q) {
            while (!q.isEmpty() && now - q.peekFirst() > windowMs) q.removeFirst();
            q.addLast(now);
            if (q.size() <= max) return false;
        }
        flag(player, type);
        mutedUntil.put(player.getUniqueId(), now + 10000L);
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (player.isOnline()) player.sendMessage(PREFIX + ChatColor.RED + "Slow down. Chat/command cooldown: 10 seconds.");
        });
        return true;
    }

    private void flag(Player player, String reason) {
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!player.isOnline()) return;
            UUID id = player.getUniqueId();
            touch(player);
            String base = path(id);
            data.set(base + ".flags", number(id, "flags", 0) + 1);
            data.set(base + ".lastFlag", reason + " @ " + new Date());
            save();
            for (Player staff : Bukkit.getOnlinePlayers()) {
                if (isAdmin(staff)) {
                    staff.sendMessage(PREFIX + ChatColor.RED + "Activity flag: " + ChatColor.WHITE
                            + player.getName() + ChatColor.GRAY + " (" + reason + ")");
                }
            }
            plugin.getLogger().warning("Activity flag for " + player.getName() + ": " + reason);
        });
    }

    @EventHandler
    public void onChat(AsyncPlayerChatEvent event) {
        Player player = event.getPlayer();
        long until = mutedUntil.getOrDefault(player.getUniqueId(), 0L);
        if (System.currentTimeMillis() < until) {
            event.setCancelled(true);
            return;
        }
        if (limited(player, chatTimes, 5, 5000L, "chat burst")) {
            event.setCancelled(true);
            return;
        }
        String message = event.getMessage().toLowerCase(Locale.ROOT);
        if (message.contains("discord.gg/") || message.contains("http://") || message.contains("https://")) {
            event.setCancelled(true);
            Bukkit.getScheduler().runTask(plugin, () -> {
                player.sendMessage(PREFIX + ChatColor.RED + "Links are blocked in public chat. Ask staff if you need help.");
                flag(player, "blocked link");
            });
        }
    }

    @EventHandler
    public void onCommand(PlayerCommandPreprocessEvent event) {
        Player player = event.getPlayer();
        if (System.currentTimeMillis() < mutedUntil.getOrDefault(player.getUniqueId(), 0L)) {
            event.setCancelled(true);
            player.sendMessage(PREFIX + ChatColor.RED + "Command cooldown active.");
            return;
        }
        String command = event.getMessage().toLowerCase(Locale.ROOT);
        if (command.startsWith("/msg ") || command.startsWith("/tell ") || command.startsWith("/w ")) return;
        if (limited(player, commandTimes, 10, 5000L, "command burst")) event.setCancelled(true);
    }

    @EventHandler
    public void onPlayerKill(PlayerDeathEvent event) {
        Player victim = event.getEntity();
        Player killer = victim.getKiller();
        UUID victimId = victim.getUniqueId();
        touch(victim);
        data.set(path(victimId) + ".deaths", number(victimId, "deaths", 0) + 1);
        if (killer != null && !killer.equals(victim)) {
            UUID killerId = killer.getUniqueId();
            touch(killer);
            touch(victim);

            String mode = switch (victim.getWorld().getName()) {
                case "duel_arena" -> "duels";
                case "bedwars_1", "bedwars_2" -> "bedwars";
                case "survival_1", "survival_2" -> "survival";
                default -> "overall";
            };

            // Read both scores before writing, after migrating any old nested
            // ELO sections back to the scalar + sibling-key format.
            int killerOverall = getElo(killerId);
            int victimOverall = getElo(victimId);
            int killerMode = mode.equals("overall") ? 0 : getModeElo(killerId, mode);
            int victimMode = mode.equals("overall") ? 0 : getModeElo(victimId, mode);

            data.set(path(killerId) + ".kills", number(killerId, "kills", 0) + 1);
            data.set(path(killerId) + ".elo", killerOverall + 15);
            data.set(path(victimId) + ".elo", Math.max(0, victimOverall - 10));
            if (!mode.equals("overall")) {
                data.set(path(killerId) + ".elo_" + mode, killerMode + 15);
                data.set(path(victimId) + ".elo_" + mode, Math.max(0, victimMode - 10));
            }
        }
        save();
    }

    private boolean isAdmin(CommandSender sender) {
        if (sender.hasPermission("nebulacore.admin")) return true;
        if (!(sender instanceof Player player)) return true; // server console
        String rank = plugin.getConfig().getString("ranks." + player.getUniqueId(), "MEMBER");
        return rank.equalsIgnoreCase("OWNER") || rank.equalsIgnoreCase("ADMIN");
    }

    public boolean handleCommand(CommandSender sender, String command, String[] args) {
        if (command.equalsIgnoreCase("ping")) {
            Player target = args.length == 0 ? (sender instanceof Player p ? p : null)
                    : (isAdmin(sender) ? Bukkit.getPlayerExact(args[0]) : null);
            if (target == null) {
                sender.sendMessage(PREFIX + (args.length == 0 ? "Players only." : "You can only inspect another player's ping as staff."));
                return true;
            }
            sender.sendMessage(PREFIX + target.getName() + "'s ping: " + ChatColor.AQUA + target.getPing() + "ms");
            return true;
        }
        if (command.equalsIgnoreCase("report")) {
            if (args.length == 1 && args[0].equalsIgnoreCase("list")) {
                if (!isAdmin(sender)) { sender.sendMessage(PREFIX + ChatColor.RED + "Admin permission required."); return true; }
                var reports = data.getConfigurationSection("reports");
                if (reports == null || reports.getKeys(false).isEmpty()) {
                    sender.sendMessage(PREFIX + "There are no saved reports.");
                    return true;
                }
                sender.sendMessage(ChatColor.RED + "" + ChatColor.BOLD + "✦ OPEN PLAYER REPORTS ✦");
                int shown = 0;
                for (String id : reports.getKeys(false)) {
                    if (!data.getString("reports." + id + ".status", "OPEN").equals("OPEN")) continue;
                    sender.sendMessage(ChatColor.YELLOW + "#" + id + ChatColor.GRAY + " "
                            + data.getString("reports." + id + ".reporter", "?") + " → "
                            + data.getString("reports." + id + ".target", "?") + ": "
                            + data.getString("reports." + id + ".reason", "No reason"));
                    shown++;
                }
                if (shown == 0) sender.sendMessage(ChatColor.GRAY + "No open reports.");
                return true;
            }
            if (args.length == 2 && args[0].equalsIgnoreCase("close")) {
                if (!isAdmin(sender)) { sender.sendMessage(PREFIX + ChatColor.RED + "Admin permission required."); return true; }
                String id = args[1];
                if (!data.contains("reports." + id)) { sender.sendMessage(PREFIX + "Report not found."); return true; }
                data.set("reports." + id + ".status", "CLOSED");
                data.set("reports." + id + ".closedBy", sender.getName());
                save();
                sender.sendMessage(PREFIX + ChatColor.GREEN + "Report #" + id + " closed.");
                return true;
            }
            if (!(sender instanceof Player reporter)) { sender.sendMessage("Players only."); return true; }
            if (args.length < 2) { sender.sendMessage(PREFIX + "Usage: /report <player> <reason> | /report list | /report close <id>"); return true; }
            long now = System.currentTimeMillis();
            long readyAt = reportCooldowns.getOrDefault(reporter.getUniqueId(), 0L);
            if (now < readyAt) {
                sender.sendMessage(PREFIX + ChatColor.RED + "Please wait " + ((readyAt - now + 999) / 1000) + "s before submitting another report.");
                return true;
            }
            Player target = Bukkit.getPlayerExact(args[0]);
            if (target == null) { sender.sendMessage(PREFIX + "That player must be online to report."); return true; }
            if (target.equals(reporter)) { sender.sendMessage(PREFIX + "You cannot report yourself."); return true; }
            String reason = String.join(" ", Arrays.copyOfRange(args, 1, args.length)).trim();
            if (reason.length() < 5 || reason.length() > 120) {
                sender.sendMessage(PREFIX + "Please provide a reason between 5 and 120 characters.");
                return true;
            }
            String id = Long.toString(now);
            data.set("reports." + id + ".reporter", reporter.getName());
            data.set("reports." + id + ".target", target.getName());
            data.set("reports." + id + ".reason", reason);
            data.set("reports." + id + ".status", "OPEN");
            data.set("reports." + id + ".createdAt", new Date().toString());
            save();
            reportCooldowns.put(reporter.getUniqueId(), now + 30000L);
            reporter.sendMessage(PREFIX + ChatColor.GREEN + "Report submitted. Staff will review it.");
            for (Player staff : Bukkit.getOnlinePlayers()) {
                if (isAdmin(staff)) {
                    staff.sendMessage(PREFIX + ChatColor.RED + "New report #" + id + ": "
                            + reporter.getName() + " reported " + target.getName() + " — " + reason);
                }
            }
            return true;
        }
        if (command.equalsIgnoreCase("profile")) {
            if (args.length > 0 && !isAdmin(sender) && (!(sender instanceof Player p) || !p.getName().equalsIgnoreCase(args[0]))) {
                sender.sendMessage(PREFIX + ChatColor.RED + "You can only view your own profile.");
                return true;
            }
            Player target = args.length == 0 ? (sender instanceof Player p ? p : null) : Bukkit.getPlayerExact(args[0]);
            if (target == null) { sender.sendMessage(PREFIX + "Usage: /profile [online-player]"); return true; }
            UUID id = target.getUniqueId();
            String rank = plugin.getConfig().getString("ranks." + id, "MEMBER");
            int elo = getElo(id);
            String tier = elo >= 2200 ? "NEBULA" : elo >= 1900 ? "MASTER" : elo >= 1700 ? "DIAMOND" : elo >= 1500 ? "PLATINUM" : elo >= 1300 ? "GOLD" : elo >= 1100 ? "SILVER" : "BRONZE";
            sender.sendMessage(ChatColor.DARK_PURPLE + "" + ChatColor.BOLD + "✦ NEBULA PLAYER PROFILE ✦");
            sender.sendMessage(ChatColor.LIGHT_PURPLE + target.getName() + ChatColor.GRAY + " | Network rank: " + ChatColor.WHITE + rank);
            sender.sendMessage(ChatColor.GRAY + "Overall ELO: " + ChatColor.AQUA + elo + ChatColor.GRAY + " | Competitive tier: " + ChatColor.GOLD + tier);
            sender.sendMessage(ChatColor.GRAY + "Duels: " + ChatColor.AQUA + getModeElo(id, "duels")
                    + ChatColor.GRAY + " | BedWars: " + ChatColor.AQUA + getModeElo(id, "bedwars")
                    + ChatColor.GRAY + " | Survival: " + ChatColor.AQUA + getModeElo(id, "survival"));
            sender.sendMessage(ChatColor.GRAY + "Kills: " + ChatColor.GREEN + number(id, "kills", 0)
                    + ChatColor.GRAY + " | Deaths: " + ChatColor.RED + number(id, "deaths", 0)
                    + ChatColor.GRAY + " | Ping: " + ChatColor.YELLOW + target.getPing() + "ms");
            return true;
        }
        if (command.equalsIgnoreCase("stats")) {
            if (args.length > 0 && !isAdmin(sender) && (!(sender instanceof Player p) || !p.getName().equalsIgnoreCase(args[0]))) {
                sender.sendMessage(PREFIX + ChatColor.RED + "You can only view your own stats.");
                return true;
            }
            Player online = args.length == 0 ? (sender instanceof Player p ? p : null) : Bukkit.getPlayerExact(args[0]);
            if (online == null && args.length > 0) {
                sender.sendMessage(PREFIX + ChatColor.RED + "That player must be online for this stats view.");
                return true;
            }
            if (online == null) { sender.sendMessage(PREFIX + "Usage: /stats <player>"); return true; }
            UUID id = online.getUniqueId();
            sender.sendMessage(ChatColor.LIGHT_PURPLE + "" + ChatColor.BOLD + "✦ " + online.getName() + " STATS ✦");
            sender.sendMessage(ChatColor.GRAY + "Overall ELO: " + ChatColor.AQUA + getElo(id)
                    + ChatColor.GRAY + " | Duels: " + ChatColor.AQUA + data.getInt(path(id) + ".elo.duels", 1000)
                    + ChatColor.GRAY + " | BedWars: " + ChatColor.AQUA + data.getInt(path(id) + ".elo.bedwars", 1000));
            sender.sendMessage(ChatColor.GRAY + "Kills: " + ChatColor.GREEN + number(id, "kills", 0)
                    + ChatColor.GRAY + " | Deaths: " + ChatColor.RED + number(id, "deaths", 0));
            sender.sendMessage(ChatColor.GRAY + "Activity flags: " + ChatColor.YELLOW + number(id, "flags", 0));
            return true;
        }
        if (command.equalsIgnoreCase("leaderboard")) {
            String type = args.length == 0 ? "elo" : args[0].toLowerCase(Locale.ROOT);
            if (!Set.of("elo", "kills").contains(type)) {
                sender.sendMessage(PREFIX + "Usage: /leaderboard [elo|kills]");
                return true;
            }
            List<String> ids = new ArrayList<>(data.getConfigurationSection("players") == null
                    ? Set.of() : data.getConfigurationSection("players").getKeys(false));
            ids.sort((a,b) -> Integer.compare(data.getInt("players." + b + "." + type, type.equals("elo") ? 1000 : 0),
                    data.getInt("players." + a + "." + type, type.equals("elo") ? 1000 : 0)));
            sender.sendMessage(ChatColor.LIGHT_PURPLE + "" + ChatColor.BOLD + "✦ TOP " + type.toUpperCase(Locale.ROOT) + " ✦");
            int place = 1;
            for (String raw : ids) {
                if (place > 10) break;
                String name = data.getString("players." + raw + ".name", "Unknown");
                int value = data.getInt("players." + raw + "." + type, type.equals("elo") ? 1000 : 0);
                sender.sendMessage(ChatColor.GOLD + "#" + place++ + " " + ChatColor.WHITE + name
                        + ChatColor.GRAY + " — " + ChatColor.AQUA + value);
            }
            if (ids.isEmpty()) sender.sendMessage(ChatColor.GRAY + "No stats recorded yet.");
            return true;
        }
        if (command.equalsIgnoreCase("sus")) {
            if (!isAdmin(sender)) { sender.sendMessage(PREFIX + ChatColor.RED + "Admin permission required."); return true; }
            if (args.length == 0 || args[0].equalsIgnoreCase("list")) {
                sender.sendMessage(ChatColor.RED + "" + ChatColor.BOLD + "✦ PLAYER ACTIVITY REVIEW ✦");
                int shown = 0;
                if (data.getConfigurationSection("players") != null) {
                    for (String raw : data.getConfigurationSection("players").getKeys(false)) {
                        int flags = data.getInt("players." + raw + ".flags", 0);
                        if (flags < 1) continue;
                        sender.sendMessage(ChatColor.YELLOW + data.getString("players." + raw + ".name", raw)
                                + ChatColor.GRAY + " — flags: " + flags + ", last: "
                                + data.getString("players." + raw + ".lastFlag", "unknown"));
                        shown++;
                    }
                }
                if (shown == 0) sender.sendMessage(ChatColor.GRAY + "No activity flags recorded.");
                sender.sendMessage(ChatColor.DARK_GRAY + "Flags are review signals, not proof of cheating.");
                return true;
            }
            if (args[0].equalsIgnoreCase("check") && args.length == 2) {
                Player target = Bukkit.getPlayerExact(args[1]);
                if (target == null) { sender.sendMessage(PREFIX + "Player must be online."); return true; }
                UUID id = target.getUniqueId();
                sender.sendMessage(PREFIX + target.getName() + " | ELO " + getElo(id)
                        + " | kills " + number(id,"kills",0) + " | deaths " + number(id,"deaths",0)
                        + " | flags " + number(id,"flags",0) + " | ping " + target.getPing()
                        + "ms | world " + target.getWorld().getName());
                return true;
            }
            if (args[0].equalsIgnoreCase("clear") && args.length == 2) {
                OfflinePlayer target = Bukkit.getOfflinePlayer(args[1]);
                if (!target.hasPlayedBefore() && !target.isOnline()) { sender.sendMessage(PREFIX + "Player record not found."); return true; }
                data.set(path(target.getUniqueId()) + ".flags", 0);
                data.set(path(target.getUniqueId()) + ".lastFlag", "cleared by " + sender.getName());
                save();
                sender.sendMessage(PREFIX + "Activity flags cleared for " + args[1] + ".");
                return true;
            }
            sender.sendMessage(PREFIX + "Usage: /sus [list|check <player>|clear <player>]");
            return true;
        }
        return false;
    }
}
