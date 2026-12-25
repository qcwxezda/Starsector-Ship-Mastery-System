package shipmastery.data.campaign.plugin;

import com.fs.starfarer.api.PluginPick;
import com.fs.starfarer.api.campaign.BaseCampaignPlugin;
import com.fs.starfarer.api.characters.PersonAPI;
import com.fs.starfarer.api.fleet.FleetMemberAPI;
import com.fs.starfarer.api.plugins.AutofitPlugin;
import shipmastery.data.campaign.AutofitPluginSModOption;
import shipmastery.data.campaign.RefitHandler;
import shipmastery.Settings;
import shipmastery.util.VariantLookup;

public class SModAutofitCampaignPlugin extends BaseCampaignPlugin {
    private final RefitHandler refitHandler;
    public SModAutofitCampaignPlugin(RefitHandler refitHandler) {
        this.refitHandler = refitHandler;
    }

    @Override
    public String getId() {
        return "sms_SModAutofitCampaignPlugin";
    }

    @Override
    public PluginPick<AutofitPlugin> pickAutofitPlugin(FleetMemberAPI member) {
        if (isNotPlayerAndChangeAutofitEnabled(member)) return null;
        if (Settings.DISABLE_MAIN_FEATURES) return null;
        return new PluginPick<>(new AutofitPluginSModOption(refitHandler, false), PickPriority.MOD_GENERAL);
    }

    public static boolean isNotPlayerAndChangeAutofitEnabled(FleetMemberAPI member) {
        if (!Settings.ADD_SMOD_AUTOFIT_OPTION) return true;
        PersonAPI commander = null;
        if (member != null) {
            commander = member.getFleetCommanderForStats();
            if (commander == null) commander = member.getFleetCommander();
            if (commander == null) {
                VariantLookup.VariantInfo info = VariantLookup.getVariantInfo(member.getVariant());
                if (info != null) commander = info.commander;
            }
        }
        // Only affects player, as S-mod selection on NPC fleets is different
        return commander == null || !commander.isPlayer();
    }
}
