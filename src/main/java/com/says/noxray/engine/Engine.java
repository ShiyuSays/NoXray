package com.says.noxray.engine;

import com.says.noxray.compat.BlockUpdate;
import com.says.noxray.compat.BlockVisuals;
import com.says.noxray.compat.Compat;
import com.says.noxray.compat.Scheduling;
import com.says.noxray.compat.SnapshotReader;
import com.says.noxray.compat.SnapshotReaderFactory;
import com.says.noxray.config.Settings;
import org.bukkit.Chunk;
import org.bukkit.ChunkSnapshot;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;

/**
 * 反矿透核心。
 *
 * <p>所有读取方块/区块的任务都在拥有该区块的线程上执行；所有
 * {@code sendBlockChange} 都在玩家实体线程上执行。这样同一套代码可以同时
 * 运行在传统 Bukkit 服务端和 Folia 上。</p>
 */
public final class Engine {

    private static final int[][] NEIGHBORS = new int[][]{
            {1, 0, 0}, {-1, 0, 0},
            {0, 1, 0}, {0, -1, 0},
            {0, 0, 1}, {0, 0, -1}
    };

    private final Plugin plugin;
    private final Scheduling scheduling;
    private final BlockVisuals visuals;
    private final Sessions sessions;
    private final SnapshotReader snapshotReader = SnapshotReaderFactory.create();
    private final ChunkCache cache = new ChunkCache();
    private final Stats stats = new Stats();
    private final ConcurrentHashMap<UUID, WorldBounds> worldBounds = new ConcurrentHashMap<>();
    private final AtomicBoolean visualsErrorLogged = new AtomicBoolean();

    private volatile Settings settings;
    private volatile boolean paperChunkEvents;

    public Engine(Plugin plugin, Scheduling scheduling, BlockVisuals visuals,
                  Settings settings, Sessions sessions) {
        this.plugin = plugin;
        this.scheduling = scheduling;
        this.visuals = visuals;
        this.settings = settings;
        this.sessions = sessions;
    }

    public Settings getSettings() {
        return settings;
    }

    public void setSettings(Settings settings) {
        this.settings = settings;
    }

    public Stats getStats() {
        return stats;
    }

    public int cacheSize() {
        return cache.chunkCount();
    }

    /** 清空区块矿物坐标缓存，下一次访问会重新扫描。 */
    public void clearCache() {
        cache.clear();
    }

    public boolean hasPaperChunkEvents() {
        return paperChunkEvents;
    }

    public void setPaperChunkEvents(boolean paperChunkEvents) {
        this.paperChunkEvents = paperChunkEvents;
    }

    public void handleJoin(Player player) {
        sessions.track(player);
        Settings s = settings;
        if (!s.enabled) {
            return;
        }
        scheduling.entityLater(player, s.joinDelayTicks, () -> applyAround(player, false));
        // 给较慢的客户端再补一次校准，避免区块包晚于假方块包到达
        scheduling.entityLater(player, s.joinDelayTicks + 40L, () -> applyAround(player, true));
        if (s.refreshIntervalTicks > 0) {
            scheduling.entityTimer(player,
                    s.joinDelayTicks + s.refreshIntervalTicks,
                    s.refreshIntervalTicks,
                    () -> applyAround(player, true));
        }
        if (s.debug) {
            plugin.getLogger().info("[debug] 玩家 " + player.getName()
                    + " 加入，将在 " + s.joinDelayTicks + " tick 后发送反矿透数据");
        }
    }

    public void handleQuit(Player player) {
        sessions.remove(player);
        scheduling.cancelEntityTimer(player);
    }

    public void handleTeleport(Player player) {
        if (player == null || !player.isOnline()) {
            return;
        }
        Settings s = settings;
        if (!s.enabled) {
            return;
        }
        scheduling.entityLater(player, s.teleportDelayTicks, () -> {
            sessions.update(player);
            applyAround(player, false);
        });
        scheduling.entityLater(player, s.teleportDelayTicks + 40L, () -> {
            sessions.update(player);
            applyAround(player, true);
        });
    }

    public void handleMove(Player player, Location from, Location to) {
        if (player == null || to == null) {
            return;
        }
        boolean chunkChanged = from == null || from.getWorld() != to.getWorld()
                || (from.getBlockX() >> 4) != (to.getBlockX() >> 4)
                || (from.getBlockZ() >> 4) != (to.getBlockZ() >> 4);
        boolean movedFar = from != null && from.getWorld() == to.getWorld()
                && from.distanceSquared(to) >= 256.0;
        if (chunkChanged || movedFar) {
            sessions.update(player, to.getBlockX() >> 4, to.getBlockZ() >> 4);
            if (settings.oreViewCube > 0) {
                refreshViewAround(player);
            }
        }
    }

