package shipmastery.data.campaign;

import com.fs.starfarer.api.EveryFrameScript;
import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignUIAPI;
import com.fs.state.AppDriver;
import shipmastery.plugin.HasEffectsOnGameLoad;
import shipmastery.util.ClassRefs;
import shipmastery.util.ReflectionBridge;

public class Initializer implements EveryFrameScript, HasEffectsOnGameLoad {
    boolean isFirstFrame = true;

    @Override
    public void onGameLoad() {
        Global.getSector().addTransientScript(this);
    }

    @Override
    public boolean isDone() {
        return false;
    }

    @Override
    public boolean runWhilePaused() {
        return true;
    }

    @Override
    public void advance(float amount) {
        StateTracker.setState(AppDriver.getInstance().getCurrentState().getID(), null);

        if (isFirstFrame) {
            // Since the coreUI's "screenPanel" isn't created on the first frame, trying to do anything with the UI
            // on the first frame will cause an NPE. Therefore, we will initialize the screenPanel before trying
            // to call findAllClasses, if it hasn't been initialized already.
            try {
                CampaignUIAPI campaignUI = Global.getSector().getCampaignUI();
                Object field = ReflectionBridge.getDeclaredField(campaignUI.getClass(), "screenPanel");
                if (ReflectionBridge.getFieldValue(field, campaignUI) == null) {
                    Object screenPanel = ReflectionBridge.newInstance(
                            ReflectionBridge.getFieldType(field),
                            new Class<?>[] {float.class, float.class},
                            Global.getSettings().getScreenWidth(),
                            Global.getSettings().getScreenHeight());
                    ReflectionBridge.setFieldValue(field, campaignUI, screenPanel);
                }
            } catch (Exception e) {
                e.printStackTrace();
            }
            isFirstFrame = false;
        }

        if (!ClassRefs.foundAllClasses()) {
            Global.getSector().getCampaignUI().setDisallowPlayerInteractionsForOneFrame();
            ClassRefs.findAllClasses();
        }
    }
}
