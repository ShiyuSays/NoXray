package com.says.noxray.compat;

import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.logging.Level;

/**
 * 调度适配层。
 *
 * <p>普通服务端使用 BukkitScheduler；Folia 没有主线程，区块任务必须投递到
 * 拥有该区块的区域线程，玩家相关任务必须投递到玩家自己的实体调度器。
 * Folia 的类全部通过反射调用，jar 中不包含任何 Folia 类型引用。</p>
 */
public final class Scheduling {

    private static final Consumer<Object> IGNORE = task -> {
    };

    private final Plugin plugin;
    private final boolean folia;

    private Object regionScheduler;
    private Object globalScheduler;
    private Method regionExecute;
    private Method regionRunDelayed;
    private Method globalExecute;
    private Method globalRunDelayed;
    private Method entityGetScheduler;
    private Method entityRun;
    private Method entityRunDelayed;
    private Method entityRunAtFixedRate;

    private final Map<UUID, BukkitTask> bukkitTimers = new ConcurrentHashMap<>();

    public Scheduling(Plugin plugin) {
        this.plugin = plugin;
        this.folia = Compat.isFolia();

        if (folia) {
            try {
                Class<?> regionClass = Class.forName(
                        "io.papermc.paper.threadedregions.scheduler.RegionScheduler",
                        false, Scheduling.class.getClassLoader());
                regionExecute = regionClass.getMethod("execute",
                        Plugin.class, World.class, int.class, int.class, Runnable.class);
                regionRunDelayed = regionClass.getMethod("runDelayed",
                        Plugin.class, World.class, int.class, int.class, Consumer.class, long.class);
                regionScheduler = Bukkit.class.getMethod("getRegionScheduler").invoke(null);

                Class<?> globalClass = Class.forName(
                        "io.papermc.paper.threadedregions.scheduler.GlobalRegionScheduler",
                        false, Scheduling.class.getClassLoader());
                globalExecute = globalClass.getMethod("execute", Plugin.class, Runnable.class);
                globalRunDelayed = globalClass.getMethod("runDelayed",
                        Plugin.class, Consumer.class, long.class);
                globalScheduler = Bukkit.class.getMethod("getGlobalRegionScheduler").invoke(null);

                Class<?> entityClass = Class.forName(
                        "io.papermc.paper.threadedregions.scheduler.EntityScheduler",
                        false, Scheduling.class.getClassLoader());
                entityRun = entityClass.getMethod("run", Plugin.class, Consumer.class, Runnable.class);
                entityRunDelayed = entityClass.getMethod("runDelayed",
                        Plugin.class, Consumer.class, Runnable.class, long.class);
                entityRunAtFixedRate = entityClass.getMethod("runAtFixedRate",
                        Plugin.class, Consumer.class, Runnable.class, long.class, long.class);
                entityGetScheduler = Player.class.getMethod("getScheduler");
            } catch (Throwable t) {
                plugin.getLogger().log(Level.SEVERE,
                        "Folia 调度器初始化失败，插件将无法正常工作", t);
            }
        }
    }

    public boolean isFolia() {
        return folia;
    }

    /**
     * 在拥有指定区块的区域线程执行任务。
     * 普通服务端若当前在主线程则直接执行，否则回到主线程。
     */
    public void atChunk(World world, int chunkX, int chunkZ, Runnable runnable) {
        if (folia) {
            if (regionScheduler == null || regionExecute == null) {
                return;
            }
            try {
                regionExecute.invoke(regionScheduler, plugin, world, chunkX, chunkZ, runnable);
            } catch (InvocationTargetException e) {
                logTaskError(e.getCause());
            } catch (Throwable t) {
                logTaskError(t);
            }
            return;
        }
        if (Bukkit.isPrimaryThread()) {
            runnable.run();
        } else {
            Bukkit.getScheduler().runTask(plugin, runnable);
        }
    }

    /** 同上，但延迟若干 tick。用于把大量区块扫描分散到多个 tick。 */
    public void atChunkLater(World world, int chunkX, int chunkZ, long delayTicks, Runnable runnable) {
        long delay = Math.max(0L, delayTicks);
        if (folia) {
            if (regionScheduler == null || regionRunDelayed == null) {
                return;
            }
            try {
                regionRunDelayed.invoke(regionScheduler, plugin, world, chunkX, chunkZ,
                        (Consumer<Object>) task -> runnable.run(), delay);
            } catch (InvocationTargetException e) {
                logTaskError(e.getCause());
            } catch (Throwable t) {
                logTaskError(t);
            }
            return;
        }
        Bukkit.getScheduler().runTaskLater(plugin, runnable, delay);
    }

