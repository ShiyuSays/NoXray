package com.says.noxray.compat;

import org.bukkit.Material;

/**
 * 一条待发送的客户端方块变化。
 *
 * <p>真实矿物更新可以附带一个“隐藏版本”，用于玩家超出 32x32 可视范围时
 * 把本来露出的矿物重新替换成石头/深板岩/地狱岩。</p>
 */
public final class BlockUpdate {

    public final int x;
    public final int y;
    public final int z;
    public final Material material;
    public final Object data;
    public final boolean fake;
    public final Material concealedMaterial;
    public final Object concealedData;

    public BlockUpdate(int x, int y, int z, Material material, Object data, boolean fake) {
        this(x, y, z, material, data, fake, null, null);
    }

    public BlockUpdate(int x, int y, int z, Material material, Object data, boolean fake,
                       Material concealedMaterial, Object concealedData) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.material = material;
        this.data = data;
        this.fake = fake;
        this.concealedMaterial = concealedMaterial;
        this.concealedData = concealedData;
    }
}
