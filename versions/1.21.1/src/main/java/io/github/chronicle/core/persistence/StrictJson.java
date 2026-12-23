package io.github.chronicle.core.persistence;

import com.google.gson.stream.JsonReader;
import java.io.IOException;
import java.io.Reader;
import java.io.StringReader;

/** RFC 8259 syntax validation before using Minecraft 1.21.1's legacy Gson reader. */
public final class StrictJson {
    private StrictJson() { }

    public static JsonReader reader(Reader input) throws IOException {
        StringBuilder text = new StringBuilder();
        char[] buffer = new char[4096];
        for (int count; (count = input.read(buffer)) != -1;) text.append(buffer, 0, count);
        String source = text.toString();
        new Syntax(source).document();
        JsonReader reader = new JsonReader(new StringReader(source));
        reader.setLenient(false);
        return reader;
    }

    private static final class Syntax {
        private final String source;
        private int cursor;
        Syntax(String source) { this.source = source; }
        void document() throws IOException {
            value(0);
            whitespace();
            if (cursor != source.length()) fail();
        }
        void value(int depth) throws IOException {
            if (depth > 512) fail();
            whitespace();
            if (cursor == source.length()) fail();
            char first = source.charAt(cursor);
            if (first == '"') string();
            else if (first == '{') {
                cursor++; whitespace();
                if (take('}')) return;
                do {
                    whitespace(); string(); whitespace(); require(':'); value(depth + 1); whitespace();
                    if (take('}')) return;
                    require(',');
                } while (true);
            } else if (first == '[') {
                cursor++; whitespace();
                if (take(']')) return;
                do {
                    value(depth + 1); whitespace();
                    if (take(']')) return;
                    require(',');
                } while (true);
            } else if (first == 't') literal("true");
            else if (first == 'f') literal("false");
            else if (first == 'n') literal("null");
            else number();
        }
        void string() throws IOException {
            require('"');
            while (cursor < source.length()) {
                char next = source.charAt(cursor++);
                if (next == '"') return;
                if (next < 0x20) fail();
                if (next == '\\') {
                    if (cursor == source.length()) fail();
                    char escape = source.charAt(cursor++);
                    if (escape == 'u') {
                        for (int i = 0; i < 4; i++) {
                            if (cursor == source.length()) fail();
                            char digit = source.charAt(cursor++);
                            if (!(digit >= '0' && digit <= '9' || digit >= 'a' && digit <= 'f' || digit >= 'A' && digit <= 'F')) fail();
                        }
                    } else if ("\"\\/bfnrt".indexOf(escape) < 0) fail();
                }
            }
            fail();
        }
        void number() throws IOException {
            take('-');
            if (!take('0')) {
                if (cursor == source.length() || source.charAt(cursor) < '1' || source.charAt(cursor) > '9') fail();
                digits();
            }
            if (take('.')) { requireDigit(); digits(); }
            if (take('e') || take('E')) {
                if (!take('+')) take('-');
                requireDigit(); digits();
            }
        }
        void digits() { while (cursor < source.length() && source.charAt(cursor) >= '0' && source.charAt(cursor) <= '9') cursor++; }
        void requireDigit() throws IOException {
            if (cursor == source.length() || source.charAt(cursor) < '0' || source.charAt(cursor) > '9') fail();
        }
        void literal(String expected) throws IOException {
            if (!source.startsWith(expected, cursor)) fail();
            cursor += expected.length();
        }
        void whitespace() {
            while (cursor < source.length() && " \t\r\n".indexOf(source.charAt(cursor)) >= 0) cursor++;
        }
        boolean take(char expected) {
            if (cursor < source.length() && source.charAt(cursor) == expected) { cursor++; return true; }
            return false;
        }
        void require(char expected) throws IOException { if (!take(expected)) fail(); }
        void fail() throws IOException { throw new IOException("Invalid JSON syntax at character " + cursor); }
    }
}
