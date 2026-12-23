package ru.livingmind.brain;

import java.util.*;

/** Небольшой JSON без внешних библиотек. */
public final class Json {
    public static String write(Object o) {
        StringBuilder sb = new StringBuilder();
        write(o, sb);
        return sb.toString();
    }

    private static void write(Object o, StringBuilder sb) {
        if (o == null || o instanceof Number || o instanceof Boolean) sb.append(o);
        else if (o instanceof Map<?, ?> m) {
            sb.append('{');
            String sep = "";
            for (var e : m.entrySet()) {
                sb.append(sep); write(String.valueOf(e.getKey()), sb); sb.append(':'); write(e.getValue(), sb);
                sep = ",";
            }
            sb.append('}');
        } else if (o instanceof List<?> l) {
            sb.append('[');
            String sep = "";
            for (Object v : l) { sb.append(sep); write(v, sb); sep = ","; }
            sb.append(']');
        } else {
            sb.append('"');
            for (char c : o.toString().toCharArray()) {
                if (c == '"' || c == '\\') sb.append('\\').append(c);
                else if (c < 32) sb.append(String.format("\\u%04x", (int) c));
                else sb.append(c);
            }
            sb.append('"');
        }
    }

    private final String s;
    private int i;
    private Json(String s) { this.s = s; }

    public static Object parse(String text) {
        Json p = new Json(text);
        Object v = p.value();
        p.space();
        if (p.i != text.length()) throw new IllegalArgumentException("лишние данные в JSON");
        return v;
    }

    private void space() { while (i < s.length() && Character.isWhitespace(s.charAt(i))) i++; }

    private boolean eat(char c) {
        space();
        if (i < s.length() && s.charAt(i) == c) { i++; return true; }
        return false;
    }

    private void expect(char c) { if (!eat(c)) throw new IllegalArgumentException("ожидался " + c + " в позиции " + i); }

    private Object value() {
        space();
        if (eat('{')) {
            Map<String, Object> m = new LinkedHashMap<>();
            if (eat('}')) return m;
            do { space(); expect('"'); String k = string(); expect(':'); m.put(k, value()); } while (eat(','));
            expect('}');
            return m;
        }
        if (eat('[')) {
            List<Object> l = new ArrayList<>();
            if (eat(']')) return l;
            do l.add(value()); while (eat(','));
            expect(']');
            return l;
        }
        if (eat('"')) return string();
        int start = i;
        while (i < s.length() && ",}] \n\r\t".indexOf(s.charAt(i)) < 0) i++;
        String t = s.substring(start, i);
        if (t.equals("null")) return null;
        if (t.equals("true") || t.equals("false")) return Boolean.valueOf(t);
        if (t.contains(".") || t.contains("E") || t.contains("e")) return Double.valueOf(t);
        return Long.valueOf(t);
    }

    private String string() {
        StringBuilder sb = new StringBuilder();
        while (true) {
            char c = s.charAt(i++);
            if (c == '"') return sb.toString();
            if (c == '\\') {
                c = s.charAt(i++);
                if (c == 'u') { c = (char) Integer.parseInt(s.substring(i, i + 4), 16); i += 4; }
            }
            sb.append(c);
        }
    }
}
