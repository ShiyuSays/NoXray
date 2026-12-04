package com.says.noxray.compat;

import java.util.logging.Level;
import java.util.logging.Logger;

/** 根据服务端版本选择方块数据适配器。 */
public final class BlockVisualsFactory {

    private BlockVisualsFactory() {
    }

    public static BlockVisuals create(Logger logger) {
        if (Compat.classExists("org.bukkit.block.data.BlockData")) {
            try {
                Class<?> type = Class.forName("com.says.noxray.compat.ModernBlockVisuals",
                        true, BlockVisualsFactory.class.getClassLoader());
                return (BlockVisuals) type.getDeclaredConstructor().newInstance();
            } catch (Throwable t) {
                logger.log(Level.WARNING, "现代 BlockData 适配器加载失败，回退到 1.8 模式", t);
            }
        }
        return new LegacyBlockVisuals();
    }
}
