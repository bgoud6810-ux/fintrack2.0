package fintrack.util;

/**
 * RFC 8259 compliant recursive-descent JSON parser and syntax validator.
 * Validates JSON text (objects, arrays, strings, numbers, booleans, null)
 * without external dependencies.
 */
public final class JsonValidator {

    private JsonValidator() {
        // Utility class
    }

    /**
     * Checks whether the given string is valid RFC 8259 JSON text.
     *
     * @param text string to validate
     * @return true if valid JSON; false if null, empty, or malformed
     */
    public static boolean isValid(String text) {
        if (text == null)
            return false;
        String trimmed = text.trim();
        if (trimmed.isEmpty())
            return false;
        try {
            Parser parser = new Parser(trimmed);
            parser.parseValue();
            parser.skipWhitespace();
            return parser.isAtEnd();
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Validates that the given string is valid RFC 8259 JSON text.
     *
     * @param text string to validate
     * @throws IllegalArgumentException if text is null, empty, or malformed JSON
     */
    public static void validate(String text) {
        if (text == null) {
            throw new IllegalArgumentException("Invalid JSON: text cannot be null");
        }
        String trimmed = text.trim();
        if (trimmed.isEmpty()) {
            throw new IllegalArgumentException("Invalid JSON: text cannot be empty");
        }
        Parser parser = new Parser(trimmed);
        parser.parseValue();
        parser.skipWhitespace();
        if (!parser.isAtEnd()) {
            throw new IllegalArgumentException(
                    "Invalid JSON: Extraneous characters after valid JSON at position " + parser.getPos());
        }
    }

    private static class Parser {
        private final String src;
        private final int len;
        private int pos = 0;

        Parser(String src) {
            this.src = src;
            this.len = src.length();
        }

        int getPos() {
            return pos;
        }

        boolean isAtEnd() {
            return pos >= len;
        }

        char peek() {
            if (pos >= len)
                return '\0';
            return src.charAt(pos);
        }

        char next() {
            char c = peek();
            pos++;
            return c;
        }

        void skipWhitespace() {
            while (pos < len) {
                char c = src.charAt(pos);
                if (c == ' ' || c == '\t' || c == '\n' || c == '\r') {
                    pos++;
                } else {
                    break;
                }
            }
        }

        void parseValue() {
            skipWhitespace();
            if (isAtEnd())
                throw new IllegalArgumentException("Invalid JSON: Unexpected end of input");
            char c = peek();
            switch (c) {
                case '{':
                    parseObject();
                    break;
                case '[':
                    parseArray();
                    break;
                case '"':
                    parseString();
                    break;
                case 't':
                    parseLiteral("true");
                    break;
                case 'f':
                    parseLiteral("false");
                    break;
                case 'n':
                    parseLiteral("null");
                    break;
                case '-':
                case '0':
                case '1':
                case '2':
                case '3':
                case '4':
                case '5':
                case '6':
                case '7':
                case '8':
                case '9':
                    parseNumber();
                    break;
                default:
                    throw new IllegalArgumentException(
                            "Invalid JSON: Unexpected character '" + c + "' at position " + pos);
            }
        }

        void parseObject() {
            next(); // consume '{'
            skipWhitespace();
            if (peek() == '}') {
                next(); // empty object {}
                return;
            }
            while (true) {
                skipWhitespace();
                if (peek() != '"') {
                    throw new IllegalArgumentException(
                            "Invalid JSON: Expected string key in object at position " + pos);
                }
                parseString();
                skipWhitespace();
                if (peek() != ':') {
                    throw new IllegalArgumentException("Invalid JSON: Expected ':' after key at position " + pos);
                }
                next(); // consume ':'
                parseValue();
                skipWhitespace();
                char c = peek();
                if (c == '}') {
                    next();
                    break;
                } else if (c == ',') {
                    next();
                } else {
                    throw new IllegalArgumentException(
                            "Invalid JSON: Expected ',' or '}' in object at position " + pos);
                }
            }
        }

        void parseArray() {
            next(); // consume '['
            skipWhitespace();
            if (peek() == ']') {
                next(); // empty array []
                return;
            }
            while (true) {
                parseValue();
                skipWhitespace();
                char c = peek();
                if (c == ']') {
                    next();
                    break;
                } else if (c == ',') {
                    next();
                } else {
                    throw new IllegalArgumentException("Invalid JSON: Expected ',' or ']' in array at position " + pos);
                }
            }
        }

        void parseString() {
            next(); // consume '"'
            while (!isAtEnd()) {
                char c = next();
                if (c == '"') {
                    return; // completed string
                }
                if (c == '\\') {
                    if (isAtEnd())
                        throw new IllegalArgumentException("Invalid JSON: Unterminated escape sequence in string");
                    char esc = next();
                    if (esc == '"' || esc == '\\' || esc == '/' || esc == 'b' || esc == 'f' || esc == 'n' || esc == 'r'
                            || esc == 't') {
                        // valid single-character escape
                    } else if (esc == 'u') {
                        // 4 hexadecimal digits
                        for (int i = 0; i < 4; i++) {
                            if (isAtEnd())
                                throw new IllegalArgumentException("Invalid JSON: Incomplete unicode escape in string");
                            char h = next();
                            if (!((h >= '0' && h <= '9') || (h >= 'a' && h <= 'f') || (h >= 'A' && h <= 'F'))) {
                                throw new IllegalArgumentException(
                                        "Invalid JSON: Invalid unicode escape character '" + h + "'");
                            }
                        }
                    } else {
                        throw new IllegalArgumentException(
                                "Invalid JSON: Invalid escape character '\\" + esc + "' in string");
                    }
                } else if (c < 0x20) {
                    throw new IllegalArgumentException(
                            "Invalid JSON: Unescaped control character in string: " + (int) c);
                }
            }
            throw new IllegalArgumentException("Invalid JSON: Unterminated string");
        }

        void parseNumber() {
            int start = pos;
            if (peek() == '-')
                next();
            if (peek() == '0') {
                next();
            } else if (peek() >= '1' && peek() <= '9') {
                while (peek() >= '0' && peek() <= '9')
                    next();
            } else {
                throw new IllegalArgumentException("Invalid JSON: Invalid number syntax at position " + start);
            }

            if (peek() == '.') {
                next();
                if (!(peek() >= '0' && peek() <= '9')) {
                    throw new IllegalArgumentException(
                            "Invalid JSON: Invalid fractional number part at position " + pos);
                }
                while (peek() >= '0' && peek() <= '9')
                    next();
            }

            if (peek() == 'e' || peek() == 'E') {
                next();
                if (peek() == '+' || peek() == '-')
                    next();
                if (!(peek() >= '0' && peek() <= '9')) {
                    throw new IllegalArgumentException("Invalid JSON: Invalid exponent in number at position " + pos);
                }
                while (peek() >= '0' && peek() <= '9')
                    next();
            }
        }

        void parseLiteral(String literal) {
            for (int i = 0; i < literal.length(); i++) {
                if (isAtEnd() || next() != literal.charAt(i)) {
                    throw new IllegalArgumentException(
                            "Invalid JSON: Expected literal '" + literal + "' at position " + (pos - 1));
                }
            }
        }
    }
}
