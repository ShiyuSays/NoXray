package com.says.noxray.compat;

import org.bukkit.ChunkSnapshot;

import java.lang.reflect.Method;

/** 按服务端版本选择 ChunkSnapshot 读取器。 */
public final class SnapshotReaderFactory {

    private SnapshotReaderFactory() {
    }

    public static SnapshotReader create() {
        boolean modern = methodExists("getBlockType");
        boolean legacy = methodExists("getBlockTypeId");
        try {
            if (modern) {
                Class<?> type = Class.forName("com.says.noxray.compat.ModernSnapshotReader",
                        true, SnapshotReaderFactory.class.getClassLoader());
                return (SnapshotReader) type.getDeclaredConstructor().newInstance();
            }
            if (legacy) {
                Class<?> type = Class.forName("com.says.noxray.compat.LegacySnapshotReader",
                        true, SnapshotReaderFactory.class.getClassLoader());
                return (SnapshotReader) type.getDeclaredConstructor().newInstance();
            }
        } catch (Throwable ignored) {
            // 返回 null 后 Engine 会退化为逐方块读取
        }
        return null;
    }

    private static boolean methodExists(String name) {
        try {
            Method method = ChunkSnapshot.class.getMethod(name,
                    int.class, int.class, int.class);
            return method != null;
        } catch (Throwable ignored) {
            return false;
        }
    }
}
