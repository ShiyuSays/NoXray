package com.says.noxray.engine;

import org.bukkit.World;
import org.bukkit.entity.Player;

/** 玩家当前位置的轻量快照，供区块加载/方块变化时筛选附近玩家。 */
public final class PlayerSession {

    private final Player player;
    private final String name;
    private volatile String worldName;
    private volatile int chunkX;
    private volatile int chunkZ;
    private volatile long updatedAt;

    public PlayerSession(Player player) {
        this.player = player;
        this.name = player.getName();
        update(player.getWorld(), player.getLocation().getBlockX() >> 4,
                player.getLocation().getBlockZ() >> 4);
    }

    public Player getPlayer() {
        return player;
    }

    public String getName() {
        return name;
    }

    public String getWorldName() {
        return worldName;
    }

    public int getChunkX() {
        return chunkX;
    }

    public int getChunkZ() {
        return chunkZ;
    }

    public long getUpdatedAt() {
        return updatedAt;
    }

    public void update(Player player) {
        if (player == null || !player.isOnline()) {
            return;
        }
        World world = player.getWorld();
        update(world, player.getLocation().getBlockX() >> 4,
                player.getLocation().getBlockZ() >> 4);
    }

    public void update(World world, int chunkX, int chunkZ) {
        if (world == null) {
            return;
        }
        this.worldName = world.getName();
        this.chunkX = chunkX;
        this.chunkZ = chunkZ;
        this.updatedAt = System.currentTimeMillis();
    }

    public boolean isNear(String worldName, int chunkX, int chunkZ, int radiusChunks) {
        return this.worldName != null
                && this.worldName.equals(worldName)
                && Math.abs(this.chunkX - chunkX) <= radiusChunks
                && Math.abs(this.chunkZ - chunkZ) <= radiusChunks;
    }
}
