package shipmastery.data.campaign.listeners;

import com.fs.starfarer.api.combat.ShipHullSpecAPI;
import com.fs.starfarer.api.characters.MutableCharacterStatsAPI;
import patchlib.api.context.AfterContext;
import patchlib.api.match.ClassMatch;
import patchlib.api.match.MethodMatch;
import patchlib.api.patch.After;
import patchlib.api.patch.Patch;
import shipmastery.ShipMastery;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Patch(target = @ClassMatch(subtype = MutableCharacterStatsAPI.class))
public class PlayerStatsListenerHandler {
    private static PlayerStatsListenerHandler instance;
    private final Map<Class<? extends PlayerStatsListener>, List<?>> listeners = new HashMap<>();

    public static PlayerStatsListenerHandler getInstance() {
        if (instance == null) instance = new PlayerStatsListenerHandler();
        return instance;
    }

    public static float modifyPlayerMPGain(ShipHullSpecAPI spec, float amount, ShipMastery.MasteryGainSource source) {
        for (var listener : getInstance().getListeners(PlayerGainedMPListener.class)) {
            amount = listener.modifyPlayerMPGain(spec, amount, source);
        }
        return amount;
    }

    public static void reportPlayerMPGain(ShipHullSpecAPI spec, float amount, ShipMastery.MasteryGainSource source) {
        for (var listener : getInstance().getListeners(PlayerGainedMPListener.class)) {
            listener.reportPlayerMPGain(spec, amount, source);
        }
    }

    public static void reportPlayerXPGain(float amount) {
        for (var listener : getInstance().getListeners(PlayerGainedXPListener.class)) {
            listener.reportPlayerXPGain(amount);
        }
    }

    @SuppressWarnings("unchecked")
    private <T extends PlayerStatsListener> List<T> getListeners(Class<T> listenerType) {
        return (List<T>) listeners.computeIfAbsent(listenerType, k -> new ArrayList<>());
    }

    @After(target = @MethodMatch(methodName = "addXP", parameterCount = 5))
    public static void afterPlayerAddXP(AfterContext context) {
        if (!(context.getSelf() instanceof MutableCharacterStatsAPI stats) || !stats.isPlayerStats()) return;
        float xp = ((Number) context.getArg(0)).floatValue();
        if (xp > 0f) {
            reportPlayerXPGain(xp);
        }
    }

    public static <T extends PlayerStatsListener> void registerListener(Class<T> cls, T listener) {
        getInstance().getListeners(cls).add(listener);
    }

    public static void clearListeners() {
        getInstance().listeners.clear();
    }
}
