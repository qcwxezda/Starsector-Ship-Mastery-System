package shipmastery.data.campaign.rulecmd;

import com.fs.starfarer.api.campaign.CustomCampaignEntityAPI;
import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.campaign.OptionPanelAPI;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.impl.campaign.RuleBasedInteractionDialogPluginImpl;
import com.fs.starfarer.api.impl.campaign.rulecmd.BaseCommandPlugin;
import com.fs.starfarer.api.ui.ValueDisplayMode;
import com.fs.starfarer.api.util.Misc;
import org.lwjgl.input.Keyboard;
import shipmastery.plugin.EmitterArrayPlugin;
import shipmastery.util.IntRef;

import java.awt.Color;
import java.util.List;
import java.util.Map;
import shipmastery.util.Utils;

@SuppressWarnings("unused")
public class sms_cEmitterArray extends BaseCommandPlugin {
    public static final String LEFT_SELECTOR = "sms_left", CENTER_SELECTOR = "sms_center", RIGHT_SELECTOR = "sms_right";
    public static final String CONFIRM = "sms_confirm", LEAVE = "sms_leave";
    public static final int MAX_UNITS = 4;

    @Override
    public boolean execute(String ruleId, InteractionDialogAPI dialog, List<Misc.Token> params, Map<String, MemoryAPI> memoryMap) {
        if (dialog == null || dialog.getInteractionTarget() == null || !(dialog.getInteractionTarget() instanceof CustomCampaignEntityAPI entity)) return false;
        if (!(entity.getCustomPlugin() instanceof EmitterArrayPlugin emitterPlugin)) return false;

        var origPlugin = dialog.getPlugin();
        var optionPanel = dialog.getOptionPanel();
        dialog.setPromptText(String.format(Utils.getString("sms_campaign.emitterPromptText"), MAX_UNITS));
        dialog.getTextPanel().addPara(Utils.getString("sms_campaign.welcomeText"));
        optionPanel.clearOptions();
        optionPanel.addSelector(Utils.getString("sms_campaign.emitterLeft"), LEFT_SELECTOR, Color.WHITE, 500f, 50f, 0f, 3f, ValueDisplayMode.VALUE, Utils.getString("sms_campaign.emitterLeftExt"));
        optionPanel.setSelectorValue(LEFT_SELECTOR, emitterPlugin.getLeftOutput());
        optionPanel.addSelector(Utils.getString("sms_campaign.emitterCenter"), CENTER_SELECTOR, Color.WHITE, 500f, 50f, 0f, 3f, ValueDisplayMode.VALUE, Utils.getString("sms_campaign.emitterCenterExt"));
        optionPanel.setSelectorValue(CENTER_SELECTOR, emitterPlugin.getCenterOutput());
        optionPanel.addSelector(Utils.getString("sms_campaign.emitterRight"), RIGHT_SELECTOR, Color.WHITE, 500f, 50f, 0f, 3f, ValueDisplayMode.VALUE, Utils.getString("sms_campaign.emitterRightExt"));
        optionPanel.setSelectorValue(RIGHT_SELECTOR, emitterPlugin.getRightOutput());
        optionPanel.addOption(Utils.getString("sms_campaign.emitterConfirm"), CONFIRM);
        optionPanel.setShortcut(CONFIRM, Keyboard.KEY_G, false, false, false, false);
        optionPanel.addOption(Utils.getString("sms_campaign.cancelText"), LEAVE);
        optionPanel.setShortcut(LEAVE, Keyboard.KEY_ESCAPE, false, false, false, false);
        var newPlugin = getDialogPlugin(dialog, emitterPlugin, optionPanel);
        newPlugin.init(dialog);
        dialog.setPlugin(newPlugin);
        return true;
    }

    private static RuleBasedInteractionDialogPluginImpl getDialogPlugin(InteractionDialogAPI dialog, EmitterArrayPlugin emitterPlugin, OptionPanelAPI optionPanel) {
        IntRef roundL = new IntRef(0), roundC = new IntRef(0), roundR = new IntRef(0);
        var newPlugin = new RuleBasedInteractionDialogPluginImpl() {

            @Override
            public void init(InteractionDialogAPI dialog) {
                super.init(dialog);
                dialog.getOptionPanel().addOptionTooltipAppender(CONFIRM, (tooltip, hadOtherText) -> {
                    if (roundL.value + roundC.value + roundR.value > MAX_UNITS) {
                        tooltip.addPara(Utils.getString("sms_campaign.emitterNotEnoughPower"), 0f);
                    } else {
                        tooltip.addPara(Utils.getString("sms_campaign.emitterConfirmExt"), 0f);
                    }
                });
            }

            @Override
            public void optionSelected(String text, Object optionData) {
                if (LEAVE.equals(optionData)) {
                    dialog.dismissAsCancel();
                }
                if (CONFIRM.equals(optionData)) {
                    emitterPlugin.setLeftOutput(roundL.value);
                    emitterPlugin.setCenterOutput(roundC.value);
                    emitterPlugin.setRightOutput(roundR.value);
                    emitterPlugin.checkIfSolved();
                    dialog.dismiss();
                }
            }

            @Override
            public void advance(float amount) {
                roundL.value = Math.round(dialog.getOptionPanel().getSelectorValue(LEFT_SELECTOR));
                roundC.value = Math.round(dialog.getOptionPanel().getSelectorValue(CENTER_SELECTOR));
                roundR.value = Math.round(dialog.getOptionPanel().getSelectorValue(RIGHT_SELECTOR));
                optionPanel.setEnabled(CONFIRM, roundL.value + roundC.value + roundR.value <= MAX_UNITS);
            }
        };
        newPlugin.setEmbeddedMode(true);
        return newPlugin;
    }
}
