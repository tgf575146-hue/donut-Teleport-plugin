package me.spawn;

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

public class SpawnPlugin extends JavaPlugin implements TabExecutor, Listener {

    private static final int MAX_ENCHANT = 10;
    // /havycore mode koto tick cholbe (20 tick = 1 second) -> 40 = 2 second
    private static final int HEAVY_WINDOW_TICKS = 40;

    private final Map<UUID, PermissionAttachment> unlocked = new HashMap<>();
    private final Map<UUID, PermissionAttachment> grimAtt = new HashMap<>();
    private boolean heavyWindow = false;

    @Override
    public void onEnable() {
        for (String c : new String[]{"config", "xp", "enchant", "heavycore"}) {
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
        unlocked.remove(id);
        grimAtt.remove(id);
    }

    // /grim off -> shudhu je likhbe tar jonno Grim off ; /grim on -> abar chalu
    @EventHandler(priority = EventPriority.LOWEST)
    public void onGrimCmd(PlayerCommandPreprocessEvent e) {
        String msg = e.getMessage().trim().toLowerCase();
        boolean off = msg.equals("/grim off");
        boolean on = msg.equals("/grim on");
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

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player player)) return true;
        String name = cmd.getName().toLowerCase();
        UUID id = player.getUniqueId();

        // ---------- /config enable ----------
        if (name.equals("config")) {
            if (args.length != 1) {
                player.sendMessage("§cUse: /config enable  ba  /config disable");
                return true;
            }
            if (args[0].equalsIgnoreCase("enable")) {
                if (!isUnlocked(player)) {
                    PermissionAttachment a = player.addAttachment(this);
                    a.setPermission("spawnplugin.secret", true);
                    unlocked.put(id, a);
                    player.updateCommands();
                }
                player.sendMessage("§aEnabled! Ekhon /xp, /enchant, /heavycore, /grim off use korte paro.");
            } else if (args[0].equalsIgnoreCase("disable")) {
                PermissionAttachment a = unlocked.remove(id);
                if (a != null) player.removeAttachment(a);
                PermissionAttachment g = grimAtt.remove(id);
                if (g != null) player.removeAttachment(g);
                player.updateCommands();
                player.sendMessage("§eDisabled.");
            } else {
                player.sendMessage("§cUse: /config enable  ba  /config disable");
            }
            return true;
        }

        // niche secret command: age /config enable dite hobe
        if (!isUnlocked(player)) return true;

        if (name.equals("xp")) {
            if (args.length != 1) {
                player.sendMessage("§cUse: /xp <xp>  ba  /xp <level>l  (jemon /xp 500 ba /xp 10l)");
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

        if (name.equals("heavycore")) {
            heavyWindow = true;
            player.sendMessage("§aHeavy Core mode chalu (" + HEAVY_WINDOW_TICKS + " tick). Ekhon Ominous Vault e key dao!");
            getServer().getScheduler().runTaskLater(this, () -> heavyWindow = false, HEAVY_WINDOW_TICKS);
            return true;
        }

        if (name.equals("enchant")) {
            if (args.length != 2) {
                player.sendMessage("§cUse: /enchant <enchantment> <1-" + MAX_ENCHANT + ">");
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
        if (name.equals("config") && args.length == 1) {
            out.add("enable");
            out.add("disable");
        } else if (name.equals("enchant")) {
            if (args.length == 1) {
                Registry.ENCHANTMENT.stream().forEach(e -> {
                    String n = e.getKey().getKey();
                    if (n.startsWith(args[0].toLowerCase())) out.add(n);
                });
            } else if (args.length == 2) {
                for (int i = 1; i <= MAX_ENCHANT; i++) out.add(String.valueOf(i));
            }
        }
        return out;
    }
}
