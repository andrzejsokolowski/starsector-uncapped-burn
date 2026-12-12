package uncappedburn;

import com.fs.starfarer.api.combat.StatBonus;

import java.util.ArrayList;
import java.util.List;

/** Headless checks of the burn, fuel and bar math. Run by `gradlew checkBurn`. Never shipped. */
public final class BurnCheck {

    private static int failures;
    private static int passed;

    public static void main(String[] args) {
        uncappedBurn();
        travelSpeed();
        fuel();
        rounds();
        otherFleetsOffByDefault();
        laps();
        finderOnGameClasses();
        finderOnScreenTree();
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
        // Default settings: move at the real burn.
        same(mult(20, 1, 1, 0), 1f, "burn 20 needs no change");
        same(mult(12, 1, 1, 0), 1f, "below 20 needs no change");
        same(mult(26, 1, 1, 0), 1.3f, "burn 26 is 1.3x the burn-20 speed");
        same(mult(40, 1, 1, 0), 2f, "burn 40 is twice the burn-20 speed");
        // The game's top speed: burn capped at 20, times speed per burn, plus base, times the bonus.
        float burn = 33;
        float gameSpeed = Math.min(burn, 20) * 20 + 10;
        same(gameSpeed * BurnMath.travelSpeedMult(burn, burn, 20, 10), burn * 20 + 10, "with a base speed too");

        // Burn level multiplier: every burn level, below 20 too.
        same(BurnMath.movingBurn(20, 1.5f, 1, 0), 30, "x1.5: burn 20 becomes 30");
        same(BurnMath.movingBurn(10, 1.5f, 1, 0), 15, "x1.5: burn 10 becomes 15");
        same(mult(10, 1.5f, 1, 0), 1.5f, "x1.5 speeds up a burn 10 fleet too");
        same(mult(10, 0.5f, 1, 0), 0.5f, "x0.5 slows fleets down");
        same(BurnMath.movingBurn(1, 0.1f, 1, 0), 0.1f, "x0.1 on burn 1 is 0.1 ...");
        same(mult(1, 0.1f, 1, 0), 1f, "... but a moving fleet keeps at least burn 1, as in the game");
        same(BurnMath.movingBurn(0, 2, 1, 0), 0, "burn 0 stays 0");
        same(mult(0, 2, 1, 0), 1f, "burn 0 leaves the game's crawl speed alone");

        // Speed past 20: what each level above 20 is worth.
        same(BurnMath.movingBurn(26, 1, 0.5f, 0), 23, "x0.5 past 20: burn 26 moves like 23");
        same(BurnMath.movingBurn(26, 1, 0, 0), 20, "x0 past 20: never faster than 20");
        same(BurnMath.movingBurn(18, 1, 0.5f, 0), 18, "it does nothing below 20");
        same(BurnMath.movingBurn(26, 1, 2, 0), 32, "x2 past 20: burn 26 moves like 32");

        // Top burn level.
        same(BurnMath.movingBurn(45, 1, 1, 30), 30, "top 30: burn 45 moves at 30");
        same(BurnMath.movingBurn(25, 1, 1, 30), 25, "top 30: burn 25 is not touched");
        same(BurnMath.movingBurn(18, 1, 1, 15), 15, "top 15 also slows fleets below 20");
        same(BurnMath.movingBurn(45, 1, 1, 0), 45, "top 0: no limit");

        // All three, in order: multiplier, then top, then past-20 worth.
        same(BurnMath.movingBurn(20, 2, 0.5f, 30), 25, "x2 (40), top 30, past 20 at half: 25");
    }

