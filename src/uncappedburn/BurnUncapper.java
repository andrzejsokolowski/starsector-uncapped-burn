package uncappedburn;

import com.fs.starfarer.api.EveryFrameScript;
import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.SettingsAPI;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.LocationAPI;
import com.fs.starfarer.api.campaign.SectorAPI;
import com.fs.starfarer.api.characters.PersonAPI;
import com.fs.starfarer.api.combat.MutableStat;
import com.fs.starfarer.api.combat.StatBonus;
import com.fs.starfarer.api.impl.campaign.ids.Stats;
import com.fs.starfarer.api.util.Misc;
import org.apache.log4j.Logger;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Lets the player's fleet (and other fleets, if switched on) reach the speed of its real burn level,
 * and makes the player pay fuel for the distance traveled at any speed.
 *
 * Speed: the game cuts a fleet's burn level at 20, then multiplies its top speed by the commander's
 * travel speed bonus, which nothing in the game uses. This sets that bonus to (real burn / 20) for
 * fleets above 20, so movement, acceleration, the burn number and travel time estimates follow.
 *
 * Fuel: the game charges fuel per distance, but above burn-20 speed it pays only the burn-20 share.
 * The charge is multiplied by the fleet stat "fuel_use_not_shown_on_map_mult" (also used for the
 * fuel-per-day line on the burn bar), so raising it by speed / burn-20 speed while above 20 makes both
 * the charge and the line follow distance. Other modifiers on it (slipstreams: half fuel) stay.
 *
 * Both changes are taken off before every save, so saves never hold them and the mod can be removed.
 *
 * Other fleets: only when the "Other fleets" setting is on (off by default since 1.2.0). While it is
 * off, nothing here looks at any fleet but the player's.
 *
 * Cost: the player's fleet is updated every frame. Every other fleet is updated once per
 * BurnMath.REFRESH_SECONDS of game time, a slice of them each frame: working out a fleet's burn walks all
 * its ships, and finding every fleet walks every star system. Between updates a fleet keeps its last
 * multiplier. After a save took everything off, the next frame updates every fleet at once.
 */
final class BurnUncapper implements EveryFrameScript {

    static final String ID = "uncapped_burn";
    private static final String FUEL_DESC = "Speed above burn 20";
    private static final Logger LOG = Global.getLogger(BurnUncapper.class);

    private static BurnUncapper current;

    /** Commanders whose travel speed bonus carries this mod's multiplier, and the fleet they lead. */
    private final Map<PersonAPI, CampaignFleetAPI> boosted = new IdentityHashMap<>();
    /** The fleet whose fuel stat carries this mod's multiplier. */
    private CampaignFleetAPI fuelFleet;
    /** This round's fleets (all locations); a slice is updated each frame, from nextInRound on. */
    private final List<CampaignFleetAPI> round = new ArrayList<>();
    private int nextInRound;
    /** Update every fleet on the next running frame: the first one, and the one after a save. */
    private boolean updateAll = true;
    /** Other fleets were updated since "Other fleets" was last off, so some may carry the bonus. */
    private boolean othersTouched;
    private boolean stopped;
    private boolean noBonusLogged;
    private int fleetErrors;

    BurnUncapper() {
        current = this;
    }

    /** Takes every change off (before a save). The next frame puts them back. */
    static void takeOffEverything() {
        if (current != null) current.clear();
    }

    @Override
    public boolean isDone() {
        return stopped;
    }

    @Override
    public boolean runWhilePaused() {
        // While paused only the player fleet is updated, so the burn bar is right after loading.
        return true;
    }

    @Override
    public void advance(float amount) {
        if (stopped) return;
        try {
            SectorAPI sector = Global.getSector();
            SettingsAPI settings = Global.getSettings();
            float perBurn = settings.getSpeedPerBurnLevel();
            float base = settings.getBaseTravelSpeed();
            CampaignFleetAPI player = sector.getPlayerFleet();
            if (!Settings.others) leaveOthersAlone(player);
            else if (amount > 0f) updateOthers(sector, player, amount, perBurn, base);
            if (player != null) update(player, Settings.player, perBurn, base);
            updateFuel(Settings.player ? player : null);
        } catch (Throwable t) {
            stopped = true;
            LOG.error("Uncapped Burn stopped: fleets keep the game's burn 20 limit", t);
            clear();
        }
    }

    /** Updates this frame's slice of the other fleets, starting a new round when the last one is done. */
    private void updateOthers(SectorAPI sector, CampaignFleetAPI player, float amount, float perBurn, float base) {
        othersTouched = true;
        boolean all = updateAll;
        if (all || nextInRound >= round.size()) {
            updateAll = false;
            dropStale();
            round.clear();
            nextInRound = 0;
            for (LocationAPI location : sector.getAllLocations()) round.addAll(location.getFleets());
        }
        int count = all ? round.size() : BurnMath.sliceSize(round.size(), amount, BurnMath.REFRESH_SECONDS);
        int end = Math.min(round.size(), nextInRound + count);
        while (nextInRound < end) {
            CampaignFleetAPI fleet = round.get(nextInRound);
            round.set(nextInRound++, null); // a fleet that despawns is not held until the round ends
            if (fleet != player) updateSafely(fleet, true, perBurn, base);
        }
    }

