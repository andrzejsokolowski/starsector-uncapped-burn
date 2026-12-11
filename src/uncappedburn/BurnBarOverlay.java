package uncappedburn;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.BaseCustomUIPanelPlugin;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.CampaignUIAPI;
import com.fs.starfarer.api.campaign.listeners.CampaignUIRenderingListener;
import com.fs.starfarer.api.combat.ViewportAPI;
import com.fs.starfarer.api.ui.CustomPanelAPI;
import com.fs.starfarer.api.ui.LabelAPI;
import com.fs.starfarer.api.ui.PositionAPI;
import com.fs.starfarer.api.ui.UIComponentAPI;
import com.fs.starfarer.api.ui.UIPanelAPI;
import com.fs.starfarer.api.util.Misc;
import org.apache.log4j.Logger;
import org.lwjgl.opengl.GL11;

import java.awt.Color;
import java.util.ArrayList;
import java.util.List;

/**
 * Paints the burn bar's laps past burn 20 over the game's own bar (bottom left of the campaign screen).
 *
 * The game's bar has 20 segments in one fixed color. This finds that bar by its method names
 * (getCurrBurnLabel, setMaxLevel, isShowBonus: these survive game updates, class names do not) and
 * puts a painter inside the game's fuel and burn display: an empty 0 x 0 panel whose plugin draws after
 * the display's own parts, every time the display is drawn. Above burn 20 it paints the segments again
 * in the same shape and style as the game does, in the lap's color.
 *
 * Why inside the display (1.1.1): 1.1.0 drew from the CampaignUIRenderingListener layer, which the game
 * draws after its screen only until something in the screen calls bringToTop. That call climbs every
 * parent, so dragging a ship in the fleet screen or a cargo stack moved the whole screen above that
 * layer for the rest of the session, and the game's bar was drawn over the colors. The listener now
 * only finds the bar and keeps the painter in place; the painter draws with the display's own fade.
 */
final class BurnBarOverlay implements CampaignUIRenderingListener {

    private static final Logger LOG = Global.getLogger(BurnBarOverlay.class);

    /** By lap: 1 is the game's own color and is never drawn. */
    private static final Color[] LAP_COLORS = {
            null,
            null,
            new Color(90, 200, 255),   // 21-40 light blue
            new Color(255, 60, 35),    // 41-60 red
            new Color(205, 15, 80),    // 61-80 crimson
            new Color(125, 45, 230),   // 81-100 deep purple
    };
    private static final Color BONUS_GREEN = new Color(50, 255, 50, 127);
    private static final Color DIM_BLACK = new Color(0, 0, 0, 127);
    /** Gap between segments in the game's bar. */
    private static final float PAD = 1f;
    /** Frames to wait before searching the screen again after a search found nothing. */
    private static final int RETRY_FRAMES = 60;
    private static final int MAX_SEARCH_NODES = 4000;

    private volatile boolean stopped;
    private boolean foundLogged;
    private boolean missLogged;
    private boolean attachLogged;
    private boolean drawLogged;
    private Object core;
    private UIComponentAPI widget;
    private List<UIComponentAPI> segments;
    private int retryIn;
    /** The painter panel inside the current display. */
    private CustomPanelAPI painterPanel;

    @Override
    public void renderInUICoordsBelowUI(ViewportAPI viewport) {}

    @Override
    public void renderInUICoordsAboveUIAndTooltips(ViewportAPI viewport) {}

    @Override
    public void renderInUICoordsAboveUIBelowTooltips(ViewportAPI viewport) {
        if (stopped) return;
        try {
            keepPainterInPlace();
        } catch (Throwable t) {
            stop(t);
        }
    }

    private void stop(Throwable t) {
        stopped = true;
        LOG.error("Uncapped Burn: burn bar colors turned off, the game's own bar stays", t);
    }