    private static float mult(float burn, float burnMult, float speedPast20, int maxBurn) {
        return BurnMath.travelSpeedMult(burn, BurnMath.movingBurn(burn, burnMult, speedPast20, maxBurn), 20, 0);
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

    /** Other fleets are updated a slice per frame; one round over all of them takes REFRESH_SECONDS. */
    private static void rounds() {
        float r = BurnMath.REFRESH_SECONDS;
        check(BurnMath.sliceSize(600, 0f, r) == 0, "paused: no fleet is updated");
        check(BurnMath.sliceSize(0, 1 / 60f, r) == 0, "no fleets: nothing to do");
        check(BurnMath.sliceSize(3, 1 / 60f, r) == 1, "a few fleets: at least one per frame");
        check(BurnMath.sliceSize(600, 1f, r) == 600, "a frame longer than a round updates every fleet");
        for (int fps : new int[]{30, 60, 144}) {
            for (int total : new int[]{1, 37, 600, 2500}) {
                float frame = 1f / fps;
                int done = 0;
                int frames = 0;
                while (done < total && frames < 10_000) {
                    done += BurnMath.sliceSize(total, frame, r);
                    frames++;
                }
                float seconds = frames * frame;
                check(done >= total && seconds <= r + frame + 1e-4f,
                        total + " fleets at " + fps + " fps: every fleet updated within one round (" + seconds + " s)");
                int slice = BurnMath.sliceSize(total, frame, r);
                check(slice <= total * frame / r + 1,
                        total + " fleets at " + fps + " fps: a frame updates only its share of the round (" + slice + ")");
            }
        }
        // At 3x time speed a frame holds 3x the game time, so the round still takes 0.25 s of game time.
        check(BurnMath.sliceSize(600, 1 / 60f, r) == 40, "600 fleets at 60 fps: 40 per frame, 15 frames a round");
        check(BurnMath.sliceSize(600, 3 / 60f, r) == 120, "at 3x time speed: 120 per frame, the same game time a round");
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

    /**
     * The finder's tests on the game's own classes (0.98.5a-RC10 names). If a game update renames them,
     * this fails: find the new names in the decompiled game (classes with getCurrBurnLabel, the bar with
     * setMaxLevel, the segment with isShowBonus) and check the finder still fits.
     */
    private static void finderOnGameClasses() {
        Class<?> display = gameClass("com.fs.starfarer.coreui.ooOO");
        Class<?> bar = gameClass("com.fs.starfarer.coreui.classnew");
        Class<?> segment = gameClass("com.fs.starfarer.coreui.classnew$o");
        Class<?> logistics = gameClass("com.fs.starfarer.coreui.O0O0");
        if (display == null || bar == null || segment == null || logistics == null) return;
        check(BarFinder.isBurnDisplay(display), "the game's fuel and burn display is recognized");
        check(BarFinder.isSegmentBar(bar), "the game's segment bar is recognized");
        check(BarFinder.isSegment(segment), "the game's bar segment is recognized");
        check(!BarFinder.isBurnDisplay(logistics) && !BarFinder.isSegmentBar(logistics) && !BarFinder.isSegment(logistics),
                "the logistics panel around it is not mistaken for any of them");
        check(!BarFinder.isSegmentBar(display) && !BarFinder.isSegment(display), "the display is not the bar or a segment");
        check(!BarFinder.isSegment(bar) && !BarFinder.isBurnDisplay(bar), "the bar is not a segment or the display");
        check(!Reflect.hasNoArg(segment, "setShowBonus") && Reflect.hasNamed(segment, "setShowBonus"),
                "a method with an argument is found by name only (the 0.1.0 bug)");
        check(com.fs.starfarer.api.ui.UIPanelAPI.class.isAssignableFrom(display),
                "the display is a panel, so the painter can be put inside it (1.1.1)");
        check(com.fs.starfarer.api.ui.UIComponentAPI.class.isAssignableFrom(segment),
                "each segment has a position on screen");
    }

    private static Class<?> gameClass(String name) {
        try {
            return Class.forName(name, false, BurnCheck.class.getClassLoader());
        } catch (Throwable t) {
            check(false, "game class " + name + " exists (renamed by a game update?): " + t);
            return null;
        }
    }

    /** A screen built like the game's: core > logistics panel > fuel and burn display > bar > 20 segments. */
    private static void finderOnScreenTree() {
        Panel core = new Panel();
        Panel logistics = new Panel();
        Display display = new Display();
        Bar bar = new Bar();
        core.kids.add(new Panel());
        core.kids.add(logistics);
        logistics.kids.add(new Panel());
        logistics.kids.add(display);
        display.kids.add(new Panel());   // the burn number
        display.kids.add(bar);
        for (int i = 0; i < BarLaps.SEGMENTS; i++) bar.kids.add(new Segment());

        BarFinder.Result r = BarFinder.find(core, 4000);
        check(r.complete(), "the finder walks down to the bar's 20 segments (" + r.describe() + ")");
        check(r.display == display && r.bar == bar && r.segments.get(0) == bar.kids.get(0), "and finds the right ones");

        BarFinder.Result none = BarFinder.find(new Panel(), 4000);
        check(!none.complete() && none.display == null, "an empty screen finds nothing");
    }

    public static class Panel {
        final List<Object> kids = new ArrayList<>();

        public List<Object> getChildrenCopy() {
            return new ArrayList<>(kids);
        }
    }

    public static class Display extends Panel {
        public Object getCurrBurnLabel() { return null; }
        public Object getFuelUse() { return null; }
    }

    public static class Bar extends Panel {
        public void setMaxLevel(float level) {}
        public void addIndicator(float width, Object color) {}
        public void setBonus(float bonus) {}
    }

    /** Private, like the game's segment class. */
    private static class Segment extends Panel {
        public boolean isShowBonus() { return false; }
        public Object getBaseColor() { return null; }
        public void setShowBonus(boolean show) {}
    }

    private static void kinds(BarLaps.Segment[] layout, int from, int to, int kind, int lap, String what) {
        boolean ok = layout != null;
        for (int i = from; ok && i <= to; i++) ok = layout[i].kind == kind && layout[i].lap == lap;
        check(ok, what);
    }

    /** "Other fleets" is off unless the player switches it on (author, 2026-12-12), with or without LunaLib. */
    private static void otherFleetsOffByDefault() {
        check(!Settings.others, "without LunaLib, other fleets are off");
        String row = null;
        boolean oldKey = false;
        try {
            for (String line : java.nio.file.Files.readAllLines(java.nio.file.Paths.get("data/config/LunaSettings.csv"))) {
                if (line.startsWith("ucb_otherFleets,")) row = line;
                if (line.startsWith("ucb_others,")) oldKey = true;
            }
        } catch (java.io.IOException e) {
            check(false, "LunaSettings.csv could not be read: " + e);
            return;
        }
        check(row != null, "LunaSettings.csv has ucb_otherFleets");
        check(row != null && row.split(",")[3].equals("false"), "ucb_otherFleets defaults to false");
        check(!oldKey, "the old key ucb_others is gone (players' saved settings hold it as on)");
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
