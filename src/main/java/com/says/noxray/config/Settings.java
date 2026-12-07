package com.says.noxray.config;

import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.configuration.file.FileConfiguration;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.logging.Logger;

/**
 * 插件配置快照。重载时整体替换，不在运行中的区域任务里逐项读取配置。
 */
public final class Settings {

    public static final String BYPASS_PERMISSION = "noxray.bypass";

    public final boolean enabled;
    public final Set<String> worlds;
    public final int sendRadiusChunks;
    public final int refreshIntervalTicks;
    public final int joinDelayTicks;
    public final int teleportDelayTicks;
    public final int chunkSendDelayTicks;
    public final int chunksPerTick;
    public final int updateRadiusBlocks;
    public final int oreViewCube;
    public final int deepslateBelowY;
    public final boolean netherOnlyAncientDebris;
    public final boolean debug;

    private final Map<World.Environment, Set<Material>> hidden;
    private final Map<World.Environment, Material> replacements;
    private final Material deepslateMaterial;

    private Settings(boolean enabled, Set<String> worlds, int sendRadiusChunks,
                     int refreshIntervalTicks, int joinDelayTicks, int teleportDelayTicks,
                     int chunkSendDelayTicks, int chunksPerTick, int updateRadiusBlocks,
                     int oreViewCube, int deepslateBelowY, Material deepslateMaterial,
                     boolean netherOnlyAncientDebris, boolean debug,
                     Map<World.Environment, Set<Material>> hidden,
                     Map<World.Environment, Material> replacements) {
        this.enabled = enabled;
        this.worlds = worlds;
        this.sendRadiusChunks = sendRadiusChunks;
        this.refreshIntervalTicks = refreshIntervalTicks;
        this.joinDelayTicks = joinDelayTicks;
        this.teleportDelayTicks = teleportDelayTicks;
        this.chunkSendDelayTicks = chunkSendDelayTicks;
        this.chunksPerTick = chunksPerTick;
        this.updateRadiusBlocks = updateRadiusBlocks;
        this.oreViewCube = oreViewCube;
        this.deepslateBelowY = deepslateBelowY;
        this.deepslateMaterial = deepslateMaterial;
        this.netherOnlyAncientDebris = netherOnlyAncientDebris;
        this.debug = debug;
        this.hidden = hidden;
        this.replacements = replacements;
    }

