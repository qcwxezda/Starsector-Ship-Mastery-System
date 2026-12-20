package shipmastery.ui.buttons;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.combat.ShipHullSpecAPI;
import com.fs.starfarer.api.fleet.FleetMemberAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import shipmastery.ShipMastery;
import shipmastery.Settings;
import shipmastery.ui.LevelUpDialog;
import shipmastery.util.MasteryUtils;
import shipmastery.util.Utils;

public class LevelUpButton extends ButtonWithIcon {

    private final FleetMemberAPI member;
    private final ShipHullSpecAPI restoredSpec;

    public LevelUpButton(FleetMemberAPI member, ShipHullSpecAPI restoredSpec, boolean isAtMax) {
        super(isAtMax ? "graphics/icons/ui/sms_upgrade_icon_green.png" : "graphics/icons/ui/sms_upgrade_icon.png", isAtMax);
        this.member = member;
        this.restoredSpec = restoredSpec;
    }

    public boolean isEnhance() {
        var spec = member.getHullSpec();
        return ShipMastery.getPlayerMasteryLevel(spec) >= ShipMastery.getMaxMasteryLevel(spec);
    }

    @Override
    public void onClick() {
        new LevelUpDialog(member, restoredSpec, this::finish).show();
    }

    @Override
    public String getTooltipTitle() {
        return isEnhance() ? String.format(
                Utils.getString("sms_masteryPanel.enhanceMastery"),
                MasteryUtils.getEnhanceCount(member.getHullSpec()),
                MasteryUtils.MAX_ENHANCES)
                : Utils.getString("sms_masteryPanel.levelUpMastery");
    }

    @Override
    public void appendToTooltip(TooltipMakerAPI tooltip) {
        if (isEnhance()) {
            tooltip.addPara(
                    Utils.getString("sms_masteryPanel.enhanceMasteryTooltip"),
                    10f,
                    Settings.POSITIVE_HIGHLIGHT_COLOR,
                    Utils.asPercent(MasteryUtils.getModifiedMasteryEffectStrength(Global.getSector().getPlayerPerson(), member.getHullSpec(), 1f)));
        }
        else {
            tooltip.addPara(Utils.getString("sms_masteryPanel.levelUpTooltip"), 10f);
        }
    }
}