    /** 在玩家所属实体线程执行任务（Folia 的 Player 也是实体）。 */
    public void entity(Player player, Runnable runnable) {
        if (folia) {
            if (entityGetScheduler == null || entityRun == null) {
                return;
            }
            try {
                Object scheduler = entityGetScheduler.invoke(player);
                if (scheduler != null) {
                    entityRun.invoke(scheduler, plugin, (Consumer<Object>) task -> runnable.run(), runnable);
                }
            } catch (InvocationTargetException e) {
                logTaskError(e.getCause());
            } catch (Throwable t) {
                logTaskError(t);
            }
            return;
        }
        if (Bukkit.isPrimaryThread()) {
            runnable.run();
        } else {
            Bukkit.getScheduler().runTask(plugin, runnable);
        }
    }

    public void entityLater(Player player, long delayTicks, Runnable runnable) {
        long delay = Math.max(0L, delayTicks);
        if (folia) {
            if (entityGetScheduler == null || entityRunDelayed == null) {
                return;
            }
            try {
                Object scheduler = entityGetScheduler.invoke(player);
                if (scheduler != null) {
                    entityRunDelayed.invoke(scheduler, plugin,
                            (Consumer<Object>) task -> runnable.run(), runnable, delay);
                }
            } catch (InvocationTargetException e) {
                logTaskError(e.getCause());
            } catch (Throwable t) {
                logTaskError(t);
            }
            return;
        }
        Bukkit.getScheduler().runTaskLater(plugin, runnable, delay);
    }

    /** 玩家周期任务。Folia 使用实体调度器，玩家退出后自动取消。 */
    public void entityTimer(Player player, long initialTicks, long periodTicks, Runnable runnable) {
        if (folia) {
            if (entityGetScheduler == null || entityRunAtFixedRate == null) {
                return;
            }
            try {
                Object scheduler = entityGetScheduler.invoke(player);
                if (scheduler != null) {
                    entityRunAtFixedRate.invoke(scheduler, plugin, IGNORE, runnable,
                            Math.max(1L, initialTicks), Math.max(1L, periodTicks));
                }
            } catch (InvocationTargetException e) {
                logTaskError(e.getCause());
            } catch (Throwable t) {
                logTaskError(t);
            }
            return;
        }
        cancelEntityTimer(player);
        BukkitTask task = Bukkit.getScheduler().runTaskTimer(plugin, runnable,
                Math.max(1L, initialTicks), Math.max(1L, periodTicks));
        bukkitTimers.put(player.getUniqueId(), task);
    }

    public void cancelEntityTimer(Player player) {
        if (folia) {
            // 实体调度器会随玩家退出自动取消；重载时旧周期任务会继续使用旧间隔，
            // 但不影响正确性。
            return;
        }
        BukkitTask task = bukkitTimers.remove(player.getUniqueId());
        if (task != null) {
            task.cancel();
        }
    }

    /** 全局任务：普通服务端 = 主线程；Folia = 全局区域线程。 */
    public void global(Runnable runnable) {
        if (folia) {
            if (globalScheduler == null || globalExecute == null) {
                return;
            }
            try {
                globalExecute.invoke(globalScheduler, plugin, runnable);
            } catch (InvocationTargetException e) {
                logTaskError(e.getCause());
            } catch (Throwable t) {
                logTaskError(t);
            }
            return;
        }
        if (Bukkit.isPrimaryThread()) {
            runnable.run();
        } else {
            Bukkit.getScheduler().runTask(plugin, runnable);
        }
    }

    public void globalLater(long delayTicks, Runnable runnable) {
        long delay = Math.max(0L, delayTicks);
        if (folia) {
            if (globalScheduler == null || globalRunDelayed == null) {
                return;
            }
            try {
                globalRunDelayed.invoke(globalScheduler, plugin,
                        (Consumer<Object>) task -> runnable.run(), delay);
            } catch (InvocationTargetException e) {
                logTaskError(e.getCause());
            } catch (Throwable t) {
                logTaskError(t);
            }
            return;
        }
        Bukkit.getScheduler().runTaskLater(plugin, runnable, delay);
    }

    public void shutdown() {
        for (BukkitTask task : bukkitTimers.values()) {
            try {
                task.cancel();
            } catch (Throwable ignored) {
                // 插件关闭时忽略
            }
        }
        bukkitTimers.clear();
    }

    private void logTaskError(Throwable t) {
        if (t == null) {
            return;
        }
        plugin.getLogger().log(Level.WARNING, "调度任务执行失败: " + t.getMessage(), t);
    }
}
