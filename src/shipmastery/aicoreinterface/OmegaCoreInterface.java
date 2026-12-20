package shipmastery.aicoreinterface;

import com.fs.starfarer.api.combat.MutableShipStatsAPI;
import com.fs.starfarer.api.combat.ShipAPI;
import com.fs.starfarer.api.fleet.FleetMemberAPI;
import com.fs.starfarer.api.impl.campaign.ids.Stats;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.Misc;
import shipmastery.Settings;
import shipmastery.util.Utils;

public class OmegaCoreInterface implements AICoreInterfacePlugin {

    public static final float CR_INCREASE = 1f;
    public static final int S_CAPACITY = 2;

    @Override
    public float getIntegrationCost(FleetMemberAPI member) {
        return AICoreInterfacePlugin.getDefaultIntegrationCost(member, 5000000f, 5000000f);
    }

    @Override
    public String getCannotRemoveReason(FleetMemberAPI member) {
        if (Misc.getCurrSpecialMods(member.getVariant()) > 0) {
            return Utils.getString("sms_items.betaPseudocoreIntegrationCannotRemove");
        }
        return null;
    }

    @Override
    public void applyEffectsBeforeShipCreation(ShipAPI.HullSize hullSize, MutableShipStatsAPI stats, String id) {
        stats.getMaxCombatReadiness().modifyFlat(id, CR_INCREASE, Utils.getString("sms_items.integratedDesc"));
        stats.getDynamic().getMod(Stats.MAX_PERMANENT_HULLMODS_MOD).modifyFlat(id, S_CAPACITY);
    }

    @Override
    public void addIntegrationDescriptionToTooltip(TooltipMakerAPI tooltip) {
        tooltip.addPara(Utils.getString("sms_items.omegaCoreIntegrationEffect"), 0f, Settings.POSITIVE_HIGHLIGHT_COLOR, Utils.asPercent(CR_INCREASE), Utils.asInt(S_CAPACITY));
    }
}
