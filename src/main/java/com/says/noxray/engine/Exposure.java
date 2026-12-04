package com.says.noxray.engine;

import com.says.noxray.compat.Compat;
import org.bukkit.Chunk;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;

/**
 * 判定一个矿物方块是否至少有一个面能被玩家看见。
 *
 * <p>空气、洞穴空气、水、岩浆以及 {@link Material#isTransparent()} 为 true 的
 * 方块视为可透视；相邻区块未加载或当前线程不拥有该区域时，按“被遮住”处理，
 * 避免 Folia 上跨区域读方块。</p>
 */
public final class Exposure {

    private static final int[][] DIRECTIONS = new int[][]{
            {1, 0, 0}, {-1, 0, 0},
            {0, 1, 0}, {0, -1, 0},
            {0, 0, 1}, {0, 0, -1}
    };

    private Exposure() {
    }

    public static boolean isExposed(World world, Chunk chunk, int x, int y, int z,
                                    int minHeight, int maxHeight) {
        int chunkX = chunk.getX();
        int chunkZ = chunk.getZ();
        for (int[] direction : DIRECTIONS) {
            int nx = x + direction[0];
            int ny = y + direction[1];
            int nz = z + direction[2];

            if (ny < minHeight || ny >= maxHeight) {
                return true;
            }

            Material material;
            try {
                if ((nx >> 4) == chunkX && (nz >> 4) == chunkZ) {
                    material = chunk.getBlock(nx & 15, ny, nz & 15).getType();
                } else {
                    if (!world.isChunkLoaded(nx >> 4, nz >> 4)) {
                        continue;
                    }
                    if (!Compat.isOwnedByCurrentRegion(world, nx, nz)) {
                        continue;
                    }
                    material = world.getBlockAt(nx, ny, nz).getType();
                }
            } catch (Throwable ignored) {
                // 跨区域/区块正在卸载：按被遮住处理，下一次刷新会纠正
                continue;
            }

            if (isSeeThrough(material)) {
                return true;
            }
        }
        return false;
    }

    public static boolean isSeeThrough(Material material) {
        if (material == null) {
            return false;
        }
        if (material == Material.AIR || material == Material.WATER || material == Material.LAVA) {
            return true;
        }
        String name = material.name();
        if ("CAVE_AIR".equals(name) || "VOID_AIR".equals(name)
                || "BUBBLE_COLUMN".equals(name)) {
            return true;
        }
        try {
            return material.isTransparent();
        } catch (Throwable ignored) {
            return false;
        }
    }
}
