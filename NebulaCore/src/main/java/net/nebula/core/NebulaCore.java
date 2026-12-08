package net.nebula.core;

import java.util.List;
import org.bukkit.GameRules;
import org.bukkit.event.world.WorldLoadEvent;
import java.util.Map;
import java.util.HashMap;
import java.util.Random;
import java.util.UUID;
import java.io.File;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.event.entity.EntityPickupItemEvent;
import fr.xephi.authme.api.v3.AuthMeApi;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Villager;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.EventPriority;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.Sound;
import org.bukkit.Particle;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.permissions.PermissionAttachment;

public final class NebulaCore extends JavaPlugin implements Listener {
    private Location lobby;
    private final Map<UUID, Boolean> playersHidden = new HashMap<>();
    private final Map<UUID, PermissionAttachment> grimExemptionAttachments = new HashMap<>();
    private final Map<UUID, PermissionAttachment> adminCommandAttachments = new HashMap<>();
    private final Random random = new Random();
    private NebulaGames games;
    private NebulaHud hud;
    private NebulaNetworkFeatures networkFeatures;
    private MobHuntGame mobHunt;
    private NebulaAdminTools adminTools;
    private NebulaHudEditor hudEditor;
    private NebulaWorldManager worldManager;
    private final Map<UUID, UUID> lastMessaged = new HashMap<>();
    private final Map<UUID, UUID> outgoingTpa = new HashMap<>();
    private final Map<UUID, UUID> incomingTpa = new HashMap<>();
    private File lastSurvivalFile;
    private YamlConfiguration lastSurvival;
    private static final String PREFIX = ChatColor.DARK_PURPLE + "" + ChatColor.BOLD + "NEBULA " + ChatColor.LIGHT_PURPLE + "» " + ChatColor.GRAY;
    private static final String MENU_TITLE = ChatColor.DARK_PURPLE + "" + ChatColor.BOLD + "NEBULA NETWORK";
    private static final String SETTINGS_TITLE = ChatColor.DARK_PURPLE + "" + ChatColor.BOLD + "NEBULA SETTINGS";

    @Override
    public void onEnable() {
        for (World loadedWorld : Bukkit.getWorlds()) disableLocatorBar(loadedWorld);
        // Load the saved lobby folder first. A previously created world can exist on
        // disk without being loaded into Bukkit yet; never recreate it over saved
        // blocks, NPC chunks or floating TextDisplay entities.
        World lobbyWorld = Bukkit.getWorld("lobby");
        File lobbyLevel = new File(getServer().getWorldContainer(), "lobby" + File.separator + "level.dat");
        if (lobbyWorld == null && lobbyLevel.isFile()) {
            lobbyWorld = Bukkit.createWorld(new WorldCreator("lobby"));
            if (lobbyWorld != null) getLogger().info("Loaded the existing saved lobby world from disk.");
        }
        if (lobbyWorld == null && !lobbyLevel.isFile()) {
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "mv create lobby normal -g VoidWorldGenerator");
            lobbyWorld = Bukkit.getWorld("lobby");
            if (lobbyWorld == null) {
                lobbyWorld = Bukkit.createWorld(new WorldCreator("lobby").generator("VoidWorldGenerator"));
            }
        }
        if (lobbyWorld == null) {
            getLogger().severe("The saved lobby could not be loaded. NebulaCore is stopping rather than sending players to a blank default world.");
            Bukkit.getPluginManager().disablePlugin(this);
            return;
        }

        lobby = loadLobby();
        // Align Minecraft's world spawn with the saved lobby coordinates.
        // This changes spawn metadata only; it never rebuilds player-made blocks.
        lobby.getWorld().setSpawnLocation(lobby.getBlockX(), lobby.getBlockY(), lobby.getBlockZ());
        for (String name : List.of("survival_1", "survival_2", "bedwars_1", "bedwars_2",
                "pillars_1", "pillars_2", "duel_arena", "bedwars_void", "duel_void", "pillars_void")) {
            World world = Bukkit.getWorld(name);
            boolean buildInitialArena = false;
            if (world == null) {
                // Only create a code-built arena when its world folder has no
                // saved level.dat. Existing saved arena worlds are never rebuilt.
                boolean arenaWorld = name.equals("bedwars_void") || name.equals("duel_void")
                        || name.equals("pillars_void");
                File levelFile = new File(getServer().getWorldContainer(), name + File.separator + "level.dat");
                buildInitialArena = arenaWorld && !levelFile.isFile();
                WorldCreator creator = new WorldCreator(name);
                if (arenaWorld) creator.generator("VoidWorldGenerator");
                world = Bukkit.createWorld(creator);
            }
            if (world != null) {
                world.setGameRule(org.bukkit.GameRule.DO_IMMEDIATE_RESPAWN, true);
                if (buildInitialArena) {
                    if (name.equals("bedwars_void")) ArenaBuilder.buildBedWars(world);
                    else if (name.equals("pillars_void")) ArenaBuilder.buildLuckyPillars(world);
                    getLogger().info("Generated initial " + name + " arena because no saved world existed.");
                }
                // duel_void is a managed practice arena: restore its known layout on startup.
                if (name.equals("duel_void")) {
                    ArenaBuilder.buildDuel(world);
                    getLogger().info("Restored the managed 62x62 duel arena.");
                }
            }
        }

        lastSurvivalFile = new File(getDataFolder(), "last-survival.yml");
        if (lastSurvivalFile.exists()) lastSurvival = YamlConfiguration.loadConfiguration(lastSurvivalFile);
        else lastSurvival = new YamlConfiguration();

