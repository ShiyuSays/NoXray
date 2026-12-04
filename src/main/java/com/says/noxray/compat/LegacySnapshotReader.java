package com.says.noxray.compat;

import org.bukkit.ChunkSnapshot;
import org.bukkit.Material;

import java.lang.reflect.Method;

/**
 * 1.8 ~ 1.12：ChunkSnapshot#getBlockTypeId 返回数字 ID，再用 1.8 的
 * Material#getMaterial(int) 转成 Material。
 */
public final class LegacySnapshotReader implements SnapshotReader {

    private final Method getBlockTypeId;
    private final Method getMaterial;
    private final Material[] byId = new Material[256];

    public LegacySnapshotReader() throws Exception {
        this.getBlockTypeId = ChunkSnapshot.class.getMethod(
                "getBlockTypeId", int.class, int.class, int.class);
        this.getMaterial = Material.class.getMethod("getMaterial", int.class);
        for (int id = 0; id < byId.length; id++) {
            try {
                Object material = getMaterial.invoke(null, id);
                if (material instanceof Material) {
                    byId[id] = (Material) material;
                }
            } catch (Throwable ignored) {
                // 未使用的数字 ID
            }
        }
    }

    @Override
    public Material getBlockType(ChunkSnapshot snapshot, int x, int y, int z) {
        try {
            int id = ((Integer) getBlockTypeId.invoke(snapshot, x, y, z)).intValue();
            if (id >= 0 && id < byId.length) {
                Material material = byId[id];
                return material == null ? Material.AIR : material;
            }
            Object material = getMaterial.invoke(null, id);
            return material instanceof Material ? (Material) material : Material.AIR;
        } catch (Throwable ignored) {
            return Material.AIR;
        }
    }
}
