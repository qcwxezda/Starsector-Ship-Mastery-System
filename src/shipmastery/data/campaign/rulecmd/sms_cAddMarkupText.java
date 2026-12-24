package shipmastery.data.campaign.rulecmd;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.util.Misc;
import com.fs.starfarer.api.impl.campaign.rulecmd.BaseCommandPlugin;
import shipmastery.story.StoryMarkupEncoding;
import shipmastery.story.StoryMarkupParser;

import java.awt.Color;
import java.util.List;
import java.util.Map;

@SuppressWarnings("unused")
public class sms_cAddMarkupText extends BaseCommandPlugin {
    @Override
    public boolean execute(String ruleId, InteractionDialogAPI dialog, List<Misc.Token> params, Map<String, MemoryAPI> memoryMap) {
        if (dialog == null || params.isEmpty()) return false;

        String encoded = params.get(0).getString(memoryMap);
        String markup = StoryMarkupEncoding.decode(encoded);
        markup = Global.getSector().getRules().performTokenReplacement(
                ruleId, markup, dialog.getInteractionTarget(), memoryMap);
        StoryMarkupParser.ParsedText parsed = StoryMarkupParser.parse(markup);

        dialog.getTextPanel().addPara(parsed.text());
        if (!parsed.highlights().isEmpty()) {
            Color[] colors = new Color[parsed.highlights().size()];
            String[] highlightedText = new String[parsed.highlights().size()];
            for (int i = 0; i < parsed.highlights().size(); i++) {
                StoryMarkupParser.Highlight highlight = parsed.highlights().get(i);
                colors[i] = highlight.color();
                highlightedText[i] = parsed.text().substring(highlight.start(), highlight.end());
            }
            dialog.getTextPanel().highlightInLastPara(colors[colors.length - 1], highlightedText);
            dialog.getTextPanel().setHighlightColorsInLastPara(colors);
        }
        return true;
    }
}