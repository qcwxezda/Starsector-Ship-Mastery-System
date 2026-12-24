package shipmastery.story;

import java.awt.Color;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class StoryMarkupParser {
    private static final Pattern TAG = Pattern.compile("<(/?)([A-Za-z][A-Za-z0-9]*)(?:\\s*=\\s*(#[0-9a-fA-F]{6}))?\\s*>");

    private StoryMarkupParser() {}

    public static ParsedText parse(String markup) {
        StringBuilder text = new StringBuilder();
        List<Highlight> highlights = new ArrayList<>();
        Deque<Color> colors = new ArrayDeque<>();
        int position = 0;

        while (position < markup.length()) {
            int tagStart = markup.indexOf('<', position);
            if (tagStart < 0) {
                appendText(markup.substring(position), text, highlights, colors);
                break;
            }
            appendText(markup.substring(position, tagStart), text, highlights, colors);

            int tagEnd = markup.indexOf('>', tagStart);
            if (tagEnd < 0) {
                appendText(markup.substring(tagStart), text, highlights, colors);
                break;
            }
            String tagText = markup.substring(tagStart, tagEnd + 1);
            Matcher tag = TAG.matcher(tagText);
            if (!tag.matches()) {
                appendText("<", text, highlights, colors);
                position = tagStart + 1;
                continue;
            }
            if (!"color".equalsIgnoreCase(tag.group(2))) {
                throw new IllegalArgumentException("Unsupported story markup tag: " + tagText);
            }

            if ("/".equals(tag.group(1))) {
                if (tag.group(3) != null || colors.isEmpty()) {
                    throw new IllegalArgumentException("Unexpected closing color tag in story text");
                }
                colors.pop();
            } else {
                String value = tag.group(3);
                if (value == null) throw new IllegalArgumentException("Color markup must use a six-digit hex color");
                colors.push(Color.decode(value));
            }
            position = tagEnd + 1;
        }

        if (!colors.isEmpty()) throw new IllegalArgumentException("Unclosed color tag in story text");
        return new ParsedText(text.toString(), highlights);
    }

    private static void appendText(String value, StringBuilder text, List<Highlight> highlights, Deque<Color> colors) {
        if (value.isEmpty()) return;
        int start = text.length();
        text.append(value);
        if (!colors.isEmpty()) highlights.add(new Highlight(start, text.length(), colors.peek()));
    }

    public record Highlight(int start, int end, Color color) {}
    public record ParsedText(String text, List<Highlight> highlights) {}
}