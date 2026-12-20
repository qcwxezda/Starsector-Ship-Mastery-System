package shipmastery.mastery.impl.combat;

import com.fs.starfarer.api.combat.MutableShipStatsAPI;
import com.fs.starfarer.api.combat.ShieldAPI;
import com.fs.starfarer.api.combat.ShipAPI;
import com.fs.starfarer.api.combat.ShipHullSpecAPI;
import com.fs.starfarer.api.combat.ShipVariantAPI;
import com.fs.starfarer.api.fleet.FleetMemberAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import shipmastery.mastery.BaseMasteryEffect;
import shipmastery.mastery.MasteryDescription;
import shipmastery.mastery.MultiplicativeMasteryEffect;
import shipmastery.util.Utils;

public class FluxByShieldUpkeep extends BaseMasteryEffect {
    @Override
    public void addPostDescriptionSection(TooltipMakerAPI tooltip, ShipVariantAPI selectedVariant,
                                          FleetMemberAPI selectedFleetMember) {
        tooltip.addPara(Utils.getString("sms_descriptions.FluxByShieldUpkeepPost"), 0f);
    }

    @Override
    public void applyEffectsAfterShipCreation(ShipAPI ship) {
        // Note: not recommended in general to modify stats in applyEffectsAfterShipCreation
        // however, flux capacity and flux dissipation do get properly updated here
        // other stats may not
        if (ship.getShield() == null || ship.getShield().getType() == ShieldAPI.ShieldType.PHASE) return;
        MutableShipStatsAPI stats = ship.getMutableStats();
        float upkeep = stats.getShieldUpkeepMult().getModifiedValue() * stats.getVariant().getHullSpec().getShieldSpec().getUpkeepCost();
        float flatIncrease = upkeep * getStrength(ship);
        stats.getFluxDissipation().modifyFlat(id, flatIncrease);
        stats.getFluxCapacity().modifyFlat(id, flatIncrease * 10f);
    }

    @Override
    public MasteryDescription getDescription(ShipVariantAPI selectedVariant, FleetMemberAPI selectedFleetMember) {
        float increase = Math.max(getStrengthForPlayer(), -1f);
        return MultiplicativeMasteryEffect.makeGenericDescriptionStatic(
                Utils.getString("sms_descriptions.FluxByShieldUpkeep"),
                Utils.getString("sms_descriptions.FluxByShieldUpkeepNeg"),
                increase > 0f,
                true,
                false,
                increase,
                increase * 10f);
    }

    @Override
    public Float getSelectionWeight(ShipHullSpecAPI spec) {
        if (spec.isCivilianNonCarrier()) return null;
        if (!Utils.hasShield(spec)) return null;
        return Utils.getSelectionWeightScaledByValueIncreasing(spec.getShieldSpec().getUpkeepCost(), 100f, 250f, 600f);
    }
}
