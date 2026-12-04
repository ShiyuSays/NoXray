package com.says.noxray.compat;

import org.bukkit.Bukkit;
import org.bukkit.World;

import java.lang.reflect.Method;

/**
 * 运行环境探测。
 *
 * <p>插件不直接引用 Folia 的任何类，也不引用 1.13+ 才有的 BlockData，
 * 保证同一个 jar 能在 1.8 ~ 最新版、Spigot / Paper / Folia 上加载。</p>
 */
public final class Compat {

    private static Boolean folia;
    private static Boolean ownedMethodChecked;
    private static Method ownedMethod;
    private static Boolean minHeightChecked;
    private static Method minHeightMethod;

    private Compat() {
    }

    /**
     * 是否运行在真正的 Folia 上。
     *
     * <p>Paper 1.20.4+ 也有 RegionScheduler（退化为主线程执行），所以不能只看
     * {@code Bukkit#getRegionScheduler()}，必须用 Folia 独有的区域化服务端类判断。</p>
     */
    public static boolean isFolia() {
        Boolean cached = folia;
        if (cached != null) {
            return cached;
        }
        boolean value = classExists("io.papermc.paper.threadedregions.RegionizedServer")
                || classExists("io.papermc.paper.threadedregions.TickRegionScheduler");
        if (!value) {
            try {
                String version = Bukkit.getVersion();
                value = version != null && version.contains("Folia");
            } catch (Throwable ignored) {
                value = false;
            }
        }
        folia = value;
        return value;
    }

    public static boolean classExists(String name) {
        try {
            Class.forName(name, false, Compat.class.getClassLoader());
            return true;
        } catch (ClassNotFoundException | LinkageError ignored) {
            return false;
        }
    }

    public static boolean hasRegionScheduler() {
        try {
            Bukkit.class.getMethod("getRegionScheduler");
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * 当前线程是否拥有指定区块（Folia）。
     *
     * <p>非 Folia 服务端没有这个方法，直接返回 true；在 Folia 上读取相邻区块
     * 前方块时先做检查，避免跨区域访问导致 IllegalStateException。</p>
     */
    public static boolean isOwnedByCurrentRegion(World world, int blockX, int blockZ) {
        Boolean checked = ownedMethodChecked;
        if (checked == null) {
            try {
                ownedMethod = Bukkit.class.getMethod("isOwnedByCurrentRegion",
                        World.class, int.class, int.class);
            } catch (Throwable ignored) {
                ownedMethod = null;
            }
            ownedMethodChecked = Boolean.TRUE;
        }
        if (ownedMethod == null) {
            return true;
        }
        try {
            Object result = ownedMethod.invoke(null, world, blockX, blockZ);
            return Boolean.TRUE.equals(result);
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** 世界最低可建造高度；1.17 以下没有负高度，返回 0。 */
    public static int minHeight(World world) {
        Boolean checked = minHeightChecked;
        if (checked == null) {
            try {
                minHeightMethod = World.class.getMethod("getMinHeight");
            } catch (Throwable ignored) {
                minHeightMethod = null;
            }
            minHeightChecked = Boolean.TRUE;
        }
        if (minHeightMethod == null) {
            return 0;
        }
        try {
            Object value = minHeightMethod.invoke(world);
            if (value instanceof Integer) {
                return (Integer) value;
            }
        } catch (Throwable ignored) {
            // 退回到 0
        }
        return 0;
    }

    /** 世界最高可建造高度（不含）。 */
    public static int maxHeight(World world) {
        try {
            int max = world.getMaxHeight();
            if (max > 0) {
                return max;
            }
        } catch (Throwable ignored) {
            // 退回到 256
        }
        return 256;
    }

    public static String serverName() {
        try {
            String version = Bukkit.getVersion();
            return version == null ? "unknown" : version;
        } catch (Throwable ignored) {
            return "unknown";
        }
    }
}
