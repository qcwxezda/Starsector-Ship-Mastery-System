package shipmastery.ui.buttons;

import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.Misc;
import shipmastery.Settings;
import shipmastery.util.HullmodUtils;
import shipmastery.util.Utils;

public class UseSPButton extends ButtonWithIcon {

    public UseSPButton() {
        super("graphics/icons/ui/sms_lightbulb_icon.png", false);
    }

    @Override
    public void onClick() {
        finish();
    }

    @Override
    public String getTooltipTitle() {
        return Utils.getString("sms_masteryPanel.useSPButton");
    }

    @Override
    public void appendToTooltip(TooltipMakerAPI tooltip) {
        tooltip.addPara(Utils.getString("sms_masteryPanel.useSPTooltip"), 10f, Settings.POSITIVE_HIGHLIGHT_COLOR,
                Utils.asPercent(1f - HullmodUtils.getCostMultSP()),
                Misc.getDGSCredits(HullmodUtils.CREDITS_COST_BXP_CAP));
        tooltip.addPara(Utils.getString("sms_masteryPanel.buttonStatus"), 10f, Settings.POSITIVE_HIGHLIGHT_COLOR,
                thisButton.isChecked() ? Utils.getString("sms_masteryPanel.active") : Utils.getString("sms_masteryPanel.inactive"));
    }
}
