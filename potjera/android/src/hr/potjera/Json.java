package hr.potjera;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Mini JSON parser + escaping (bez ikakvih vanjskih biblioteka, radi i na starim Androidima). */
public final class Json {
    private final String s;
    private int i;

    private Json(String s) { this.s = s; }

    public static Object parse(String s) {
        if (s == null) return null;
        return new Json(s).vrijednost();
    }

    private void ws() { while (i < s.length() && Character.isWhitespace(s.charAt(i))) i++; }

    private Object vrijednost() {
        ws();
        if (i >= s.length()) return null;
        char c = s.charAt(i);
        if (c == '{') return objekt();
        if (c == '[') return polje();
        if (c == '"') return string();
        if (s.startsWith("true", i)) { i += 4; return Boolean.TRUE; }
        if (s.startsWith("false", i)) { i += 5; return Boolean.FALSE; }
        if (s.startsWith("null", i)) { i += 4; return null; }
        return broj();
    }

    private Map<String, Object> objekt() {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        i++; // {
        ws();
        if (i < s.length() && s.charAt(i) == '}') { i++; return m; }
        while (i < s.length()) {
            ws();
            if (i >= s.length() || s.charAt(i) != '"') break;
            String k = string();
            ws();
            if (i < s.length() && s.charAt(i) == ':') i++;
            m.put(k, vrijednost());
            ws();
            if (i < s.length() && s.charAt(i) == ',') { i++; continue; }
            if (i < s.length() && s.charAt(i) == '}') i++;
            break;
        }
        return m;
    }

    private List<Object> polje() {
        List<Object> l = new ArrayList<Object>();
        i++; // [
        ws();
        if (i < s.length() && s.charAt(i) == ']') { i++; return l; }
        while (i < s.length()) {
            l.add(vrijednost());
            ws();
            if (i < s.length() && s.charAt(i) == ',') { i++; continue; }
            if (i < s.length() && s.charAt(i) == ']') i++;
            break;
        }
        return l;
    }

    private String string() {
        StringBuilder b = new StringBuilder();
        i++; // "
        while (i < s.length()) {
            char c = s.charAt(i++);
            if (c == '"') break;
            if (c == '\\' && i < s.length()) {
                char e = s.charAt(i++);
                if (e == 'n') b.append('\n');
                else if (e == 't') b.append('\t');
                else if (e == 'r') b.append('\r');
                else if (e == 'b') b.append('\b');
                else if (e == 'f') b.append('\f');
                else if (e == 'u' && i + 4 <= s.length()) {
                    try { b.append((char) Integer.parseInt(s.substring(i, i + 4), 16)); } catch (Exception x) {}
                    i += 4;
                } else b.append(e);
            } else b.append(c);
        }
        return b.toString();
    }

    private Object broj() {
        int st = i;
        while (i < s.length() && "+-0123456789.eE".indexOf(s.charAt(i)) >= 0) i++;
        try { return Double.valueOf(s.substring(st, i)); } catch (Exception e) { return null; }
    }

    /** JSON-escape stringa (s navodnicima). */
    public static String esc(String v) {
        if (v == null) return "null";
        StringBuilder b = new StringBuilder(v.length() + 8);
        b.append('"');
        for (int k = 0; k < v.length(); k++) {
            char c = v.charAt(k);
            if (c == '"') b.append("\\\"");
            else if (c == '\\') b.append("\\\\");
            else if (c == '\n') b.append("\\n");
            else if (c == '\r') b.append("\\r");
            else if (c == '\t') b.append("\\t");
            else if (c < 0x20) b.append(String.format("\\u%04x", (int) c));
            else b.append(c);
        }
        b.append('"');
        return b.toString();
    }

    @SuppressWarnings("unchecked")
    public static Map<String, Object> obj(Object o) { return (o instanceof Map) ? (Map<String, Object>) o : null; }

    @SuppressWarnings("unchecked")
    public static List<Object> list(Object o) { return (o instanceof List) ? (List<Object>) o : null; }

    public static String str(Map<String, Object> m, String k, String def) {
        Object v = (m == null) ? null : m.get(k);
        return (v instanceof String) ? (String) v : def;
    }

    public static int num(Map<String, Object> m, String k, int def) {
        Object v = (m == null) ? null : m.get(k);
        if (v instanceof Number) return ((Number) v).intValue();
        if (v instanceof String) { try { return Integer.parseInt(((String) v).trim()); } catch (Exception e) {} }
        return def;
    }

    public static boolean bool(Map<String, Object> m, String k) {
        Object v = (m == null) ? null : m.get(k);
        if (v instanceof Boolean) return ((Boolean) v).booleanValue();
        if (v instanceof Number) return ((Number) v).intValue() != 0;
        return v instanceof String && ((String) v).length() > 0;
    }
}
