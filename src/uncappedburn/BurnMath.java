package uncappedburn;

import com.fs.starfarer.api.combat.StatBonus;

/**
 * The game's burn level math without its cut at 20. No game state, so the checks can run it
 * outside the game.
 */
final class BurnMath {

    /** The game never lets a fleet's own burn level go past this. */
    static final float VANILLA_CAP = 20f;

    /**
     * Every fleet but the player's is updated once per this many seconds of game time, a few fleets per
     * frame. A fleet's burn changes only when its ships, abilities or terrain change it, so updating all of
     * them on every frame cost about 9% of a heavily modded game's frame time (profile, 2026-12-12).
     */
    static final float REFRESH_SECONDS = 0.25f;

    private BurnMath() {}

    /**
     * The fleet's burn level as the game works it out (FleetData.getBurnLevel in 0.98.5a), minus its
     * last step, which turns anything above 20 into 20.
     *
     * @param slowestShipBurn burn level of the slowest ship (FleetDataAPI.getMinBurnLevel)
     * @param fleetwideMaxBurn the fleet's burn bonuses and penalties (Sustained Burn, terrain, skills)
     */
    static float uncappedBurn(float slowestShipBurn, StatBonus fleetwideMaxBurn) {
        float burn = fleetwideMaxBurn.computeEffective(slowestShipBurn);
        boolean reduced = slowestShipBurn > burn;
        burn = Math.round(burn);
        if (reduced && burn == slowestShipBurn) burn--;
        if (burn < 1f && burn > 0f) burn = 1f;
        if (burn < 0f) burn = 0f;
        return burn;
    }

    /**
     * The burn level a fleet moves at under the settings, from its burn without the cut: times the burn
     * level multiplier, then no higher than the top burn level (0 = no limit), then each level above 20
     * worth speedPast20 of a level. Burn 0 stays 0 (the game then uses its own crawl speed).
     */
    static float movingBurn(float burn, float burnMult, float speedPast20, int maxBurn) {
        if (burn <= 0f) return burn;
        float b = burn * burnMult;
        if (maxBurn > 0 && b > maxBurn) b = maxBurn;
        if (b > VANILLA_CAP) b = VANILLA_CAP + (b - VANILLA_CAP) * speedPast20;
        return b;
    }

    /**
     * How much the game's top speed must be multiplied by so the fleet moves at movingBurn. The game moves
     * a fleet at its burn cut to 20 (at least 1). 1 when nothing changes or the game uses its crawl speed.
     */
    static float travelSpeedMult(float gameBurn, float movingBurn, float speedPerBurn, float baseSpeed) {
        if (gameBurn <= 0f) return 1f;
        float game = Math.max(1f, Math.min(gameBurn, VANILLA_CAP)) * speedPerBurn + baseSpeed;
        if (game <= 0f) return 1f;
        return (Math.max(1f, movingBurn) * speedPerBurn + baseSpeed) / game;
    }

    /**
     * The game charges fuel only for speed up to burn 20 (it multiplies the charge by speed at burn 20
     * divided by the real speed). This multiplier cancels that, so fuel follows distance at any speed.
     */
    static float fuelMult(float speed, float speedAtCap) {
        if (speedAtCap <= 0f || speed <= speedAtCap) return 1f;
        return speed / speedAtCap;
    }

    /**
     * How many fleets of a round of {@code total} to update in a frame of {@code amount} seconds, so that
     * one round takes {@code refreshSeconds}. At least one while the game runs; none while it is paused.
     */
    static int sliceSize(int total, float amount, float refreshSeconds) {
        if (total <= 0 || amount <= 0f) return 0;
        if (refreshSeconds <= 0f || amount >= refreshSeconds) return total;
        // The small margin keeps float noise (1/60f is not exact) from adding a fleet to every slice.
        return Math.max(1, Math.min(total, (int) Math.ceil(total * (double) amount / refreshSeconds - 1e-4)));
    }
}