    /** 玩家跨区块时刷新 32x32 可视范围，避免走近后仍看不到之前的矿物。 */
    private void refreshViewAround(Player player) {
        Settings s = settings;
        if (!s.enabled || s.oreViewCube <= 0 || !player.isOnline()) {
            return;
        }
        World world = player.getWorld();
        if (!s.isWorldEnabled(world)) {
            return;
        }
        int half = Math.max(8, s.oreViewCube / 2);
        int radiusChunks = Math.max(1, (half + 15) >> 4);
        Location location = player.getLocation();
        int baseX = location.getBlockX() >> 4;
        int baseZ = location.getBlockZ() >> 4;
        int perTick = Math.max(1, s.chunksPerTick);
        int index = 0;
        for (int dx = -radiusChunks; dx <= radiusChunks; dx++) {
            for (int dz = -radiusChunks; dz <= radiusChunks; dz++) {
                int chunkX = baseX + dx;
                int chunkZ = baseZ + dz;
                long delay = index / perTick;
                index++;
                scheduling.atChunkLater(world, chunkX, chunkZ, delay,
                        () -> publishChunk(world, chunkX, chunkZ,
                                Collections.singletonList(player), true));
            }
        }
    }

    /**
     * 向玩家周围发送反矿透数据。
     *
     * @param reconcile false = 只发送未露出矿物的假方块（进服/区块刚加载）；
     *                  true  = 同时校准已露出矿物（周期任务、爆炸、重载）
     */
    public void applyAround(Player player, boolean reconcile) {
        Settings s = settings;
        if (!s.enabled || player == null || !player.isOnline()) {
            return;
        }
        World world = player.getWorld();
        if (!s.isWorldEnabled(world)) {
            return;
        }
        if (!reconcile && player.hasPermission(Settings.BYPASS_PERMISSION)) {
            return;
        }
        sessions.update(player);

        Location location = player.getLocation();
        int baseX = location.getBlockX() >> 4;
        int baseZ = location.getBlockZ() >> 4;
        int radius = s.sendRadiusChunks;
        int perTick = Math.max(1, s.chunksPerTick);
        int index = 0;

        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                int chunkX = baseX + dx;
                int chunkZ = baseZ + dz;
                long delay = index / perTick;
                index++;
                scheduling.atChunkLater(world, chunkX, chunkZ, delay,
                        () -> publishChunk(world, chunkX, chunkZ,
                                Collections.singletonList(player), reconcile));
            }
        }
    }

    /** Paper/Folia：玩家真正收到一个区块后调用（可能在网络线程）。 */
    public void onClientChunkLoad(Player player, Chunk chunk) {
        if (player == null || chunk == null || !player.isOnline()) {
            return;
        }
        Settings s = settings;
        if (!s.enabled) {
            return;
        }
        World world = chunk.getWorld();
        if (!s.isWorldNameAllowed(world.getName())) {
            return;
        }
        if (sessions.get(player) == null) {
            // 通常只会在登录极早期发生，加入任务会兜底
            return;
        }
        int chunkX = chunk.getX();
        int chunkZ = chunk.getZ();
        scheduling.atChunkLater(world, chunkX, chunkZ, s.chunkSendDelayTicks,
                () -> publishChunk(world, chunkX, chunkZ,
                        Collections.singletonList(player), false));
        if (s.debug) {
            plugin.getLogger().info("[debug] 客户端区块 " + chunkX + "," + chunkZ
                    + " -> " + player.getName());
        }
    }

    /**
     * 服务端区块加载后向附近玩家补发。
     *
     * <p>即使服务端支持 PlayerChunkLoadEvent，也保留这条路径作为兜底：
     * 最坏情况只是同一区块多发一次假方块包，不会造成错误。</p>
     */
    public void onServerChunkLoad(Chunk chunk) {
        if (chunk == null) {
            return;
        }
        Settings s = settings;
        World world = chunk.getWorld();
        if (!s.isWorldEnabled(world)) {
            return;
        }
        int chunkX = chunk.getX();
        int chunkZ = chunk.getZ();
        List<Player> targets = playersNear(world, chunkX, chunkZ, s.sendRadiusChunks + 1);
        if (targets.isEmpty()) {
            return;
        }
        scheduling.atChunkLater(world, chunkX, chunkZ, s.chunkSendDelayTicks,
                () -> publishChunk(world, chunkX, chunkZ, targets, false));
    }

    public void onChunkUnload(Chunk chunk) {
        if (chunk == null) {
            return;
        }
        cache.remove(chunk.getWorld(), chunk.getX(), chunk.getZ());
    }

    public void onWorldUnload(World world) {
        if (world == null) {
            return;
        }
        cache.removeWorld(world);
        worldBounds.remove(world.getUID());
    }

    /** 方块被破坏/放置后调用，内部会延迟 1 tick 再读取最终状态。 */
    public void onBlockChanged(World world, int x, int y, int z) {
        if (world == null) {
            return;
        }
        Settings s = settings;
        if (!s.isWorldNameAllowed(world.getName())) {
            return;
        }
        scheduling.atChunkLater(world, x >> 4, z >> 4, 1L,
                () -> processBlockChange(world, x, y, z));
    }

    /**
     * 爆炸会同时移除大量方块，直接对受影响区块做一次完整校准。
     * 方块列表只需坐标，事件结束后不再持有 Block 引用。
     */
    public void onExplosion(World world, List<Block> blocks) {
        if (world == null || blocks == null || blocks.isEmpty()) {
            return;
        }
        Settings s = settings;
        if (!s.isWorldEnabled(world)) {
            return;
        }
        Set<Long> chunks = new HashSet<>();
        for (Block block : blocks) {
            if (block == null) {
                continue;
            }
            chunks.add(ChunkCache.key(block.getX() >> 4, block.getZ() >> 4));
            if (chunks.size() >= 512) {
                break;
            }
        }
        for (Long key : chunks) {
            int chunkX = (int) (key.longValue() >> 32);
            int chunkZ = (int) key.longValue();
            scheduling.atChunkLater(world, chunkX, chunkZ, 1L,
                    () -> reconcileChunk(world, chunkX, chunkZ));
        }
    }

    /** 重新加载配置后清空缓存并校准所有在线玩家。 */
    public void reload(Settings newSettings) {
        this.settings = newSettings;
        cache.clear();
        worldBounds.clear();
        refreshAll(true);
    }

    public void refreshAll(boolean reconcile) {
        for (PlayerSession session : sessions.all()) {
            Player player = session.getPlayer();
            if (player == null || !player.isOnline()) {
                continue;
            }
            scheduling.entity(player, () -> applyAround(player, reconcile));
        }
    }

    public void shutdown() {
        cache.clear();
        worldBounds.clear();
    }

    /** /noxray scan 调试用：强制重扫一个区块并报告结果。 */
    public void scanAndReport(final CommandSender sender, final World world,
                              final int chunkX, final int chunkZ) {
        if (world == null) {
            sender.sendMessage("§c世界不存在");
            return;
        }
        // RCON / 控制台的异步结果无法可靠回传，先同步确认命令已受理
        sender.sendMessage("§7正在扫描区块 " + chunkX + "," + chunkZ + " ...");
        scheduling.atChunk(world, chunkX, chunkZ, () -> {
            String message;
            if (!world.isChunkLoaded(chunkX, chunkZ)) {
                message = "§c区块 " + chunkX + "," + chunkZ + " 未加载";
            } else {
                cache.remove(world, chunkX, chunkZ);
                Settings s = settings;
                WorldBounds bounds = bounds(world);
                long start = System.nanoTime();
                OreChunk ores = scan(world, world.getChunkAt(chunkX, chunkZ),
                        s.hiddenFor(world), bounds, s.debug);
                cache.putIfAbsent(world, chunkX, chunkZ, ores);
                long millis = (System.nanoTime() - start) / 1_000_000L;
                message = "§a区块 " + chunkX + "," + chunkZ + " 扫描完成：§e"
                        + ores.size() + " §a个矿物，§e" + millis + "ms§a，线程 §7"
                        + Thread.currentThread().getName();
            }
            final String finalMessage = message;
            plugin.getLogger().info("[scan] " + finalMessage.replaceAll("§.", ""));
            if (sender instanceof Player) {
                scheduling.entity((Player) sender, () -> sender.sendMessage(finalMessage));
            } else {
                scheduling.global(() -> sender.sendMessage(finalMessage));
            }
        });
    }

    private void reconcileChunk(World world, int chunkX, int chunkZ) {
        Settings s = settings;
        if (!s.isWorldEnabled(world) || !world.isChunkLoaded(chunkX, chunkZ)) {
            return;
        }
        List<Player> targets = playersNear(world, chunkX, chunkZ, s.sendRadiusChunks + 1);
        if (targets.isEmpty()) {
            return;
        }
        publishChunk(world, chunkX, chunkZ, targets, true);
    }

    /**
     * 在区块所属区域线程执行：扫描/读取缓存，构造这一区块的方块更新，
     * 再把发送任务投递到每个玩家的实体线程。
     */
    private void publishChunk(World world, int chunkX, int chunkZ,
                              Collection<Player> targets, boolean reconcile) {
        if (!plugin.isEnabled() || targets == null || targets.isEmpty()) {
            return;
        }
        Settings s = settings;
        if (!s.isWorldEnabled(world) || !world.isChunkLoaded(chunkX, chunkZ)) {
            return;
        }

        Chunk chunk;
        try {
            chunk = world.getChunkAt(chunkX, chunkZ);
        } catch (Throwable t) {
            debug(s, "读取区块失败 " + chunkX + "," + chunkZ, t);
            return;
        }

        Set<Material> hidden = s.hiddenFor(world);
        WorldBounds bounds = bounds(world);
        OreChunk ores = cache.get(world, chunkX, chunkZ);
        if (ores == null) {
            ores = scan(world, chunk, hidden, bounds, s.debug);
            OreChunk existing = cache.putIfAbsent(world, chunkX, chunkZ, ores);
            if (existing != null) {
                ores = existing;
            }
        }

        Map<Material, Object> fakeDataByMaterial = new HashMap<>(4);
        List<BlockUpdate> updates = new ArrayList<>();
        long[] positions = ores.snapshot();

        for (long packed : positions) {
            int localX = OreChunk.unpackX(packed);
            int localZ = OreChunk.unpackZ(packed);
            int y = OreChunk.unpackY(packed);
            int x = (chunkX << 4) + localX;
            int z = (chunkZ << 4) + localZ;

            Block block;
            Material type;
            try {
                block = chunk.getBlock(localX, y, localZ);
                type = block.getType();
            } catch (Throwable t) {
                continue;
            }
            if (!hidden.contains(type)) {
                ores.remove(packed);
                continue;
            }

            boolean exposed = Exposure.isExposed(world, chunk, x, y, z,
                    bounds.min, bounds.max);
            Material replacement = s.replacementFor(world, y);
            Object fakeData = fakeDataByMaterial.get(replacement);
            if (fakeData == null) {
                fakeData = visuals.fakeData(replacement);
                fakeDataByMaterial.put(replacement, fakeData);
            }
            if (!exposed) {
                updates.add(new BlockUpdate(x, y, z, replacement, fakeData, true));
            } else if (reconcile || s.oreViewCube > 0) {
                updates.add(new BlockUpdate(x, y, z, type, visuals.capture(block), false,
                        replacement, fakeData));
            }
        }

        if (updates.isEmpty()) {
            return;
        }
        stats.publishedChunk();

        // 这里不做距离过滤：Paper/Folia 的 PlayerChunkLoadEvent 表示玩家确实
        // 收到了该区块，即使它位于配置半径之外（客户端视距更大）也必须发送。
        for (Player player : targets) {
            if (player == null || !player.isOnline()) {
                continue;
            }
            scheduling.entity(player, () -> sendUpdates(player, world,
                    0.0, 0.0, updates, 0.0));
        }
    }

    private void processBlockChange(World world, int x, int y, int z) {
        Settings s = settings;
        if (!s.isWorldEnabled(world)) {
            return;
        }
        int chunkX = x >> 4;
        int chunkZ = z >> 4;
        if (!world.isChunkLoaded(chunkX, chunkZ)) {
            return;
        }
        WorldBounds bounds = bounds(world);
        if (y < bounds.min || y >= bounds.max) {
            return;
        }

        Chunk chunk;
        try {
            chunk = world.getChunkAt(chunkX, chunkZ);
        } catch (Throwable t) {
            return;
        }

        Set<Material> hidden = s.hiddenFor(world);
        int localX = x & 15;
        int localZ = z & 15;

        // 维护缓存：方块事件已经结束，此时读到的是最终状态
        OreChunk ores = cache.get(world, chunkX, chunkZ);
        if (ores != null) {
            Material current;
            try {
                current = chunk.getBlock(localX, y, localZ).getType();
            } catch (Throwable t) {
                current = Material.AIR;
            }
            if (hidden.contains(current)) {
                ores.add(localX, y, localZ);
            } else {
                ores.remove(OreChunk.pack(localX, y, localZ));
            }
        }

        Map<Material, Object> fakeDataByMaterial = new HashMap<>(4);
        List<BlockUpdate> updates = new ArrayList<>(7);

        // 被改变方块自身 + 六个面相邻方块。只有相邻的矿物会因这次变化
        // 而改变“是否露出”的状态。
        for (int i = -1; i < NEIGHBORS.length; i++) {
            int nx;
            int ny;
            int nz;
            if (i < 0) {
                nx = x;
                ny = y;
                nz = z;
            } else {
                nx = x + NEIGHBORS[i][0];
                ny = y + NEIGHBORS[i][1];
                nz = z + NEIGHBORS[i][2];
            }
            if (ny < bounds.min || ny >= bounds.max) {
                continue;
            }
            int nChunkX = nx >> 4;
            int nChunkZ = nz >> 4;
            if (!world.isChunkLoaded(nChunkX, nChunkZ)) {
                continue;
            }
            if ((nChunkX != chunkX || nChunkZ != chunkZ)
                    && !Compat.isOwnedByCurrentRegion(world, nx, nz)) {
                continue;
            }

            Block block;
            Chunk blockChunk;
            try {
                if (nChunkX == chunkX && nChunkZ == chunkZ) {
                    blockChunk = chunk;
                    block = chunk.getBlock(nx & 15, ny, nz & 15);
                } else {
                    blockChunk = world.getChunkAt(nChunkX, nChunkZ);
                    block = blockChunk.getBlock(nx & 15, ny, nz & 15);
                }
            } catch (Throwable t) {
                continue;
            }

            Material type = block.getType();
            if (!hidden.contains(type)) {
                continue;
            }
            boolean exposed = Exposure.isExposed(world, blockChunk, nx, ny, nz,
                    bounds.min, bounds.max);
            Material replacement = s.replacementFor(world, ny);
            Object fakeData = fakeDataByMaterial.get(replacement);
            if (fakeData == null) {
                fakeData = visuals.fakeData(replacement);
                fakeDataByMaterial.put(replacement, fakeData);
            }
            if (exposed) {
                updates.add(new BlockUpdate(nx, ny, nz, type, visuals.capture(block), false,
                        replacement, fakeData));
            } else {
                updates.add(new BlockUpdate(nx, ny, nz, replacement, fakeData, true));
            }
        }

        if (updates.isEmpty()) {
            return;
        }

        int radiusChunks = (s.updateRadiusBlocks + 15) >> 4;
        List<Player> targets = playersNear(world, chunkX, chunkZ, radiusChunks);
        if (targets.isEmpty()) {
            return;
        }
        double centerX = x + 0.5;
        double centerZ = z + 0.5;
        double maxDistance = s.updateRadiusBlocks + 32.0;
        for (Player player : targets) {
            scheduling.entity(player, () -> sendUpdates(player, world,
                    centerX, centerZ, updates, maxDistance));
        }
    }

    private void sendUpdates(Player player, World world, double centerX, double centerZ,
                             List<BlockUpdate> updates, double maxDistance) {
        if (player == null || !player.isOnline() || !plugin.isEnabled()) {
            return;
        }
        if (!world.equals(player.getWorld())) {
            return;
        }
        Location location = player.getLocation();
        if (maxDistance > 0) {
            double dx = location.getX() - centerX;
            double dz = location.getZ() - centerZ;
            if (dx * dx + dz * dz > maxDistance * maxDistance) {
                return;
            }
        }

        Settings snapshot = settings;
        int viewCube = snapshot.oreViewCube;
        boolean bypass = player.hasPermission(Settings.BYPASS_PERMISSION);
        List<BlockUpdate> toSend = updates;
        if (bypass || viewCube > 0) {
            toSend = new ArrayList<>(updates.size());
            for (BlockUpdate update : updates) {
                if (bypass) {
                    if (!update.fake) {
                        toSend.add(update);
                    }
                    continue;
                }
                if (!update.fake && viewCube > 0
                        && !withinViewCube(location, update, viewCube)
                        && update.concealedMaterial != null) {
                    toSend.add(new BlockUpdate(update.x, update.y, update.z,
                            update.concealedMaterial, update.concealedData, true));
                } else {
                    toSend.add(update);
                }
            }
            if (toSend.isEmpty()) {
                return;
            }
        }

        try {
            if (toSend.size() == 1) {
                BlockUpdate update = toSend.get(0);
                visuals.send(player, world, update.x, update.y, update.z,
                        update.material, update.data);
            } else {
                visuals.sendBatch(player, world, toSend);
            }
            stats.packet();
            for (BlockUpdate update : toSend) {
                if (update.fake) {
                    stats.fakeBlock();
                } else {
                    stats.realBlock();
                }
            }
        } catch (Throwable t) {
            stats.error();
            if (visualsErrorLogged.compareAndSet(false, true)) {
                plugin.getLogger().log(Level.WARNING,
                        "发送客户端方块失败（后续同类错误不再刷屏）", t);
            }
        }
    }

    private static boolean withinViewCube(Location player, BlockUpdate update, int cube) {
        double half = cube / 2.0;
        return Math.abs(update.x + 0.5 - player.getX()) <= half
                && Math.abs(update.y + 0.5 - player.getY()) <= half
                && Math.abs(update.z + 0.5 - player.getZ()) <= half;
    }

    private OreChunk scan(World world, Chunk chunk, Set<Material> hidden,
                          WorldBounds bounds, boolean debug) {
        long start = System.nanoTime();
        Set<Long> positions = new HashSet<>();
        boolean snapshotOk = false;
        try {
            if (snapshotReader == null) {
                throw new IllegalStateException("No ChunkSnapshot reader available");
            }
            ChunkSnapshot snapshot = chunk.getChunkSnapshot(false, false, false);
            for (int y = bounds.min; y < bounds.max; y++) {
                for (int x = 0; x < 16; x++) {
                    for (int z = 0; z < 16; z++) {
                        if (hidden.contains(snapshotReader.getBlockType(snapshot, x, y, z))) {
                            positions.add(OreChunk.pack(x, y, z));
                        }
                    }
                }
            }
            snapshotOk = true;
        } catch (Throwable t) {
            debug(debug, "ChunkSnapshot 扫描失败，改用逐方块读取 " + chunk.getX()
                    + "," + chunk.getZ(), t);
            positions.clear();
        }

        if (!snapshotOk) {
            try {
                for (int y = bounds.min; y < bounds.max; y++) {
                    for (int x = 0; x < 16; x++) {
                        for (int z = 0; z < 16; z++) {
                            if (hidden.contains(chunk.getBlock(x, y, z).getType())) {
                                positions.add(OreChunk.pack(x, y, z));
                            }
                        }
                    }
                }
            } catch (Throwable t) {
                debug(debug, "逐方块扫描失败 " + chunk.getX() + "," + chunk.getZ(), t);
            }
        }

        long millis = (System.nanoTime() - start) / 1_000_000L;
        stats.scannedChunk(millis);
        if (debug) {
            plugin.getLogger().info("[debug] 扫描区块 " + chunk.getX() + "," + chunk.getZ()
                    + " -> " + positions.size() + " 个矿物，" + millis + "ms，线程 "
                    + Thread.currentThread().getName());
        }
        return new OreChunk(positions);
    }

    private List<Player> playersNear(World world, int chunkX, int chunkZ, int radiusChunks) {
        List<Player> players = new ArrayList<>();
        for (PlayerSession session : sessions.near(world.getName(), chunkX, chunkZ, radiusChunks)) {
            Player player = session.getPlayer();
            if (player != null && player.isOnline()) {
                players.add(player);
            }
        }
        return players;
    }

    private WorldBounds bounds(World world) {
        UUID uuid = world.getUID();
        WorldBounds bounds = worldBounds.get(uuid);
        if (bounds != null) {
            return bounds;
        }
        int min = Compat.minHeight(world);
        int max = Compat.maxHeight(world);
        if (max <= min) {
            min = 0;
            max = 256;
        }
        WorldBounds created = new WorldBounds(min, max);
        WorldBounds existing = worldBounds.putIfAbsent(uuid, created);
        return existing == null ? created : existing;
    }

    private void debug(Settings s, String message, Throwable t) {
        if (s != null && s.debug) {
            plugin.getLogger().log(Level.INFO, "[debug] " + message, t);
        }
    }

    private void debug(boolean enabled, String message, Throwable t) {
        if (enabled) {
            plugin.getLogger().log(Level.INFO, "[debug] " + message, t);
        }
    }

    private static final class WorldBounds {
        final int min;
        final int max;

        WorldBounds(int min, int max) {
            this.min = min;
            this.max = max;
        }
    }
}
