package shipmastery.data.campaign.listeners;

public interface PlayerGainedXPListener extends PlayerStatsListener {
    void reportPlayerXPGain(float amount);
}
