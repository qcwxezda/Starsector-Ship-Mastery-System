package rulescompiler;

import java.awt.Color;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class MarkupParser {
    private static final Pattern TAG = Pattern.compile("<(/?)([A-Za-z][A-Za-z0-9]*)(?:\\s*=\\s*(#[0-9a-fA-F]{6}))?\\s*>");

    private MarkupParser() {}

    public static ParsedText parse(String markup) {
        StringBuilder text = new StringBuilder();
        List<Highlight> highlights = new ArrayList<>();
        List<Segment> segments = new ArrayList<>();
        Deque<Color> colors = new ArrayDeque<>();
        int position = 0;

        while (position < markup.length()) {
            int tagStart = markup.indexOf('<', position);
            if (tagStart < 0) {
                appendText(markup.substring(position), text, highlights, segments, colors);
                break;
            }
            appendText(markup.substring(position, tagStart), text, highlights, segments, colors);

            int tagEnd = markup.indexOf('>', tagStart);
            if (tagEnd < 0) {
                appendText(markup.substring(tagStart), text, highlights, segments, colors);
                break;
            }
            String tagText = markup.substring(tagStart, tagEnd + 1);
            Matcher tag = TAG.matcher(tagText);
            if (!tag.matches()) {
                appendText("<", text, highlights, segments, colors);
                position = tagStart + 1;
                continue;
            }
            if (!"color".equalsIgnoreCase(tag.group(2))) {
                throw new IllegalArgumentException("Unsupported markup tag: " + tagText);
            }

            if ("/".equals(tag.group(1))) {
                if (tag.group(3) != null || colors.isEmpty()) {
                    throw new IllegalArgumentException("Unexpected closing color tag in text");
                }
                colors.pop();
            } else {
                String value = tag.group(3);
                if (value == null) throw new IllegalArgumentException("Color markup must use a six-digit hex color");
                colors.push(Color.decode(value));
            }
            position = tagEnd + 1;
        }

        if (!colors.isEmpty()) throw new IllegalArgumentException("Unclosed color tag in text");
        return new ParsedText(text.toString(), highlights, segments);
    }

    private static void appendText(String value, StringBuilder text, List<Highlight> highlights,
                                   List<Segment> segments, Deque<Color> colors) {
        if (value.isEmpty()) return;
        int start = text.length();
        text.append(value);
        Color color = colors.isEmpty() ? null : colors.peek();
        if (color != null) highlights.add(new Highlight(start, text.length(), color));

        if (!segments.isEmpty() && Objects.equals(segments.get(segments.size() - 1).color(), color)) {
            Segment previous = segments.remove(segments.size() - 1);
            segments.add(new Segment(previous.text() + value, color));
        } else {
            segments.add(new Segment(value, color));
        }
    }

    public record Highlight(int start, int end, Color color) {}
    public record Segment(String text, Color color) {}
    public record ParsedText(String text, List<Highlight> highlights, List<Segment> segments) {}
}