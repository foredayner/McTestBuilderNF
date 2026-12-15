package io.github.foredayner.aibnf.client;

import io.github.foredayner.aibnf.config.AiBuilderConfig;
import java.util.Random;
import net.minecraft.client.Minecraft;

/**
 * A short shake of this player's view for big hits. The view is nudged a little each tick and put
 * back, so where the player looks does not drift. Players can turn it off.
 */
public final class ScreenShake {

    private static final Random RANDOM = new Random();
    private static float strength;
    private static int ticks;
    private static int length;
    private static float yawOffset;
    private static float pitchOffset;

    private ScreenShake() {
    }

    public static void start(double amount) {
        if (!AiBuilderConfig.get().screenShake) {
            return;
        }
        float s = (float) Math.max(0, Math.min(1, amount));
        if (s * 1.0F >= strength * ticks / Math.max(1, length)) {
            strength = s;
            length = 6 + Math.round(s * 8);
            ticks = length;
        }
    }

    public static void tick(Minecraft client) {
        var p = client.player;
        if (p == null) {
            ticks = 0;
            yawOffset = pitchOffset = 0;
            return;
        }
        // Take back last tick's nudge, then (while it lasts) give a new, smaller one.
        p.setYRot(p.getYRot() - yawOffset);
        p.setXRot(p.getXRot() - pitchOffset);
        yawOffset = pitchOffset = 0;
        if (ticks > 0) {
            float amp = strength * 1.6F * ticks / length;
            yawOffset = (RANDOM.nextFloat() * 2 - 1) * amp;
            pitchOffset = (RANDOM.nextFloat() * 2 - 1) * amp * 0.7F;
            p.setYRot(p.getYRot() + yawOffset);
            p.setXRot(p.getXRot() + pitchOffset);
            ticks--;
        }
    }
}
