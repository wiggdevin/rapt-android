package com.zerosum.raptcards;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;

/** Strict {@code %XX} coding of UTF-8 text. A literal {@code +} stays a plus sign. */
final class PercentCoding {

    private static final String UNRESERVED = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-._~";
    private static final char[] HEX = "0123456789ABCDEF".toCharArray();

    private PercentCoding() {}

    /** @return the decoded text, or {@code null} for a malformed escape, non-ASCII input or bad UTF-8. */
    static String decode(String text) {
        final ByteArrayOutputStream out = new ByteArrayOutputStream(text.length());
        for (int i = 0; i < text.length(); i++) {
            final char c = text.charAt(i);
            if (c > 0x7E) {
                return null;
            }
            if (c != '%') {
                out.write(c);
                continue;
            }
            if (i + 2 >= text.length()) {
                return null;
            }
            final int high = hex(text.charAt(i + 1));
            final int low = hex(text.charAt(i + 2));
            if (high < 0 || low < 0) {
                return null;
            }
            out.write((high << 4) | low);
            i += 2;
        }
        try {
            // A fresh decoder reports malformed input instead of replacing it.
            return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(out.toByteArray())).toString();
        } catch (CharacterCodingException e) {
            return null;
        }
    }

    static String encode(String text) {
        final StringBuilder out = new StringBuilder();
        for (byte b : text.getBytes(StandardCharsets.UTF_8)) {
            final int value = b & 0xFF;
            if (UNRESERVED.indexOf(value) >= 0) {
                out.append((char) value);
            } else {
                out.append('%').append(HEX[value >> 4]).append(HEX[value & 0xF]);
            }
        }
        return out.toString();
    }

    private static int hex(char c) {
        if (c >= '0' && c <= '9') {
            return c - '0';
        }
        if (c >= 'a' && c <= 'f') {
            return c - 'a' + 10;
        }
        if (c >= 'A' && c <= 'F') {
            return c - 'A' + 10;
        }
        return -1;
    }
}
