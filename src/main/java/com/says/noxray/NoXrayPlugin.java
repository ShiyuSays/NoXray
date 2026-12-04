package com.says.noxray;

import com.says.noxray.command.NoXrayCommand;
import com.says.noxray.compat.BlockVisuals;
import com.says.noxray.compat.BlockVisualsFactory;
import com.says.noxray.compat.Compat;
import com.says.noxray.compat.Scheduling;
import com.says.noxray.config.Settings;
import com.says.noxray.engine.Engine;
import com.says.noxray.engine.Sessions;
import com.says.noxray.listener.ProtectionListener;
import org.bukkit.Bukkit;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.world.ChunkEvent;
import org.bukkit.plugin.EventExecutor;
import org.bukkit.plugin.java.JavaPlugin;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Level;

/**
 * NoXray 主类。
 *
 * <p>兼容策略：使用 Java 8 字节码 + 1.8 就存在的 Bukkit API 编译；
 * BlockData、Folia 调度器、Paper 的玩家区块事件、1.17+ 世界高度等
 * 新能力全部运行时探测，缺失时自动退回旧实现。</p>
 */
public final class NoXrayPlugin extends JavaPlugin {

    private Scheduling scheduling;
    private Settings settings;
    private Sessions sessions;
    private Engine engine;
    private BlockVisuals visuals;
    private final List<Listener> dynamicListeners = new ArrayList<>();

    @Override
    public void onEnable() {
        saveDefaultConfig();
        this.settings = Settings.load(getConfig(), getLogger());
        this.scheduling = new Scheduling(this);
        this.visuals = BlockVisualsFactory.create(getLogger());
        this.sessions = new Sessions();
        this.engine = new Engine(this, scheduling, visuals, settings, sessions);

        getServer().getPluginManager().registerEvents(new ProtectionListener(engine), this);

        boolean paperHook = registerPaperChunkHook();
        engine.setPaperChunkEvents(paperHook);

        PluginCommand command = getCommand("noxray");
        if (command != null) {
            NoXrayCommand executor = new NoXrayCommand(this);
            command.setExecutor(executor);
            command.setTabCompleter(executor);
        } else {
            getLogger().warning("无法注册 /noxray 命令（plugin.yml 中的 commands 未生效）");
        }

        getLogger().info("NoXray 已启用 | 服务端: " + Compat.serverName());
        getLogger().info("运行模式: " + (scheduling.isFolia() ? "Folia 区域化调度" : "传统 Bukkit 主线程")
                + " | 方块适配: " + visuals.name()
                + " | 玩家区块事件: " + (paperHook ? "可用" : "不可用（使用区块加载兜底）"));
        getLogger().info("配置: " + settings.summary());
        if (!settings.enabled) {
            getLogger().info("反矿透当前处于关闭状态");
        } else if (settings.hiddenCount() == 0) {
            getLogger().warning("配置中没有可用的矿物材料，反矿透不会生效");
        }

        // 插件热重载时，把已在线的玩家重新纳入管理
        for (Player player : Bukkit.getOnlinePlayers()) {
            scheduling.entity(player, () -> engine.handleJoin(player));
        }
    }

    @Override
    public void onDisable() {
        if (scheduling != null) {
            scheduling.shutdown();
        }
        if (engine != null) {
            engine.shutdown();
        }
        if (sessions != null) {
            sessions.clear();
        }
        getLogger().info("NoXray 已关闭");
    }

    /**
     * 动态注册 Paper/Folia 的 PlayerChunkLoadEvent。
     *
     * <p>1.8 Spigot 没有这个事件，类不存在时干净地跳过；事件执行器通过反射
     * 取玩家和区块，因此插件类本身不依赖任何 Paper 类型。</p>
     */
    private boolean registerPaperChunkHook() {
        String[] classNames = new String[]{
                "io.papermc.paper.event.packet.PlayerChunkLoadEvent",
                "com.destroystokyo.paper.event.player.PlayerChunkLoadEvent"
        };
        for (String className : classNames) {
            try {
                Class<?> eventClass = Class.forName(className, false, getClassLoader());
                if (!Event.class.isAssignableFrom(eventClass)
                        || !ChunkEvent.class.isAssignableFrom(eventClass)) {
                    continue;
                }
                final Method getPlayer = eventClass.getMethod("getPlayer");
                Listener listener = new Listener() {
                };
                EventExecutor executor = new EventExecutor() {
                    @Override
                    public void execute(Listener ignored, Event event) {
                        try {
                            Player player = (Player) getPlayer.invoke(event);
                            if (event instanceof ChunkEvent) {
                                engine.onClientChunkLoad(player, ((ChunkEvent) event).getChunk());
                            }
                        } catch (Throwable t) {
                            if (settings.debug) {
                                getLogger().log(Level.FINE, "PlayerChunkLoadEvent 处理失败", t);
                            }
                        }
                    }
                };
                getServer().getPluginManager().registerEvent(
                        eventClass.asSubclass(Event.class), listener, EventPriority.MONITOR,
                        executor, this);
                dynamicListeners.add(listener);
                if (settings.debug) {
                    getLogger().info("已注册玩家区块事件: " + className);
                }
                return true;
            } catch (ClassNotFoundException ignored) {
                // 该版本没有此事件
            } catch (Throwable t) {
                if (settings.debug) {
                    getLogger().log(Level.FINE, "注册玩家区块事件失败: " + className, t);
                }
            }
        }
        return false;
    }

    /** 重载 config.yml，并清空缓存、向在线玩家重新发送。 */
    public Settings reloadPlugin() {
        reloadConfig();
        Settings loaded = Settings.load(getConfig(), getLogger());
        this.settings = loaded;
        engine.reload(loaded);
        return loaded;
    }

    public Scheduling getScheduling() {
        return scheduling;
    }

    public Settings getSettings() {
        return settings;
    }

    public Sessions getSessions() {
        return sessions;
    }

    public Engine getEngine() {
        return engine;
    }

    public BlockVisuals getVisuals() {
        return visuals;
    }
}
