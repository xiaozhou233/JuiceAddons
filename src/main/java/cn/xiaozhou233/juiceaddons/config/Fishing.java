package cn.xiaozhou233.juiceaddons.config;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;

/**
 * Configuration for the Auto Fish module.
 * <p>
 * All values live inside {@code juiceaddons.json} under the {@code fishing}
 * object. The ClickGUI builds sliders/toggles from the settings declared in
 * {@code AutoFish}.
 */
@Environment(EnvType.CLIENT)
public class Fishing {
    public boolean autoFish = false;

    // ---- throw ------------------------------------------------------------

    public boolean autoThrow = true;

    public int autoThrowDelay = 100;

    public int autoThrowFirstDelay = 500;

    public boolean doNotWaitHookDead = false;

    // ---- catch ------------------------------------------------------------

    public boolean autoCatch = true;

    public int autoCatchDelay = 0;

    public boolean useBiteCheck = true;

    public boolean useNoteSoundCheck = true;

    public boolean useSwimSoundCheck = false;

    public double expandSwimSoundCheckRange = 0.01D;

    public boolean useFishTimerCheck = true;

    // ---- hud / debug ------------------------------------------------------

    public boolean showFishTimerHud = true;

    public boolean verbose = false;
}
