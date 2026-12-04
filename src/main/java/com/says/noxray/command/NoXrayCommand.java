package com.says.noxray.command;

import com.says.noxray.NoXrayPlugin;
import com.says.noxray.compat.Compat;
import com.says.noxray.config.Settings;
import com.says.noxray.engine.Engine;
import com.says.noxray.engine.PlayerSession;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** /noxray 管理命令。 */
public final class NoXrayCommand implements CommandExecutor, TabCompleter {

    private static final String[] SUB_COMMANDS = {"info", "reload", "refresh", "scan", "help"};

    private final NoXrayPlugin plugin;

    public NoXrayCommand(NoXrayPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("noxray.admin")) {
            sender.sendMessage("§c你没有权限使用此命令");
            return true;
        }
        if (args.length == 0 || "help".equalsIgnoreCase(args[0])) {
            sendHelp(sender);
            return true;
        }

        String sub = args[0].toLowerCase(Locale.ROOT);
        if ("info".equals(sub) || "status".equals(sub)) {
            sendInfo(sender);
            return true;
        }
        if ("reload".equals(sub)) {
            Settings loaded = plugin.reloadPlugin();
            sender.sendMessage("§aNoXray 配置已重载：" + loaded.summary());
            sender.sendMessage("§7已清空区块缓存，并向在线玩家重新发送客户端方块。");
            return true;
        }
        if ("refresh".equals(sub)) {
            if (args.length >= 2) {
                PlayerSession session = plugin.getSessions().getByName(args[1]);
                if (session == null) {
                    sender.sendMessage("§c找不到在线玩家: " + args[1]);
                    return true;
                }
                Player player = session.getPlayer();
                if (player == null || !player.isOnline()) {
                    sender.sendMessage("§c玩家不在线: " + args[1]);
                    return true;
                }
                plugin.getScheduling().entity(player, () -> plugin.getEngine().applyAround(player, true));
                sender.sendMessage("§a正在刷新玩家 " + player.getName() + " 周围的反矿透数据");
            } else {
                plugin.getEngine().refreshAll(true);
                sender.sendMessage("§a正在刷新所有在线玩家周围的反矿透数据");
            }
            return true;
        }
        if ("scan".equals(sub)) {
            handleScan(sender, args);
            return true;
        }
        if ("stats".equals(sub)) {
            sender.sendMessage("§7" + plugin.getEngine().getStats().summary());
            return true;
        }

        sendHelp(sender);
        return true;
    }

    private void handleScan(CommandSender sender, String[] args) {
        World world;
        int chunkX;
        int chunkZ;

        if (sender instanceof Player) {
            Player player = (Player) sender;
            if (args.length == 1) {
                world = player.getWorld();
                chunkX = player.getLocation().getBlockX() >> 4;
                chunkZ = player.getLocation().getBlockZ() >> 4;
            } else if (args.length == 3) {
                world = player.getWorld();
                chunkX = parseInt(sender, args[1]);
                chunkZ = parseInt(sender, args[2]);
                if (chunkX == Integer.MIN_VALUE || chunkZ == Integer.MIN_VALUE) {
                    return;
                }
            } else if (args.length == 4) {
                world = Bukkit.getWorld(args[1]);
                chunkX = parseInt(sender, args[2]);
                chunkZ = parseInt(sender, args[3]);
                if (chunkX == Integer.MIN_VALUE || chunkZ == Integer.MIN_VALUE) {
                    return;
                }
            } else {
                sender.sendMessage("§c用法: /noxray scan [世界] [区块X 区块Z]");
                return;
            }
        } else {
            if (args.length != 4) {
                sender.sendMessage("§c控制台用法: /noxray scan <世界> <区块X> <区块Z>");
                return;
            }
            world = Bukkit.getWorld(args[1]);
            chunkX = parseInt(sender, args[2]);
            chunkZ = parseInt(sender, args[3]);
            if (chunkX == Integer.MIN_VALUE || chunkZ == Integer.MIN_VALUE) {
                return;
            }
        }

        if (world == null) {
            sender.sendMessage("§c世界不存在");
            return;
        }
        plugin.getEngine().scanAndReport(sender, world, chunkX, chunkZ);
    }

    private int parseInt(CommandSender sender, String value) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            sender.sendMessage("§c无效的区块坐标: " + value);
            return Integer.MIN_VALUE;
        }
    }

    private void sendInfo(CommandSender sender) {
        Engine engine = plugin.getEngine();
        Settings settings = plugin.getSettings();
        sender.sendMessage("§8§m---------- §bNoXray §8§m----------");
        sender.sendMessage("§7版本: §f" + plugin.getDescription().getVersion()
                + " §7| 服务端: §f" + Compat.serverName());
        sender.sendMessage("§7调度: §f" + (plugin.getScheduling().isFolia() ? "Folia 区域化" : "Bukkit 主线程")
                + " §7| 方块适配: §f" + plugin.getVisuals().name());
        sender.sendMessage("§7玩家区块事件: §f" + (engine.hasPaperChunkEvents() ? "可用" : "不可用")
                + " §7| 在线: §f" + plugin.getSessions().size());
        sender.sendMessage("§7配置: §f" + settings.summary());
        sender.sendMessage("§7缓存区块: §f" + engine.cacheSize());
        sender.sendMessage("§7统计: §f" + engine.getStats().summary());
    }

    private void sendHelp(CommandSender sender) {
        sender.sendMessage("§8§m---------- §bNoXray §8§m----------");
        sender.sendMessage("§e/noxray info §7- 查看运行状态与统计");
        sender.sendMessage("§e/noxray reload §7- 重载配置并刷新在线玩家");
        sender.sendMessage("§e/noxray refresh [玩家] §7- 立即重新校准客户端方块");
        sender.sendMessage("§e/noxray scan [世界] [区块X 区块Z] §7- 强制重扫并统计一个区块");
        sender.sendMessage("§7权限: §fnoxray.admin §7管理，§fnoxray.bypass §7不隐藏矿物");
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> result = new ArrayList<>();
        if (!sender.hasPermission("noxray.admin")) {
            return result;
        }
        if (args.length == 1) {
            String prefix = args[0].toLowerCase(Locale.ROOT);
            for (String sub : SUB_COMMANDS) {
                if (sub.startsWith(prefix)) {
                    result.add(sub);
                }
            }
            return result;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        if ("refresh".equals(sub) && args.length == 2) {
            String prefix = args[1].toLowerCase(Locale.ROOT);
            for (PlayerSession session : plugin.getSessions().all()) {
                if (session.getName().toLowerCase(Locale.ROOT).startsWith(prefix)) {
                    result.add(session.getName());
                }
            }
            return result;
        }
        if ("scan".equals(sub) && args.length == 2) {
            String prefix = args[1].toLowerCase(Locale.ROOT);
            for (World world : Bukkit.getWorlds()) {
                if (world.getName().toLowerCase(Locale.ROOT).startsWith(prefix)) {
                    result.add(world.getName());
                }
            }
            return result;
        }
        return result;
    }
}
