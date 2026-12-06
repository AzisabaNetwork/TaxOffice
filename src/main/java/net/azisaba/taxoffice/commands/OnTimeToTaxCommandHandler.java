package net.azisaba.taxoffice.commands;

import net.azisaba.taxoffice.TaxOffice;
import net.azisaba.taxoffice.manager.PointsManager;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Level;

public class OnTimeToTaxCommandHandler implements TabExecutor {
    private static final int COOLTIME_DURATION = 5 * 1000;
    private final Map<UUID, Long> coolTime = new HashMap<>();
    private final Map<UUID, Object> confirmations = new HashMap<>();

    private final String displayName;
    private final PointsManager pointsManager;
    private final long pointsPerTicket;

    public OnTimeToTaxCommandHandler() {
        this(TaxOffice.getInstance().getOttDisplayName(), TaxOffice.getInstance().getPointsManager(), 10L);
    }

    public OnTimeToTaxCommandHandler(@Nullable String displayName, @NotNull PointsManager pointsManager, long pointsPerTicket) {
        this.displayName = displayName == null ? null : ChatColor.translateAlternateColorCodes('&', displayName);
        this.pointsManager = pointsManager;
        this.pointsPerTicket = pointsPerTicket;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage("This command can only be used in-game.");
            return true;
        }
        Player player = (Player) sender;
        UUID playerId = player.getUniqueId();
        Set<Integer> slots = new HashSet<>();
        int amount = 0;
        Inventory inventory = player.getInventory();
        for (int i = 0; i < inventory.getSize(); i++) {
            ItemStack item = inventory.getItem(i);
            if (isTicketItem(item)) {
                amount += item.getAmount();
                slots.add(i);
            }
        }
        if (amount == 0) {
            sender.sendMessage(ChatColor.RED + "チケットを持っていません。");
            return true;
        }
        if (confirmations.containsKey(playerId)) {
            if (checkCoolTime(playerId)) {
                sender.sendMessage(ChatColor.RED + "クールタイム中です。数秒程度時間を開けてもう一度試してください。");
                return true;
            }
            confirmations.remove(playerId);
            try {
                pointsManager.givePoints(playerId, amount * pointsPerTicket);
            } catch (RuntimeException e) {
                TaxOffice.getPluginLogger().log(Level.WARNING, "Failed to deposit tickets", e);
                sender.sendMessage(ChatColor.RED + "チケットの奉納に失敗しました。");
                return true;
            }
            for (int slot : slots) {
                inventory.setItem(slot, null);
            }
            sender.sendMessage(ChatColor.GREEN + "チケット" + ChatColor.GOLD + amount + ChatColor.GREEN + "枚を奉納しました。");
            if (command.getName().equalsIgnoreCase("ottt")) {
                sender.sendMessage(ChatColor.GREEN + "現在の所持ポイントは" + ChatColor.GOLD + "/taxoffice me" + ChatColor.GREEN + "で表示できます。");
            }
        } else {
            Object confirmation = new Object();
            confirmations.put(playerId, confirmation);
            sender.sendMessage(ChatColor.GREEN + "チケット" + ChatColor.GOLD + amount + ChatColor.GREEN + "枚を奉納しますか？");
            sender.sendMessage(ChatColor.GREEN + "変換する場合は10秒以内にもう一度同じコマンドを実行してください。");
            Bukkit.getScheduler().runTaskLater(TaxOffice.getInstance(),
                    () -> confirmations.remove(playerId, confirmation), 20 * 10);
        }
        return true;
    }

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String alias, @NotNull String[] args) {
        return Collections.emptyList();
    }

    @Contract(value = "null -> false", pure = true)
    private boolean isTicketItem(@Nullable ItemStack item) {
        if (displayName == null || item == null || item.getType() != Material.PAPER || !item.hasItemMeta()) {
            return false;
        }
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return false;
        }
        return meta.hasDisplayName() && meta.getDisplayName().equals(displayName);
    }

    /**
     * Checks the cooltime state of the player.
     * @param uuid the uuid to check
     * @return true if cooltime is still not yet elapsed; false otherwise
     */
    private boolean checkCoolTime(UUID uuid){
        if (coolTime.containsKey(uuid)) {
            if (System.currentTimeMillis() - coolTime.get(uuid) > COOLTIME_DURATION) {
                coolTime.remove(uuid);
                return false;
            } else {
                return true;
            }
        }
        coolTime.put(uuid, System.currentTimeMillis());
        return false;
    }
}
