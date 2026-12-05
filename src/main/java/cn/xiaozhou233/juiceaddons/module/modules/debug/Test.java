package cn.xiaozhou233.juiceaddons.module.modules.debug;

import cn.xiaozhou233.juiceaddons.JuiceAddons;
import cn.xiaozhou233.juiceaddons.module.Module;
import cn.xiaozhou233.juiceaddons.module.ModuleCategory;
import cn.xiaozhou233.juiceaddons.util.RotationManager;
import cn.xiaozhou233.juiceaddons.util.RotationUtils;
import net.minecraft.core.BlockPos;

public class Test extends Module {
    private static final RotationManager rotationManager = JuiceAddons.getRotationManager();
    public Test() {
        super("Test", "Test Module", ModuleCategory.DEBUG, false);
    }

    @Override
    protected void onEnable() {
        float[] rotationToBlock = RotationUtils.getRotationToBlock(new BlockPos(0, -60, 0));
        float yaw = rotationToBlock[0];
        float pitch = rotationToBlock[1];

        rotationManager.rotateTo(yaw, pitch);
        setEnabled(false);
    }

    @Override
    protected void onDisable() {

    }
}
