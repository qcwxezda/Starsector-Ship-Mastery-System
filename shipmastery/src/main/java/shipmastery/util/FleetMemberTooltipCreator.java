package shipmastery.util;

import com.fs.starfarer.api.ui.ButtonAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.campaign.fleet.FleetMember;
import com.fs.starfarer.ui.impl.StandardTooltipV2;
import org.apache.log4j.Logger;
import shipmastery.ui.triggers.ActionListener;

import java.util.List;


public class FleetMemberTooltipCreator {
    public static Object setTooltipMethod;
    public static Object rendererFleetMemberField;
    public static final Logger logger = Logger.getLogger(FleetMemberTooltipCreator.class);

    @SuppressWarnings("unused")
    public static void modifyShipButtons(
            TooltipMakerAPI tooltip,
            Object shipListUI,
            OnShipButtonClicked onClick) {
        try {
            Object listUI = ReflectionUtils.invokeMethodNoCatch(shipListUI, "getList");
            List<?> buttonsList = (List<?>) ReflectionUtils.invokeMethodNoCatch(listUI, "getItems");
            for (Object o : buttonsList) {
                ButtonAPI button = (ButtonAPI) o;
                button.setButtonPressedSound("ui_button_pressed");

                Object renderer = ReflectionUtils.invokeMethodNoCatch(button, "getRenderer");
                if (rendererFleetMemberField == null) {
                    for (Object field : ReflectionBridge.getDeclaredFields(renderer.getClass())) {
                        if (FleetMember.class.isAssignableFrom(ReflectionBridge.getFieldType(field))) {
                            rendererFleetMemberField = field;
                            ReflectionBridge.setAccessible(field, true);
                            break;
                        }
                    }
                }

                final FleetMember member = (FleetMember) ReflectionBridge.getFieldValue(rendererFleetMemberField, renderer);
                ReflectionUtils.setButtonListener(button, new ActionListener() {
                    @Override
                    public void trigger(Object... args) {
                        onClick.onClicked(member, args);
                    }
                });

                if (setTooltipMethod == null) {
                    for (Object method : ReflectionBridge.getMethods(button.getClass())) {
                        if ("setTooltip".equals(ReflectionBridge.getMethodName(method))) {
                            setTooltipMethod = method;
                            break;
                        }
                    }
                }

                if (setTooltipMethod != null) {
                    ReflectionBridge.invokeMember(
                            setTooltipMethod,
                            button,
                            0f,
                            StandardTooltipV2.createFleetMemberTooltipPreDeploy(member, member.getCaptain().getStats()));
                }
            }
        }
        catch (Exception e) {
            logger.error("Failed to modify ship buttons", e);
        }
    }
}