    /** Finds the bar and makes sure the painter sits inside its display. Cheap once it does. */
    private void keepPainterInPlace() {
        CampaignUIAPI ui = Global.getSector().getCampaignUI();
        if (ui == null || !findBar(ui)) return;
        if (painterPanel != null && painterPanel.getParent() == widget) return;
        if (!(widget instanceof UIPanelAPI)) return;
        CustomPanelAPI panel = Global.getSettings().createCustom(0f, 0f, new Painter(widget, segments));
        ((UIPanelAPI) widget).addComponent(panel).inBL(0f, 0f);
        painterPanel = panel;
        if (!attachLogged) {
            attachLogged = true;
            LOG.info("Uncapped Burn: painter placed inside the fuel and burn display");
        }
    }

    /** Draws after the display's own parts, with the display's fade. One per display. */
    private final class Painter extends BaseCustomUIPanelPlugin {
        private final UIComponentAPI display;
        private final List<UIComponentAPI> bar;

        Painter(UIComponentAPI display, List<UIComponentAPI> bar) {
            this.display = display;
            this.bar = bar;
        }

        @Override
        public void render(float alphaMult) {
            if (stopped) return;
            try {
                paint(display, bar, alphaMult);
            } catch (Throwable t) {
                stop(t);
            }
        }
    }

    private void paint(UIComponentAPI display, List<UIComponentAPI> bar, float alpha) {
        CampaignFleetAPI fleet = Global.getSector().getPlayerFleet();
        if (fleet == null || alpha <= 0.01f) return;
        int burn = shownBurn(display, fleet);
        if (burn <= BarLaps.SEGMENTS) return;

        float perBurn = Global.getSettings().getSpeedPerBurnLevel();
        float base = Global.getSettings().getBaseTravelSpeed();
        int top = Math.round((fleet.getTravelSpeed() - base) / perBurn);
        int bonus = 0;
        if (fleet.getNumMembersFast() > 0) {
            float slowest = fleet.getFleetData().getMinBurnLevel();
            bonus = Math.max(0, Math.round(fleet.getStats().getFleetwideMaxBurnMod().computeEffective(slowest) - slowest));
        }
        BarLaps.Segment[] layout = BarLaps.layout(burn, top, bonus);
        if (layout == null) return;
        if (!drawLogged) {
            drawLogged = true;
            PositionAPI first = bar.get(0).getPosition();
            LOG.info("Uncapped Burn: drawing the burn bar past 20 (burn " + burn + ", top " + top + ", fade "
                    + alpha + ", first segment at " + first.getX() + "," + first.getY() + ")");
        }

        GL11.glDisable(GL11.GL_TEXTURE_2D);
        GL11.glEnable(GL11.GL_BLEND);
        for (int i = 0; i < BarLaps.SEGMENTS; i++) {
            BarLaps.Segment s = layout[i];
            if (s.kind == BarLaps.VANILLA) continue;
            PositionAPI p = bar.get(i).getPosition();
            Shape shape = new Shape(p.getX(), p.getY(), p.getWidth(), p.getHeight(), i == 0, i == BarLaps.SEGMENTS - 1);
            Color color = LAP_COLORS[s.lap];
            if (s.kind == BarLaps.LIT) {
                drawLit(shape, color, alpha);
            } else {
                drawReachable(shape, color, s.bonus, alpha);
            }
        }
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
    }

    /** The number in the box left of the bar (the game evens it out over a few frames). */
    private static int shownBurn(UIComponentAPI display, CampaignFleetAPI fleet) {
        Object label = Reflect.call(display, "getCurrBurnLabel");
        if (label instanceof LabelAPI) {
            String text = ((LabelAPI) label).getText();
            if (text != null) {
                try {
                    return Integer.parseInt(text.trim());
                } catch (NumberFormatException ignored) {
                    // fall through
                }
            }
        }
        return Math.round(Misc.getFractionalBurnLevelForSpeed(fleet.getVelocity().length()));
    }

    // --- finding the game's bar -------------------------------------------------------------------

