package net.nebula.core;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.nio.file.*;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import org.bukkit.*;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

public final class NebulaWorldManager implements Listener {
    private static final String PREFIX = ChatColor.DARK_PURPLE + "" + ChatColor.BOLD + "NEBULA " + ChatColor.LIGHT_PURPLE + "» " + ChatColor.GRAY;
    private static final String SEARCH_MENU = ChatColor.DARK_PURPLE + "WORLD SEARCH RESULTS";
    private static final int MAX_DOWNLOAD_BYTES = 200 * 1024 * 1024;
    private static final long MAX_UNPACKED_BYTES = 1024L * 1024L * 1024L;
    private final JavaPlugin plugin;
    private final NamespacedKey projectSlugKey;
    private final NamespacedKey projectIdKey;

    public NebulaWorldManager(JavaPlugin plugin) {
        this.plugin = plugin;
        this.projectSlugKey = new NamespacedKey(plugin, "world_project_slug");
        this.projectIdKey = new NamespacedKey(plugin, "world_project_id");
    }

    public void enable() {
        Bukkit.getPluginManager().registerEvents(this, plugin);
    }

    private boolean isAdmin(CommandSender sender) {
        if (sender.hasPermission("nebulacore.admin")) return true;
        if (!(sender instanceof Player player)) return true;
        String rank = plugin.getConfig().getString("ranks." + player.getUniqueId(), "MEMBER");
        return rank.equalsIgnoreCase("OWNER") || rank.equalsIgnoreCase("ADMIN");
    }

    public boolean handleCommand(CommandSender sender, Command command, String[] args) {
        if (!isAdmin(sender)) {
            sender.sendMessage(PREFIX + ChatColor.RED + "Admin or Owner rank required.");
            return true;
        }
        if (args.length == 0) {
            sender.sendMessage(PREFIX + "Usage: /world search <map name> | /world url <direct-zip-url> <world_name>");
            return true;
        }
        if (args[0].equalsIgnoreCase("search")) {
            if (!(sender instanceof Player player)) { sender.sendMessage("Players only."); return true; }
            if (args.length < 2) {
                player.sendMessage(PREFIX + "Usage: /world search <map name>");
                return true;
            }
            searchMaps(player, String.join(" ", Arrays.copyOfRange(args, 1, args.length)));
            return true;
        }
        if (args[0].equalsIgnoreCase("url")) {
            if (args.length != 3) {
                sender.sendMessage(PREFIX + "Usage: /world url <direct-zip-url> <world_name>");
                return true;
            }
            String worldName = args[2];
            if (!worldName.matches("[A-Za-z0-9_-]{3,32}")) {
                sender.sendMessage(PREFIX + "World name must be 3-32 letters, numbers, _ or -.");
                return true;
            }
            importWorld(sender, args[1], worldName);
            return true;
        }
        sender.sendMessage(PREFIX + "Usage: /world search <map name> | /world url <direct-zip-url> <world_name>");
        return true;
    }

