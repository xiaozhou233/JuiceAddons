package cn.xiaozhou233.juiceaddons.module.modules.debug;

import cn.xiaozhou233.juiceaddons.module.Module;
import cn.xiaozhou233.juiceaddons.module.ModuleCategory;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;

@Environment(EnvType.CLIENT)
public class Test extends Module {
  public Test() {
    super("Test", "Test Module", ModuleCategory.DEBUG, false);
  }
}
