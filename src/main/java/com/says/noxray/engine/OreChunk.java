package com.says.noxray.engine;

import java.util.HashSet;
import java.util.Set;

/**
 * 一个区块内所有矿物方块的坐标缓存。
 *
 * <p>坐标压缩进 long：低 12 位是有符号 y（偏移 2048），高 8 位是区块内 x/z。
 * 这样每个矿物只占一个 long，扫描后的发布流程不需要反复读取整个世界。</p>
 */
public final class OreChunk {

    private static final long[] EMPTY = new long[0];

    private final Set<Long> positions;
    private volatile long[] snapshot = EMPTY;

    public OreChunk(Set<Long> positions) {
        this.positions = new HashSet<>(positions);
        rebuild();
    }

    public synchronized boolean add(int x, int y, int z) {
        boolean changed = positions.add(pack(x, y, z));
        if (changed) {
            rebuild();
        }
        return changed;
    }

    public synchronized boolean remove(long packed) {
        boolean changed = positions.remove(packed);
        if (changed) {
            rebuild();
        }
        return changed;
    }

    public long[] snapshot() {
        return snapshot;
    }

    public int size() {
        return snapshot.length;
    }

    private void rebuild() {
        long[] array = new long[positions.size()];
        int index = 0;
        for (Long value : positions) {
            array[index++] = value.longValue();
        }
        snapshot = array;
    }

    public static long pack(int x, int y, int z) {
        return ((long) (y + 2048) & 0xFFFL)
                | ((long) (x & 15) << 12)
                | ((long) (z & 15) << 16);
    }

    public static int unpackY(long packed) {
        return (int) (packed & 0xFFFL) - 2048;
    }

    public static int unpackX(long packed) {
        return (int) ((packed >> 12) & 15L);
    }

    public static int unpackZ(long packed) {
        return (int) ((packed >> 16) & 15L);
    }
}
