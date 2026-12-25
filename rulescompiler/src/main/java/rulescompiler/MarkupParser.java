package rulescompiler;

import java.awt.Color;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class MarkupParser {
    private static final Pattern TAG = Pattern.compile("<(/?)([A-Za-z][A-Za-z0-9]*)(?:\\s*=\\s*([^<>\\s]+))?\\s*>");

    private MarkupParser() {}

    public static ParsedText parse(String markup) {
        StringBuilder text = new StringBuilder();
        List<Highlight> highlights = new ArrayList<>();
        List<Segment> segments = new ArrayList<>();
        Deque<TagFrame> tags = new ArrayDeque<>();
        State state = new State(null, null, false);
        TextStyle textStyle = null;
        int position = 0;

        while (position < markup.length()) {
            int tagStart = markup.indexOf('<', position);
            if (tagStart < 0) {
                textStyle = appendText(markup.substring(position), text, highlights, segments, state, textStyle);
                break;
            }
            textStyle = appendText(markup.substring(position, tagStart), text, highlights, segments, state, textStyle);

            int tagEnd = markup.indexOf('>', tagStart);
            if (tagEnd < 0) {
                textStyle = appendText(markup.substring(tagStart), text, highlights, segments, state, textStyle);
                break;
            }
            String tagText = markup.substring(tagStart, tagEnd + 1);
            Matcher tag = TAG.matcher(tagText);
            if (!tag.matches()) {
                textStyle = appendText("<", text, highlights, segments, state, textStyle);
                position = tagStart + 1;
                continue;
            }
            String name = tag.group(2).toLowerCase(Locale.ROOT);
            String value = tag.group(3);
            if ("/".equals(tag.group(1))) {
                if (value != null || tags.isEmpty() || !tags.peek().name().equals(name)) {
                    throw new IllegalArgumentException("Unexpected closing " + name + " tag in text");
                }
                state = tags.pop().previous();
            } else {
                State next = switch (name) {
                    case "color" -> {
                        if (value == null || !value.matches("#[0-9a-fA-F]{6}")) {
                            throw new IllegalArgumentException("Color markup must use a six-digit hex color");
                        }
                        yield new State(Color.decode(value), state.font(), state.italic());
                    }
                    case "font" -> new State(state.color(), normalizeFont(value), state.italic());
                    case "i", "em" -> {
                        if (value != null) throw new IllegalArgumentException("Italic markup does not take a value");
                        yield new State(state.color(), state.font(), true);
                    }
                    default -> throw new IllegalArgumentException("Unsupported markup tag: " + tagText);
                };
                tags.push(new TagFrame(name, state));
                state = next;
            }
            position = tagEnd + 1;
        }

        if (!tags.isEmpty()) throw new IllegalArgumentException("Unclosed " + tags.peek().name() + " tag in text");
        return new ParsedText(text.toString(), highlights, segments,
                textStyle == null ? null : textStyle.font(), textStyle != null && textStyle.italic());
    }

    private static TextStyle appendText(String value, StringBuilder text, List<Highlight> highlights,
                                        List<Segment> segments, State state, TextStyle currentStyle) {
        if (value.isEmpty()) return currentStyle;
        TextStyle nextStyle = new TextStyle(state.font(), state.italic());
        if (currentStyle != null && !currentStyle.equals(nextStyle)) {
            throw new IllegalArgumentException("Font and italic markup must cover the entire text; inline style spans are unsupported");
        }
        int start = text.length();
        text.append(value);
        Color color = state.color();
        if (color != null) highlights.add(new Highlight(start, text.length(), color));

        if (!segments.isEmpty() && Objects.equals(segments.get(segments.size() - 1).color(), color)) {
            Segment previous = segments.remove(segments.size() - 1);
            segments.add(new Segment(previous.text() + value, color));
        } else {
            segments.add(new Segment(value, color));
        }
        return nextStyle;
    }

    private static String normalizeFont(String value) {
        if (value == null) throw new IllegalArgumentException("Font markup must specify a supported font");
        return switch (value.toLowerCase(Locale.ROOT).replace('-', '_')) {
            case "insignia" -> "insignia";
            case "orbitron" -> "orbitron";
            case "victor" -> "victor";
            case "small_insignia", "smallinsignia" -> "small_insignia";
            default -> throw new IllegalArgumentException("Unsupported story font: " + value
                    + "; use insignia, orbitron, victor, or small_insignia");
        };
    }

    public record Highlight(int start, int end, Color color) {}
    public record Segment(String text, Color color) {}
    public record ParsedText(String text, List<Highlight> highlights, List<Segment> segments, String font, boolean italic) {}

    private record TagFrame(String name, State previous) {}
    private record State(Color color, String font, boolean italic) {}
    private record TextStyle(String font, boolean italic) {}
}