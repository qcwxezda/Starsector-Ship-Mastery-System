package shipmastery.mastery.impl.logistics;

import com.fs.starfarer.api.characters.PersonAPI;
import com.fs.starfarer.api.combat.ShipHullSpecAPI;
import com.fs.starfarer.api.combat.ShipVariantAPI;
import com.fs.starfarer.api.fleet.FleetMemberAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import shipmastery.mastery.MasteryDescription;
import shipmastery.mastery.MultiplicativeMasteryEffect;
import shipmastery.util.Utils;
public class ScaleOtherMasteries extends MultiplicativeMasteryEffect {

    @Override
    public MasteryDescription getDescription(ShipVariantAPI selectedVariant, FleetMemberAPI selectedFleetMember) {
        return makeGenericDescription(
                Utils.getString("sms_descriptions.ScaleOtherMasteries"),
                Utils.getString("sms_descriptions.ScaleOtherMasteriesNeg"),
                true, false, getIncrease(null));
    }

    @Override
    public void onActivate(PersonAPI commander) {
        float mult = getMult((PersonAPI) null); // Always use base strength, this effect cannot be scaled
        if (mult >= 1f) {
            commander.getStats().getDynamic().getMod(MASTERY_STRENGTH_MOD_FOR + getHullSpec().getHullId()).modifyPercent(id, 100f * (mult - 1f));
        }
        else {
            commander.getStats().getDynamic().getMod(MASTERY_STRENGTH_MOD_FOR + getHullSpec().getHullId()).modifyMult(id, mult);
        }
//        float mult = getMultPlayer();
//        for (int i = 1; i <= ShipMastery.getMaxMasteryLevel(getHullSpec()); i++) {
//            for (MasteryEffect effect : ShipMastery.getMasteryEffectsBothOptions(getHullSpec(), i)) {
//                if (effect instanceof ScaleOtherMasteries) continue;
//                if (mult > 1) {
//                    effect.modifyStrengthAdditive(commander, mult, id);
//                }
//                else {
//                    effect.modifyStrengthMultiplicative(commander, mult, id);
//                }
//            }
//        }
    }

    @Override
    public void onDeactivate(PersonAPI commander) {
        commander.getStats().getDynamic().getMod(MASTERY_STRENGTH_MOD_FOR + getHullSpec().getHullId()).unmodify(id);
//        for (int i = 1; i <= ShipMastery.getMaxMasteryLevel(getHullSpec()); i++) {
//            for (MasteryEffect effect : ShipMastery.getMasteryEffectsBothOptions(getHullSpec(), i)) {
//                effect.unmodifyStrength(commander, id);
//            }
//        }
    }

    @Override
    public void addPostDescriptionSection(TooltipMakerAPI tooltip, ShipVariantAPI selectedVariant,
                                          FleetMemberAPI selectedFleetMember) {
        tooltip.addPara(Utils.getString("sms_descriptions.ScaleOtherMasteriesPost"), 0f);
    }

    @Override
    public Float getSelectionWeight(ShipHullSpecAPI spec) {
        return 0f;
    }

    @Override
    public float getNPCWeight(FleetMemberAPI fm) {
        return 10f; // Good, but with default settings, will virtually always choose the S-mod instead
    }
}
