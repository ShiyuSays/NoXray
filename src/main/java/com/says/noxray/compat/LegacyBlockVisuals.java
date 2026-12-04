package com.says.noxray.compat;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;

/** 1.8 ~ 1.12 的 Material + data 方块发送方式。 */
public final class LegacyBlockVisuals implements BlockVisuals {

    @Override
    public Object capture(Block block) {
        return Byte.valueOf(block.getData());
    }

    @Override
    public Object fakeData(Material material) {
        return Byte.valueOf((byte) 0);
    }

    @Override
    public void send(Player player, World world, int x, int y, int z, Material material, Object data) {
        byte legacyData = data instanceof Byte ? ((Byte) data).byteValue() : (byte) 0;
        player.sendBlockChange(new Location(world, x, y, z), material, legacyData);
    }

    @Override
    public String name() {
        return "legacy-material-data";
    }
}
