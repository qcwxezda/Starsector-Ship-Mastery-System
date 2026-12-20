package shipmastery.mastery.impl.logistics;

import com.fs.starfarer.api.combat.ShipHullSpecAPI;
import com.fs.starfarer.api.combat.ShipVariantAPI;
import com.fs.starfarer.api.fleet.FleetMemberAPI;
import shipmastery.Settings;
import shipmastery.mastery.AdditiveMasteryEffect;
import shipmastery.mastery.MasteryDescription;
import shipmastery.util.Utils;

public class SModMPCost extends AdditiveMasteryEffect {
    @Override
    public MasteryDescription getDescription(ShipVariantAPI selectedVariant, FleetMemberAPI selectedFleetMember) {
        return makeGenericDescriptionStatic(Utils.getString("sms_descriptions.SModMPCost"), Utils.getString("sms_descriptions.SModMPCostNeg"), true, getIncreasePlayer());
    }

    @Override
    public void onBeginRefit(ShipVariantAPI selectedVariant, boolean isModule) {
        Settings.TransientSettings.SMOD_MP_COST_FLAT_REDUCTION.modifyFlat(id, -getIncreasePlayer());
    }

    @Override
    public void onEndRefit(ShipVariantAPI selectedVariant, boolean isModule) {
        Settings.TransientSettings.SMOD_MP_COST_FLAT_REDUCTION.unmodify(id);
    }

    @Override
    public Float getSelectionWeight(ShipHullSpecAPI spec) {
        // boring, don't select
        return null;
    }

    @Override
    public float getNPCWeight(FleetMemberAPI fm) {
        return 0f;
    }
}
