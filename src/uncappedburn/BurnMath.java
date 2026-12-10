package uncappedburn;

import com.fs.starfarer.api.combat.StatBonus;

/**
 * The game's burn level math without its cut at 20. No game state, so the checks can run it
 * outside the game.
 */
final class BurnMath {

    /** The game never lets a fleet's own burn level go past this. */
    static final float VANILLA_CAP = 20f;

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
     * How much the game's top speed (worked out from burn 20 at most) must be multiplied by to give the
     * top speed of this burn level. 1 at burn 20 or below.
     */
    static float travelSpeedMult(float burn, float speedPerBurn, float baseSpeed) {
        if (burn <= VANILLA_CAP) return 1f;
        float capped = VANILLA_CAP * speedPerBurn + baseSpeed;
        if (capped <= 0f) return 1f;
        return (burn * speedPerBurn + baseSpeed) / capped;
    }

    /**
     * The game charges fuel only for speed up to burn 20 (it multiplies the charge by speed at burn 20
     * divided by the real speed). This multiplier cancels that, so fuel follows distance at any speed.
     */
    static float fuelMult(float speed, float speedAtCap) {
        if (speedAtCap <= 0f || speed <= speedAtCap) return 1f;
        return speed / speedAtCap;
    }
}
