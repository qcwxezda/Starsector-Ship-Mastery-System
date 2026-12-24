package shipmastery.story;

import java.nio.charset.StandardCharsets;

public final class StoryMarkupEncoding {
    private static final char[] HEX = "0123456789abcdef".toCharArray();

    private StoryMarkupEncoding() {}

    public static String encode(String text) {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        char[] encoded = new char[bytes.length * 2];
        for (int i = 0; i < bytes.length; i++) {
            int value = bytes[i] & 0xff;
            encoded[i * 2] = HEX[value >>> 4];
            encoded[i * 2 + 1] = HEX[value & 0x0f];
        }
        return new String(encoded);
    }

    public static String decode(String encoded) {
        if ((encoded.length() & 1) != 0) {
            throw new IllegalArgumentException("Invalid encoded story markup");
        }

        byte[] bytes = new byte[encoded.length() / 2];
        for (int i = 0; i < encoded.length(); i += 2) {
            int high = Character.digit(encoded.charAt(i), 16);
            int low = Character.digit(encoded.charAt(i + 1), 16);
            if (high < 0 || low < 0) throw new IllegalArgumentException("Invalid encoded story markup");
            bytes[i / 2] = (byte) ((high << 4) | low);
        }
        return new String(bytes, StandardCharsets.UTF_8);
    }
}