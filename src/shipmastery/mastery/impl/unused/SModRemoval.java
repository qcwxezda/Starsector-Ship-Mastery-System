package shipmastery.mastery.impl.unused;

import com.fs.starfarer.api.combat.ShipHullSpecAPI;
import com.fs.starfarer.api.combat.ShipVariantAPI;
import com.fs.starfarer.api.fleet.FleetMemberAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.Misc;
import shipmastery.Settings;
import shipmastery.mastery.BaseMasteryEffect;
import shipmastery.mastery.MasteryDescription;
import shipmastery.util.Utils;

@Deprecated
public class SModRemoval extends BaseMasteryEffect {
    @Override
    public MasteryDescription getDescription(ShipVariantAPI selectedVariant, FleetMemberAPI selectedFleetMember) {
        return MasteryDescription.init(Utils.getString("sms_descriptions.SModRemoval"));
    }

    @Override
    public void onBeginRefit(ShipVariantAPI selectedVariant, boolean isModule) {
        Settings.TransientSettings.SMOD_REMOVAL_ENABLED = true;
    }

    @Override
    public void onEndRefit(ShipVariantAPI selectedVariant, boolean isModule) {
        Settings.TransientSettings.SMOD_REMOVAL_ENABLED = false;
    }

    @Override
    public Float getSelectionWeight(ShipHullSpecAPI spec) {
        return null;
    }

    @Override
    public float getNPCWeight(FleetMemberAPI fm) {
        return 0f;
    }

    @Override
    public void addPostDescriptionSection(TooltipMakerAPI tooltip, ShipVariantAPI selectedVariant,
                                          FleetMemberAPI selectedFleetMember) {
        if (Settings.CLEAR_SMODS_REFUND_FRACTION <= 0f) {
            tooltip.addPara(Utils.getString("sms_descriptions.SModRemovalPost"), 0f);
        }
        else {
            tooltip.addPara(
                    Utils.getString("sms_descriptions.SModRemovalPostWithRefund"),
                    0f,
                    Misc.getTextColor(),
                    Utils.asPercent(Settings.CLEAR_SMODS_REFUND_FRACTION));
        }
    }
}
