package com.eventstamp.core.json;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Small dependency-free JSON codec shared by storage and plugin messages.
 */
public class SimpleJson {

    public static String stringify(Object obj) {
        StringBuilder sb = new StringBuilder();
        serialize(obj, sb);
        return sb.toString();
    }

    private static void serialize(Object obj, StringBuilder sb) {
        if (obj == null) {
            sb.append("null");
        } else if (obj instanceof String) {
            escapeString((String) obj, sb);
        } else if (obj instanceof Number || obj instanceof Boolean) {
            if ((obj instanceof Double && !Double.isFinite((Double) obj))
                    || (obj instanceof Float && !Float.isFinite((Float) obj))) {
                throw new IllegalArgumentException("JSON numbers must be finite");
            }
            sb.append(obj.toString());
        } else if (obj instanceof Map) {
            sb.append("{");
            Map<?, ?> map = (Map<?, ?>) obj;
            boolean first = true;
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                if (!first) sb.append(",");
                escapeString(String.valueOf(entry.getKey()), sb);
                sb.append(":");
                serialize(entry.getValue(), sb);
                first = false;
            }
            sb.append("}");
        } else if (obj instanceof Iterable) {
            sb.append("[");
            boolean first = true;
            for (Object item : (Iterable<?>) obj) {
                if (!first) sb.append(",");
                serialize(item, sb);
                first = false;
            }
            sb.append("]");
        } else if (obj.getClass().isArray()) {
            sb.append("[");
            int len = java.lang.reflect.Array.getLength(obj);
            for (int i = 0; i < len; i++) {
                if (i > 0) sb.append(",");
                serialize(java.lang.reflect.Array.get(obj, i), sb);
            }
            sb.append("]");
        } else {
            escapeString(obj.toString(), sb);
        }
    }

    private static void escapeString(String s, StringBuilder sb) {
        sb.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"': sb.append("\\\""); break;
                case '\\': sb.append("\\\\"); break;
                case '\b': sb.append("\\b"); break;
                case '\f': sb.append("\\f"); break;
                case '\n': sb.append("\\n"); break;
                case '\r': sb.append("\\r"); break;
                case '\t': sb.append("\\t"); break;
                default:
                    if (c < 32 || c >= 127) {
                        sb.append("\\u");
                        for (int shift = 12; shift >= 0; shift -= 4) {
                            sb.append(Character.forDigit((c >> shift) & 15, 16));
                        }
                    } else {
                        sb.append(c);
                    }
            }
        }
        sb.append('"');
    }

    public static Object parse(String json) {
        JsonParser parser = new JsonParser(json);
        Object value = parser.parseValue(0);
        parser.skipWhitespace();
        if (parser.pos != json.length()) throw parser.error("Trailing content");
        return value;
    }

    @SuppressWarnings("unchecked")
    public static Map<String, Object> parseObject(String json) {
        Object val = parse(json);
        if (val instanceof Map) {
            return (Map<String, Object>) val;
        }
        throw new IllegalArgumentException("Expected JSON object, got: " + (val == null ? "null" : val.getClass().getName()));
    }

    @SuppressWarnings("unchecked")
    public static List<Object> parseArray(String json) {
        Object val = parse(json);
        if (val instanceof List) {
            return (List<Object>) val;
        }
        throw new IllegalArgumentException("Expected JSON array, got: " + (val == null ? "null" : val.getClass().getName()));
    }

    private static class JsonParser {
        private static final Pattern NUMBER = Pattern.compile("-?(?:0|[1-9][0-9]*)(?:\\.[0-9]+)?(?:[eE][+-]?[0-9]+)?");
        private final String src;
        private int pos = 0;

        JsonParser(String src) {
            this.src = src;
        }

        private IllegalArgumentException error(String message) {
            return new IllegalArgumentException(message + " at position " + pos);
        }

        private void skipWhitespace() {
            while (pos < src.length() && " \t\r\n".indexOf(src.charAt(pos)) >= 0) {
                pos++;
            }
        }

        private boolean take(char c) {
            skipWhitespace();
            if (pos == src.length() || src.charAt(pos) != c) return false;
            pos++;
            return true;
        }

        Object parseValue(int depth) {
            if (depth > 64) throw error("JSON nesting too deep");
            skipWhitespace();
            if (pos == src.length()) throw error("Expected value");
            char c = src.charAt(pos);
            if (c == '{') return parseObject(depth + 1);
            if (c == '[') return parseArray(depth + 1);
            if (c == '"') return parseString();
            if (src.startsWith("true", pos)) { pos += 4; return Boolean.TRUE; }
            if (src.startsWith("false", pos)) { pos += 5; return Boolean.FALSE; }
            if (src.startsWith("null", pos)) { pos += 4; return null; }
            return parseNumber();
        }

        Map<String, Object> parseObject(int depth) {
            Map<String, Object> map = new LinkedHashMap<String, Object>();
            pos++; // skip '{'
            if (take('}')) return map;
            do {
                String key = parseString();
                if (map.containsKey(key)) throw error("Duplicate key");
                if (!take(':')) throw error("Expected ':'");
                map.put(key, parseValue(depth));
            } while (take(','));
            if (!take('}')) throw error("Expected '}'");
            return map;
        }

        List<Object> parseArray(int depth) {
            List<Object> list = new ArrayList<Object>();
            pos++; // skip '['
            if (take(']')) return list;
            do {
                list.add(parseValue(depth));
            } while (take(','));
            if (!take(']')) throw error("Expected ']'");
            return list;
        }

        String parseString() {
            if (!take('"')) throw error("Expected string");
            StringBuilder sb = new StringBuilder();
            while (pos < src.length()) {
                char c = src.charAt(pos++);
                if (c == '"') return sb.toString();
                if (c < 32) throw error("Unescaped control character");
                if (c == '\\') {
                    if (pos >= src.length()) throw error("Unterminated escape");
                    char esc = src.charAt(pos++);
                    switch (esc) {
                        case '"': sb.append('"'); break;
                        case '\\': sb.append('\\'); break;
                        case '/': sb.append('/'); break;
                        case 'b': sb.append('\b'); break;
                        case 'f': sb.append('\f'); break;
                        case 'n': sb.append('\n'); break;
                        case 'r': sb.append('\r'); break;
                        case 't': sb.append('\t'); break;
                        case 'u':
                            if (src.length() - pos < 4) throw error("Incomplete Unicode escape");
                            int code = 0;
                            for (int i = 0; i < 4; i++) {
                                char digit = src.charAt(pos++);
                                int value = Character.digit(digit, 16);
                                if (digit > 127 || value < 0) throw error("Invalid Unicode escape");
                                code = code * 16 + value;
                            }
                            sb.append((char) code);
                            break;
                        default: throw error("Invalid escape");
                    }
                } else {
                    sb.append(c);
                }
            }
            throw error("Unterminated string");
        }

        Number parseNumber() {
            Matcher number = NUMBER.matcher(src).region(pos, src.length());
            if (!number.lookingAt()) throw error("Expected value");
            pos = number.end();
            String s = number.group();
            if (s.contains(".") || s.contains("e") || s.contains("E")) return new BigDecimal(s);
            try {
                long n = Long.parseLong(s);
                if (n >= Integer.MIN_VALUE && n <= Integer.MAX_VALUE) return (int) n;
                return n;
            } catch (NumberFormatException largeInteger) {
                return new BigInteger(s);
            }
        }
    }
}
