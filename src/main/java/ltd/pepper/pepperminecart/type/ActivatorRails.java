package ltd.pepper.pepperminecart.type;

import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.type.RedstoneRail;
import org.bukkit.entity.Minecart;

/** 判断矿车当前是否压在充能的激活铁轨上。 */
final class ActivatorRails {

    private ActivatorRails() {
    }

    static boolean isPowered(Minecart minecart) {
        Block block = minecart.getLocation().getBlock();
        return isPoweredRail(block) || isPoweredRail(block.getRelative(BlockFace.DOWN));
    }

    private static boolean isPoweredRail(Block block) {
        return block.getType() == Material.ACTIVATOR_RAIL
                && block.getBlockData() instanceof RedstoneRail rail
                && rail.isPowered();
    }
}
