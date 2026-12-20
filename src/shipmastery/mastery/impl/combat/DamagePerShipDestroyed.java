package shipmastery.mastery.impl.combat;

import com.fs.starfarer.api.combat.ShipAPI;
import com.fs.starfarer.api.combat.ShipVariantAPI;
import com.fs.starfarer.api.combat.listeners.AdvanceableListener;
import com.fs.starfarer.api.fleet.FleetMemberAPI;
import com.fs.starfarer.api.impl.campaign.ids.Stats;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.Misc;
import shipmastery.data.combat.listeners.ShipDestroyedListener;
import shipmastery.Settings;
import shipmastery.mastery.BaseMasteryEffect;
import shipmastery.mastery.MasteryDescription;
import shipmastery.util.EngineUtils;
import shipmastery.util.Utils;

import java.util.Set;

public class DamagePerShipDestroyed extends BaseMasteryEffect {

    public static final float AMOUNT_FOR_EQUAL_DP = 0.025f;
    public static final float BASE_CAP = 0.075f;

    @Override
    public MasteryDescription getDescription(ShipVariantAPI selectedVariant, FleetMemberAPI selectedFleetMember) {
        return MasteryDescription.init(Utils.getString("sms_descriptions.DamagePerShipDestroyed"))
                .params(Utils.asPercent(AMOUNT_FOR_EQUAL_DP), Utils.asPercent(AMOUNT_FOR_EQUAL_DP))
                .colors(Misc.getTextColor(), Misc.getTextColor());
    }

    @Override
    public void addPostDescriptionSection(TooltipMakerAPI tooltip, ShipVariantAPI selectedVariant, FleetMemberAPI selectedFleetMember) {
        tooltip.addPara(
                Utils.getString("sms_descriptions.DamagePerShipDestroyedPost"),
                0f,
                Settings.POSITIVE_HIGHLIGHT_COLOR,
                Utils.asPercent(BASE_CAP * getStrength(selectedVariant)));
    }

    @Override
    public void applyEffectsAfterShipCreation(ShipAPI ship) {
        ship.addListener(new DamagePerShipDestroyedListener(ship, BASE_CAP * getStrength(ship)));
    }

    private class DamagePerShipDestroyedListener implements AdvanceableListener, ShipDestroyedListener {
        private final ShipAPI ship;
        private final float cap;
        private float cur = 0f;

        private DamagePerShipDestroyedListener(ShipAPI ship, float cap) {
            this.ship = ship;
            this.cap = cap;
        }

        @Override
        public void reportShipDestroyed(Set<ShipAPI> recentlyDamagedBy, ShipAPI target) {
            if (target.isFighter() || target.getOwner() == ship.getOwner()) return;
            if (!EngineUtils.shipOrOwnerInSet(recentlyDamagedBy, ship)) return;

            var shipStats = ship.getMutableStats();
            float dp = shipStats.getDynamic().getMod(Stats.DEPLOYMENT_POINTS_MOD).computeEffective(shipStats.getSuppliesToRecover().getBaseValue());
            var targetStats = target.getMutableStats();
            float targetDp = targetStats.getDynamic().getMod(Stats.DEPLOYMENT_POINTS_MOD).computeEffective(targetStats.getSuppliesToRecover().getBaseValue());
            float ratio = targetDp / dp;

            float increase = AMOUNT_FOR_EQUAL_DP * Math.min(1f, ratio);
            cur += increase;
            cur = Math.min(cap, cur);
            shipStats.getDamageToFighters().modifyPercent(id, 100f*cur);
            shipStats.getDamageToFrigates().modifyPercent(id, 100f*cur);
            shipStats.getDamageToDestroyers().modifyPercent(id, 100f*cur);
            shipStats.getDamageToCruisers().modifyPercent(id, 100f*cur);
            shipStats.getDamageToCapital().modifyPercent(id, 100f*cur);
        }

        @Override
        public void advance(float amount) {
            if (cur > 0f) {
                Utils.maintainStatusForPlayerShip(
                        ship,
                        id,
                        "graphics/icons/hullsys/high_energy_focus.png",
                        Utils.getString("sms_descriptions.DamagePerShipDestroyedTitle"),
                        String.format(Utils.getString("sms_descriptions.DamagePerShipDestroyedDesc1"), Utils.asPercent(cur)),
                        false);
            }
        }
    }
}