    public static Settings load(FileConfiguration config, Logger logger) {
        boolean enabled = config.getBoolean("enabled", true);
        Set<String> worlds = new HashSet<>();
        for (String world : config.getStringList("worlds")) {
            if (world != null && !world.trim().isEmpty()) {
                worlds.add(world.trim());
            }
        }

        int radius = clamp(config.getInt("send-radius-chunks", 3), 0, 16);
        int refresh = clamp(config.getInt("refresh-interval-ticks", 400), 0, 72000);
        int joinDelay = clamp(config.getInt("join-delay-ticks", 20), 0, 1200);
        int teleportDelay = clamp(config.getInt("teleport-delay-ticks", 20), 0, 1200);
        int chunkDelay = clamp(config.getInt("chunk-send-delay-ticks", 2), 0, 100);
        int chunksPerTick = clamp(config.getInt("chunks-per-tick", 2), 1, 64);
        int updateRadius = clamp(config.getInt("update-radius-blocks", 128), 16, 512);
        int oreViewCube = clamp(config.getInt("ore-view-cube", 64), 0, 256);
        int deepslateBelowY = config.getInt("deepslate-below-y", 0);
        boolean netherOnlyAncient = config.getBoolean("nether-only-ancient-debris", true);
        boolean debug = config.getBoolean("debug", false);

        Map<World.Environment, Set<Material>> hidden = new EnumMap<>(World.Environment.class);
        Map<World.Environment, Material> replacements = new EnumMap<>(World.Environment.class);

        int overworldCount = loadHidden(config, "overworld", World.Environment.NORMAL,
                defaultOverworld(), hidden, debug, logger);
        int netherCount = loadHidden(config, "nether", World.Environment.NETHER,
                defaultNether(), hidden, debug, logger);
        int endCount = loadHidden(config, "end", World.Environment.THE_END,
                Collections.<String>emptyList(), hidden, debug, logger);

        if (netherOnlyAncient) {
            Set<Material> nether = hidden.get(World.Environment.NETHER);
            if (nether != null) {
                Material ancient = Material.matchMaterial("ANCIENT_DEBRIS");
                if (ancient == null) {
                    nether.clear();
                } else {
                    nether.retainAll(Collections.singleton(ancient));
                }
                netherCount = nether.size();
            }
        }

        Material overworldReplace = loadReplacement(config, "overworld", Material.STONE,
                World.Environment.NORMAL, hidden, logger);
        Material netherReplace = loadReplacement(config, "nether", Material.NETHERRACK,
                World.Environment.NETHER, hidden, logger);
        Material endReplace = loadReplacement(config, "end", Material.STONE,
                World.Environment.THE_END, hidden, logger);

        // 1.17+ 才有 DEEPSLATE；旧版本自动回退到 replace.overworld
        Material deepslate = loadDeepslateReplacement(config, hidden, debug, logger);

        replacements.put(World.Environment.NORMAL, overworldReplace);
        replacements.put(World.Environment.NETHER, netherReplace);
        replacements.put(World.Environment.THE_END, endReplace);

        // 三个环境都放入不可变集合，运行期读取无需加锁
        hidden.put(World.Environment.NORMAL, immutable(hidden.get(World.Environment.NORMAL)));
        hidden.put(World.Environment.NETHER, immutable(hidden.get(World.Environment.NETHER)));
        hidden.put(World.Environment.THE_END, immutable(hidden.get(World.Environment.THE_END)));

        logger.info("已加载矿物规则：主世界 " + overworldCount + " 种（替换为 "
                + overworldReplace.name() + (deepslate != null
                ? "，Y<" + deepslateBelowY + " 替换为 " + deepslate.name() : "")
                + "），下界 " + netherCount + " 种（替换为 "
                + netherReplace.name() + "），末地 " + endCount + " 种");
        if (netherOnlyAncient) {
            logger.info("下界仅远古残骸生效，其他下界矿物不会隐藏");
        }
        if (oreViewCube > 0) {
            logger.info("玩家可见矿物范围：" + oreViewCube + "x" + oreViewCube + "x"
                    + oreViewCube + " 方块");
        }
        if (debug) {
            logger.info("调试模式已开启");
        }

        return new Settings(enabled, Collections.unmodifiableSet(worlds), radius, refresh,
                joinDelay, teleportDelay, chunkDelay, chunksPerTick, updateRadius,
                oreViewCube, deepslateBelowY, deepslate, netherOnlyAncient, debug,
                hidden, replacements);
    }

    private static Material loadDeepslateReplacement(FileConfiguration config,
                                                       Map<World.Environment, Set<Material>> hidden,
                                                       boolean debug, Logger logger) {
        String name = config.getString("replace.overworld-deepslate", "DEEPSLATE");
        if (name == null || name.trim().isEmpty()) {
            return null;
        }
        Material material = Material.matchMaterial(name.trim());
        if (material == null || !material.isBlock() || isAir(material)) {
            if (debug) {
                logger.info("当前服务端不支持 " + name.trim()
                        + "，Y<0 的主世界矿物仍使用 replace.overworld");
            }
            return null;
        }
        Set<Material> overworld = hidden.get(World.Environment.NORMAL);
        if (overworld != null && overworld.contains(material)) {
            logger.warning("replace.overworld-deepslate 不能同时出现在隐藏列表中，已忽略深板岩替换");
            return null;
        }
        return material;
    }

    private static int loadHidden(FileConfiguration config, String key, World.Environment environment,
                                  List<String> defaults, Map<World.Environment, Set<Material>> hidden,
                                  boolean debug, Logger logger) {
        List<String> names;
        if (config.contains("materials." + key)) {
            names = config.getStringList("materials." + key);
        } else {
            names = defaults;
        }
        Set<Material> set = EnumSet.noneOf(Material.class);
        List<String> unknown = new ArrayList<>();
        for (String raw : names) {
            if (raw == null || raw.trim().isEmpty()) {
                continue;
            }
            Material material = Material.matchMaterial(raw.trim());
            if (material == null || !material.isBlock() || isAir(material)) {
                unknown.add(raw.trim());
                continue;
            }
            set.add(material);
        }
        if (debug && !unknown.isEmpty()) {
            logger.info("[" + key + "] 当前服务端不支持这些材料名（已忽略）: " + unknown);
        }
        hidden.put(environment, set);
        return set.size();
    }

