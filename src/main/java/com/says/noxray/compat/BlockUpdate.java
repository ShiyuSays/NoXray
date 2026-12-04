package com.says.noxray.compat;

import org.bukkit.Material;

/** 一条待发送的客户端方块变化。 */
public final class BlockUpdate {

    public final int x;
    public final int y;
    public final int z;
    public final Material material;
    public final Object data;
    public final boolean fake;

    public BlockUpdate(int x, int y, int z, Material material, Object data, boolean fake) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.material = material;
        this.data = data;
        this.fake = fake;
    }
}
