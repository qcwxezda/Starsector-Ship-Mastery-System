package shipmastery.mastery.stats.combat;

import com.fs.starfarer.api.combat.MutableShipStatsAPI;
import com.fs.starfarer.api.combat.ShipHullSpecAPI;
import com.fs.starfarer.api.impl.campaign.ids.Stats;
import shipmastery.mastery.stats.ShipStat;
import shipmastery.util.Utils;

public class BomberCost extends ShipStat {
    @Override
    public Object get(MutableShipStatsAPI stats) {
        return stats.getDynamic().getMod(Stats.BOMBER_COST_MOD);
    }

    @Override
    public Float getSelectionWeight(ShipHullSpecAPI spec) {
        // No civilian ships
        if (spec.isCivilianNonCarrier()) return null;
        int modularBays = spec.getFighterBays() - spec.getBuiltInWings().size();
        if (modularBays <= 0) return null;
        return Utils.getSelectionWeightScaledByValueIncreasing(modularBays / (1f + Utils.hullSizeToInt(spec.getHullSize())), 0f, 0.5f, 2f);
    }
}
