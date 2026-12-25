package rulescompiler;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

public final class MarkupEncoding {
    private static final char[] HEX = "0123456789abcdef".toCharArray();

    private MarkupEncoding() {}

    public static String encode(MarkupParser.ParsedText parsed) {
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (DataOutputStream output = new DataOutputStream(bytes)) {
                output.writeByte(fontCode(parsed.font()));
                output.writeBoolean(parsed.italic());
                output.writeInt(parsed.segments().size());
                for (MarkupParser.Segment segment : parsed.segments()) {
                    if (segment.builtInColor() != null) {
                        output.writeByte(segment.builtInColor() == MarkupParser.BuiltInColor.POSITIVE ? 2 : 3);
                    } else if (segment.color() != null) {
                        output.writeByte(1);
                        output.writeInt(segment.color().getRGB());
                    } else {
                        output.writeByte(0);
                    }
                    byte[] text = segment.text().getBytes(StandardCharsets.UTF_8);
                    output.writeInt(text.length);
                    output.write(text);
                }
            }
            return toHex(bytes.toByteArray());
        } catch (IOException e) {
            throw new IllegalStateException("Unable to encode story markup", e);
        }
    }

    private static String toHex(byte[] bytes) {
        char[] encoded = new char[bytes.length * 2];
        for (int i = 0; i < bytes.length; i++) {
            int value = bytes[i] & 0xff;
            encoded[i * 2] = HEX[value >>> 4];
            encoded[i * 2 + 1] = HEX[value & 0x0f];
        }
        return new String(encoded);
    }

    private static int fontCode(String font) {
        if (font == null) return 0;
        return switch (font) {
            case "insignia" -> 1;
            case "orbitron" -> 2;
            case "victor" -> 3;
            case "small_insignia" -> 4;
            default -> throw new IllegalArgumentException("Unsupported story font: " + font);
        };
    }
}