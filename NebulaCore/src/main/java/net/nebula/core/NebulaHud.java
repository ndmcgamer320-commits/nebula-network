package net.nebula.core;

import java.util.*;
import java.io.File;
import net.citizensnpcs.api.CitizensAPI;
import net.citizensnpcs.api.event.NPCRightClickEvent;
import net.citizensnpcs.api.npc.NPC;
import net.citizensnpcs.trait.SkinTrait;
import org.bukkit.*;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.*;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scoreboard.*;
import org.bukkit.Statistic;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

/** Rank, TAB, sidebar, spawn effects and skinned lobby NPC presentation. */
public final class NebulaHud implements Listener {
    private static final String PREFIX = ChatColor.DARK_PURPLE + "" + ChatColor.BOLD + "NEBULA " + ChatColor.LIGHT_PURPLE + "» " + ChatColor.GRAY;
    private static final String LEADERBOARD_TITLE = ChatColor.DARK_PURPLE + "" + ChatColor.BOLD + "TOP PLAYTIME";
    private final NebulaCore plugin;
    private Location lobby;
    private final NamespacedKey leaderboardKey;
    private final Map<Integer, String> npcActions = new HashMap<>();
    private final Map<UUID, Scoreboard> scoreboards = new HashMap<>();
    private final Map<UUID, List<String>> previousLines = new HashMap<>();
    private int animationFrame = 0;
    private final File statsFile;
    private YamlConfiguration statsData;

    public NebulaHud(NebulaCore plugin, Location lobby) {
        this.plugin = plugin;
        this.lobby = lobby.clone();
        this.leaderboardKey = new NamespacedKey(plugin, "playtime_leaderboard");
        this.statsFile = new File(plugin.getDataFolder(), "network-data.yml");
        this.statsData = YamlConfiguration.loadConfiguration(statsFile);
    }

    public void updateLobby(Location newLobby) {
        if (newLobby == null || newLobby.getWorld() == null) return;
        this.lobby = newLobby.clone();
        Bukkit.getScheduler().runTask(plugin, this::spawnLobbyNpcs);
    }

    public void refreshPlayer(Player player) {
        if (isLobby(player.getLocation())) applySpawnEffects(player);
        updateTab(player);
        updateSidebar(player);
    }

    public void setNameTagsVisible(Player viewer, boolean visible) {
        Scoreboard board = scoreboards.computeIfAbsent(viewer.getUniqueId(),
                ignored -> Bukkit.getScoreboardManager().getNewScoreboard());
        Team team = board.getTeam("nebula_names");
        if (team == null) team = board.registerNewTeam("nebula_names");
        team.setOption(Team.Option.NAME_TAG_VISIBILITY,
                visible ? Team.OptionStatus.ALWAYS : Team.OptionStatus.NEVER);
        for (Player other : Bukkit.getOnlinePlayers()) {
            if (!other.equals(viewer) && !team.hasEntry(other.getName())) team.addEntry(other.getName());
        }
        if (viewer.getScoreboard() != board) viewer.setScoreboard(board);
    }

