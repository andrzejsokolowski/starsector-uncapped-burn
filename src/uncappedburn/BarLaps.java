package uncappedburn;

/**
 * What each of the burn bar's 20 segments shows once the fleet is past burn 20. The bar fills again
 * from the left in the next lap's color: 21-40, 41-60, 61-80, 81-100. It stops at 100.
 */
final class BarLaps {

    static final int SEGMENTS = 20;
    /** Lap 5 is 81-100, the last one drawn. */
    static final int LAST_LAP = 5;
    static final int LAST_BURN = SEGMENTS * LAST_LAP;

    /** Leave the game's own segment as it is (lap 1 color, lit). */
    static final int VANILLA = 0;
    /** Lit in the lap's color. */
    static final int LIT = 1;
    /** Not reached yet, but within the fleet's top burn: dim in the lap's color. */
    static final int REACHABLE = 2;

    static final class Segment {
        final int kind;
        /** 1-5; which color. */
        final int lap;
        /** Part of the top burn that comes from a bonus (the game shows these green while unlit). */
        final boolean bonus;

        Segment(int kind, int lap, boolean bonus) {
            this.kind = kind;
            this.lap = lap;
            this.bonus = bonus;
        }
    }

    private BarLaps() {}

    /** The lap a burn level belongs to: 1 for 0-20, 2 for 21-40, ... 5 for 81 and up. */
    static int lap(int burn) {
        if (burn <= SEGMENTS) return 1;
        return Math.min(LAST_LAP, (burn - 1) / SEGMENTS + 1);
    }

    /**
     * @param burn the burn level shown in the box left of the bar
     * @param maxBurn the fleet's top burn level now
     * @param bonus how many of the top burn levels come from bonuses
     * @return one entry per segment, or null at burn 20 or below (the game's own bar is right then)
     */
    static Segment[] layout(int burn, int maxBurn, int bonus) {
        if (burn <= SEGMENTS) return null;
        int shown = Math.min(burn, LAST_BURN);
        int top = Math.min(maxBurn, LAST_BURN);
        int lap = lap(shown);
        int start = SEGMENTS * (lap - 1);
        Segment[] out = new Segment[SEGMENTS];
        for (int s = 0; s < SEGMENTS; s++) {
            int level = start + s + 1;
            if (level <= shown) {
                out[s] = new Segment(LIT, lap, false);
            } else if (level <= top) {
                out[s] = new Segment(REACHABLE, lap, level > top - bonus);
            } else if (lap >= 3) {
                out[s] = new Segment(LIT, lap - 1, false);
            } else {
                out[s] = new Segment(VANILLA, 1, false);
            }
        }
        return out;
    }
}
