package audiolab;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A small JSON reader for one now-playing line.
 * Objects, arrays, strings, numbers, booleans, and null.
 * Nested values are kept so an extra field does not reject the line.
 */
final class JsonLine {
    private JsonLine() {
    }

    static Map<String, Object> parse(String text) {
        if (text == null) {
            throw new IllegalArgumentException("json");
        }
        Parser parser = new Parser(text);
        parser.skipSpace();
        Map<String, Object> object = parser.object();
        parser.skipSpace();
        if (!parser.end()) {
            throw new IllegalArgumentException("json");
        }
        return object;
    }

    private static final class Parser {
        private final String text;
        private int index;

        private Parser(String text) {
            this.text = text;
        }

        private boolean end() {
            return index >= text.length();
        }

        private void skipSpace() {
            while (index < text.length()) {
                char c = text.charAt(index);
                if (c != ' ' && c != '\t' && c != '\n' && c != '\r') {
                    return;
                }
                index++;
            }
        }

        private char peek() {
            if (index >= text.length()) {
                throw new IllegalArgumentException("json");
            }
            return text.charAt(index);
        }

        private void expect(char wanted) {
            if (peek() != wanted) {
                throw new IllegalArgumentException("json");
            }
            index++;
        }

        private Map<String, Object> object() {
            expect('{');
            Map<String, Object> values = new LinkedHashMap<>();
            skipSpace();
            if (peek() == '}') {
                index++;
                return values;
            }
            while (true) {
                skipSpace();
                String key = string();
                skipSpace();
                expect(':');
                skipSpace();
                values.put(key, value());
                skipSpace();
                if (peek() == '}') {
                    index++;
                    return values;
                }
                expect(',');
            }
        }

        private Object value() {
            char c = peek();
            if (c == '"') {
                return string();
            }
            if (c == '{') {
                return object();
            }
            if (c == '[') {
                return array();
            }
            if (c == 't') {
                return keyword("true", Boolean.TRUE);
            }
            if (c == 'f') {
                return keyword("false", Boolean.FALSE);
            }
            if (c == 'n') {
                keyword("null", Boolean.FALSE);
                return null;
            }
            if (c == '-' || (c >= '0' && c <= '9')) {
                return number();
            }
            throw new IllegalArgumentException("json");
        }

        private Object keyword(String word, Object value) {
            if (index + word.length() > text.length()) {
                throw new IllegalArgumentException("json");
            }
            if (!text.startsWith(word, index)) {
                throw new IllegalArgumentException("json");
            }
            index += word.length();
            return value;
        }

        private List<Object> array() {
            expect('[');
            List<Object> values = new ArrayList<>();
            skipSpace();
            if (peek() == ']') {
                index++;
                return values;
            }
            while (true) {
                skipSpace();
                values.add(value());
                skipSpace();
                if (peek() == ']') {
                    index++;
                    return values;
                }
                expect(',');
            }
        }

        private String string() {
            expect('"');
            StringBuilder out = new StringBuilder();
            while (index < text.length()) {
                char c = text.charAt(index);
                index++;
                if (c == '"') {
                    return out.toString();
                }
                if (c == '\\') {
                    if (index >= text.length()) {
                        throw new IllegalArgumentException("json");
                    }
                    char escaped = text.charAt(index);
                    index++;
                    if (escaped == '"' || escaped == '\\' || escaped == '/') {
                        out.append(escaped);
                    } else if (escaped == 'b') {
                        out.append('\b');
                    } else if (escaped == 'f') {
                        out.append('\f');
                    } else if (escaped == 'n') {
                        out.append('\n');
                    } else if (escaped == 'r') {
                        out.append('\r');
                    } else if (escaped == 't') {
                        out.append('\t');
                    } else if (escaped == 'u') {
                        out.append(unicode());
                    } else {
                        throw new IllegalArgumentException("json");
                    }
                } else if (c < 0x20) {
                    throw new IllegalArgumentException("json");
                } else {
                    out.append(c);
                }
            }
            throw new IllegalArgumentException("json");
        }

        private char unicode() {
            if (index + 4 > text.length()) {
                throw new IllegalArgumentException("json");
            }
            int code = 0;
            for (int i = 0; i < 4; i++) {
                char c = text.charAt(index);
                index++;
                code = code << 4;
                if (c >= '0' && c <= '9') {
                    code += c - '0';
                } else if (c >= 'a' && c <= 'f') {
                    code += c - 'a' + 10;
                } else if (c >= 'A' && c <= 'F') {
                    code += c - 'A' + 10;
                } else {
                    throw new IllegalArgumentException("json");
                }
            }
            return (char) code;
        }

        private Double number() {
            int start = index;
            if (peek() == '-') {
                index++;
            }
            if (index >= text.length() || text.charAt(index) < '0' || text.charAt(index) > '9') {
                throw new IllegalArgumentException("json");
            }
            if (text.charAt(index) == '0') {
                index++;
            } else {
                while (index < text.length() && text.charAt(index) >= '0' && text.charAt(index) <= '9') {
                    index++;
                }
            }
            if (index < text.length() && text.charAt(index) == '.') {
                index++;
                if (index >= text.length() || text.charAt(index) < '0' || text.charAt(index) > '9') {
                    throw new IllegalArgumentException("json");
                }
                while (index < text.length() && text.charAt(index) >= '0' && text.charAt(index) <= '9') {
                    index++;
                }
            }
            if (index < text.length() && (text.charAt(index) == 'e' || text.charAt(index) == 'E')) {
                index++;
                if (index < text.length() && (text.charAt(index) == '+' || text.charAt(index) == '-')) {
                    index++;
                }
                if (index >= text.length() || text.charAt(index) < '0' || text.charAt(index) > '9') {
                    throw new IllegalArgumentException("json");
                }
                while (index < text.length() && text.charAt(index) >= '0' && text.charAt(index) <= '9') {
                    index++;
                }
            }
            try {
                return Double.valueOf(text.substring(start, index));
            } catch (NumberFormatException ex) {
                throw new IllegalArgumentException("json");
            }
        }
    }
}
