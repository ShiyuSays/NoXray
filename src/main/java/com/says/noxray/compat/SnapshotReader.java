package com.says.noxray.compat;

import org.bukkit.ChunkSnapshot;
import org.bukkit.Material;

/**
 * ChunkSnapshot 读取适配。
 *
 * <p>1.8 ~ 1.12 的 ChunkSnapshot 只有 {@code getBlockTypeId}，1.13+ 改成
 * {@code getBlockType}。两个实现分开加载，工厂按运行时方法选择。</p>
 */
public interface SnapshotReader {

    Material getBlockType(ChunkSnapshot snapshot, int x, int y, int z);
}
