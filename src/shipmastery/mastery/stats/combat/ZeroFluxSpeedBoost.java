package shipmastery.mastery.stats.combat;

import com.fs.starfarer.api.combat.MutableShipStatsAPI;
import com.fs.starfarer.api.combat.ShipHullSpecAPI;
import shipmastery.mastery.stats.ShipStat;

public class ZeroFluxSpeedBoost extends ShipStat {
    @Override
    public Object get(MutableShipStatsAPI stats) {
        return stats.getZeroFluxSpeedBoost();
    }

    @Override
    public Float getSelectionWeight(ShipHullSpecAPI spec) {
        // No civilian ships
        if (spec.isCivilianNonCarrier()) return null;
        return 1f;
    }
}
