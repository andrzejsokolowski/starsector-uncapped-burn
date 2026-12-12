package uncappedburn;

import com.fs.starfarer.api.Global;
import org.apache.log4j.Logger;

/**
 * The player's choices. With LunaLib they come from its settings screen (read at start, then again
 * whenever the player changes them); without it the defaults below apply. Nothing here names LunaLib's
 * classes: {@link LunaBridge} does, and it is only loaded when LunaLib is enabled.
 */
final class Settings {

    static final String MOD_ID = "uncapped_burn";

    private static final Logger LOG = Global.getLogger(Settings.class);

    /** The player's fleet goes past burn 20 and pays fuel per distance. */
    static volatile boolean player = true;
    /** Every other fleet goes past burn 20. Off by default (author, 2026-12-12): off, they are never looked at. */
    static volatile boolean others = false;
    /** Every burn level times this. */
    static volatile float burnMult = 1f;
    /** What each burn level above 20 is worth. */
    static volatile float speedPast20 = 1f;
    /** No fleet goes past this burn level; 0 = no limit. */
    static volatile int maxBurn = 0;

    private static boolean lunaChecked;
    private static boolean luna;

    private Settings() {}

    /** Reads the settings. Called at game start, on every load, and by LunaLib when they change. */
    static synchronized void load() {
        if (!lunaChecked) {
            lunaChecked = true;
            luna = Global.getSettings().getModManager().isModEnabled("lunalib");
            if (luna) {
                try {
                    LunaBridge.listen();
                } catch (Throwable t) {
                    luna = false;
                    LOG.error("Uncapped Burn: could not read LunaLib settings, using the defaults", t);
                }
            }
        }
        if (!luna) return;
        try {
            player = bool("ucb_player", true);
            // 1.2.0 renamed ucb_others: LunaLib had saved the old default (on) for anyone who changed
            // any setting, and the new default (off) has to reach them too.
            others = bool("ucb_otherFleets", false);
            burnMult = clamp(number("ucb_burnMult", 1f), 0.1f, 10f);
            speedPast20 = clamp(number("ucb_speedPast20", 1f), 0f, 5f);
            Integer max = LunaBridge.integer("ucb_maxBurn");
            maxBurn = max == null ? 0 : Math.max(0, max);
            LOG.info("Uncapped Burn settings: your fleet " + player + ", other fleets " + others + ", burn x"
                    + burnMult + ", speed past 20 x" + speedPast20 + ", top burn "
                    + (maxBurn == 0 ? "no limit" : String.valueOf(maxBurn)));
        } catch (Throwable t) {
            LOG.error("Uncapped Burn: could not read LunaLib settings, using the defaults", t);
        }
    }

    private static boolean bool(String key, boolean fallback) {
        Boolean v = LunaBridge.bool(key);
        return v == null ? fallback : v;
    }

    private static float number(String key, float fallback) {
        Double v = LunaBridge.number(key);
        return v == null ? fallback : v.floatValue();
    }

    private static float clamp(float v, float min, float max) {
        return Math.max(min, Math.min(max, v));
    }
}
