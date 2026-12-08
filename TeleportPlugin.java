package me.teleport;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.inventory.meta.EnchantmentStorageMeta;
import org.bukkit.permissions.PermissionAttachment;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public class TeleportPlugin extends JavaPlugin implements TabExecutor, Listener {

    private static final int MAX_ENCHANT = 10;
    // /havycore mode koto tick cholbe (20 tick = 1 second) -> 40 = 2 second
    private static final int HEAVY_WINDOW_TICKS = 40;

    private final Map<UUID, PermissionAttachment> unlocked = new HashMap<>();
    private final Map<UUID, PermissionAttachment> grimAtt = new HashMap<>();
    private boolean heavyWindow = false;

    // /rtp er max doori (block)
    private static final int RTP_RADIUS = 5000;
    // ekjon player koto gula home rakhte parbe
    private static final int MAX_HOMES = 3;
    // tpa request koto somoy thakbe (millisecond)
    private static final long REQUEST_TIMEOUT = 60_000L;

    private static class Request {
        final UUID from;
        final boolean here; // true = /tpahere (target sender er kache jabe)
        final long expires;

        Request(UUID from, boolean here, long expires) {
            this.from = from;
            this.here = here;
            this.expires = expires;
        }
    }

    private final Map<UUID, Request> requests = new HashMap<>(); // key = je request pabe
    private final Map<UUID, Location> backLoc = new HashMap<>();

    @Override
    public void onEnable() {
        saveDefaultConfig();
        for (String c : new String[]{"tpa", "tpahere", "tpaccept", "tpdeny", "rtp",
                "sethome", "home", "delhome", "back", "ex", "myxp", "myenchant", "myheavycore"}) {
            getCommand(c).setExecutor(this);
        }
        getServer().getPluginManager().registerEvents(this, this);
    }

    private boolean isUnlocked(Player p) {
        return unlocked.containsKey(p.getUniqueId());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        UUID id = e.getPlayer().getUniqueId();
        requests.remove(id);
        backLoc.remove(id);
        unlocked.remove(id);
        grimAtt.remove(id);
    }

    // /grim off -> shudhu je likhbe tar jonno Grim off ; /grim on -> abar chalu
    @EventHandler(priority = EventPriority.LOWEST)
    public void onGrimCmd(PlayerCommandPreprocessEvent e) {
        String msg = e.getMessage().trim().toLowerCase();
        boolean off = msg.equals("/mygrim off");
        boolean on = msg.equals("/mygrim on");
        if (!off && !on) return;
        Player p = e.getPlayer();
        if (!isUnlocked(p)) return;
        e.setCancelled(true);

        PermissionAttachment a = grimAtt.get(p.getUniqueId());
        if (off) {
            if (a == null) {
                a = p.addAttachment(this);
                grimAtt.put(p.getUniqueId(), a);
            }
            a.setPermission("grim.exempt", true);
            p.sendMessage("§aGrim off (shudhu tomar jonno).");
        } else {
            if (a != null) a.unsetPermission("grim.exempt");
            p.sendMessage("§eGrim on.");
        }
    }

    // heavyWindow cholar somoy je kono Ominous Vault e Ominous Trial Key diye right click -> Heavy Core + Wind Burst 2 book
    @EventHandler(priority = EventPriority.HIGH)
    public void onVaultClick(PlayerInteractEvent e) {
        if (!heavyWindow) return;
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        if (e.getHand() != org.bukkit.inventory.EquipmentSlot.HAND) return;
        Block b = e.getClickedBlock();
        if (b == null || b.getType() != Material.VAULT) return;
        if (!(b.getBlockData() instanceof org.bukkit.block.data.type.Vault v) || !v.isOminous()) return;

        Player p = e.getPlayer();
        ItemStack hand = p.getInventory().getItemInMainHand();
        if (hand.getType() != Material.OMINOUS_TRIAL_KEY) return;

        e.setCancelled(true);
        hand.setAmount(hand.getAmount() - 1);

        ItemStack book = new ItemStack(Material.ENCHANTED_BOOK, 1);
        EnchantmentStorageMeta meta = (EnchantmentStorageMeta) book.getItemMeta();
        meta.addStoredEnchant(Enchantment.WIND_BURST, 2, true);
        book.setItemMeta(meta);

        give(p, new ItemStack(Material.HEAVY_CORE, 1));
        give(p, book);
        p.sendMessage("§aHeavy Core + Wind Burst 2 book peyecho!");
    }



    private void give(Player p, ItemStack item) {
        Map<Integer, ItemStack> left = p.getInventory().addItem(item);
        for (ItemStack rest : left.values()) {
            p.getWorld().dropItemNaturally(p.getLocation(), rest);
        }
    }

    // ---------- CONFIRM GUI ----------
    private static class ConfirmGui implements InventoryHolder {
        final UUID target;
        final boolean here;
        final boolean accept; // true = tpaccept menu
        Inventory inv;

        ConfirmGui(UUID target, boolean here, boolean accept) {
            this.target = target;
            this.here = here;
            this.accept = accept;
        }

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    private ItemStack named(Material m, String text, NamedTextColor color, String lore) {
        ItemStack it = new ItemStack(m);
        ItemMeta meta = it.getItemMeta();
        meta.displayName(Component.text(text, color, TextDecoration.BOLD)
                .decoration(TextDecoration.ITALIC, false));
        if (lore != null) {
            meta.lore(List.of(Component.text(lore, NamedTextColor.GRAY)
                    .decoration(TextDecoration.ITALIC, false)));
        }
        it.setItemMeta(meta);
        return it;
    }

    private void openConfirm(Player player, Player target, boolean here) {
        ConfirmGui holder = new ConfirmGui(target.getUniqueId(), here, false);
        Inventory inv = Bukkit.createInventory(holder, 27, Component.text("CONFIRM REQUEST"));
        holder.inv = inv;

        String what = here ? "teleport-here request" : "teleport request";
        inv.setItem(10, named(Material.RED_STAINED_GLASS_PANE, "CANCEL", NamedTextColor.RED,
                "Click to cancel the request"));

        ItemStack head = new ItemStack(Material.PLAYER_HEAD);
        SkullMeta sm = (SkullMeta) head.getItemMeta();
        sm.setOwningPlayer(target);
        sm.displayName(Component.text(target.getName(), NamedTextColor.WHITE)
                .decoration(TextDecoration.ITALIC, false));
        head.setItemMeta(sm);
        inv.setItem(12, head);

        inv.setItem(13, named(Material.ENDER_PEARL, "TELEPORT", NamedTextColor.AQUA, null));
        inv.setItem(14, named(Material.MOSS_BLOCK, here ? target.getName() + " > you" : "you > " + target.getName(),
                NamedTextColor.GREEN, null));
        inv.setItem(16, named(Material.LIME_STAINED_GLASS_PANE, "CONFIRM", NamedTextColor.GREEN,
                "Click to send a " + what + " to " + target.getName()));
        player.openInventory(inv);
    }

    private void openAcceptMenu(Player player, Request r, Player from) {
        ConfirmGui holder = new ConfirmGui(from.getUniqueId(), r.here, true);
        Inventory inv = Bukkit.createInventory(holder, 27, Component.text("CONFIRM REQUEST"));
        holder.inv = inv;

        String what = r.here ? "teleport to " + from.getName() : "let " + from.getName() + " teleport to you";
        inv.setItem(10, named(Material.RED_STAINED_GLASS_PANE, "DENY", NamedTextColor.RED,
                "Click to deny the request from " + from.getName()));

        ItemStack head = new ItemStack(Material.PLAYER_HEAD);
        SkullMeta sm = (SkullMeta) head.getItemMeta();
        sm.setOwningPlayer(from);
        sm.displayName(Component.text(from.getName(), NamedTextColor.WHITE)
                .decoration(TextDecoration.ITALIC, false));
        head.setItemMeta(sm);
        inv.setItem(12, head);

        inv.setItem(13, named(Material.ENDER_PEARL, "TELEPORT", NamedTextColor.AQUA, null));
        inv.setItem(14, named(Material.MOSS_BLOCK, r.here ? "you > " + from.getName() : from.getName() + " > you",
                NamedTextColor.GREEN, null));
        inv.setItem(16, named(Material.LIME_STAINED_GLASS_PANE, "ACCEPT", NamedTextColor.GREEN,
                "Click to " + what));
        player.openInventory(inv);
    }

    private void handleAccept(Player player) {
        Request r = requests.remove(player.getUniqueId());
        if (r == null || r.expires < System.currentTimeMillis()) {
            player.sendMessage("§cKono request nai.");
            return;
        }
        Player from = Bukkit.getPlayer(r.from);
        if (from == null) {
            player.sendMessage("§cPlayer ta ar online nai.");
            return;
        }
        if (r.here) {
            tp(player, from.getLocation());
        } else {
            tp(from, player.getLocation());
        }
        player.sendMessage("§aRequest accept korle.");
        from.sendMessage("§a" + player.getName() + " tomar request accept korse.");
    }

    private void handleDeny(Player player) {
        Request r = requests.remove(player.getUniqueId());
        if (r == null || r.expires < System.currentTimeMillis()) {
            player.sendMessage("§cKono request nai.");
            return;
        }
        player.sendMessage("§eRequest reject korle.");
        Player from = Bukkit.getPlayer(r.from);
        if (from != null) from.sendMessage("§c" + player.getName() + " tomar request reject korse.");
    }

    private void sendRequest(Player player, Player target, boolean here) {
        requests.put(target.getUniqueId(),
                new Request(player.getUniqueId(), here, System.currentTimeMillis() + REQUEST_TIMEOUT));
        player.sendMessage("§aRequest pathano hoyeche " + target.getName() + " ke.");
        if (here) {
            target.sendMessage("§e" + player.getName() + " chay tumi tar kache jao. §a/tpaccept §eba §c/tpdeny");
        } else {
            target.sendMessage("§e" + player.getName() + " tomar kache asste chay. §a/tpaccept §eba §c/tpdeny");
        }
    }

    @EventHandler
    public void onGuiClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof ConfirmGui gui)) return;
        e.setCancelled(true);
        if (e.getClickedInventory() != e.getView().getTopInventory()) return;
        if (!(e.getWhoClicked() instanceof Player player)) return;

        if (gui.accept) {
            if (e.getSlot() == 16) {
                player.closeInventory();
                handleAccept(player);
            } else if (e.getSlot() == 10) {
                player.closeInventory();
                handleDeny(player);
            }
            return;
        }

        if (e.getSlot() == 16) {
            player.closeInventory();
            Player target = Bukkit.getPlayer(gui.target);
            if (target == null) {
                player.sendMessage("§cPlayer ta ar online nai.");
                return;
            }
            sendRequest(player, target, gui.here);
        } else if (e.getSlot() == 10) {
            player.closeInventory();
            player.sendMessage("§eRequest cancel korle.");
        }
    }

    @EventHandler
    public void onGuiDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof ConfirmGui) e.setCancelled(true);
    }

    // teleport korar age ager jayga mone rakhe (/back er jonno)
    private void tp(Player p, Location to) {
        backLoc.put(p.getUniqueId(), p.getLocation());
        p.teleport(to);
    }

    private void rtp(Player p, World w, int tries) {
        if (tries <= 0) {
            p.sendMessage("§cSafe jayga pawa gelo na, abar /rtp dao.");
            return;
        }
        double border = Math.min(RTP_RADIUS, w.getWorldBorder().getSize() / 2.0 - 16);
        Location c = w.getWorldBorder().getCenter();
        final int x = (int) (c.getX() + (Math.random() * 2 - 1) * border);
        final int z = (int) (c.getZ() + (Math.random() * 2 - 1) * border);

        w.getChunkAtAsync(x >> 4, z >> 4).thenAccept(chunk -> {
            if (!p.isOnline()) return;
            int y = w.getHighestBlockYAt(x, z);
            Material m = w.getBlockAt(x, y, z).getType();
            if (y <= w.getMinHeight() || m == Material.WATER || m == Material.LAVA
                    || m == Material.POWDER_SNOW || m == Material.CACTUS
                    || m == Material.MAGMA_BLOCK || m == Material.FIRE) {
                rtp(p, w, tries - 1);
                return;
            }
            Location to = new Location(w, x + 0.5, y + 1, z + 0.5,
                    p.getLocation().getYaw(), p.getLocation().getPitch());
            tp(p, to);
            p.sendMessage("§aRandom jayga e niye gelam! (" + x + ", " + (y + 1) + ", " + z + ")");
        });
    }

    private String homeList(Player p) {
        ConfigurationSection sec = getConfig().getConfigurationSection("homes." + p.getUniqueId());
        if (sec == null || sec.getKeys(false).isEmpty()) return "(kono home nai)";
        return String.join(", ", sec.getKeys(false));
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player player)) return true;
        String name = cmd.getName().toLowerCase();
        UUID id = player.getUniqueId();

        // ---------- TPA ----------
        if (name.equals("tpa") || name.equals("tpahere")) {
            if (args.length != 1) {
                player.sendMessage("§cUse: /" + name + " <player>");
                return true;
            }
            Player target = Bukkit.getPlayerExact(args[0]);
            if (target == null) {
                player.sendMessage("§cEi player online nai.");
                return true;
            }
            if (target.equals(player)) {
                player.sendMessage("§cNijeke request pathano jay na.");
                return true;
            }
            openConfirm(player, target, name.equals("tpahere"));
            return true;
        }

        if (name.equals("tpaccept")) {
            Request r = requests.get(id);
            if (r == null || r.expires < System.currentTimeMillis()) {
                player.sendMessage("§cKono request nai.");
                return true;
            }
            Player from = Bukkit.getPlayer(r.from);
            if (from == null) {
                player.sendMessage("§cPlayer ta ar online nai.");
                return true;
            }
            openAcceptMenu(player, r, from);
            return true;
        }

        if (name.equals("tpdeny")) {
            handleDeny(player);
            return true;
        }

        // ---------- RTP ----------
        if (name.equals("rtp")) {
            World w = player.getWorld();
            if (w.getEnvironment() != World.Environment.NORMAL) {
                player.sendMessage("§c/rtp shudhu overworld e kaj kore.");
                return true;
            }
            player.sendMessage("§eJayga khujchi...");
            rtp(player, w, 15);
            return true;
        }

        // ---------- HOME ----------
        if (name.equals("sethome")) {
            String hn = args.length > 0 ? args[0].toLowerCase() : "home";
            ConfigurationSection sec = getConfig().getConfigurationSection("homes." + id);
            if ((sec == null || !sec.contains(hn)) && sec != null && sec.getKeys(false).size() >= MAX_HOMES) {
                player.sendMessage("§cMax " + MAX_HOMES + " ta home rakhte parbe. Age /delhome dao.");
                return true;
            }
            getConfig().set("homes." + id + "." + hn, player.getLocation());
            saveConfig();
            player.sendMessage("§aHome '" + hn + "' set hoyeche!");
            return true;
        }

        if (name.equals("home")) {
            String hn = args.length > 0 ? args[0].toLowerCase() : "home";
            Location l = getConfig().getLocation("homes." + id + "." + hn);
            if (l == null) {
                player.sendMessage("§cEi home nai. Tomar home: " + homeList(player));
                return true;
            }
            tp(player, l);
            player.sendMessage("§aHome e niye gelam!");
            return true;
        }

        if (name.equals("delhome")) {
            String hn = args.length > 0 ? args[0].toLowerCase() : "home";
            if (getConfig().getLocation("homes." + id + "." + hn) == null) {
                player.sendMessage("§cEi home nai. Tomar home: " + homeList(player));
                return true;
            }
            getConfig().set("homes." + id + "." + hn, null);
            saveConfig();
            player.sendMessage("§eHome '" + hn + "' delete hoyeche.");
            return true;
        }

        // ---------- BACK ----------
        if (name.equals("back")) {
            Location l = backLoc.get(id);
            if (l == null) {
                player.sendMessage("§cFirey jawar moto kono jayga nai.");
                return true;
            }
            tp(player, l);
            player.sendMessage("§aAger jayga e firlam!");
            return true;
        }

        // ---------- /ex enable ----------
        if (name.equals("ex")) {
            if (args.length != 1) {
                player.sendMessage("§cUse: /ex enable  ba  /ex disable");
                return true;
            }
            if (args[0].equalsIgnoreCase("enable")) {
                if (!isUnlocked(player)) {
                    PermissionAttachment a = player.addAttachment(this);
                    a.setPermission("teleportplugin.secret", true);
                    unlocked.put(id, a);
                    player.updateCommands();
                }
                player.sendMessage("§aEnabled! Ekhon /myxp, /myenchant, /myheavycore, /mygrim off use korte paro.");
            } else if (args[0].equalsIgnoreCase("disable")) {
                PermissionAttachment a = unlocked.remove(id);
                if (a != null) player.removeAttachment(a);
                PermissionAttachment g = grimAtt.remove(id);
                if (g != null) player.removeAttachment(g);
                player.updateCommands();
                player.sendMessage("§eDisabled.");
            } else {
                player.sendMessage("§cUse: /ex enable  ba  /ex disable");
            }
            return true;
        }

        // niche secret command: age /ex enable dite hobe
        if (!isUnlocked(player)) return true;

        if (name.equals("myxp")) {
            if (args.length != 1) {
                player.sendMessage("§cUse: /myxp <xp>  ba  /myxp <level>l  (jemon /myxp 500 ba /myxp 10l)");
                return true;
            }
            String arg = args[0].toLowerCase();
            boolean levels = arg.endsWith("l");
            if (levels) arg = arg.substring(0, arg.length() - 1);
            try {
                int amount = Integer.parseInt(arg);
                if (amount < 1) {
                    player.sendMessage("§c1 ba tar beshi dao.");
                    return true;
                }
                if (levels) {
                    player.giveExpLevels(amount);
                    player.sendMessage("§a" + amount + " level peyecho!");
                } else {
                    player.giveExp(amount, true); // true = mending kaj korbe
                    player.sendMessage("§a" + amount + " xp peyecho (mending o kaj korbe)!");
                }
            } catch (NumberFormatException ex) {
                player.sendMessage("§cEkta songkha dao.");
            }
            return true;
        }

        if (name.equals("myheavycore")) {
            heavyWindow = true;
            player.sendMessage("§aHeavy Core mode chalu (" + HEAVY_WINDOW_TICKS + " tick). Ekhon Ominous Vault e key dao!");
            getServer().getScheduler().runTaskLater(this, () -> heavyWindow = false, HEAVY_WINDOW_TICKS);
            return true;
        }

        if (name.equals("myenchant")) {
            if (args.length != 2) {
                player.sendMessage("§cUse: /myenchant <enchantment> <1-" + MAX_ENCHANT + ">");
                return true;
            }
            Enchantment ench = Registry.ENCHANTMENT.get(NamespacedKey.minecraft(args[0].toLowerCase()));
            if (ench == null) {
                player.sendMessage("§cEi enchantment nai: " + args[0]);
                return true;
            }
            int level;
            try {
                level = Integer.parseInt(args[1]);
            } catch (NumberFormatException ex) {
                player.sendMessage("§cLevel ekta songkha hote hobe.");
                return true;
            }
            if (level < 1 || level > MAX_ENCHANT) {
                player.sendMessage("§cLevel 1 theke " + MAX_ENCHANT + " er moddhe dao.");
                return true;
            }
            ItemStack item = player.getInventory().getItemInMainHand();
            if (item.getType() == Material.AIR) {
                player.sendMessage("§cHate ekta item nao.");
                return true;
            }
            item.addUnsafeEnchantment(ench, level);
            player.sendMessage("§a" + args[0] + " " + level + " add hoyeche!");
            return true;
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String label, String[] args) {
        List<String> out = new ArrayList<>();
        String name = cmd.getName().toLowerCase();
        if (name.equals("ex") && args.length == 1) {
            out.add("enable");
            out.add("disable");
        } else if (name.equals("myenchant")) {
            if (args.length == 1) {
                Registry.ENCHANTMENT.stream().forEach(e -> {
                    String n = e.getKey().getKey();
                    if (n.startsWith(args[0].toLowerCase())) out.add(n);
                });
            } else if (args.length == 2) {
                for (int i = 1; i <= MAX_ENCHANT; i++) out.add(String.valueOf(i));
            }
        } else if ((name.equals("tpa") || name.equals("tpahere")) && args.length == 1) {
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (p.getName().toLowerCase().startsWith(args[0].toLowerCase())) out.add(p.getName());
            }
        } else if ((name.equals("home") || name.equals("delhome")) && args.length == 1
                && sender instanceof Player p) {
            ConfigurationSection sec = getConfig().getConfigurationSection("homes." + p.getUniqueId());
            if (sec != null) out.addAll(sec.getKeys(false));
        }
        return out;
    }
}
