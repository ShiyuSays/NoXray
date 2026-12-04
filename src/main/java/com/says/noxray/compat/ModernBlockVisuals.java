package com.says.noxray.compat;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Player;

import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 1.13+ 的 BlockData 方块发送方式。
 *
 * <p>这个类只会在确认服务端存在 {@code org.bukkit.block.data.BlockData} 后加载。</p>
 */
public final class ModernBlockVisuals implements BlockVisuals {

    private final Method positionBlock;
    private final Method sendMultiBlockChange;

    public ModernBlockVisuals() {
        Method block = null;
        Method sendMulti = null;
        try {
            Class<?> position = Class.forName("io.papermc.paper.math.Position",
                    false, ModernBlockVisuals.class.getClassLoader());
            block = position.getMethod("block", int.class, int.class, int.class);
            sendMulti = Player.class.getMethod("sendMultiBlockChange", Map.class);
        } catch (Throwable ignored) {
            // Spigot 1.13 ~ 1.18 没有批量 API，逐个发送
        }
        this.positionBlock = block;
        this.sendMultiBlockChange = sendMulti;
    }

    @Override
    public Object capture(Block block) {
        return block.getBlockData();
    }

    @Override
    public Object fakeData(Material material) {
        return material.createBlockData();
    }

    @Override
    public void send(Player player, World world, int x, int y, int z, Material material, Object data) {
        BlockData blockData = (BlockData) data;
        player.sendBlockChange(new Location(world, x, y, z), blockData);
    }

    @Override
    public void sendBatch(Player player, World world, List<BlockUpdate> updates) {
        if (updates.isEmpty()) {
            return;
        }
        if (positionBlock == null || sendMultiBlockChange == null || updates.size() == 1) {
            BlockVisuals.super.sendBatch(player, world, updates);
            return;
        }
        Map<Object, Object> changes = new HashMap<>(Math.max(16, updates.size() * 2));
        try {
            for (BlockUpdate update : updates) {
                Object position = positionBlock.invoke(null, update.x, update.y, update.z);
                changes.put(position, update.data);
            }
            sendMultiBlockChange.invoke(player, changes);
        } catch (Throwable ignored) {
            // 批量 API 失效时退回逐个发送，保证功能正确
            BlockVisuals.super.sendBatch(player, world, updates);
        }
    }

    @Override
    public String name() {
        return positionBlock != null ? "modern-block-data+batch" : "modern-block-data";
    }
}
