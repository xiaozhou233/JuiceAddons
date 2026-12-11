package cn.xiaozhou233.juiceaddons.mixin;

import java.util.Map;
import net.minecraft.client.gui.font.FontManager;
import net.minecraft.client.gui.font.FontSet;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Gives the ClickGUI access to the font sets loaded from custom font JSON files. */
@Mixin(FontManager.class)
public interface FontManagerAccessor {

  @Accessor("fontSets")
  Map<Identifier, FontSet> juiceaddons$getFontSets();
}
