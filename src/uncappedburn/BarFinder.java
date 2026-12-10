package uncappedburn;

import java.util.ArrayList;
import java.util.List;

/**
 * Finds the game's burn bar in a screen panel, by method names only (class names change with game
 * updates). No game state: the checks run it against the real game classes.
 *
 * In 0.98.5a-RC10: the fuel and burn display (coreui "ooOO") has getCurrBurnLabel() and getFuelUse();
 * its segment bar (coreui "classnew") has setMaxLevel(float), addIndicator(float, Color) and
 * setBonus(float); each of the 20 segments (a private class inside the bar) has isShowBonus() and
 * getBaseColor().
 */
final class BarFinder {

    /** What a search found; the counts say where it stopped when the bar was not found. */
    static final class Result {
        Object display;
        Object bar;
        final List<Object> segments = new ArrayList<>();
        int nodesSearched;

        boolean complete() {
            return display != null && bar != null && segments.size() == BarLaps.SEGMENTS;
        }

        String describe() {
            return "searched " + nodesSearched + " screen parts; fuel and burn display "
                    + (display == null ? "not found" : "found (" + display.getClass().getName() + ")")
                    + "; segment bar " + (bar == null ? "not found" : "found (" + bar.getClass().getName() + ")")
                    + "; segments " + segments.size() + " of " + BarLaps.SEGMENTS;
        }
    }

    private BarFinder() {}

    static boolean isBurnDisplay(Class<?> type) {
        return Reflect.hasNoArg(type, "getCurrBurnLabel") && Reflect.hasNoArg(type, "getFuelUse");
    }

    static boolean isSegmentBar(Class<?> type) {
        return Reflect.hasNamed(type, "setMaxLevel") && Reflect.hasNamed(type, "addIndicator")
                && Reflect.hasNamed(type, "setBonus");
    }

    static boolean isSegment(Class<?> type) {
        return Reflect.hasNoArg(type, "isShowBonus") && Reflect.hasNoArg(type, "getBaseColor");
    }

    /** Breadth-first through getChildrenCopy() from the root, at most maxNodes screen parts. */
    static Result find(Object root, int maxNodes) {
        Result r = new Result();
        List<Object> queue = new ArrayList<>();
        queue.add(root);
        for (int i = 0; i < queue.size() && i < maxNodes; i++) {
            Object node = queue.get(i);
            r.nodesSearched++;
            if (node != null && isBurnDisplay(node.getClass())) {
                r.display = node;
                break;
            }
            queue.addAll(Reflect.children(node));
        }
        if (r.display == null) return r;
        for (Object child : Reflect.children(r.display)) {
            if (child != null && isSegmentBar(child.getClass())) {
                r.bar = child;
                break;
            }
        }
        if (r.bar == null) return r;
        for (Object child : Reflect.children(r.bar)) {
            if (child != null && isSegment(child.getClass())) r.segments.add(child);
        }
        return r;
    }
}
