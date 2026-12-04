package com.says.noxray.engine;

import org.bukkit.World;

import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** 按世界 + 区块坐标缓存已扫描出的矿物坐标。 */
public final class ChunkCache {

    private final ConcurrentHashMap<UUID, ConcurrentHashMap<Long, OreChunk>> worlds =
            new ConcurrentHashMap<>();

    public OreChunk get(World world, int chunkX, int chunkZ) {
        ConcurrentHashMap<Long, OreChunk> chunks = worlds.get(world.getUID());
        return chunks == null ? null : chunks.get(key(chunkX, chunkZ));
    }

    public OreChunk putIfAbsent(World world, int chunkX, int chunkZ, OreChunk value) {
        ConcurrentHashMap<Long, OreChunk> chunks = worlds.get(world.getUID());
        if (chunks == null) {
            ConcurrentHashMap<Long, OreChunk> created = new ConcurrentHashMap<>();
            chunks = worlds.putIfAbsent(world.getUID(), created);
            if (chunks == null) {
                chunks = created;
            }
        }
        OreChunk existing = chunks.putIfAbsent(key(chunkX, chunkZ), value);
        return existing == null ? value : existing;
    }

    public void remove(World world, int chunkX, int chunkZ) {
        ConcurrentHashMap<Long, OreChunk> chunks = worlds.get(world.getUID());
        if (chunks != null) {
            chunks.remove(key(chunkX, chunkZ));
        }
    }

    public void removeWorld(World world) {
        worlds.remove(world.getUID());
    }

    public void clear() {
        worlds.clear();
    }

    public int chunkCount() {
        int total = 0;
        for (ConcurrentHashMap<Long, OreChunk> chunks : worlds.values()) {
            total += chunks.size();
        }
        return total;
    }

    public static long key(int chunkX, int chunkZ) {
        return ((long) chunkX << 32) ^ (chunkZ & 0xFFFFFFFFL);
    }
}
