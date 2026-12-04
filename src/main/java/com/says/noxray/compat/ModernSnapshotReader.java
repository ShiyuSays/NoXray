package com.says.noxray.compat;

import org.bukkit.ChunkSnapshot;
import org.bukkit.Material;

/** 1.13+：直接返回 Material。 */
public final class ModernSnapshotReader implements SnapshotReader {

    @Override
    public Material getBlockType(ChunkSnapshot snapshot, int x, int y, int z) {
        return snapshot.getBlockType(x, y, z);
    }
}
