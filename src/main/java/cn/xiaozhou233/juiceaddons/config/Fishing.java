package cn.xiaozhou233.juiceaddons.config;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;

@Environment(EnvType.CLIENT)
public class Fishing {
    public boolean autoThrow = true;

    public int autoThrowDelay = 100;

    public int autoThrowFirstDelay = 500;

    public boolean doNotWaitHookDead = false;

    public boolean autoCatch = true;

    public int autoCatchDelay = 0;

    public boolean useBiteCheck = true;

    public boolean useNoteSoundCheck = true;

    public boolean useSwimSoundCheck = false;

    public double expandSwimSoundCheckRange = 0.01D;

    public boolean useFishTimerCheck = true;

    public boolean showFishTimerHud = true;

    public boolean verbose = false;
}