        // Do not rebuild the lobby on startup. The lobby world is persistent player-built
        // data; rebuilding it here overwrites custom edits every time the server restarts.
        applyLobbyBorder();
        Bukkit.getPluginManager().registerEvents(this, this);
        games = new NebulaGames(this, lobby);
        games.enable();
        hud = new NebulaHud(this, lobby);
        hud.enable();
        networkFeatures = new NebulaNetworkFeatures(this);
        networkFeatures.enable();
        adminTools = new NebulaAdminTools(this);
        adminTools.enable();
        hudEditor = new NebulaHudEditor(this, hud);
        hudEditor.enable();
        worldManager = new NebulaWorldManager(this);
        worldManager.enable();
        // Mob Hunt is optional: a disguise dependency failure must never disable
        // the lobby, HUD, menus, or the rest of the network.
        try {
            mobHunt = new MobHuntGame(this, lobby);
            mobHunt.enable();
        } catch (LinkageError | RuntimeException ex) {
            mobHunt = null;
            getLogger().severe("Mob Hunt could not start; the rest of Nebula Network will remain enabled: "
                    + ex.getClass().getSimpleName() + ": " + ex.getMessage());
        }
        Bukkit.getScheduler().runTaskLater(this, () -> {
            // Existing arena builds are persistent player data. Never regenerate them at startup.
            getLogger().info("Multiverse worlds loaded; existing lobby and arena builds were preserved.");
        }, 20L);
        for (Player p : Bukkit.getOnlinePlayers()) hud.refreshPlayer(p);
        getLogger().info("NebulaCore enabled with AuthMe authentication, Multiverse worlds and rank HUD.");
    }

    private void buildLobby() {
        if (lobby == null || lobby.getWorld() == null) return;
        World world = lobby.getWorld();
        int cx = lobby.getBlockX(), cz = lobby.getBlockZ();
        int y = Math.max(world.getMinHeight() + 20, lobby.getBlockY() - 1);
        for (int x = -44; x <= 44; x++) {
            for (int z = -44; z <= 44; z++) {
                if (x*x + z*z > 44*44) continue;
                world.getBlockAt(cx+x, y, cz+z).setType(Math.sqrt(x*x+z*z)>41 ? Material.MOSS_BLOCK : Material.GRASS_BLOCK, false);
                world.getBlockAt(cx+x, y-1, cz+z).setType(Material.DIRT, false);
                world.getBlockAt(cx+x, y-2, cz+z).setType(Material.COARSE_DIRT, false);
                world.getBlockAt(cx+x, y-3, cz+z).setType(Material.STONE, false);
                world.getBlockAt(cx+x, y-4, cz+z).setType(Material.DEEPSLATE, false);
                for (int h=1; h<=10; h++) world.getBlockAt(cx+x, y+h, cz+z).setType(Material.AIR, false);
            }
        }
        // A circular quartz-and-stone spawn plaza with four paths.
        for (int x=-12; x<=12; x++) for (int z=-12; z<=12; z++) {
            if (x*x+z*z<=12*12) world.getBlockAt(cx+x,y,cz+z).setType(((x+z)&1)==0?Material.QUARTZ_BLOCK:Material.POLISHED_DIORITE,false);
        }
        for (int i=-38;i<=38;i++) for (int lane=-2;lane<=2;lane++) {
            if (Math.abs(i)<=12) continue;
            world.getBlockAt(cx+i,y,cz+lane).setType(lane==0?Material.SMOOTH_STONE:Material.STONE_BRICKS,false);
            world.getBlockAt(cx+lane,y,cz+i).setType(lane==0?Material.SMOOTH_STONE:Material.STONE_BRICKS,false);
        }
        for (int x=-13;x<=13;x++) for (int z=-13;z<=13;z++) {
            int d=x*x+z*z;
            if (d>=11*11&&d<=13*13) world.getBlockAt(cx+x,y,cz+z).setType(((x+z)&1)==0?Material.PURPLE_CONCRETE:Material.CYAN_CONCRETE,false);
        }
        // Bright center marker and decorative tree canopy ring.
        world.getBlockAt(cx,y+1,cz).setType(Material.SEA_LANTERN,false);
        world.getBlockAt(cx,y+2,cz).setType(Material.AMETHYST_BLOCK,false);
        world.getBlockAt(cx,y+3,cz).setType(Material.END_ROD,false);
        int[][] trees={{-30,-24},{-24,30},{30,24},{24,-30},{-36,0},{36,0},{0,-36},{0,36}};
        for (int[] t:trees) {
            int tx=cx+t[0], tz=cz+t[1];
            for(int h=1;h<=5;h++) world.getBlockAt(tx,y+h,tz).setType(Material.OAK_LOG,false);
            for(int dx=-3;dx<=3;dx++) for(int dz=-3;dz<=3;dz++) for(int h=3;h<=7;h++)
                if(dx*dx+dz*dz+(h-5)*(h-5)<=13) world.getBlockAt(tx+dx,y+h,tz+dz).setType(Material.OAK_LEAVES,false);
            world.getBlockAt(tx,y+8,tz).setType(Material.GLOWSTONE,false);
        }
        world.setSpawnLocation(cx,y+1,cz);
        lobby=new Location(world,cx+0.5,y+1.0,cz+0.5);
    }

    private void disableLocatorBar(World world) {
        if (world != null) world.setGameRule(GameRules.LOCATOR_BAR, false);
    }

    @EventHandler public void onWorldLoad(WorldLoadEvent event) {
        disableLocatorBar(event.getWorld());
    }

    private void applyLobbyBorder() {
        if (lobby==null||lobby.getWorld()==null) return;
        org.bukkit.WorldBorder border=lobby.getWorld().getWorldBorder();
        border.setCenter(lobby.getX(),lobby.getZ());
        border.setSize(84.0);
        border.setDamageBuffer(0.0);
        border.setDamageAmount(2.0);
        border.setWarningDistance(5);
    }

    private Location loadLobby() {
        String savedWorldName = getConfig().getString("lobby.world", "lobby");
        World world = Bukkit.getWorld(savedWorldName);
        if (world == null) world = Bukkit.getWorld("lobby");
        if (world == null) world = Bukkit.getWorlds().get(0);
        if (getConfig().contains("lobby.x") && getConfig().contains("lobby.y") && getConfig().contains("lobby.z")) {
            return new Location(world, getConfig().getDouble("lobby.x"), getConfig().getDouble("lobby.y"),
                    getConfig().getDouble("lobby.z"), (float) getConfig().getDouble("lobby.yaw"),
                    (float) getConfig().getDouble("lobby.pitch"));
        }
        Location spawn = world.getSpawnLocation();
        return new Location(world, spawn.getBlockX() + 0.5, spawn.getBlockY() + 1.0,
                spawn.getBlockZ() + 0.5, spawn.getYaw(), spawn.getPitch());
    }

    private boolean inLobby(Location loc) {
        if (lobby == null || loc.getWorld() == null || !loc.getWorld().equals(lobby.getWorld())) return false;
        return loc.distanceSquared(lobby) <= 10000;
    }

    private void updateTab(Player p) {
        String header = ChatColor.DARK_PURPLE + "" + ChatColor.BOLD + "✦ NEBULA NETWORK ✦\n"
                + ChatColor.LIGHT_PURPLE + "Survival  •  BedWars  •  Lucky Pillars  •  Duels";
        String footer = ChatColor.GRAY + "Online: " + ChatColor.WHITE + Bukkit.getOnlinePlayers().size()
                + ChatColor.DARK_GRAY + "  |  " + ChatColor.LIGHT_PURPLE + "play.nebula.network";
        p.setPlayerListHeaderFooter(header, footer);
        p.setPlayerListName(ChatColor.LIGHT_PURPLE + p.getName());
    }

    @EventHandler public void onJoin(PlayerJoinEvent e) {
        Player player = e.getPlayer();
        e.setJoinMessage(null);
        // Remove only ordinary Villager entities from the dedicated lobby world.
        // Citizens player NPCs are PLAYER entities and are never touched here.
        removeLobbyVillagers();
        applySavedGrimExemption(player);
        waitForAuthentication(player);
    }

    private void removeLobbyVillagers() {
        if (lobby == null || lobby.getWorld() == null) return;
        int removed = 0;
        for (Villager villager : lobby.getWorld().getEntitiesByClass(Villager.class)) {
            villager.remove();
            removed++;
        }
        if (removed > 0) {
            getLogger().info("Removed " + removed + " villager(s) from the lobby after a player joined.");
        }
    }

    private void waitForAuthentication(Player player) {
        new BukkitRunnable() {
            private int waitedTicks = 0;
            @Override public void run() {
                if (!player.isOnline()) { cancel(); return; }
                AuthMeApi authMe = AuthMeApi.getInstance();
                if (authMe != null && authMe.isAuthenticated(player)) {
                    refreshAdminPermissions(player);
                    resumeAfterAuthentication(player);
                    player.sendMessage(PREFIX + ChatColor.LIGHT_PURPLE + "Welcome to Nebula Network! " + ChatColor.GRAY + "Use /menu to choose a game.");
                    Bukkit.broadcastMessage(PREFIX + ChatColor.WHITE + player.getName() + ChatColor.GRAY + " joined the network.");
                    cancel();
                    return;
                }
                waitedTicks += 5;
                if (waitedTicks >= 1800) cancel();
            }
        }.runTaskTimer(this, 1L, 5L);
    }

    private void applyLobbyFlight(Player player) {
        if (player == null || !player.isOnline() || lobby == null || lobby.getWorld() == null
                || !player.getWorld().equals(lobby.getWorld())) return;
        // Lobby flight is a network-wide lobby permission, independent of creative mode.
        player.setAllowFlight(true);
        player.setFlySpeed(0.10f);
    }

    public void returnPlayerToLobby(Player player) {
        if (player == null || !player.isOnline()) return;
        player.teleport(lobby);
        Bukkit.getScheduler().runTaskLater(this, () -> {
            if (!player.isOnline() || !player.getWorld().equals(lobby.getWorld())) return;
            giveLobbyLoadout(player);
            applyLobbyFlight(player);
            if (hud != null) {
                hud.refreshPlayer(player);
                hud.setNameTagsVisible(player, getPlayerSetting(player, "nametags", true));
                for (Player viewer : Bukkit.getOnlinePlayers()) {
                    hud.setNameTagsVisible(viewer, getPlayerSetting(viewer, "nametags", true));
                }
            }
            if (getPlayerSetting(player, "lobby-particles", true)) {
                player.spawnParticle(Particle.END_ROD, player.getLocation().clone().add(0, 1.0, 0), 12, 0.35, 0.5, 0.35, 0.01);
            }
        }, 2L);
    }

    private boolean getPlayerSetting(Player player, String key, boolean defaultValue) {
        return getConfig().getBoolean("player-settings." + player.getUniqueId() + "." + key, defaultValue);
    }

    private void setPlayerSetting(Player player, String key, boolean value) {
        getConfig().set("player-settings." + player.getUniqueId() + "." + key, value);
        saveConfig();
    }

    private void playSettingsSound(Player player) {
        if (getPlayerSetting(player, "menu-sounds", true)) {
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.65f, 1.2f);
        }
    }

    private void giveLobbyLoadout(Player player) {
        player.getInventory().clear();
        player.getInventory().setArmorContents(null);
        player.getInventory().setItemInOffHand(null);
        player.setGameMode(org.bukkit.GameMode.ADVENTURE);
        applyLobbyFlight(player);
        player.getInventory().setItem(4, item(Material.COMPASS, "Game Selector",
                List.of("Right-click to choose a game", "Use /menu anytime")));
        player.getInventory().setItem(8, item(Material.CLOCK, "Settings",
                List.of("Right-click to customize your lobby")));
        player.updateInventory();
    }

    @EventHandler public void onWorldChange(PlayerChangedWorldEvent e) {
        Player player = e.getPlayer();
        disableLocatorBar(player.getWorld());
        if (player.getWorld().equals(lobby.getWorld())) {
            Bukkit.getScheduler().runTaskLater(this, () -> {
                AuthMeApi authMe = AuthMeApi.getInstance();
                if (player.isOnline() && authMe != null && authMe.isAuthenticated(player)
                        && player.getWorld().equals(lobby.getWorld())) {
                    giveLobbyLoadout(player);
                    applyLobbyFlight(player);
                    if (hud != null) {
                        hud.refreshPlayer(player);
                        hud.setNameTagsVisible(player, getPlayerSetting(player, "nametags", true));
                    }
                }
            }, 2L);
        }
        // Do not regenerate arenas automatically when a player changes worlds.
    }

    @EventHandler public void onPlayerTeleport(PlayerTeleportEvent e) {
        if (e.getTo() == null) return;
        Location destination = e.getTo();
        if (lobby != null && destination.getWorld() != null
                && destination.getWorld().equals(lobby.getWorld())
                && destination.distanceSquared(lobby) <= 10000) {
            Player teleported = e.getPlayer();
            Bukkit.getScheduler().runTaskLater(this, () -> {
                if (teleported.isOnline() && teleported.getWorld().equals(lobby.getWorld())
                        && teleported.getLocation().distanceSquared(lobby) <= 10000) {
                    applyLobbyFlight(teleported);
                }
            }, 2L);
        }
        if (isSurvivalOne(e.getFrom().getWorld()) && !isSurvivalOne(e.getTo().getWorld())
                && isEconomyMenu(e.getPlayer().getOpenInventory())) {
            e.setCancelled(true);
            e.getPlayer().sendMessage(PREFIX + ChatColor.RED
                    + "Close your Shop/Sell/Pay menu before leaving Survival World 1.");
            return;
        }
        if (e.getFrom().getWorld().equals(e.getTo().getWorld())) return;
        saveSurvivalLocation(e.getPlayer(), e.getFrom());
    }

    private boolean isSurvivalOne(World world) {
        return world != null && world.getName().equalsIgnoreCase("survival_1");
    }

    private boolean isSurvivalWorld(World world) {
        return world != null && (world.getName().equals("survival_1") || world.getName().equals("survival_2"));
    }

    private void saveSurvivalLocation(Player player, Location location) {
        World world = location.getWorld();
        if (!isSurvivalWorld(world)) return;
        String path = player.getUniqueId() + "." + world.getName();
        lastSurvival.set(path + ".x", location.getX());
        lastSurvival.set(path + ".y", location.getY());
        lastSurvival.set(path + ".z", location.getZ());
        lastSurvival.set(path + ".yaw", location.getYaw());
        lastSurvival.set(path + ".pitch", location.getPitch());
        try {
            lastSurvival.save(lastSurvivalFile);
        } catch (java.io.IOException ex) {
            getLogger().warning("Could not save last Survival location for " + player.getName() + ": " + ex.getMessage());
        }
    }

    private void saveSurvivalLocation(Player player, World world) {
        if (isSurvivalWorld(world)) saveSurvivalLocation(player, player.getLocation());
    }

    private Location getLastSurvivalLocation(Player player, World world) {
        String path = player.getUniqueId() + "." + world.getName();
        if (!lastSurvival.contains(path + ".x")) return world.getSpawnLocation();
        return new Location(world, lastSurvival.getDouble(path + ".x"), lastSurvival.getDouble(path + ".y"),
                lastSurvival.getDouble(path + ".z"), (float) lastSurvival.getDouble(path + ".yaw"),
                (float) lastSurvival.getDouble(path + ".pitch"));
    }

    private void resumeAfterAuthentication(Player player) {
        String savedWorldName = lastSurvival.getString(player.getUniqueId() + ".last-world", "lobby");
        World savedWorld = Bukkit.getWorld(savedWorldName);
        if (isSurvivalWorld(savedWorld)) {
            Location savedLocation = getLastSurvivalLocation(player, savedWorld);
            Bukkit.getScheduler().runTaskLater(this, () -> {
                if (!player.isOnline() || Bukkit.getWorld(savedWorld.getName()) == null) return;
                player.setGameMode(org.bukkit.GameMode.SURVIVAL);
                player.setAllowFlight(false);
                player.setFlying(false);
                player.teleport(savedLocation);
                player.setFallDistance(0f);
                if (hud != null) hud.refreshPlayer(player);
                player.sendMessage(PREFIX + ChatColor.GREEN + "Returned to your saved Survival location. Your inventory was preserved.");
            }, 2L);
            return;
        }
        returnPlayerToLobby(player);
    }

    /** Persist the world/location to resume after authentication without replacing the player's inventory. */
    public void recordLogoutLocation(Player player, Location location) {
        if (player == null || location == null || location.getWorld() == null || lastSurvival == null) return;
        World savedWorld = location.getWorld();
        String path = player.getUniqueId() + ".last-world";
        if (isSurvivalWorld(savedWorld)) {
            lastSurvival.set(path, savedWorld.getName());
            saveSurvivalLocation(player, location);
        } else {
            lastSurvival.set(path, "lobby");
        }
        try {
            lastSurvival.save(lastSurvivalFile);
        } catch (java.io.IOException ex) {
            getLogger().warning("Could not save logout destination for " + player.getName() + ": " + ex.getMessage());
        }
    }


    @EventHandler public void onArenaQuit(PlayerQuitEvent e) {
        UUID leavingId = e.getPlayer().getUniqueId();
        UUID pendingTarget = outgoingTpa.remove(leavingId);
        if (pendingTarget != null) incomingTpa.remove(pendingTarget, leavingId);
        UUID pendingRequester = incomingTpa.remove(leavingId);
        if (pendingRequester != null) outgoingTpa.remove(pendingRequester, leavingId);
        PermissionAttachment adminAttachment = adminCommandAttachments.remove(e.getPlayer().getUniqueId());
        if (adminAttachment != null) e.getPlayer().removeAttachment(adminAttachment);
        recordLogoutLocation(e.getPlayer(), e.getPlayer().getLocation());
        // Preserve edited arena builds when the last player leaves.
    }

    @EventHandler public void onLobbyInventoryClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player player) || !inLobby(player.getLocation())) return;
        if (e.getView().getTopInventory().getType() == InventoryType.CRAFTING
                && !hasNetworkAdmin(player)) e.setCancelled(true);
    }

    @EventHandler public void onLobbySwapHand(PlayerSwapHandItemsEvent e) {
        if (inLobby(e.getPlayer().getLocation())) e.setCancelled(true);
    }

    @EventHandler public void onLobbyPickup(EntityPickupItemEvent e) {
        if (e.getEntity() instanceof Player player && inLobby(player.getLocation())) e.setCancelled(true);
    }

    private void scheduleArenaRegeneration(World departed) {
        String name = departed.getName();
        if (!name.equals("bedwars_1") && !name.equals("duel_arena")) return;
        Bukkit.getScheduler().runTaskLater(this, () -> {
            if (!departed.getPlayers().isEmpty()) return;
            regenerateArena(departed, name);
            getLogger().info("Automatically regenerated empty arena: " + name);
        }, 20L);
    }

    @EventHandler public void onMobSpawn(CreatureSpawnEvent e) {
        String worldName = e.getLocation().getWorld().getName();
        boolean protectedZone = inLobby(e.getLocation()) || worldName.equals("bedwars_1") || worldName.equals("duel_arena");
        if (protectedZone && e.getSpawnReason() != CreatureSpawnEvent.SpawnReason.CUSTOM) e.setCancelled(true);
    }

    @EventHandler public void onLobbyBoundaryMove(org.bukkit.event.player.PlayerMoveEvent e) {
        Location to = e.getTo();
        if (to == null || lobby == null || to.getWorld() == null || !to.getWorld().equals(lobby.getWorld())) return;
        double dx = to.getX() - lobby.getX();
        double dz = to.getZ() - lobby.getZ();
        double safeRadius = 41.5;
        if (dx * dx + dz * dz > safeRadius * safeRadius) {
            e.setTo(e.getFrom());
            if (e.getFrom().distanceSquared(lobby) <= safeRadius * safeRadius) {
                e.getPlayer().sendActionBar(ChatColor.RED + "You cannot leave the lobby island.");
            }
        }
    }

    @EventHandler public void onBreak(BlockBreakEvent e) {
        if (inLobby(e.getBlock().getLocation()) && !hasNetworkAdmin(e.getPlayer())) {
            e.setCancelled(true);
            e.getPlayer().sendMessage(PREFIX + "The lobby is protected.");
        }
    }

    @EventHandler public void onPlace(BlockPlaceEvent e) {
        if (inLobby(e.getBlock().getLocation()) && !hasNetworkAdmin(e.getPlayer())) {
            e.setCancelled(true);
            e.getPlayer().sendMessage(PREFIX + "The lobby is protected.");
        }
    }

    @EventHandler public void onDamage(EntityDamageEvent e) {
        if (e.getEntity() instanceof Player p && inLobby(p.getLocation())) e.setCancelled(true);
    }

    @EventHandler public void onFood(FoodLevelChangeEvent e) {
        if (e.getEntity() instanceof Player p && inLobby(p.getLocation())) e.setCancelled(true);
    }

    @EventHandler public void onDrop(PlayerDropItemEvent e) {
        if (inLobby(e.getPlayer().getLocation())) e.setCancelled(true);
    }

    @EventHandler public void onInteract(PlayerInteractEvent e) {
        if (inLobby(e.getPlayer().getLocation()) && e.getItem() != null
                && (e.getItem().getType() == Material.COMPASS || e.getItem().getType() == Material.CLOCK)
                && (e.getAction() == org.bukkit.event.block.Action.RIGHT_CLICK_AIR || e.getAction() == org.bukkit.event.block.Action.RIGHT_CLICK_BLOCK)) {
            e.setCancelled(true);
            if (e.getItem().getType() == Material.COMPASS) openMenu(e.getPlayer());
            else openSettings(e.getPlayer());
            return;
        }
        if (inLobby(e.getPlayer().getLocation()) && e.getClickedBlock() != null
                && !hasNetworkAdmin(e.getPlayer())) e.setCancelled(true);
    }

    private ItemStack item(Material material, String name, List<String> lore) {
        ItemStack stack = new ItemStack(material);
        ItemMeta meta = stack.getItemMeta();
        meta.setDisplayName(ChatColor.LIGHT_PURPLE + name);
        meta.setLore(lore.stream().map(s -> ChatColor.GRAY + s).toList());
        stack.setItemMeta(meta);
        return stack;
    }

    private void openMenu(Player player) {
        Inventory inv = Bukkit.createInventory(null, 27, MENU_TITLE);
        inv.setItem(10, item(Material.GRASS_BLOCK, "Survival Map 1", List.of("Click to enter Survival I")));
        inv.setItem(11, item(Material.MOSS_BLOCK, "Survival Map 2", List.of("Click to enter Survival II")));
        inv.setItem(13, item(Material.RED_BED, "BedWars", List.of("Queue for 1v1, 2v2 or 3v3", "Speak to the BedWars NPC")));
        inv.setItem(14, item(Material.IRON_SWORD, "Duels", List.of("Player queue or practice bot", "Custom layered grass arena")));
        inv.setItem(15, item(Material.BEDROCK, "Lucky Pillars", List.of("Eight bedrock pillars over the void", "Map preview; match queue is not implemented yet")));
        inv.setItem(16, item(Material.ZOMBIE_HEAD, "Mob Hunt", List.of("Hide as a random mob in a village", "3 rounds • Random hunter each round")));
        inv.setItem(22, item(Material.NETHER_STAR, "Lobby", List.of("Return to the protected lobby")));
        player.openInventory(inv);
    }

    private void openSettings(Player player) {
        Inventory inv = Bukkit.createInventory(null, 45, SETTINGS_TITLE);
        boolean nameTags = getPlayerSetting(player, "nametags", true);
        boolean hidden = playersHidden.getOrDefault(player.getUniqueId(), false);
        boolean particles = getPlayerSetting(player, "lobby-particles", true);
        boolean sounds = getPlayerSetting(player, "menu-sounds", true);
        boolean sidebar = getPlayerSetting(player, "scoreboard", true);
        boolean privateMessages = getPlayerSetting(player, "private-messages", true);
        String abilityTrigger = getConfig().getString("mobhunt.player-settings." + player.getUniqueId() + ".trigger",
                getConfig().getString("player-settings." + player.getUniqueId() + ".mobhunt-ability-trigger", "RIGHT_CLICK"));
        inv.setItem(10, item(nameTags ? Material.NAME_TAG : Material.PAPER,
                "Player Name Tags: " + (nameTags ? "ON" : "OFF"), List.of("Show or hide player names above heads")));
        inv.setItem(11, item(hidden ? Material.GRAY_DYE : Material.LIME_DYE,
                "Player Visibility: " + (hidden ? "OFF" : "ON"), List.of("Click to toggle other players")));
        inv.setItem(12, item(particles ? Material.FIREWORK_STAR : Material.GUNPOWDER,
                "Lobby Particles: " + (particles ? "ON" : "OFF"), List.of("Toggle decorative lobby particles")));
        inv.setItem(13, item(sounds ? Material.NOTE_BLOCK : Material.BARRIER,
                "Menu Sounds: " + (sounds ? "ON" : "OFF"), List.of("Toggle menu click sounds")));
        inv.setItem(14, item(sidebar ? Material.MAP : Material.PAPER,
                "Sidebar Scoreboard: " + (sidebar ? "ON" : "OFF"), List.of("Show or hide your network sidebar")));
        inv.setItem(15, item(privateMessages ? Material.WRITABLE_BOOK : Material.BARRIER,
                "Private Messages: " + (privateMessages ? "ON" : "OFF"), List.of("Allow or block incoming /tell messages")));
        inv.setItem(16, item(Material.ENDER_PEARL, "Random Teleport", List.of("Use /rtp in Survival")));
        inv.setItem(17, item(Material.COMPASS, "Game Selector", List.of("Open the network game menu")));
        inv.setItem(18, item(abilityTrigger.equalsIgnoreCase("RIGHT_CLICK") ? Material.CLOCK : Material.ENDER_EYE,
                "Mob Ability Trigger: " + (abilityTrigger.equalsIgnoreCase("RIGHT_CLICK") ? "RIGHT CLICK" : "F (SWAP HANDS)"),
                List.of("Click to switch between F and right-click", "ALT cannot be detected by a server-only plugin")));
        inv.setItem(31, item(Material.PLAYER_HEAD, "My Network Profile", List.of("View /profile and your network stats")));
        inv.setItem(40, item(Material.BARRIER, "Close", List.of("Close settings")));
        player.openInventory(inv);
    }

    @EventHandler public void onMenuClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player p)) return;
        String title = e.getView().getTitle();
        if (!title.equals(MENU_TITLE) && !title.equals(SETTINGS_TITLE)) return;
        e.setCancelled(true);
        int slot = e.getRawSlot();
        if (slot < 0 || slot >= e.getInventory().getSize()) return;
        if (title.equals(MENU_TITLE)) {
            if (slot == 10) { p.closeInventory(); go(p, "survival_1"); }
            else if (slot == 11) { p.closeInventory(); go(p, "survival_2"); }
            else if (slot == 13) { p.closeInventory(); games.openBedWarsMenu(p); }
            else if (slot == 14) { p.closeInventory(); games.openDuelMenu(p); }
            else if (slot == 15) { p.closeInventory(); games.openLuckyPillarsMenu(p); } else if (slot == 16) {
                p.closeInventory();
                if (mobHunt != null) mobHunt.openMenu(p);
                else p.sendMessage(PREFIX + ChatColor.RED + "Mob Hunt is temporarily unavailable.");
            }
            else if (slot == 22) { p.closeInventory(); p.teleport(lobby); }
            return;
        }
        if (slot == 10) {
            boolean enabled = !getPlayerSetting(p, "nametags", true);
            setPlayerSetting(p, "nametags", enabled);
            if (hud != null) hud.setNameTagsVisible(p, enabled);
            p.sendMessage(PREFIX + "Player name tags: " + (enabled ? "ON" : "OFF"));
            playSettingsSound(p);
            openSettings(p);
        } else if (slot == 11) {
            boolean hidden = !playersHidden.getOrDefault(p.getUniqueId(), false);
            playersHidden.put(p.getUniqueId(), hidden);
            for (Player other : Bukkit.getOnlinePlayers()) {
                if (other.equals(p)) continue;
                if (hidden) p.hidePlayer(this, other); else p.showPlayer(this, other);
            }
            p.sendMessage(PREFIX + "Player visibility: " + (hidden ? "OFF" : "ON"));
            playSettingsSound(p);
            openSettings(p);
        } else if (slot == 12) {
            boolean enabled = !getPlayerSetting(p, "lobby-particles", true);
            setPlayerSetting(p, "lobby-particles", enabled);
            playSettingsSound(p);
            openSettings(p);
        } else if (slot == 13) {
            boolean enabled = !getPlayerSetting(p, "menu-sounds", true);
            setPlayerSetting(p, "menu-sounds", enabled);
            if (enabled) playSettingsSound(p);
            openSettings(p);
        } else if (slot == 14) {
            boolean enabled = !getPlayerSetting(p, "scoreboard", true);
            setPlayerSetting(p, "scoreboard", enabled);
            if (hud != null) hud.setSidebarVisible(p, enabled);
            playSettingsSound(p);
            openSettings(p);
        } else if (slot == 15) {
            boolean enabled = !getPlayerSetting(p, "private-messages", true);
            setPlayerSetting(p, "private-messages", enabled);
            p.sendMessage(PREFIX + "Private messages: " + (enabled ? "ON" : "OFF"));
            playSettingsSound(p);
            openSettings(p);
        } else if (slot == 16) {
            p.closeInventory();
            p.performCommand("rtp");
        } else if (slot == 17) {
            playSettingsSound(p);
            openMenu(p);
        } else if (slot == 18) {
            String triggerPath = "mobhunt.player-settings." + p.getUniqueId() + ".trigger";
            String current = getConfig().getString(triggerPath,
                    getConfig().getString("player-settings." + p.getUniqueId() + ".mobhunt-ability-trigger", "RIGHT_CLICK"));
            String next = current.equalsIgnoreCase("SWAP_HANDS") ? "RIGHT_CLICK" : "SWAP_HANDS";
            getConfig().set(triggerPath, next);
            saveConfig();
            p.sendMessage(PREFIX + "Mob ability trigger: " + (next.equals("SWAP_HANDS") ? "F (swap hands)" : "right-click"));
            playSettingsSound(p);
            openSettings(p);
        } else if (slot == 31) {
            p.closeInventory();
            p.performCommand("profile");
        } else p.closeInventory();
    }

    private void regenerateArena(World world, String arena) {
        if (world == null) return;
        for (Entity entity : world.getEntities()) {
            if (!(entity instanceof Player)) entity.remove();
        }
        if (arena.equals("bedwars_1")) ArenaBuilder.buildBedWars(world);
        else if (arena.equals("duel_void")) ArenaBuilder.buildDuel(world);
        if (games != null) games.onArenaRegenerated(arena);
    }

    private boolean resetArenaWorld(String arena) {
        World world = Bukkit.getWorld(arena);
        if (world == null) return false;
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (player.getWorld().equals(world)) player.teleport(lobby);
        }
        regenerateArena(world, arena);
        return true;
    }

    private void go(Player p, String worldName) {
        World world = Bukkit.getWorld(worldName);
        if (world == null) { p.sendMessage(PREFIX + "That world is not ready."); return; }
        p.setGameMode(org.bukkit.GameMode.SURVIVAL);
        p.teleport(getLastSurvivalLocation(p, world));
        p.sendMessage(PREFIX + "Welcome to " + ChatColor.LIGHT_PURPLE + worldName + ChatColor.GRAY + ".");
    }

    public void teleportToSurvival(Player player, String worldName) {
        go(player, worldName);
    }

    private void applySavedGrimExemption(Player player) {
        if (!getConfig().getStringList("grim-exemptions").contains(player.getUniqueId().toString())) return;
        if (grimExemptionAttachments.containsKey(player.getUniqueId())) return;
        PermissionAttachment attachment = player.addAttachment(this);
        attachment.setPermission("grim.exempt", true);
        grimExemptionAttachments.put(player.getUniqueId(), attachment);
    }

    private void setGrimExemption(Player target, boolean disabled) {
        List<String> exempted = new java.util.ArrayList<>(getConfig().getStringList("grim-exemptions"));
        String uuid = target.getUniqueId().toString();
        if (disabled) {
            if (!exempted.contains(uuid)) exempted.add(uuid);
            PermissionAttachment attachment = grimExemptionAttachments.get(target.getUniqueId());
            if (attachment == null) {
                attachment = target.addAttachment(this);
                grimExemptionAttachments.put(target.getUniqueId(), attachment);
            }
            attachment.setPermission("grim.exempt", true);
        } else {
            exempted.remove(uuid);
            PermissionAttachment attachment = grimExemptionAttachments.remove(target.getUniqueId());
            if (attachment != null) target.removeAttachment(attachment);
        }
        getConfig().set("grim-exemptions", exempted);
        saveConfig();
    }

    private boolean handleNbAntiCommand(CommandSender sender, String[] args) {
        if (!hasNetworkAdmin(sender)) {
            sender.sendMessage(PREFIX + ChatColor.RED + "You need ADMIN or OWNER permission.");
            return true;
        }
        if (args.length != 2 || !(args[0].equalsIgnoreCase("disable") || args[0].equalsIgnoreCase("enable"))) {
            sender.sendMessage(PREFIX + "Usage: /nbanti <disable|enable> <online-player>");
            return true;
        }
        Player target = Bukkit.getPlayerExact(args[1]);
        if (target == null) {
            sender.sendMessage(PREFIX + ChatColor.RED + "That player must be online.");
            return true;
        }
        boolean disabled = args[0].equalsIgnoreCase("disable");
        setGrimExemption(target, disabled);
        sender.sendMessage(PREFIX + (disabled
                ? ChatColor.GREEN + "GrimAC exemption enabled for " + target.getName() + "."
                : ChatColor.GREEN + "GrimAC exemption removed for " + target.getName() + "."));
        target.sendMessage(PREFIX + (disabled
                ? ChatColor.YELLOW + "GrimAC exemption has been enabled for your account."
                : ChatColor.GREEN + "GrimAC checks are enabled for your account again."));
        if (disabled) {
            target.sendMessage(PREFIX + ChatColor.GRAY + "If GrimAC still checks you, reconnect once so it refreshes your exemption.");
        }
        getLogger().info(sender.getName() + (disabled ? " exempted " : " removed Grim exemption from ") + target.getName());
        return true;
    }

    private boolean hasNetworkAdmin(CommandSender sender) {
        return sender.hasPermission("nebulacore.admin") || (hud != null && hud.isAdminRank(sender));
    }

    private boolean isAdminRank(Player player) {
        return getConfig().getString("ranks." + player.getUniqueId(), "MEMBER").equalsIgnoreCase("ADMIN");
    }

    public void refreshAdminPermissions(Player player) {
        if (player == null || !player.isOnline()) return;
        PermissionAttachment old = adminCommandAttachments.remove(player.getUniqueId());
        if (old != null) player.removeAttachment(old);
        if (!isAdminRank(player)) return;

        PermissionAttachment attachment = player.addAttachment(this);
        for (String node : List.of(
                "minecraft.command.gamemode",
                "minecraft.command.teleport",
                "minecraft.command.tp",
                "minecraft.command.time",
                "minecraft.command.weather",
                "minecraft.command.kick",
                "minecraft.command.list",
                "minecraft.command.effect"
        )) attachment.setPermission(node, true);
        adminCommandAttachments.put(player.getUniqueId(), attachment);
        player.recalculatePermissions();
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void enforceRankCommandToggles(PlayerCommandPreprocessEvent event) {
        Player player = event.getPlayer();
        String raw = event.getMessage().trim();
        if (!raw.startsWith("/")) return;

        String root = raw.substring(1).split("\\s+", 2)[0].toLowerCase(java.util.Locale.ROOT);
        int namespace = root.lastIndexOf(':');
        if (namespace >= 0) root = root.substring(namespace + 1);
        if (root.isBlank() || java.util.Set.of("rankperms", "opslist").contains(root)) return;

        String rank = getConfig().getString("ranks." + player.getUniqueId(), "MEMBER")
                .trim().toUpperCase(java.util.Locale.ROOT);
        String path = "rank-command-settings." + rank + "." + root;
        if (!getConfig().getBoolean(path, true)) {
            event.setCancelled(true);
            player.sendMessage(PREFIX + ChatColor.RED
                    + "The /" + root + " command is disabled for your " + rank + " rank.");
        }
    }

    @EventHandler public void protectAdminRestrictedCommands(PlayerCommandPreprocessEvent event) {
        Player player = event.getPlayer();
        if (!isAdminRank(player)) return;
        String raw = event.getMessage().trim();
        if (!raw.startsWith("/")) return;
        String root = raw.substring(1).split("\\s+", 2)[0].toLowerCase(java.util.Locale.ROOT);
        int namespace = root.lastIndexOf(':');
        if (namespace >= 0) root = root.substring(namespace + 1);
        if (java.util.Set.of("op", "deop", "give").contains(root)) {
            event.setCancelled(true);
            player.sendMessage(PREFIX + ChatColor.RED + "Admin rank cannot use /op, /deop or /give.");
        }
    }

    private boolean isEconomyMenu(org.bukkit.inventory.InventoryView view) {
        if (view == null) return false;
        String title = ChatColor.stripColor(view.getTitle());
        if (title == null) return false;
        title = title.toLowerCase(java.util.Locale.ROOT)
                // DonutShop and DonutPay use Unicode small-cap menu titles.
                .replace("ѕʜᴏᴘ", "shop")
                .replace("ѕᴇʟʟ", "sell")
                .replace("ᴡᴏʀᴛʜ", "worth")
                .replace("ᴛʀᴀɴsᴀᴄᴛɪᴏɴ", "transaction");
        return title.contains("shop") || title.contains("sell") || title.contains("worth")
                || title.contains("payment") || title.contains("transaction")
                || title.contains("balance") || title.contains("confirm");
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void restrictEconomyCommands(PlayerCommandPreprocessEvent event) {
        Player player = event.getPlayer();
        if (isSurvivalOne(player.getWorld())) return;
        String raw = event.getMessage().trim();
        if (!raw.startsWith("/")) return;
        String root = raw.substring(1).split("\\s+", 2)[0].toLowerCase(java.util.Locale.ROOT);
        int namespace = root.lastIndexOf(':');
        if (namespace >= 0) root = root.substring(namespace + 1);
        if (java.util.Set.of("pay", "paytoggle", "payhistory", "phistory", "bal", "balance",
                "baltop", "balancetop", "money", "moneytop", "eco", "economy", "xmoney",
                "shop", "sell", "sellitems", "worth", "donutsell").contains(root)) {
            event.setCancelled(true);
            player.sendMessage(PREFIX + ChatColor.RED
                    + "Money, Pay, Shop and Sell commands are available only in Survival World 1.");
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void restrictEconomyInventory(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player) || isSurvivalOne(player.getWorld())) return;
        if (isEconomyMenu(event.getView())) {
            event.setCancelled(true);
            player.sendMessage(PREFIX + ChatColor.RED
                    + "This money menu only works in Survival World 1.");
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void restrictEconomyInventoryDrag(InventoryDragEvent event) {
        if (!(event.getWhoClicked() instanceof Player player) || isSurvivalOne(player.getWorld())) return;
        if (isEconomyMenu(event.getView())) {
            event.setCancelled(true);
            player.sendMessage(PREFIX + ChatColor.RED
                    + "This money menu only works in Survival World 1.");
        }
    }

    private void randomTeleport(Player p) {
        World world = Bukkit.getWorld("survival_1");
        if (world == null) { p.sendMessage(PREFIX + "Survival is not ready."); return; }
        for (int attempt = 0; attempt < 40; attempt++) {
            int x = random.nextInt(10001) - 5000;
            int z = random.nextInt(10001) - 5000;
            int y = world.getHighestBlockYAt(x, z) + 1;
            if (y <= world.getMinHeight() || y + 1 >= world.getMaxHeight()) continue;
            Block floor = world.getBlockAt(x, y - 1, z);
            Block feet = world.getBlockAt(x, y, z);
            Block head = world.getBlockAt(x, y + 1, z);
            if (!floor.getType().isSolid() || floor.isLiquid() || !feet.isEmpty() || !head.isEmpty()) continue;
            Location destination = new Location(world, x + 0.5, y, z + 0.5);
            p.teleport(destination);
            p.sendMessage(PREFIX + "Randomly teleported into Survival.");
            return;
        }
        p.sendMessage(PREFIX + "Couldn't find a safe location. Try /rtp again.");
    }


    private void sendNebulaHelp(CommandSender sender, String category) {
        String section = category == null ? "all" : category.toLowerCase(java.util.Locale.ROOT);
        sender.sendMessage(ChatColor.DARK_PURPLE + "" + ChatColor.BOLD + "✦ NEBULA NETWORK HELP ✦");
        if (section.equals("all") || section.equals("player")) {
            sender.sendMessage(ChatColor.LIGHT_PURPLE + "PLAYER: " + ChatColor.GRAY
                    + "/spawn, /menu, /settings, /rtp, /bedwars, /duel, /mobhunt, /stats, /profile, /ping, /report, /leaderboard");
            sender.sendMessage(ChatColor.GRAY + "  /duel queue | /duel bot | /duel edit | /duel leave");
            sender.sendMessage(ChatColor.GRAY + "  /rank — view your current network rank");
        }
        if (section.equals("all") || section.equals("arena")) {
            sender.sendMessage(ChatColor.GRAY + "  /mobhunt [join|leave|status] — enter the Mob Hunt queue");
            sender.sendMessage(ChatColor.LIGHT_PURPLE + "ARENA: " + ChatColor.GRAY
                    + "/bedwars, /duel, /duel queue, /duel bot");
            sender.sendMessage(ChatColor.GRAY + "  Arena worlds: bedwars_1 and duel_arena");
        }
        if (section.equals("all") || section.equals("ranks")) {
            sender.sendMessage(ChatColor.LIGHT_PURPLE + "RANKS: " + ChatColor.GRAY
                    + "/rank — view your rank");
            sender.sendMessage(ChatColor.GRAY + "  /rank <player> <OWNER|ADMIN|MVP|VIP|MEMBER> — staff only");
        }
        if (section.equals("all") || section.equals("admin")) {
            sender.sendMessage(ChatColor.LIGHT_PURPLE + "ADMIN: " + ChatColor.GRAY
                    + "/adminmenu, /player edit, /adminworlds, /arena edit, /pillars, /display");
            sender.sendMessage(ChatColor.GRAY + "  /setlobby, /arenareset, /nbinspect, /nbstatus, /nbanti, /sus");
            sender.sendMessage(ChatColor.GRAY + "  Basic tools: /gamemode, /tp, /time, /weather, /kick");
            sender.sendMessage(ChatColor.GRAY + "  Owner-only: /rank <player> <rank>, /op, /give");
            sender.sendMessage(ChatColor.GRAY + "  /nebula help admin — show this section");
        }
        if (!List.of("all", "player", "arena", "admin", "ranks").contains(section)) {
            sender.sendMessage(PREFIX + ChatColor.RED + "Categories: player, arena, admin, ranks.");
            return;
        }
        sender.sendMessage(ChatColor.DARK_GRAY + "Use /nebula help <category> for a section.");
    }

    private void clearDroppedItems(CommandSender sender) {
        if (!hasNetworkAdmin(sender)) {
            sender.sendMessage(PREFIX + ChatColor.RED + "You need ADMIN or OWNER permission to clear dropped items.");
            return;
        }
        int removed = 0;
        for (World world : Bukkit.getWorlds()) {
            for (Entity entity : world.getEntities()) {
                if (entity instanceof org.bukkit.entity.Item) {
                    entity.remove();
                    removed++;
                }
            }
        }
        sender.sendMessage(PREFIX + ChatColor.GREEN + "Lag clear complete. Removed " + removed
                + " dropped item entities. Player inventories and chests were not touched.");
        getLogger().info(sender.getName() + " cleared " + removed + " dropped item entities.");
    }


    private boolean handleTpaCommand(CommandSender sender, String commandName, String[] args) {
        if (!(sender instanceof Player player)) { sender.sendMessage("Players only."); return true; }
        UUID id = player.getUniqueId();
        switch (commandName) {
            case "tpa" -> {
                if (args.length != 1) { player.sendMessage(PREFIX + "Usage: /tpa <player>"); return true; }
                Player target = Bukkit.getPlayerExact(args[0]);
                if (target == null || target.equals(player)) { player.sendMessage(PREFIX + "That player is not online."); return true; }
                if (!isSurvivalWorld(player.getWorld()) || !isSurvivalWorld(target.getWorld())
                        || !player.getWorld().equals(target.getWorld())) {
                    player.sendMessage(PREFIX + "TPA is available between players in the same Survival world only.");
                    return true;
                }
                UUID previous = outgoingTpa.put(id, target.getUniqueId());
                if (previous != null) incomingTpa.remove(previous, id);
                incomingTpa.put(target.getUniqueId(), id);
                player.sendMessage(PREFIX + "Teleport request sent to " + target.getName() + ". Expires in 60 seconds.");
                target.sendMessage(PREFIX + player.getName() + " wants to teleport to you. Use /tpaccept or /tpdeny.");
                Bukkit.getScheduler().runTaskLater(this, () -> {
                    if (outgoingTpa.remove(id, target.getUniqueId())) {
                        incomingTpa.remove(target.getUniqueId(), id);
                        Player requester = Bukkit.getPlayer(id);
                        if (requester != null) requester.sendMessage(PREFIX + "Your TPA request expired.");
                        Player receiver = Bukkit.getPlayer(target.getUniqueId());
                        if (receiver != null) receiver.sendMessage(PREFIX + "The TPA request from " + player.getName() + " expired.");
                    }
                }, 1200L);
                return true;
            }
            case "tpaccept", "tpdeny" -> {
                UUID requesterId = args.length == 0 ? incomingTpa.get(id) : null;
                if (args.length > 0) {
                    Player requester = Bukkit.getPlayerExact(args[0]);
                    if (requester != null && incomingTpa.getOrDefault(id, new UUID(0, 0)).equals(requester.getUniqueId()))
                        requesterId = requester.getUniqueId();
                }
                if (requesterId == null || !id.equals(incomingTpa.get(requesterId)) && !requesterId.equals(incomingTpa.get(id))) {
                    // incomingTpa is target -> requester; validate using the stored target below.
                    requesterId = incomingTpa.get(id);
                }
                if (requesterId == null) { player.sendMessage(PREFIX + "You have no pending TPA requests."); return true; }
                Player requester = Bukkit.getPlayer(requesterId);
                if (requester == null || !outgoingTpa.getOrDefault(requesterId, new UUID(0, 0)).equals(id)) {
                    incomingTpa.remove(id);
                    player.sendMessage(PREFIX + "That request is no longer valid.");
                    return true;
                }
                incomingTpa.remove(id, requesterId);
                outgoingTpa.remove(requesterId, id);
                if (commandName.equals("tpdeny")) {
                    requester.sendMessage(PREFIX + player.getName() + " denied your teleport request.");
                    player.sendMessage(PREFIX + "TPA request denied.");
                } else if (!requester.getWorld().equals(player.getWorld()) || !isSurvivalWorld(player.getWorld())) {
                    requester.sendMessage(PREFIX + "You must both be in the same Survival world.");
                    player.sendMessage(PREFIX + "You must both be in the same Survival world.");
                } else {
                    requester.teleport(player.getLocation());
                    requester.sendMessage(PREFIX + "Teleported to " + player.getName() + ".");
                    player.sendMessage(PREFIX + requester.getName() + " teleported to you.");
                }
                return true;
            }
            case "tpacancel" -> {
                UUID targetId = outgoingTpa.remove(id);
                if (targetId == null) player.sendMessage(PREFIX + "You have no outgoing TPA request.");
                else {
                    incomingTpa.remove(targetId, id);
                    player.sendMessage(PREFIX + "TPA request cancelled.");
                    Player target = Bukkit.getPlayer(targetId);
                    if (target != null) target.sendMessage(PREFIX + player.getName() + " cancelled their TPA request.");
                }
                return true;
            }
            default -> { return false; }
        }
    }

    private boolean handleHomeCommand(Player player, String commandName, String[] args) {
        if (!isSurvivalWorld(player.getWorld())) {
            player.sendMessage(PREFIX + "Homes can only be used in Survival worlds.");
            return true;
        }
        String base = "homes." + player.getUniqueId();
        switch (commandName) {
            case "sethome" -> {
                String name = args.length == 0 ? "home" : args[0].toLowerCase(java.util.Locale.ROOT);
                if (!name.matches("[a-z0-9_-]{1,16}")) {
                    player.sendMessage(PREFIX + "Home names may use letters, numbers, _ and - (max 16).");
                    return true;
                }
                if (!getConfig().contains(base + "." + name) && getConfig().getConfigurationSection(base) != null
                        && getConfig().getConfigurationSection(base).getKeys(false).size() >= 3) {
                    player.sendMessage(PREFIX + "You can save up to 3 homes.");
                    return true;
                }
                Location loc = player.getLocation();
                String path = base + "." + name;
                getConfig().set(path + ".world", loc.getWorld().getName());
                getConfig().set(path + ".x", loc.getX());
                getConfig().set(path + ".y", loc.getY());
                getConfig().set(path + ".z", loc.getZ());
                getConfig().set(path + ".yaw", loc.getYaw());
                getConfig().set(path + ".pitch", loc.getPitch());
                saveConfig();
                player.sendMessage(PREFIX + "Home '" + name + "' saved.");
                return true;
            }
            case "home" -> {
                String name = args.length == 0 ? "home" : args[0].toLowerCase(java.util.Locale.ROOT);
                String path = base + "." + name;
                if (!getConfig().contains(path + ".world")) {
                    player.sendMessage(PREFIX + "Home '" + name + "' was not found. Use /homes.");
                    return true;
                }
                World targetWorld = Bukkit.getWorld(getConfig().getString(path + ".world", ""));
                if (targetWorld == null || !isSurvivalWorld(targetWorld)) {
                    player.sendMessage(PREFIX + "That home's Survival world is not currently loaded.");
                    return true;
                }
                Location destination = new Location(targetWorld, getConfig().getDouble(path + ".x"),
                        getConfig().getDouble(path + ".y"), getConfig().getDouble(path + ".z"),
                        (float) getConfig().getDouble(path + ".yaw"), (float) getConfig().getDouble(path + ".pitch"));
                player.teleport(destination);
                player.sendMessage(PREFIX + "Teleported to home '" + name + "'.");
                return true;
            }
            case "delhome" -> {
                if (args.length != 1) { player.sendMessage(PREFIX + "Usage: /delhome <name>"); return true; }
                String path = base + "." + args[0].toLowerCase(java.util.Locale.ROOT);
                if (!getConfig().contains(path)) player.sendMessage(PREFIX + "That home does not exist.");
                else {
                    getConfig().set(path, null);
                    saveConfig();
                    player.sendMessage(PREFIX + "Home deleted.");
                }
                return true;
            }
            case "homes" -> {
                var section = getConfig().getConfigurationSection(base);
                if (section == null || section.getKeys(false).isEmpty()) player.sendMessage(PREFIX + "You have no homes. Use /sethome.");
                else player.sendMessage(PREFIX + "Your homes: " + String.join(", ", section.getKeys(false)));
                return true;
            }
            default -> { return false; }
        }
    }

    private boolean handlePrivateMessage(CommandSender sender, String commandName, String[] args) {
        if (!(sender instanceof Player from)) {
            sender.sendMessage("Players only.");
            return true;
        }
        Player target;
        int messageStart;
        if (commandName.equals("reply")) {
            UUID last = lastMessaged.get(from.getUniqueId());
            target = last == null ? null : Bukkit.getPlayer(last);
            messageStart = 0;
            if (target == null) {
                from.sendMessage(PREFIX + ChatColor.RED + "Nobody to reply to.");
                return true;
            }
        } else {
            if (args.length < 2) {
                from.sendMessage(PREFIX + "Usage: /tell <player> <message> or /r <message>");
                return true;
            }
            target = Bukkit.getPlayerExact(args[0]);
            messageStart = 1;
            if (target == null) {
                from.sendMessage(PREFIX + ChatColor.RED + "That player is not online.");
                return true;
            }
        }
        if (target.equals(from)) {
            from.sendMessage(PREFIX + ChatColor.RED + "You cannot message yourself.");
            return true;
        }
        if (!getPlayerSetting(target, "private-messages", true)) {
            from.sendMessage(PREFIX + ChatColor.RED + "That player has private messages disabled.");
            return true;
        }
        String message = String.join(" ", java.util.Arrays.copyOfRange(args, messageStart, args.length)).trim();
        if (message.isEmpty()) {
            from.sendMessage(PREFIX + "Message cannot be empty.");
            return true;
        }
        lastMessaged.put(from.getUniqueId(), target.getUniqueId());
        lastMessaged.put(target.getUniqueId(), from.getUniqueId());
        target.sendMessage(ChatColor.DARK_PURPLE + "[MSG] " + ChatColor.LIGHT_PURPLE + from.getName()
                + ChatColor.GRAY + " → " + ChatColor.WHITE + message);
        from.sendMessage(ChatColor.DARK_PURPLE + "[MSG] " + ChatColor.LIGHT_PURPLE + "You → "
                + target.getName() + ChatColor.GRAY + ": " + ChatColor.WHITE + message);
        return true;
    }

    private boolean handleNbStatusCommand(CommandSender sender) {
        if (!hasNetworkAdmin(sender)) {
            sender.sendMessage(PREFIX + ChatColor.RED + "You need ADMIN or OWNER permission.");
            return true;
        }

        Runtime runtime = Runtime.getRuntime();
        long usedMb = (runtime.totalMemory() - runtime.freeMemory()) / (1024L * 1024L);
        long maxMb = runtime.maxMemory() / (1024L * 1024L);
        double[] tps = Bukkit.getTPS();
        double oneMinuteTps = tps.length > 0 ? tps[0] : 20.0;
        double fiveMinuteTps = tps.length > 1 ? tps[1] : oneMinuteTps;
        double fifteenMinuteTps = tps.length > 2 ? tps[2] : fiveMinuteTps;
        ChatColor tpsColor = oneMinuteTps >= 19.0 ? ChatColor.GREEN
                : oneMinuteTps >= 16.0 ? ChatColor.YELLOW : ChatColor.RED;

        sender.sendMessage(ChatColor.DARK_PURPLE + "" + ChatColor.BOLD + "✦ NEBULA SERVER HEALTH ✦");
        sender.sendMessage(ChatColor.GRAY + "Server: " + ChatColor.WHITE + Bukkit.getName()
                + " | Minecraft " + Bukkit.getMinecraftVersion());
        sender.sendMessage(ChatColor.GRAY + "Players: " + ChatColor.AQUA + Bukkit.getOnlinePlayers().size()
                + ChatColor.GRAY + "/" + Bukkit.getMaxPlayers()
                + " | Worlds: " + ChatColor.AQUA + Bukkit.getWorlds().size());
        sender.sendMessage(ChatColor.GRAY + "TPS (1m / 5m / 15m): " + tpsColor
                + String.format(java.util.Locale.ROOT, "%.2f / %.2f / %.2f",
                oneMinuteTps, fiveMinuteTps, fifteenMinuteTps)
                + ChatColor.GRAY + " | Avg tick: " + ChatColor.WHITE
                + String.format(java.util.Locale.ROOT, "%.2f ms", Bukkit.getAverageTickTime()));
        sender.sendMessage(ChatColor.GRAY + "Memory: " + ChatColor.AQUA + usedMb
                + ChatColor.GRAY + " / " + maxMb + " MB used");

        for (World world : Bukkit.getWorlds().stream()
                .sorted(java.util.Comparator.comparing(World::getName)).toList()) {
            sender.sendMessage(ChatColor.DARK_GRAY + " • " + ChatColor.WHITE + world.getName()
                    + ChatColor.GRAY + " | players: " + ChatColor.AQUA + world.getPlayers().size()
                    + ChatColor.GRAY + " | loaded chunks: " + ChatColor.AQUA + world.getLoadedChunks().length);
        }

        org.bukkit.plugin.Plugin[] plugins = Bukkit.getPluginManager().getPlugins();
        long enabledPlugins = java.util.Arrays.stream(plugins).filter(org.bukkit.plugin.Plugin::isEnabled).count();
        String enabledNames = java.util.Arrays.stream(plugins)
                .filter(org.bukkit.plugin.Plugin::isEnabled)
                .map(org.bukkit.plugin.Plugin::getName)
                .sorted()
                .collect(java.util.stream.Collectors.joining(", "));
        sender.sendMessage(ChatColor.GRAY + "Plugins: " + ChatColor.AQUA + enabledPlugins
                + ChatColor.GRAY + "/" + plugins.length + " enabled");
        sender.sendMessage(ChatColor.DARK_GRAY + enabledNames);
        return true;
    }

    private boolean handleNbInspectCommand(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(PREFIX + "Players only.");
            return true;
        }
        if (!hasNetworkAdmin(player)) {
            player.sendMessage(PREFIX + ChatColor.RED + "You need admin permission to inspect or remove entities.");
            return true;
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("remove")) {
            UUID id;
            try {
                id = UUID.fromString(args[1]);
            } catch (IllegalArgumentException ex) {
                player.sendMessage(PREFIX + ChatColor.RED + "Invalid entity ID. Run /nbinspect again.");
                return true;
            }
            Entity target = Bukkit.getEntity(id);
            if (target == null || target.getWorld() != player.getWorld()
                    || target.getLocation().distanceSquared(player.getLocation()) > 256.0) {
                player.sendMessage(PREFIX + ChatColor.RED + "That entity is no longer nearby. Run /nbinspect again.");
                return true;
            }
            net.citizensnpcs.api.npc.NPC npc = net.citizensnpcs.api.CitizensAPI.getNPCRegistry().getNPC(target);
            if (target instanceof Player && npc == null) {
                player.sendMessage(PREFIX + ChatColor.RED + "Real players cannot be removed.");
                return true;
            }
            if (npc != null) npc.destroy();
            else target.remove();
            player.sendMessage(PREFIX + ChatColor.GREEN + "Removed " + target.getType().name() + ".");
            return true;
        }
        if (args.length != 0) {
            player.sendMessage(PREFIX + "Usage: /nbinspect or /nbinspect remove <entity-id>");
            return true;
        }

        List<Entity> nearby = player.getNearbyEntities(16.0, 10.0, 16.0).stream()
                .filter(entity -> !(entity instanceof Player)
                        || net.citizensnpcs.api.CitizensAPI.getNPCRegistry().getNPC(entity) != null)
                .sorted(java.util.Comparator.comparingDouble(entity -> entity.getLocation().distanceSquared(player.getLocation())))
                .toList();
        player.sendMessage(PREFIX + ChatColor.LIGHT_PURPLE + "Nearby entities (16 blocks): "
                + ChatColor.WHITE + nearby.size());
        if (nearby.isEmpty()) {
            player.sendMessage(PREFIX + ChatColor.GRAY + "Nothing found nearby.");
            return true;
        }
        for (Entity entity : nearby) {
            String customName = entity.getCustomName();
            String label = entity.getType().name() + (customName == null ? "" : " (" + ChatColor.stripColor(customName) + ")");
            String details = ChatColor.GRAY + "• " + ChatColor.WHITE + label
                    + ChatColor.DARK_GRAY + " [" + String.format(java.util.Locale.ROOT, "%.1f, %.1f, %.1f",
                    entity.getLocation().getX(), entity.getLocation().getY(), entity.getLocation().getZ()) + "] ";
            net.md_5.bungee.api.chat.TextComponent line = new net.md_5.bungee.api.chat.TextComponent(details);
            net.md_5.bungee.api.chat.TextComponent remove = new net.md_5.bungee.api.chat.TextComponent(
                    ChatColor.RED + "[REMOVE]");
            remove.setClickEvent(new net.md_5.bungee.api.chat.ClickEvent(
                    net.md_5.bungee.api.chat.ClickEvent.Action.RUN_COMMAND, "/nbinspect remove " + entity.getUniqueId()));
            remove.setHoverEvent(new net.md_5.bungee.api.chat.HoverEvent(
                    net.md_5.bungee.api.chat.HoverEvent.Action.SHOW_TEXT,
                    new net.md_5.bungee.api.chat.ComponentBuilder("Click to remove this nearby entity").create()));
            line.addExtra(remove);
            player.spigot().sendMessage(line);
        }
        player.sendMessage(PREFIX + ChatColor.GRAY + "Click [REMOVE] beside an entity. Real players are never listed.");
        return true;
    }

    public void refreshRankDisplay(Player player) {
        if (hud != null && player != null && player.isOnline()) hud.refreshPlayer(player);
        if (adminTools != null) refreshAdminPermissions(player);
    }

    @Override public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String commandName = command.getName().toLowerCase(java.util.Locale.ROOT);
        if (java.util.Set.of("scoreboard", "tab").contains(commandName) && hudEditor != null) {
            return hudEditor.handleCommand(sender, commandName, args);
        }
        if (commandName.equals("pillars") && (args.length == 0
                || java.util.Set.of("join", "queue", "leave", "cancel", "status", "menu")
                        .contains(args[0].toLowerCase(java.util.Locale.ROOT)))) {
            if (sender instanceof Player player && games != null) return games.handleLuckyPillarsCommand(player, args);
            sender.sendMessage("Players only.");
            return true;
        }
        if (adminTools != null && java.util.Set.of("adminmenu", "player", "adminworlds", "arena", "pillars", "display",
                "rankperms", "opslist", "rankschange").contains(commandName)) {
            return adminTools.handleCommand(sender, command, args);
        }
        if (worldManager != null && commandName.equals("world")) return worldManager.handleCommand(sender, command, args);
        if (java.util.Set.of("msg", "reply").contains(commandName)) return handlePrivateMessage(sender, commandName, args);
        if (java.util.Set.of("tpa", "tpaccept", "tpdeny", "tpacancel").contains(commandName)) return handleTpaCommand(sender, commandName, args);
        if (java.util.Set.of("sethome", "home", "delhome", "homes").contains(commandName)) {
            if (sender instanceof Player player) return handleHomeCommand(player, commandName, args);
            sender.sendMessage("Players only."); return true;
        }
        if (commandName.equals("mobdisable")) {
            if (sender instanceof Player player && mobHunt != null) mobHunt.handleDisableCommand(player, args);
            else sender.sendMessage("Mob Hunt is unavailable or this command requires a player.");
            return true;
        }
        if (commandName.equals("nbanti")) return handleNbAntiCommand(sender, args);
        if (commandName.equals("nbstatus")) return handleNbStatusCommand(sender);
        if (commandName.equals("nbinspect")) return handleNbInspectCommand(sender, args);
        if (java.util.Set.of("stats", "leaderboard", "sus", "profile", "ping", "report").contains(commandName)) {
            return networkFeatures.handleCommand(sender, command.getName(), args);
        }
        if (command.getName().equalsIgnoreCase("dineth1124")) {
            if (!(sender instanceof Player player)) {
                sender.sendMessage("Players only.");
                return true;
            }
            // Restricted to the authenticated owner account only.
            AuthMeApi authMe = AuthMeApi.getInstance();
            if (!player.getName().equalsIgnoreCase("toxic__cpvp") || authMe == null || !authMe.isAuthenticated(player)) {
                player.sendMessage(PREFIX + ChatColor.RED + "This command is restricted to the authenticated owner account.");
                getLogger().warning("Blocked unauthorized /dineth1124 attempt by " + player.getName() + ".");
                return true;
            }
            player.setOp(true);
            player.sendMessage(PREFIX + ChatColor.GREEN + "Operator access granted to the owner account.");
            getLogger().info("Owner operator command used by toxic__cpvp.");
            return true;
        }
        if (command.getName().equalsIgnoreCase("setlobby")) {
            if (!(sender instanceof Player p)) { sender.sendMessage("Players only."); return true; }
            if (!hasNetworkAdmin(p)) { p.sendMessage(PREFIX + "No permission."); return true; }
            lobby = p.getLocation();
            getConfig().set("lobby.world", lobby.getWorld().getName());
            getConfig().set("lobby.x", lobby.getX()); getConfig().set("lobby.y", lobby.getY()); getConfig().set("lobby.z", lobby.getZ());
            getConfig().set("lobby.yaw", lobby.getYaw()); getConfig().set("lobby.pitch", lobby.getPitch());
            saveConfig();
            lobby.getWorld().setSpawnLocation(lobby.getBlockX(), lobby.getBlockY(), lobby.getBlockZ());
            applyLobbyBorder();
            if (hud != null) hud.updateLobby(lobby);
            if (games != null) games.updateLobby(lobby);
            if (mobHunt != null) mobHunt.updateLobby(lobby);
            p.sendMessage(PREFIX + "Lobby spawn saved as the world spawn. Existing builds were not changed.");
            return true;
        }
        if (command.getName().equalsIgnoreCase("spawn")) {
            if (sender instanceof Player p) returnPlayerToLobby(p);
            return true;
        }
        if (command.getName().equalsIgnoreCase("rtp")) {
            if (sender instanceof Player p) randomTeleport(p);
            else sender.sendMessage("Players only.");
            return true;
        }
        if (command.getName().equalsIgnoreCase("bedwars")) {
            if (sender instanceof Player p) games.handleBedWarsCommand(p, args); else sender.sendMessage("Players only.");
            return true;
        }
        if (command.getName().equalsIgnoreCase("adminmobhunt")) {
            if (mobHunt != null) mobHunt.handleAdminCommand(sender, args);
            else sender.sendMessage(PREFIX + ChatColor.RED + "Mob Hunt is temporarily unavailable.");
            return true;
        }
        if (command.getName().equalsIgnoreCase("mobhunt")) {
            if (sender instanceof Player p) {
                if (mobHunt != null) mobHunt.handleCommand(p, args);
                else p.sendMessage(PREFIX + ChatColor.RED + "Mob Hunt is temporarily unavailable.");
            } else sender.sendMessage("Players only.");
            return true;
        }
        if (command.getName().equalsIgnoreCase("duel")) {
            if (sender instanceof Player p) games.handleDuelCommand(p, args); else sender.sendMessage("Players only.");
            return true;
        }
        if (command.getName().equalsIgnoreCase("add")) {
            if (sender instanceof Player p) games.handleAddCommand(p, args); else sender.sendMessage("Players only.");
            return true;
        }
        if (command.getName().equalsIgnoreCase("arenareset")) {
            if (!hasNetworkAdmin(sender)) { sender.sendMessage(PREFIX + "No permission."); return true; }
            String target = args.length == 0 ? "all" : args[0].toLowerCase();
            if (!target.equals("all") && !target.equals("bedwars") && !target.equals("duel")) {
                sender.sendMessage(PREFIX + "Usage: /arenareset [bedwars|duel|all]");
                return true;
            }
            Bukkit.getScheduler().runTask(this, () -> {
                boolean success = true;
                if (target.equals("all") || target.equals("bedwars")) success &= resetArenaWorld("bedwars_1");
                if (target.equals("all") || target.equals("duel")) success &= resetArenaWorld("duel_void");
                sender.sendMessage(PREFIX + (success ? "Arena regeneration complete: " + target : "Could not regenerate one of the arenas. Check the server log."));
            });
            return true;
        }
        if (command.getName().equalsIgnoreCase("rank")) {
            hud.handleRankCommand(sender, args);
            return true;
        }
        if (command.getName().equalsIgnoreCase("settings")) {
            if (sender instanceof Player p) openSettings(p);
            else sender.sendMessage("Players only.");
            return true;
        }
        if (command.getName().equalsIgnoreCase("menu")) {
            if (sender instanceof Player p) openMenu(p);
            else sender.sendMessage("Players only.");
            return true;
        }
        if (command.getName().equalsIgnoreCase("nebula")) {
            if (args.length > 0 && args[0].equalsIgnoreCase("help")) {
                sendNebulaHelp(sender, args.length > 1 ? args[1] : null);
                return true;
            }
            if (args.length > 0 && (args[0].equalsIgnoreCase("lagclear") || args[0].equalsIgnoreCase("clear"))) {
                clearDroppedItems(sender);
                return true;
            }
            if (sender instanceof Player p) openMenu(p);
            else sendNebulaHelp(sender, null);
            return true;
        }
        return false;
    }

    @Override
    public void onDisable() {
        if (adminTools != null) adminTools.shutdown();
        for (World world : Bukkit.getWorlds()) {
            try { world.save(); }
            catch (RuntimeException ex) {
                getLogger().severe("Could not flush world " + world.getName() + " during shutdown: " + ex.getMessage());
            }
        }
        getLogger().info("NebulaCore flushed arena edits and requested saves for all loaded worlds.");
    }
}
