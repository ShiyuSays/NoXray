package com.says.noxray.compat;

import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;

import java.util.List;

/**
 * 客户端方块数据的版本适配。
 *
 * <p>1.8 ~ 1.12 使用 {@code sendBlockChange(Location, Material, byte)}；
 * 1.13+ 使用 {@code sendBlockChange(Location, BlockData)}。两个实现分开加载，
 * 避免 1.8 服务端因找不到 BlockData 类而报 NoClassDefFoundError。</p>
 */
public interface BlockVisuals {

    /** 抓取真实方块的客户端数据（必须在拥有该区块的线程调用）。 */
    Object capture(Block block);

    /** 创建替换方块的客户端数据。 */
    Object fakeData(Material material);

    /** 发送单个方块变化（必须在玩家实体线程调用）。 */
    void send(Player player, World world, int x, int y, int z, Material material, Object data);

    /**
     * 批量发送。Paper/Folia 会使用 sendMultiBlockChange，把整个区块的假方块
     * 合并成一个数据包；旧服务端退化为逐个发送。
     */
    default void sendBatch(Player player, World world, List<BlockUpdate> updates) {
        for (BlockUpdate update : updates) {
            send(player, world, update.x, update.y, update.z, update.material, update.data);
        }
    }

    String name();
}