    private void searchMaps(Player player, String query) {
        player.sendMessage(PREFIX + "Searching the Modrinth world-map catalogue for: " + ChatColor.AQUA + query);
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                String encoded = java.net.URLEncoder.encode(query, java.nio.charset.StandardCharsets.UTF_8);
                URL url = URI.create("https://api.modrinth.com/v2/search?query=" + encoded
                        + "&facets=%5B%5B%22project_type%3Aworld%22%5D%5D&limit=18").toURL();
                HttpURLConnection connection = (HttpURLConnection) url.openConnection();
                connection.setRequestMethod("GET");
                connection.setConnectTimeout(10000);
                connection.setReadTimeout(15000);
                connection.setRequestProperty("User-Agent", "NebulaNetwork/1.0 (Minecraft world search)");
                try (InputStream in = connection.getInputStream()) {
                    String body = new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
                    JsonArray hits = JsonParser.parseString(body).getAsJsonObject().getAsJsonArray("hits");
                    List<JsonObject> results = new ArrayList<>();
                    for (JsonElement element : hits) {
                        if (element.isJsonObject()) results.add(element.getAsJsonObject());
                    }
                    Bukkit.getScheduler().runTask(plugin, () -> openResults(player, results));
                } finally {
                    connection.disconnect();
                }
            } catch (Exception ex) {
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (player.isOnline()) player.sendMessage(PREFIX + ChatColor.RED + "World search failed: " + ex.getMessage());
                });
            }
        });
    }

    private void openResults(Player player, List<JsonObject> results) {
        if (!player.isOnline()) return;
        Inventory inv = Bukkit.createInventory(null, 54, SEARCH_MENU);
        int slot = 0;
        for (JsonObject result : results) {
            if (slot >= 45) break;
            String title = string(result, "title", "Unnamed map");
            String slug = string(result, "slug", "");
            String id = string(result, "project_id", "");
            String description = string(result, "description", "Community world map");
            ItemStack item = new ItemStack(Material.MAP);
            ItemMeta meta = item.getItemMeta();
            meta.setDisplayName(ChatColor.AQUA + title);
            meta.setLore(List.of(ChatColor.GRAY + trim(description, 70),
                    ChatColor.DARK_GRAY + "Modrinth project: " + slug,
                    ChatColor.YELLOW + "Click to show project page and import instructions."));
            meta.getPersistentDataContainer().set(projectSlugKey, PersistentDataType.STRING, slug);
            meta.getPersistentDataContainer().set(projectIdKey, PersistentDataType.STRING, id);
            item.setItemMeta(meta);
            inv.setItem(slot++, item);
        }
        if (results.isEmpty()) inv.setItem(22, named(Material.BARRIER, "No world maps found", "Try a different search phrase."));
        inv.setItem(49, named(Material.BARRIER, "Close", ""));
        player.openInventory(inv);
    }

    private String string(JsonObject object, String key, String fallback) {
        return object.has(key) && !object.get(key).isJsonNull() ? object.get(key).getAsString() : fallback;
    }

    private String trim(String value, int max) {
        return value.length() <= max ? value : value.substring(0, max - 3) + "...";
    }

    private ItemStack named(Material material, String title, String lore) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.LIGHT_PURPLE + title);
        meta.setLore(List.of(ChatColor.GRAY + lore));
        item.setItemMeta(meta);
        return item;
    }

    @EventHandler
    public void onSearchClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player) || !event.getView().getTitle().equals(SEARCH_MENU)) return;
        event.setCancelled(true);
        ItemStack item = event.getCurrentItem();
        if (item == null || !item.hasItemMeta()) return;
        ItemMeta meta = item.getItemMeta();
        String slug = meta.getPersistentDataContainer().get(projectSlugKey, PersistentDataType.STRING);
        if (slug == null || slug.isBlank()) return;
        player.closeInventory();
        player.sendMessage(PREFIX + ChatColor.GREEN + "Map project selected: " + ChatColor.AQUA + slug);
        player.sendMessage(PREFIX + "Project page: https://modrinth.com/project/" + slug);
        player.sendMessage(PREFIX + "For a direct ZIP download, use /world url <direct-zip-url> <world_name>.");
    }

    private boolean allowedHost(String host) {
        String value = host.toLowerCase(Locale.ROOT);
        return value.equals("cdn.modrinth.com") || value.equals("github.com")
                || value.equals("objects.githubusercontent.com") || value.equals("release-assets.githubusercontent.com")
                || value.equals("mediafilez.forgecdn.net");
    }

    private void importWorld(CommandSender sender, String rawUrl, String worldName) {
        final URI uri;
        try {
            uri = URI.create(rawUrl);
            if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null || !allowedHost(uri.getHost())) {
                sender.sendMessage(PREFIX + ChatColor.RED + "Use a direct HTTPS ZIP from Modrinth, GitHub Releases or CurseForge CDN.");
                return;
            }
        } catch (IllegalArgumentException ex) {
            sender.sendMessage(PREFIX + ChatColor.RED + "That URL is invalid.");
            return;
        }
        World alreadyLoaded = Bukkit.getWorld(worldName);
        File finalFolder = new File(Bukkit.getWorldContainer(), worldName);
        if (alreadyLoaded != null || finalFolder.exists()) {
            sender.sendMessage(PREFIX + ChatColor.RED + "That world name already exists. Choose a new name; existing worlds are never overwritten.");
            return;
        }
        sender.sendMessage(PREFIX + "Downloading and validating the world archive. This may take a while.");
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            Path temp = null;
            try {
                temp = Files.createTempDirectory("nebula-world-import-");
                Path archive = temp.resolve("map.zip");
                downloadZip(uri.toURL(), archive);
                Path extracted = temp.resolve("extracted");
                Files.createDirectories(extracted);
                extractSafely(archive, extracted);
                Path levelDat;
                try (var paths = Files.walk(extracted, 6)) {
                    levelDat = paths.filter(p -> p.getFileName().toString().equals("level.dat") && Files.isRegularFile(p))
                            .findFirst().orElseThrow(() -> new IOException("ZIP does not contain a Minecraft level.dat"));
                }
                Path worldRoot = levelDat.getParent();
                Files.createDirectories(finalFolder.toPath());
                try (var children = Files.list(worldRoot)) {
                    for (Path child : children.toList()) {
                        Files.move(child, finalFolder.toPath().resolve(child.getFileName()), StandardCopyOption.REPLACE_EXISTING);
                    }
                }
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (Bukkit.getWorld(worldName) != null) {
                        sender.sendMessage(PREFIX + ChatColor.RED + "World folder was imported, but a world with that name loaded before activation. Do not overwrite it.");
                        return;
                    }
                    World world = Bukkit.createWorld(new WorldCreator(worldName));
                    if (world == null) sender.sendMessage(PREFIX + ChatColor.RED + "World files imported, but Bukkit could not load the world. Check the server log.");
                    else sender.sendMessage(PREFIX + ChatColor.GREEN + "Imported and loaded world " + worldName + ". Use /adminworlds " + worldName + " to visit it.");
                });
            } catch (Exception ex) {
                String error = ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage();
                Bukkit.getScheduler().runTask(plugin, () -> sender.sendMessage(PREFIX + ChatColor.RED + "World import failed: " + error));
            } finally {
                if (temp != null) {
                    try (var paths = Files.walk(temp)) {
                        paths.sorted(Comparator.reverseOrder()).forEach(p -> { try { Files.deleteIfExists(p); } catch (IOException ignored) { } });
                    } catch (IOException ignored) { }
                }
            }
        });
    }

    private void downloadZip(URL url, Path target) throws IOException {
        URL current = url;
        for (int redirects = 0; redirects <= 4; redirects++) {
            HttpURLConnection connection = (HttpURLConnection) current.openConnection();
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(15000);
            connection.setReadTimeout(30000);
            connection.setRequestProperty("User-Agent", "NebulaNetwork/1.0");
            int status = connection.getResponseCode();
            if (status >= 300 && status < 400) {
                String location = connection.getHeaderField("Location");
                connection.disconnect();
                if (location == null) throw new IOException("Download redirect had no target.");
                URI next = URI.create(current.toString()).resolve(location);
                if (!"https".equalsIgnoreCase(next.getScheme()) || next.getHost() == null || !allowedHost(next.getHost())) {
                    throw new IOException("Redirect target is not on an approved download host.");
                }
                current = next.toURL();
                continue;
            }
            if (status != 200) {
                connection.disconnect();
                throw new IOException("Download server returned HTTP " + status);
            }
            long size = connection.getContentLengthLong();
            if (size > MAX_DOWNLOAD_BYTES) {
                connection.disconnect();
                throw new IOException("ZIP is larger than the 200 MB import limit.");
            }
            try (InputStream in = connection.getInputStream(); OutputStream out = Files.newOutputStream(target)) {
                byte[] buffer = new byte[8192];
                int read;
                long total = 0;
                while ((read = in.read(buffer)) != -1) {
                    total += read;
                    if (total > MAX_DOWNLOAD_BYTES) throw new IOException("ZIP exceeded the 200 MB download limit.");
                    out.write(buffer, 0, read);
                }
            } finally {
                connection.disconnect();
            }
            return;
        }
        throw new IOException("Too many download redirects.");
    }

    private void extractSafely(Path archive, Path destination) throws IOException {
        long total = 0;
        int files = 0;
        try (ZipInputStream zip = new ZipInputStream(Files.newInputStream(archive))) {
            ZipEntry entry;
            byte[] buffer = new byte[8192];
            while ((entry = zip.getNextEntry()) != null) {
                if (++files > 50000) throw new IOException("ZIP contains too many files.");
                Path output = destination.resolve(entry.getName()).normalize();
                if (!output.startsWith(destination)) throw new IOException("ZIP contains an unsafe file path.");
                if (entry.isDirectory()) {
                    Files.createDirectories(output);
                } else {
                    Files.createDirectories(output.getParent());
                    try (OutputStream out = Files.newOutputStream(output)) {
                        int read;
                        while ((read = zip.read(buffer)) != -1) {
                            total += read;
                            if (total > MAX_UNPACKED_BYTES) throw new IOException("Unpacked world exceeds the 1 GB safety limit.");
                            out.write(buffer, 0, read);
                        }
                    }
                }
                zip.closeEntry();
            }
        }
    }
}
