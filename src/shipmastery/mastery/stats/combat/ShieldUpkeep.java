
package shipmastery.mastery.stats.combat;

import com.fs.starfarer.api.combat.MutableShipStatsAPI;
import com.fs.starfarer.api.combat.ShipHullSpecAPI;
import shipmastery.mastery.stats.ShipStat;
import shipmastery.util.Utils;

public class ShieldUpkeep extends ShipStat {
    @Override
    public Object get(MutableShipStatsAPI stats) {
        return stats.getShieldUpkeepMult();
    }

    @Override
    public Float getSelectionWeight(ShipHullSpecAPI spec) {
        // No civilian ships
        if (spec.isCivilianNonCarrier()) return null;
        if (!Utils.hasShield(spec)) return null;
        // Prefer ships with higher shield upkeep
        return Utils.getSelectionWeightScaledByValueIncreasing(
                spec.getShieldSpec().getUpkeepCost(), 50f, 200f, 600f);
    }
}
