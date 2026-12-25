package shipmastery.data.campaign.rulecmd;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.campaign.TextPanelAPI;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.ui.LabelAPI;
import com.fs.starfarer.api.util.Misc;
import com.fs.starfarer.api.impl.campaign.rulecmd.BaseCommandPlugin;

import java.awt.Color;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@SuppressWarnings("unused")
public class sms_cAddMarkupText extends BaseCommandPlugin {
    @Override
    public boolean execute(String ruleId, InteractionDialogAPI dialog, List<Misc.Token> params, Map<String, MemoryAPI> memoryMap) {
        if (dialog == null || params.isEmpty()) return false;

        String encoded = params.get(0).getString(memoryMap);
        Markup markup = decode(encoded);
        StringBuilder text = new StringBuilder();
        List<Color> highlightColors = new ArrayList<>();
        List<String> highlightedText = new ArrayList<>();
        for (Segment segment : markup.segments()) {
            String value = Global.getSector().getRules().performTokenReplacement(
                    ruleId, segment.text(), dialog.getInteractionTarget(), memoryMap);
            if (value == null) value = "";
            text.append(value);
            if (segment.color() != null && !value.isEmpty()) {
                highlightColors.add(segment.color());
                highlightedText.add(value);
            }
        }

        TextPanelAPI textPanel = dialog.getTextPanel();
        if ("insignia".equals(markup.font())) {
            textPanel.setFontInsignia();
        } else if ("orbitron".equals(markup.font())) {
            textPanel.setFontOrbitron();
        } else if ("victor".equals(markup.font())) {
            textPanel.setFontVictor();
        } else if ("small_insignia".equals(markup.font())) {
            textPanel.setFontSmallInsignia();
        } else if (markup.font() != null) {
            throw invalidPayload();
        }

        LabelAPI label = textPanel.addPara(text.toString());
        if (markup.italic()) label.italicize();
        if (!highlightColors.isEmpty()) {
            Color[] colors = highlightColors.toArray(new Color[0]);
            textPanel.highlightInLastPara(colors[colors.length - 1], highlightedText.toArray(new String[0]));
            textPanel.setHighlightColorsInLastPara(colors);
        }
        return true;
    }

    private static Markup decode(String encoded) {
        byte[] bytes = decodeHex(encoded);
        try {
            ByteBuffer input = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN);
            if (input.remaining() < 4) throw invalidPayload();
            int version = input.getInt();
            String font = null;
            boolean italic = false;
            int count;
            if (version == 1) {
                if (input.remaining() < 4) throw invalidPayload();
                count = input.getInt();
            } else if (version == 2) {
                if (input.remaining() < 6) throw invalidPayload();
                font = fontFromCode(input.get() & 0xff);
                int italicFlag = input.get() & 0xff;
                if (italicFlag > 1) throw invalidPayload();
                italic = italicFlag == 1;
                count = input.getInt();
            } else {
                throw invalidPayload();
            }
            if (count < 0 || count > input.remaining() / 5) throw invalidPayload();

            List<Segment> segments = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                if (!input.hasRemaining()) throw invalidPayload();
                int colorFlag = input.get() & 0xff;
                if (colorFlag > 1) throw invalidPayload();
                Color color = colorFlag == 0 ? null : new Color(input.getInt(), true);
                if (input.remaining() < 4) throw invalidPayload();
                int length = input.getInt();
                if (length < 0 || length > input.remaining()) throw invalidPayload();
                byte[] text = new byte[length];
                input.get(text);
                segments.add(new Segment(new String(text, StandardCharsets.UTF_8), color));
            }
            if (input.hasRemaining()) throw invalidPayload();
            return new Markup(font, italic, segments);
        } catch (RuntimeException e) {
            if (e instanceof IllegalArgumentException) throw e;
            throw invalidPayload();
        }
    }

    private static String fontFromCode(int code) {
        return switch (code) {
            case 0 -> null;
            case 1 -> "insignia";
            case 2 -> "orbitron";
            case 3 -> "victor";
            case 4 -> "small_insignia";
            default -> throw invalidPayload();
        };
    }

    private static byte[] decodeHex(String encoded) {
        if ((encoded.length() & 1) != 0) throw invalidPayload();
        byte[] bytes = new byte[encoded.length() / 2];
        for (int i = 0; i < encoded.length(); i += 2) {
            int high = Character.digit(encoded.charAt(i), 16);
            int low = Character.digit(encoded.charAt(i + 1), 16);
            if (high < 0 || low < 0) throw invalidPayload();
            bytes[i / 2] = (byte) ((high << 4) | low);
        }
        return bytes;
    }

    private static IllegalArgumentException invalidPayload() {
        return new IllegalArgumentException("Invalid encoded story markup");
    }

    private record Markup(String font, boolean italic, List<Segment> segments) {}
    private record Segment(String text, Color color) {}
}