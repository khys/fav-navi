package io.github.khys.favnavi;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Export/import format for registered places, as plain JSON:
 * {"app":"io.github.khys.favnavi","formatVersion":1,
 *  "handoffMethod":"A","probeMode":"distance",
 *  "places":[{"name":..,"address":..,"category":..,"lat":..,"lon":..}]}
 * A bare places array (the SharedPreferences shape) is also accepted.
 *
 * Written without org.json so the logic tests can run it on the JVM
 * (android.jar's org.json is a stub). The parser is a small tolerant
 * JSON reader: unknown fields are skipped, entries without a usable
 * name/coordinate pair are dropped and counted.
 */
public final class PlaceJson {
    private PlaceJson() {
    }

    public static final class ImportResult {
        public final List<FavPlace> places = new ArrayList<>();
        public int skipped;
        public String handoffMethod; // null when absent/invalid
        public String probeMode;     // null when absent/invalid
    }

    public static String export(List<FavPlace> places, String handoffMethod,
                                String probeMode) {
        StringBuilder sb = new StringBuilder();
        sb.append("{\n  \"app\": \"io.github.khys.favnavi\",\n");
        sb.append("  \"formatVersion\": 1,\n");
        if (Settings.isHandoffMethod(handoffMethod)) {
            sb.append("  \"handoffMethod\": \"").append(handoffMethod).append("\",\n");
        }
        if (Settings.isProbeMode(probeMode)) {
            sb.append("  \"probeMode\": \"").append(probeMode).append("\",\n");
        }
        sb.append("  \"places\": [");
        for (int i = 0; i < places.size(); i++) {
            FavPlace p = places.get(i);
            if (i > 0) {
                sb.append(',');
            }
            sb.append("\n    {\"name\": ").append(quote(p.name))
                    .append(", \"address\": ").append(quote(p.address))
                    .append(", \"category\": ").append(quote(p.category))
                    .append(", \"lat\": ").append(p.lat)
                    .append(", \"lon\": ").append(p.lon).append('}');
        }
        sb.append(places.isEmpty() ? "]\n}\n" : "\n  ]\n}\n");
        return sb.toString();
    }

    static String quote(String value) {
        StringBuilder sb = new StringBuilder("\"");
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '"': sb.append("\\\""); break;
                case '\\': sb.append("\\\\"); break;
                case '\n': sb.append("\\n"); break;
                case '\r': sb.append("\\r"); break;
                case '\t': sb.append("\\t"); break;
                case '\b': sb.append("\\b"); break;
                case '\f': sb.append("\\f"); break;
                default:
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
            }
        }
        return sb.append('"').toString();
    }

    /** Parses export text; throws IllegalArgumentException on bad JSON. */
    public static ImportResult parse(String text) {
        Object root = new Parser(text == null ? "" : text).parseValue();
        ImportResult result = new ImportResult();
        List<?> entries;
        if (root instanceof List) {
            entries = (List<?>) root;
        } else if (root instanceof Map) {
            Map<?, ?> map = (Map<?, ?>) root;
            Object handoff = map.get("handoffMethod");
            if (handoff instanceof String
                    && Settings.isHandoffMethod((String) handoff)) {
                result.handoffMethod = (String) handoff;
            }
            Object probe = map.get("probeMode");
            if (probe instanceof String && Settings.isProbeMode((String) probe)) {
                result.probeMode = (String) probe;
            }
            Object places = map.get("places");
            if (!(places instanceof List)) {
                throw new IllegalArgumentException("places 配列がありません");
            }
            entries = (List<?>) places;
        } else {
            throw new IllegalArgumentException("JSONの形式が違います");
        }
        for (Object entry : entries) {
            FavPlace place = toPlace(entry);
            if (place == null) {
                result.skipped++;
            } else {
                result.places.add(place);
            }
        }
        return result;
    }

    private static FavPlace toPlace(Object entry) {
        if (!(entry instanceof Map)) {
            return null;
        }
        Map<?, ?> map = (Map<?, ?>) entry;
        Object name = map.get("name");
        Object lat = map.get("lat");
        Object lon = map.get("lon");
        if (!(name instanceof String) || ((String) name).trim().isEmpty()
                || !(lat instanceof Number) || !(lon instanceof Number)) {
            return null;
        }
        double la = ((Number) lat).doubleValue();
        double lo = ((Number) lon).doubleValue();
        if (la < -90 || la > 90 || lo < -180 || lo > 180) {
            return null;
        }
        return new FavPlace((String) name, stringOrEmpty(map.get("address")),
                stringOrEmpty(map.get("category")), la, lo);
    }

    private static String stringOrEmpty(Object value) {
        return value instanceof String ? (String) value : "";
    }

    /** Minimal JSON reader producing Map/List/String/Double/Boolean/null. */
    private static final class Parser {
        private final String text;
        private int pos;

        Parser(String text) {
            this.text = text;
        }

        Object parseValue() {
            Object value = value();
            skipWhitespace();
            if (pos != text.length()) {
                throw error("末尾に余分な文字");
            }
            return value;
        }

        private IllegalArgumentException error(String what) {
            return new IllegalArgumentException(what + " (位置 " + pos + ")");
        }

        private void skipWhitespace() {
            while (pos < text.length()) {
                char c = text.charAt(pos);
                if (c == ' ' || c == '\t' || c == '\n' || c == '\r') {
                    pos++;
                } else {
                    return;
                }
            }
        }

        private char peek() {
            skipWhitespace();
            if (pos >= text.length()) {
                throw error("途中で終わっています");
            }
            return text.charAt(pos);
        }

        private Object value() {
            char c = peek();
            switch (c) {
                case '{': return object();
                case '[': return array();
                case '"': return string();
                case 't': expect("true"); return Boolean.TRUE;
                case 'f': expect("false"); return Boolean.FALSE;
                case 'n': expect("null"); return null;
                default: return number();
            }
        }

        private void expect(String literal) {
            if (!text.startsWith(literal, pos)) {
                throw error("不正な値");
            }
            pos += literal.length();
        }

        private Map<String, Object> object() {
            Map<String, Object> map = new LinkedHashMap<>();
            pos++; // {
            if (peek() == '}') {
                pos++;
                return map;
            }
            while (true) {
                if (peek() != '"') {
                    throw error("キーは文字列のはず");
                }
                String key = string();
                if (peek() != ':') {
                    throw error(": がありません");
                }
                pos++;
                map.put(key, value());
                char next = peek();
                if (next == ',') {
                    pos++;
                } else if (next == '}') {
                    pos++;
                    return map;
                } else {
                    throw error(", か } のはず");
                }
            }
        }

        private List<Object> array() {
            List<Object> list = new ArrayList<>();
            pos++; // [
            if (peek() == ']') {
                pos++;
                return list;
            }
            while (true) {
                list.add(value());
                char next = peek();
                if (next == ',') {
                    pos++;
                } else if (next == ']') {
                    pos++;
                    return list;
                } else {
                    throw error(", か ] のはず");
                }
            }
        }

        private String string() {
            pos++; // opening quote
            StringBuilder sb = new StringBuilder();
            while (pos < text.length()) {
                char c = text.charAt(pos++);
                if (c == '"') {
                    return sb.toString();
                }
                if (c == '\\') {
                    if (pos >= text.length()) {
                        break;
                    }
                    char esc = text.charAt(pos++);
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
                            if (pos + 4 > text.length()) {
                                throw error("\\u が途中で終わっています");
                            }
                            sb.append((char) Integer.parseInt(
                                    text.substring(pos, pos + 4), 16));
                            pos += 4;
                            break;
                        default:
                            throw error("不正なエスケープ");
                    }
                } else {
                    sb.append(c);
                }
            }
            throw error("文字列が閉じていません");
        }

        private Double number() {
            int start = pos;
            while (pos < text.length()
                    && "-+0123456789.eE".indexOf(text.charAt(pos)) >= 0) {
                pos++;
            }
            if (start == pos) {
                throw error("不正な値");
            }
            try {
                return Double.parseDouble(text.substring(start, pos));
            } catch (NumberFormatException e) {
                throw error("不正な数値");
            }
        }
    }
}
