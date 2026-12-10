package uncappedburn;

import com.fs.starfarer.api.combat.StatBonus;

/** Headless checks of the burn, fuel and bar math. Run by `gradlew checkBurn`. Never shipped. */
public final class BurnCheck {

    private static int failures;
    private static int passed;

    public static void main(String[] args) {
        uncappedBurn();
        travelSpeed();
        fuel();
        laps();
        if (failures > 0) {
            System.out.println(failures + " check(s) FAILED, " + passed + " passed");
            System.exit(1);
        }
        System.out.println("BurnCheck: all " + passed + " checks passed");
    }

    private static void uncappedBurn() {
        StatBonus none = new StatBonus();
        same(BurnMath.uncappedBurn(9, none), 9, "no bonus keeps the slowest ship's burn");

        StatBonus doubled = new StatBonus();
        doubled.modifyMult("sb", 2f);
        same(BurnMath.uncappedBurn(13, doubled), 26, "burn 13 doubled is 26, not 20");

        StatBonus flat = new StatBonus();
        flat.modifyFlat("tugs", 15f);
        same(BurnMath.uncappedBurn(10, flat), 25, "burn 10 + 15 is 25");

        StatBonus slight = new StatBonus();
        slight.modifyMult("nebula", 0.95f);
        same(BurnMath.uncappedBurn(9, slight), 8, "a small penalty still costs a level (the game's rule)");

        StatBonus stop = new StatBonus();
        stop.modifyMult("stop", 0f);
        same(BurnMath.uncappedBurn(9, stop), 0, "a zero multiplier is burn 0");

        // The game rounds before its "at least 1" step, so 0.45 is burn 0 and 0.54 is burn 1.
        StatBonus tiny = new StatBonus();
        tiny.modifyMult("crawl", 0.05f);
        same(BurnMath.uncappedBurn(9, tiny), 0, "9 x 0.05 rounds to burn 0, as in the game");
        StatBonus small = new StatBonus();
        small.modifyMult("crawl", 0.06f);
        same(BurnMath.uncappedBurn(9, small), 1, "9 x 0.06 rounds to burn 1");
    }

    private static void travelSpeed() {
        same(BurnMath.travelSpeedMult(20, 20, 0), 1f, "burn 20 needs no change");
        same(BurnMath.travelSpeedMult(12, 20, 0), 1f, "below 20 needs no change");
        same(BurnMath.travelSpeedMult(26, 20, 0), 1.3f, "burn 26 is 1.3x the burn-20 speed");
        same(BurnMath.travelSpeedMult(40, 20, 0), 2f, "burn 40 is twice the burn-20 speed");
        // The game's top speed: burn capped at 20, times speed per burn, plus base, times the bonus.
        float burn = 33;
        float gameSpeed = Math.min(burn, 20) * 20 + 10;
        same(gameSpeed * BurnMath.travelSpeedMult(burn, 20, 10), burn * 20 + 10, "with a base speed too");
    }

    private static void fuel() {
        float perLy = 3f;          // fuel per light-year
        float unitsPerLy = 2000f;
        float speedAtCap = 400f;   // burn 20
        float seconds = 0.05f;
        for (float speed : new float[]{150f, 400f, 520f, 800f, 1200f}) {
            float mult = BurnMath.fuelMult(speed, speedAtCap);
            // The game's charge for one frame (LogisticsModule.advance).
            float discount = speed > speedAtCap ? speedAtCap / speed : 1f;
            float charged = perLy * mult * speed * seconds / unitsPerLy * discount;
            float byDistance = perLy * speed * seconds / unitsPerLy;
            same(charged, byDistance, "fuel follows distance at speed " + speed);
        }
    }

    private static void laps() {
        check(BarLaps.layout(20, 32, 0) == null, "burn 20 leaves the game's bar alone");
        check(BarLaps.layout(5, 32, 0) == null, "burn 5 leaves the game's bar alone");

        BarLaps.Segment[] l = BarLaps.layout(28, 32, 2);
        kinds(l, 0, 7, BarLaps.LIT, 2, "burn 28: segments 1-8 light blue");
        kinds(l, 8, 11, BarLaps.REACHABLE, 2, "burn 28 of 32: segments 9-12 within reach");
        check(!l[8].bonus && !l[9].bonus && l[10].bonus && l[11].bonus, "burn levels 31-32 come from the bonus");
        kinds(l, 12, 19, BarLaps.VANILLA, 1, "segments 13-20 keep the game's full bar");

        l = BarLaps.layout(40, 40, 0);
        kinds(l, 0, 19, BarLaps.LIT, 2, "burn 40: all light blue");

        l = BarLaps.layout(41, 45, 0);
        kinds(l, 0, 0, BarLaps.LIT, 3, "burn 41: one red segment");
        kinds(l, 1, 4, BarLaps.REACHABLE, 3, "burn 41 of 45: four within reach");
        kinds(l, 5, 19, BarLaps.LIT, 2, "the rest stays light blue (lap 2 is full)");

        l = BarLaps.layout(66, 66, 0);
        kinds(l, 0, 5, BarLaps.LIT, 4, "burn 66: six crimson");
        kinds(l, 6, 19, BarLaps.LIT, 3, "the rest red");

        l = BarLaps.layout(85, 85, 0);
        kinds(l, 0, 4, BarLaps.LIT, 5, "burn 85: five deep purple");
        kinds(l, 5, 19, BarLaps.LIT, 4, "the rest crimson");

        l = BarLaps.layout(150, 150, 0);
        kinds(l, 0, 19, BarLaps.LIT, 5, "above 100 the bar stays full deep purple");

        l = BarLaps.layout(28, 20, 0);
        kinds(l, 0, 7, BarLaps.LIT, 2, "a storm push past the top burn still shows");
        kinds(l, 8, 19, BarLaps.VANILLA, 1, "and nothing within reach past it");

        same(BarLaps.lap(20), 1, "20 is lap 1");
        same(BarLaps.lap(21), 2, "21 is lap 2");
        same(BarLaps.lap(60), 3, "60 is lap 3");
        same(BarLaps.lap(61), 4, "61 is lap 4");
        same(BarLaps.lap(999), 5, "999 is lap 5");
    }

    private static void kinds(BarLaps.Segment[] layout, int from, int to, int kind, int lap, String what) {
        boolean ok = layout != null;
        for (int i = from; ok && i <= to; i++) ok = layout[i].kind == kind && layout[i].lap == lap;
        check(ok, what);
    }

    private static void same(float actual, float expected, String what) {
        check(Math.abs(actual - expected) < 1e-3f * Math.max(1f, Math.abs(expected)), what + " (got " + actual + ", want " + expected + ")");
    }

    private static void check(boolean ok, String what) {
        if (ok) {
            passed++;
        } else {
            failures++;
            System.out.println("FAILED: " + what);
        }
    }
}
