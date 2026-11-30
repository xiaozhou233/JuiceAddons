package cn.xiaozhou233.juiceaddons.module.modules;

import baritone.api.IBaritone;
import baritone.api.pathing.goals.GoalXZ;
import cn.xiaozhou233.juiceaddons.JuiceAddons;
import cn.xiaozhou233.juiceaddons.module.Module;
import cn.xiaozhou233.juiceaddons.module.ModuleCategory;

public class Test extends Module {
    public Test() {
        super("Test", "Test Module", ModuleCategory.HUNTING, false);
    }

    @Override
    protected void onEnable() {
        IBaritone baritone = JuiceAddons.getBaritone();
        if (baritone != null) {
            baritone.getCustomGoalProcess().setGoalAndPath(new GoalXZ(0, 0));
        }
    }
}