    private boolean findBar(CampaignUIAPI ui) {
        Object c = Reflect.call(ui, "getCore");
        if (c == null) return false;
        if (c == core && segments != null && isInside(widget, c)) return true;
        if (c == core && retryIn-- > 0) return false;
        core = c;
        widget = null;
        segments = null;
        retryIn = RETRY_FRAMES;

        BarFinder.Result found = BarFinder.find(c, MAX_SEARCH_NODES);
        List<UIComponentAPI> segs = new ArrayList<>();
        for (Object s : found.segments) {
            if (s instanceof UIComponentAPI) segs.add((UIComponentAPI) s);
        }
        if (!found.complete() || !(found.display instanceof UIComponentAPI) || segs.size() != BarLaps.SEGMENTS) {
            if (!missLogged) {
                missLogged = true;
                LOG.warn("Uncapped Burn: burn bar not found yet, " + found.describe());
            }
            return false;
        }
        if (!foundLogged) {
            foundLogged = true;
            LOG.info("Uncapped Burn: burn bar found, " + found.describe());
        }
        widget = (UIComponentAPI) found.display;
        segments = segs;
        return true;
    }

    private static boolean isInside(UIComponentAPI component, Object root) {
        UIComponentAPI c = component;
        for (int depth = 0; c != null && depth < 40; depth++) {
            if (c == root) return true;
            c = c.getParent();
        }
        return false;
    }

    // --- drawing, in the game's own segment style ---------------------------------------------------

    /** A lit segment: dark base, full color, then the glow the game gives lit segments. */
    private static void drawLit(Shape s, Color color, float alpha) {
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        s.fill(Color.BLACK, Color.BLACK, true, alpha);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE);
        s.fill(color, color, false, alpha);
        s.fill(transparent(color), color, true, alpha);
    }

    /** A segment within reach but not reached: dimmed color, green if a bonus brings it in reach. */
    private static void drawReachable(Shape s, Color color, boolean bonus, float alpha) {
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        s.fill(Color.BLACK, Color.BLACK, true, alpha);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE);
        s.fill(color, color, false, alpha * 0.7f);
        if (bonus) s.fill(BONUS_GREEN, BONUS_GREEN, false, alpha);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        s.fill(transparent(Color.BLACK), DIM_BLACK, true, alpha);
    }

    private static Color transparent(Color c) {
        return new Color(c.getRed(), c.getGreen(), c.getBlue(), 0);
    }

    /** One slanted segment, the same outline the game draws: two quads, slanting right as they rise. */
    private static final class Shape {
        final float x, y, w, h;
        final boolean first, last;

        Shape(float x, float y, float w, float h, boolean first, boolean last) {
            this.x = x;
            this.y = y;
            this.w = w;
            this.h = h;
            this.first = first;
            this.last = last;
        }

        /** Edge color at the bottom and top, mid color along the middle. Wide also covers the gap on the left. */
        void fill(Color edge, Color mid, boolean wide, float alpha) {
            float left = wide ? x - PAD : x;
            float width = wide ? w + PAD : w;
            float half = h / 2f;
            float right = last ? left + width + h : left + width;
            float rightMid = last ? left + width + h : left + width + half;
            float leftMid = first ? left : left + half;
            float leftTop = first ? left : left + h;

            GL11.glBegin(GL11.GL_QUADS);
            color(edge, alpha);
            GL11.glVertex2f(left, y);
            GL11.glVertex2f(right, y);
            color(mid, alpha);
            GL11.glVertex2f(rightMid, y + half);
            GL11.glVertex2f(leftMid, y + half);

            GL11.glVertex2f(rightMid, y + half);
            GL11.glVertex2f(leftMid, y + half);
            color(edge, alpha);
            GL11.glVertex2f(leftTop, y + h);
            GL11.glVertex2f(left + width + h, y + h);
            GL11.glEnd();
        }

        private static void color(Color c, float alpha) {
            GL11.glColor4ub((byte) c.getRed(), (byte) c.getGreen(), (byte) c.getBlue(),
                    (byte) Math.round(c.getAlpha() * Math.max(0f, Math.min(1f, alpha))));
        }
    }
}