    public void enable() {
        Bukkit.getPluginManager().registerEvents(this, plugin);
        Bukkit.getScheduler().runTaskLater(plugin, this::spawnLobbyNpcs, 40L);
        Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            for (Player player : Bukkit.getOnlinePlayers()) {
                if (isLobby(player.getLocation())) applySpawnEffects(player);
            }
        }, 20L, 40L);
        // Keep the TAB and sidebar animated while avoiding needless packet churn.
        // Refreshing every 2 seconds rather than every second halves these updates.
        Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            animationFrame++;
            for (Player player : Bukkit.getOnlinePlayers()) {
                updateTab(player);
                updateSidebar(player);
            }
        }, 40L, 40L);
        Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            reloadNetworkStats();
            refreshLeaderboardHologram();
        }, 100L, 1200L);
    }

    private boolean isLobby(Location location) {
        return location.getWorld() != null && location.getWorld().equals(lobby.getWorld())
                && location.distanceSquared(lobby) <= 10000;
    }

    private void applySpawnEffects(Player player) {
        player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 240, 1, true, false, true));
        player.addPotionEffect(new PotionEffect(PotionEffectType.FIRE_RESISTANCE, 240, 0, true, false, true));
        player.spawnParticle(Particle.END_ROD, player.getLocation().clone().add(0, 1.0, 0), 8, 0.35, 0.45, 0.35, 0.01);
    }

    @EventHandler
    public void onChat(org.bukkit.event.player.AsyncPlayerChatEvent event) {
        String rank = getRank(event.getPlayer());
        event.setFormat(rankPrefix(rank) + "%1$s" + ChatColor.DARK_GRAY + " » " + ChatColor.WHITE + "%2$s");
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!player.isOnline()) return;
            if (isLobby(player.getLocation())) applySpawnEffects(player);
            updateTab(player);
            updateSidebar(player);
        }, 2L);
    }

    @EventHandler
    public void onWorldChange(PlayerChangedWorldEvent event) {
        Player player = event.getPlayer();
        if (isLobby(player.getLocation())) {
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (player.isOnline() && isLobby(player.getLocation())) applySpawnEffects(player);
            }, 2L);
        }
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent event) {
        if (event.getRespawnLocation().getWorld() != null
                && event.getRespawnLocation().getWorld().equals(lobby.getWorld())) {
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                Player player = event.getPlayer();
                if (player.isOnline() && isLobby(player.getLocation())) applySpawnEffects(player);
            }, 2L);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        scoreboards.remove(event.getPlayer().getUniqueId());
        previousLines.remove(event.getPlayer().getUniqueId());
    }

    public String getRank(Player player) {
        return normalizeRank(plugin.getConfig().getString("ranks." + player.getUniqueId(), "MEMBER"));
    }

    private boolean isOwner(CommandSender sender) {
        if (!(sender instanceof Player player)) return true; // server console
        return getRank(player).equals("OWNER") || player.hasPermission("nebulacore.owner");
    }

    public boolean isAdminRank(CommandSender sender) {
        if (sender.hasPermission("nebulacore.admin")) return true;
        if (sender instanceof Player player) {
            String rank = getRank(player);
            return rank.equals("OWNER") || rank.equals("ADMIN");
        }
        return true; // server console
    }

    public void handleRankCommand(CommandSender sender, String[] args) {
        if (args.length == 0) {
            if (sender instanceof Player player) {
                sender.sendMessage(PREFIX + "Your rank: " + rankColor(getRank(player)) + rankDisplay(getRank(player)));
            } else {
                sender.sendMessage(PREFIX + "Usage: /rank <online-player> <OWNER|ADMIN|MVP|VIP|FRIENDS|MEMBER>");
            }
            return;
        }
        if (!isOwner(sender)) {
            sender.sendMessage(PREFIX + "Only the Owner can change network ranks.");
            return;
        }
        if (args.length != 2) {
            sender.sendMessage(PREFIX + "Usage: /rank <online-player> <OWNER|ADMIN|MVP|VIP|MEMBER>");
            return;
        }
        Player target = Bukkit.getPlayerExact(args[0]);
        if (target == null) {
            sender.sendMessage(PREFIX + "That player must be online to change their rank.");
            return;
        }
        String rank = normalizeRank(args[1]);
        if (!Set.of("OWNER", "ADMIN", "MVP", "VIP", "FRIENDS", "MEMBER").contains(rank)) {
            sender.sendMessage(PREFIX + "Ranks: OWNER, ADMIN, MVP, VIP, FRIENDS, MEMBER.");
            return;
        }
        plugin.getConfig().set("ranks." + target.getUniqueId(), rank);
        plugin.saveConfig();
        plugin.refreshAdminPermissions(target);
        updateTab(target);
        updateSidebar(target);
        target.sendMessage(PREFIX + "Your rank is now " + rankColor(rank) + rank + ChatColor.GRAY + ".");
        sender.sendMessage(PREFIX + "Set " + target.getName() + "'s rank to " + rankColor(rank) + rank + ChatColor.GRAY + ".");
    }

    private String normalizeRank(String rank) {
        if (rank == null) return "MEMBER";
        return rank.trim().toUpperCase(Locale.ROOT);
    }

    private String rankColor(String rank) {
        String configured = plugin.getConfig().getString("rank-settings." + rank + ".color");
        if (configured != null && !configured.isBlank()) return formatRankText(configured);
        return switch (rank) {
            case "OWNER" -> ChatColor.GOLD.toString();
            case "ADMIN" -> ChatColor.RED.toString();
            case "MVP" -> ChatColor.LIGHT_PURPLE.toString();
            case "VIP" -> ChatColor.AQUA.toString();
            case "FRIENDS" -> ChatColor.GREEN.toString();
            default -> ChatColor.GRAY.toString();
        };
    }

    private String rankPrefix(String rank) {
        String configured = plugin.getConfig().getString("rank-settings." + rank + ".prefix");
        if (configured != null) return formatRankText(configured);
        return ChatColor.GRAY + "[" + rank + "] ";
    }

    private String rankDisplay(String rank) {
        return formatRankText(plugin.getConfig().getString("rank-settings." + rank + ".display", rank));
    }

    public static String formatRankText(String input) {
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

    private String mobHuntRolePrefix(Player player) {
        String role = plugin.getConfig().getString("mobhunt.active-role." + player.getUniqueId(), "");
        if (role == null) return "";
        role = role.toLowerCase(Locale.ROOT);
        if (!role.equals("hider") && !role.equals("hunter")) return "";
        String name = plugin.getConfig().getString("mobhunt.role-tags." + role + ".name", role.toUpperCase(Locale.ROOT));
        String color = plugin.getConfig().getString("mobhunt.role-tags." + role + ".color", role.equals("hunter") ? "&c" : "&b");
        return formatRankText(color) + "[" + formatRankText(name) + "] ";
    }

    private void updateTab(Player player) {
        String rank = getRank(player);
        Runtime runtime = Runtime.getRuntime();
        long used = runtime.totalMemory() - runtime.freeMemory();
        long max = runtime.maxMemory();
        String memory = gb(used) + "/" + gb(max) + " GB";
        String headerText = plugin.getConfig().getString("hud.tab.header", "✦ NEBULA NETWORK ✦");
        String subHeader = plugin.getConfig().getString("hud.tab.subheader", "Survival  •  Games  •  Community");
        String footerText = plugin.getConfig().getString("hud.tab.footer", "Online: %online%  |  RAM: %ram%");
        ChatColor headerBase = hudColor("hud.tab.header-color", ChatColor.DARK_PURPLE);
        ChatColor footerBase = hudColor("hud.tab.footer-color", ChatColor.GRAY);
        String header = animatedTint(formatRankText(headerText), headerBase, animationFrame)
                + "\n" + animatedTint(formatRankText(subHeader), headerBase, animationFrame + 2);
        String footerBody = formatRankText(footerText.replace("%online%", String.valueOf(Bukkit.getOnlinePlayers().size()))
                .replace("%ram%", memory));
        String footer = animatedTint(footerBody, footerBase, animationFrame + 1)
                + ChatColor.DARK_GRAY + "  |  "
                + animatedTint("Ping: " + player.getPing() + "ms", footerBase, animationFrame + 3);
        player.setPlayerListHeaderFooter(header, footer);
        player.setPlayerListName(mobHuntRolePrefix(player) + rankPrefix(rank) + ChatColor.WHITE + player.getName());
    }

    public void setSidebarVisible(Player player, boolean visible) {
        if (!visible) {
            Objective objective = player.getScoreboard().getObjective("nebula");
            if (objective != null) objective.setDisplaySlot(null);
        } else {
            updateSidebar(player);
        }
    }

    private void updateSidebar(Player player) {
        UUID id = player.getUniqueId();
        Scoreboard board = scoreboards.computeIfAbsent(id, ignored -> Bukkit.getScoreboardManager().getNewScoreboard());
        updateNameTagTeams(board);
        if (!plugin.getConfig().getBoolean("player-settings." + player.getUniqueId() + ".scoreboard", true)) {
            Objective hidden = board.getObjective("nebula");
            if (hidden != null) hidden.setDisplaySlot(null);
            if (player.getScoreboard() != board) player.setScoreboard(board);
            return;
        }
        String title = formatRankText(plugin.getConfig().getString("hud.scoreboard.title", "NEBULA"));
        ChatColor titleColor = hudColor("hud.scoreboard.title-color", ChatColor.DARK_PURPLE);
        Objective objective = board.getObjective("nebula");
        if (objective == null) {
            objective = board.registerNewObjective("nebula", "dummy", animatedTint(title, titleColor, animationFrame));
            objective.setDisplaySlot(DisplaySlot.SIDEBAR);
        }
        objective.setDisplayName(animatedTint(title, titleColor, animationFrame));
        List<String> old = previousLines.getOrDefault(id, List.of());

        Runtime runtime = Runtime.getRuntime();
        String worldName = player.getWorld().equals(lobby.getWorld()) ? "Lobby" : player.getWorld().getName();
        ChatColor labelColor = hudColor("hud.scoreboard.label-color", ChatColor.GRAY);
        ChatColor accentColor = hudColor("hud.scoreboard.accent-color", ChatColor.AQUA);
        String rank = getRank(player);
        String rankEntry = ChatColor.BLACK.toString();
        Team rankLine = board.getTeam("n_rankline");
        if (rankLine == null) rankLine = board.registerNewTeam("n_rankline");
        List<String> rankParts = splitLegacyText(rankPrefix(rank).trim(), 48);
        rankLine.setPrefix(animatedTint("Rank: ", labelColor, animationFrame) + rankParts.get(0));
        rankLine.setSuffix(rankParts.get(1));
        if (!rankLine.hasEntry(rankEntry)) rankLine.addEntry(rankEntry);

        List<String> lines = new ArrayList<>();
        lines.add(animatedTint("--------------------", ChatColor.DARK_GRAY, animationFrame));
        lines.add(animatedTint("Online: ", labelColor, animationFrame) + animatedTint(
                Bukkit.getOnlinePlayers().size() + "/20", accentColor, animationFrame + 2));
        lines.add(animatedTint("RAM: ", labelColor, animationFrame + 1) + animatedTint(
                gb(runtime.totalMemory() - runtime.freeMemory()) + "/" + gb(runtime.maxMemory()) + " GB",
                accentColor, animationFrame + 3));
        lines.add(animatedTint("World: ", labelColor, animationFrame + 2) + animatedTint(worldName, accentColor, animationFrame + 4));
        lines.add(animatedTint("Ping: ", labelColor, animationFrame + 3) + animatedTint(player.getPing() + "ms", accentColor, animationFrame + 5));
        lines.add(animatedTint("Playtime: ", labelColor, animationFrame + 4) + animatedTint(
                playtime(player.getStatistic(Statistic.PLAY_ONE_MINUTE)), accentColor, animationFrame + 1));
        lines.add(rankEntry);

        String brandEntry = ChatColor.DARK_BLUE.toString();
        Team brandLine = board.getTeam("n_brandline");
        if (brandLine == null) brandLine = board.registerNewTeam("n_brandline");
        List<String> brandParts = splitLegacyText(animatedPurple("✦ NEBULA NETWORK ✦", animationFrame), 48);
        brandLine.setPrefix(brandParts.get(0));
        brandLine.setSuffix(brandParts.get(1));
        if (!brandLine.hasEntry(brandEntry)) brandLine.addEntry(brandEntry);
        lines.add(brandEntry);

        Set<String> currentLines = new HashSet<>(lines);
        for (String oldLine : old) {
            if (!currentLines.contains(oldLine)) board.resetScores(oldLine);
        }
        int score = lines.size();
        for (String line : lines) objective.getScore(line).setScore(score--);
        previousLines.put(id, lines);
        if (player.getScoreboard() != board) player.setScoreboard(board);
    }

    private String animatedPurple(String text, int frame) {
        String[] palette = {"B000FF", "D000FF", "F02BFF", "8B35FF", "713BFF", "A52CFF"};
        StringBuilder out = new StringBuilder();
        int index = Math.floorMod(frame, palette.length);
        for (int i = 0; i < text.length(); i++) {
            String hex = palette[(i + index) % palette.length];
            out.append("§x");
            for (char ch : hex.toCharArray()) out.append('§').append(ch);
            out.append(text.charAt(i));
        }
        return out.toString();
    }

    private String animatedTint(String text, ChatColor base, int frame) {
        ChatColor[] palette = {base, ChatColor.LIGHT_PURPLE, ChatColor.AQUA, base, ChatColor.WHITE, ChatColor.GOLD};
        return palette[Math.floorMod(frame, palette.length)] + text;
    }

    private List<String> splitLegacyText(String input, int firstLimit) {
        StringBuilder first = new StringBuilder();
        StringBuilder second = new StringBuilder();
        boolean overflow = false;
        for (int i = 0; i < input.length();) {
            int tokenLength = 1;
            if (input.charAt(i) == '§' && i + 1 < input.length()) {
                tokenLength = input.charAt(i + 1) == 'x' && i + 13 < input.length() ? 14 : 2;
            }
            String token = input.substring(i, Math.min(input.length(), i + tokenLength));
            if (!overflow && first.length() + token.length() <= firstLimit) first.append(token);
            else { overflow = true; second.append(token); }
            i += token.length();
        }
        if (second.length() > 64) second.setLength(64);
        return List.of(first.toString(), second.toString());
    }

    private ChatColor hudColor(String path, ChatColor fallback) {
        String raw = plugin.getConfig().getString(path, fallback.name());
        try { return ChatColor.valueOf(raw.toUpperCase(Locale.ROOT)); }
        catch (IllegalArgumentException ex) { return fallback; }
    }

    private String gb(long bytes) {
        return String.format(Locale.US, "%.1f", bytes / 1073741824.0);
    }

    private String playtime(int ticks) {
        int minutes = Math.max(0, ticks) / 1200;
        int hours = minutes / 60;
        return hours + "h " + (minutes % 60) + "m";
    }

    private record EloEntry(UUID id, String name, int elo) {}

    private void reloadNetworkStats() {
        statsData = YamlConfiguration.loadConfiguration(statsFile);
    }

    private int getElo(UUID id) {
        return statsData.getInt("players." + id + ".elo", 1000);
    }

    private String getStoredRank(UUID id) {
        return normalizeRank(plugin.getConfig().getString("ranks." + id, "MEMBER"));
    }

    private List<EloEntry> topEloPlayers() {
        ConfigurationSection players = statsData.getConfigurationSection("players");
        if (players == null) return List.of();
        Map<UUID, EloEntry> entriesById = new HashMap<>();
        for (OfflinePlayer offline : Bukkit.getOfflinePlayers()) {
            String name = offline.getName();
            if (name == null || name.isBlank()) continue;
            String path = "players." + offline.getUniqueId();
            entriesById.put(offline.getUniqueId(), new EloEntry(offline.getUniqueId(), name,
                    statsData.getInt(path + ".elo", 1000)));
        }
        for (String raw : players.getKeys(false)) {
            try {
                UUID id = UUID.fromString(raw);
                String name = statsData.getString("players." + raw + ".name");
                if (name == null || name.isBlank()) name = Bukkit.getOfflinePlayer(id).getName();
                if (name != null && !name.isBlank()) entriesById.put(id,
                        new EloEntry(id, name, statsData.getInt("players." + raw + ".elo", 1000)));
            } catch (IllegalArgumentException ignored) { }
        }
        List<EloEntry> entries = new ArrayList<>(entriesById.values());
        entries.sort(Comparator.comparingInt(EloEntry::elo).reversed()
                .thenComparing(EloEntry::name, String.CASE_INSENSITIVE_ORDER));
        return entries.stream().limit(10).toList();
    }

    private void updateNameTagTeams(Scoreboard board) {
        for (Player online : Bukkit.getOnlinePlayers()) {
            String rank = getRank(online);
            String role = plugin.getConfig().getString("mobhunt.active-role." + online.getUniqueId(), "");
            String key = "nebula_r" + Integer.toHexString((rank + "|" + role).hashCode());
            Team team = board.getTeam(key);
            if (team == null) team = board.registerNewTeam(key);
            Team current = board.getEntryTeam(online.getName());
            if (current != null && !current.getName().equals(key)) current.removeEntry(online.getName());
            String prefix = mobHuntRolePrefix(online) + rankPrefix(rank);
            if (prefix.length() > 64) prefix = prefix.substring(0, 64);
            team.setPrefix(prefix);
            team.setOption(Team.Option.NAME_TAG_VISIBILITY, Team.OptionStatus.ALWAYS);
            if (!team.hasEntry(online.getName())) team.addEntry(online.getName());
        }
    }

    private int playtimeTicks(OfflinePlayer player) {
        try {
            return player.getStatistic(Statistic.PLAY_ONE_MINUTE);
        } catch (IllegalArgumentException ignored) {
            return 0;
        }
    }

    private List<OfflinePlayer> topPlayers() {
        OfflinePlayer[] all = Bukkit.getOfflinePlayers();
        return Arrays.stream(all)
                .filter(player -> player.getName() != null)
                .sorted(Comparator.comparingInt(this::playtimeTicks).reversed())
                .limit(5)
                .toList();
    }

    private void openLeaderboard(Player player) {
        Inventory inventory = Bukkit.createInventory(null, 54, LEADERBOARD_TITLE);
        List<EloEntry> eloTop = topEloPlayers();
        int[] eloSlots = {10, 12, 14, 16, 22};
        for (int i = 0; i < Math.min(5, eloTop.size()); i++) {
            EloEntry entry = eloTop.get(i);
            String rank = getStoredRank(entry.id());
            ItemStack head = new ItemStack(Material.PLAYER_HEAD);
            SkullMeta meta = (SkullMeta) head.getItemMeta();
            meta.setOwningPlayer(Bukkit.getOfflinePlayer(entry.id()));
            meta.setDisplayName(ChatColor.GOLD + "#" + (i + 1) + " " + rankPrefix(rank) + entry.name());
            meta.setLore(List.of(ChatColor.GRAY + "Rank: " + rankColor(rank) + ChatColor.stripColor(rankDisplay(rank)),
                    ChatColor.GRAY + "ELO: " + ChatColor.AQUA + entry.elo()));
            head.setItemMeta(meta);
            inventory.setItem(eloSlots[i], head);
        }
        inventory.setItem(4, named(Material.NETHER_STAR, ChatColor.LIGHT_PURPLE + "TOP ELO", "Offline players are included."));
        List<OfflinePlayer> timeTop = topPlayers();
        int[] timeSlots = {28, 30, 32, 34, 40};
        for (int i = 0; i < Math.min(5, timeTop.size()); i++) {
            OfflinePlayer entry = timeTop.get(i);
            String rank = getStoredRank(entry.getUniqueId());
            ItemStack head = new ItemStack(Material.PLAYER_HEAD);
            SkullMeta meta = (SkullMeta) head.getItemMeta();
            meta.setOwningPlayer(entry);
            meta.setDisplayName(ChatColor.GOLD + "#" + (i + 1) + " " + rankPrefix(rank) + entry.getName());
            meta.setLore(List.of(ChatColor.GRAY + "Rank: " + rankColor(rank) + ChatColor.stripColor(rankDisplay(rank)),
                    ChatColor.GRAY + "Playtime: " + ChatColor.GREEN + playtime(playtimeTicks(entry))));
            head.setItemMeta(meta);
            inventory.setItem(timeSlots[i], head);
        }
        inventory.setItem(49, named(Material.CLOCK, ChatColor.LIGHT_PURPLE + "TOP PLAYTIME", "Offline players are included."));
        player.openInventory(inventory);
    }

    private ItemStack named(Material material, String name, String lore) {
        ItemStack stack = new ItemStack(material);
        var meta = stack.getItemMeta();
        meta.setDisplayName(name);
        meta.setLore(List.of(ChatColor.GRAY + lore));
        stack.setItemMeta(meta);
        return stack;
    }

    private void refreshLeaderboardHologram() {
        World world = lobby.getWorld();
        if (world == null) return;
        for (Entity entity : world.getNearbyEntities(lobby, 40, 20, 40)) {
            if (entity.getPersistentDataContainer().has(leaderboardKey, PersistentDataType.BYTE)) entity.remove();
        }
        StringBuilder text = new StringBuilder(ChatColor.LIGHT_PURPLE + "" + ChatColor.BOLD + "NEBULA LEADERBOARD\n")
                .append(ChatColor.GRAY).append("TOP ELO\n");
        List<EloEntry> eloTop = topEloPlayers();
        if (eloTop.isEmpty()) text.append(ChatColor.WHITE).append("No ELO records yet");
        else for (int i = 0; i < Math.min(5, eloTop.size()); i++) {
            EloEntry entry = eloTop.get(i);
            String rank = getStoredRank(entry.id());
            text.append(ChatColor.GOLD).append(i + 1).append(". ").append(rankPrefix(rank))
                    .append(entry.name()).append(ChatColor.DARK_GRAY).append("  ")
                    .append(ChatColor.AQUA).append(entry.elo()).append('\n');
        }
        text.append(ChatColor.GRAY).append("\nTOP PLAYTIME\n");
        List<OfflinePlayer> timeTop = topPlayers();
        for (int i = 0; i < timeTop.size(); i++) {
            OfflinePlayer entry = timeTop.get(i);
            String rank = getStoredRank(entry.getUniqueId());
            text.append(ChatColor.GOLD).append(i + 1).append(". ").append(rankPrefix(rank))
                    .append(entry.getName()).append(ChatColor.DARK_GRAY).append("  ")
                    .append(ChatColor.GREEN).append(playtime(playtimeTicks(entry)));
            if (i + 1 < timeTop.size()) text.append('\n');
        }
        TextDisplay display = world.spawn(lobby.clone().add(0, 5.0, -18.0), TextDisplay.class);
        display.setText(text.toString());
        display.setBillboard(Display.Billboard.CENTER);
        display.setSeeThrough(true);
        display.setShadowed(true);
        display.setBackgroundColor(Color.fromRGB(28, 12, 44));
        display.setPersistent(true);
        display.getPersistentDataContainer().set(leaderboardKey, PersistentDataType.BYTE, (byte) 1);
    }

    private void spawnLobbyNpcs() {
        // Lobby game villagers are managed by NebulaGames and share its
        // "nebula_npc" key. Do not remove them here; this class only manages
        // the persistent Citizens player NPCs below.
        if (Bukkit.getPluginManager().getPlugin("Citizens") == null
                || !Bukkit.getPluginManager().getPlugin("Citizens").isEnabled()) {
            plugin.getLogger().warning("Citizens is missing; skinned lobby NPCs were not created.");
            return;
        }
        var registry = CitizensAPI.getNPCRegistry();
        npcActions.clear();

        // Reuse Citizens' saved NPCs exactly where they were last stored.
        // Never destroy/recreate an existing NPC during startup or lobby updates:
        // doing so would move manually positioned NPCs back to default offsets.
        // Accept both the new display names and legacy NPC names from earlier
        // lobby versions. Reuse their saved IDs, skins and coordinates.
        Map<String, String> managedActions = Map.ofEntries(
                Map.entry("nebula survival", "SURVIVAL"),
                Map.entry("survival", "SURVIVAL"),
                Map.entry("nebula leaderboard", "LEADERBOARD"),
                Map.entry("leaderboard", "LEADERBOARD"),
                Map.entry("nebula settings", "SETTINGS"),
                Map.entry("settings", "SETTINGS"),
                Map.entry("nebula network", "MENU"),
                Map.entry("nebula menu", "MENU"),
                Map.entry("menu", "MENU")
        );
        java.util.Set<String> foundActions = new java.util.HashSet<>();
        for (NPC existing : registry) {
            String key = existing.getName() == null ? "" : existing.getName().trim().toLowerCase(Locale.ROOT);
            String action = managedActions.get(key);
            if (action != null) {
                npcActions.put(existing.getId(), action);
                foundActions.add(action);
            }
        }

        // Create only a role that is truly absent. Existing and legacy Citizens
        // NPCs are never deleted, moved, renamed or duplicated.
        if (!foundActions.contains("SURVIVAL"))
            createNpc("Nebula Survival", "Notch", lobby.clone().add(-6, 0, 4), "SURVIVAL");
        if (!foundActions.contains("LEADERBOARD"))
            createNpc("Nebula Leaderboard", "jeb_", lobby.clone().add(-2, 0, 4), "LEADERBOARD");
        if (!foundActions.contains("SETTINGS"))
            createNpc("Nebula Settings", "Alex", lobby.clone().add(2, 0, 4), "SETTINGS");
        if (!foundActions.contains("MENU"))
            createNpc("Nebula Network", "Steve", lobby.clone().add(6, 0, 4), "MENU");

        refreshLeaderboardHologram();
    }

    private void createNpc(String name, String skin, Location location, String action) {
        NPC npc = CitizensAPI.getNPCRegistry().createNPC(EntityType.PLAYER, name);
        npc.getOrAddTrait(SkinTrait.class).setSkinName(skin, true);
        npc.setProtected(true);
        npc.setUseMinecraftAI(false);
        npc.spawn(location);
        npcActions.put(npc.getId(), action);
    }

    @EventHandler
    public void onNpcClick(NPCRightClickEvent event) {
        String action = npcActions.get(event.getNPC().getId());
        if (action == null) return;
        Player player = event.getClicker();
        switch (action) {
            case "SURVIVAL" -> plugin.teleportToSurvival(player, "survival_1");
            case "LEADERBOARD" -> openLeaderboard(player);
            case "SETTINGS" -> player.performCommand("settings");
            case "MENU" -> player.performCommand("menu");
            default -> player.sendMessage(PREFIX + "Welcome to Nebula Network.");
        }
    }
}