    /**
     * "Other fleets" is off: no work for any fleet but the player's. Right after it was switched off,
     * takes the speed bonus off every other fleet once; after that this returns at once. The next
     * time it is switched on, every fleet is updated in that frame.
     */
    private void leaveOthersAlone(CampaignFleetAPI player) {
        if (!othersTouched) return;
        othersTouched = false;
        round.clear();
        nextInRound = 0;
        updateAll = true;
        PersonAPI mine = player == null ? null : player.getCommander();
        Iterator<PersonAPI> it = boosted.keySet().iterator();
        while (it.hasNext()) {
            PersonAPI person = it.next();
            if (person == mine) continue;
            it.remove();
            try {
                takeOff(person);
            } catch (RuntimeException e) {
                LOG.warn("Uncapped Burn could not reset a commander's speed", e);
            }
        }
    }

    private void updateSafely(CampaignFleetAPI fleet, boolean on, float perBurn, float base) {
        try {
            update(fleet, on, perBurn, base);
        } catch (RuntimeException e) {
            // One odd fleet (from another mod, say) must not stop the mod for everyone.
            if (fleetErrors++ < 5) LOG.warn("Uncapped Burn skipped fleet " + fleet.getName(), e);
        }
    }

    /** @param on whether the settings let this fleet go past 20 (off: the game's own speed) */
    private void update(CampaignFleetAPI fleet, boolean on, float perBurn, float base) {
        PersonAPI commander = fleet.getCommander();
        if (commander == null) return;
        float mult = 1f;
        if (on && fleet.isAlive() && fleet.getNumMembersFast() > 0) {
            float slowest = fleet.getFleetData().getMinBurnLevel();
            float burn = BurnMath.uncappedBurn(slowest, fleet.getStats().getFleetwideMaxBurnMod());
            float moving = BurnMath.movingBurn(burn, Settings.burnMult, Settings.speedPast20, Settings.maxBurn);
            mult = BurnMath.travelSpeedMult(burn, moving, perBurn, base);
        }
        if (Math.abs(mult - 1f) > 1e-4f) {
            StatBonus bonus = Reflect.travelSpeedBonus(commander.getStats());
            if (bonus == null) {
                if (!noBonusLogged) {
                    noBonusLogged = true;
                    LOG.warn("Uncapped Burn: this game version has no commander travel speed bonus; burn stays at 20");
                }
                return;
            }
            bonus.modifyMult(ID, mult);
            boosted.put(commander, fleet);
        } else if (boosted.remove(commander) != null) {
            takeOff(commander);
        }
    }

    /** Takes the multiplier off commanders who no longer lead a living fleet. */
    private void dropStale() {
        if (boosted.isEmpty()) return;
        List<PersonAPI> stale = null;
        for (Map.Entry<PersonAPI, CampaignFleetAPI> e : boosted.entrySet()) {
            CampaignFleetAPI fleet = e.getValue();
            if (!fleet.isAlive() || fleet.getContainingLocation() == null || fleet.getCommander() != e.getKey()) {
                if (stale == null) stale = new ArrayList<>();
                stale.add(e.getKey());
            }
        }
        if (stale == null) return;
        for (PersonAPI person : stale) {
            boosted.remove(person);
            takeOff(person);
        }
    }

    private void updateFuel(CampaignFleetAPI player) {
        if (fuelFleet != null && fuelFleet != player) {
            fuelStat(fuelFleet).unmodifyMult(ID);
            fuelFleet = null;
        }
        if (player == null) return;
        float speedAtCap = Misc.getSpeedForBurnLevel(BurnMath.VANILLA_CAP);
        float mult = BurnMath.fuelMult(player.getVelocity().length(), speedAtCap);
        MutableStat stat = fuelStat(player);
        if (mult > 1f) {
            stat.modifyMult(ID, mult, FUEL_DESC);
            fuelFleet = player;
        } else if (fuelFleet == player) {
            stat.unmodifyMult(ID);
            fuelFleet = null;
        }
    }

    private static MutableStat fuelStat(CampaignFleetAPI fleet) {
        return fleet.getStats().getDynamic().getStat(Stats.FUEL_USE_NOT_SHOWN_ON_MAP_MULT);
    }

    private static void takeOff(PersonAPI person) {
        StatBonus bonus = Reflect.travelSpeedBonus(person.getStats());
        if (bonus != null) bonus.unmodify(ID);
    }

    private void clear() {
        updateAll = true;
        for (PersonAPI person : new ArrayList<>(boosted.keySet())) {
            try {
                takeOff(person);
            } catch (RuntimeException e) {
                LOG.warn("Uncapped Burn could not reset a commander's speed", e);
            }
        }
        boosted.clear();
        try {
            if (fuelFleet != null) fuelStat(fuelFleet).unmodifyMult(ID);
            CampaignFleetAPI player = Global.getSector() == null ? null : Global.getSector().getPlayerFleet();
            if (player != null) fuelStat(player).unmodifyMult(ID);
        } catch (RuntimeException e) {
            LOG.warn("Uncapped Burn could not reset the fuel rate", e);
        }
        fuelFleet = null;
    }
}