    private static Material loadReplacement(FileConfiguration config, String key, Material fallback,
                                            World.Environment environment,
                                            Map<World.Environment, Set<Material>> hidden,
                                            Logger logger) {
        String name = config.getString("replace." + key);
        Material material = name == null ? null : Material.matchMaterial(name.trim());
        if (material == null || !material.isBlock() || isAir(material)) {
            if (name != null && !name.trim().isEmpty()) {
                logger.warning("replace." + key + " 不是有效方块: " + name + "，使用 " + fallback.name());
            }
            material = fallback;
        }
        Set<Material> hiddenSet = hidden.get(environment);
        if (hiddenSet != null && hiddenSet.contains(material)) {
            logger.warning("replace." + key + " 不能同时出现在隐藏列表中，使用 " + fallback.name());
            material = fallback;
        }
        return material;
    }

    private static Set<Material> immutable(Set<Material> set) {
        return set == null || set.isEmpty()
                ? Collections.<Material>emptySet()
                : Collections.unmodifiableSet(set);
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    /** 1.8 没有 Material#isAir()，用枚举和名字判断保证向后兼容。 */
    private static boolean isAir(Material material) {
        if (material == Material.AIR) {
            return true;
        }
        String name = material.name();
        return "CAVE_AIR".equals(name) || "VOID_AIR".equals(name);
    }

    private static List<String> defaultOverworld() {
        List<String> list = new ArrayList<>();
        Collections.addAll(list,
                "COAL_ORE", "DEEPSLATE_COAL_ORE",
                "IRON_ORE", "DEEPSLATE_IRON_ORE",
                "COPPER_ORE", "DEEPSLATE_COPPER_ORE",
                "GOLD_ORE", "DEEPSLATE_GOLD_ORE",
                "REDSTONE_ORE", "DEEPSLATE_REDSTONE_ORE",
                "LAPIS_ORE", "DEEPSLATE_LAPIS_ORE",
                "DIAMOND_ORE", "DEEPSLATE_DIAMOND_ORE",
                "EMERALD_ORE", "DEEPSLATE_EMERALD_ORE");
        return list;
    }

    private static List<String> defaultNether() {
        List<String> list = new ArrayList<>();
        Collections.addAll(list, "ANCIENT_DEBRIS");
        return list;
    }

    public boolean isWorldEnabled(World world) {
        if (!enabled || world == null || !isWorldNameAllowed(world.getName())) {
            return false;
        }
        return !hiddenFor(world).isEmpty();
    }

    /** 只按世界名判断，不读取世界环境，供数据包/异步线程使用。 */
    public boolean isWorldNameAllowed(String worldName) {
        return enabled && worldName != null
                && (worlds.isEmpty() || worlds.contains(worldName));
    }

    public Set<Material> hiddenFor(World world) {
        Set<Material> set = hidden.get(world.getEnvironment());
        return set == null ? Collections.<Material>emptySet() : set;
    }

    /**
     * 未露出矿物的替换方块。主世界 Y 低于 {@code deepslate-below-y} 时优先使用
     * 深板岩；1.16 及以下没有深板岩，自动回退为普通石头。
     */
    public Material replacementFor(World world, int y) {
        return replacementFor(world.getEnvironment(), y);
    }

    public Material replacementFor(World.Environment environment, int y) {
        Material material = replacements.get(environment);
        if (material == null) {
            material = environment == World.Environment.NETHER
                    ? Material.NETHERRACK : Material.STONE;
        }
        if (environment == World.Environment.NORMAL
                && deepslateMaterial != null && y < deepslateBelowY) {
            return deepslateMaterial;
        }
        return material;
    }

    public int hiddenCount() {
        int total = 0;
        for (Set<Material> set : hidden.values()) {
            total += set.size();
        }
        return total;
    }

    public String summary() {
        StringBuilder builder = new StringBuilder();
        builder.append("enabled=").append(enabled)
                .append(", worlds=").append(worlds.isEmpty() ? "ALL" : worlds)
                .append(", radius=").append(sendRadiusChunks)
                .append(", viewCube=").append(oreViewCube)
                .append(", refresh=").append(refreshIntervalTicks)
                .append("t, ores=").append(hiddenCount())
                .append(deepslateMaterial == null ? ""
                        : ", deepslate<" + deepslateBelowY + "=" + deepslateMaterial.name());
        return builder.toString();
    }
}
