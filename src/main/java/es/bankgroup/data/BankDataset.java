package es.bankgroup.data;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.util.*;

/** Lectura estricta del CSV, aunque el fichero tenga extensión .xls. Nunca escribe en el origen. */
public final class BankDataset {
    public static final List<String> COLUMNS = List.of("age", "job", "marital", "education", "default", "balance", "housing", "loan", "contact", "day", "month", "duration", "campaign", "pdays", "previous", "poutcome", "deposit");
    public static final List<String> INPUTS = List.of("age", "job", "marital", "education", "default", "balance", "housing", "loan", "pdays", "previous", "poutcome");
    public static final String EXPECTED_SHA256 = "c25bf6ac8ef9e37119427fce9a32923baf57cb466ca27b34b2c930e88035d2fe";
    public record Row(int id, Map<String, String> values, int label) implements Serializable {
        public Row { values = Map.copyOf(values); }
    }
    private final List<Row> rows;
    private final String hash;
    private BankDataset(List<Row> rows, String hash) { this.rows = List.copyOf(rows); this.hash = hash; }
    public List<Row> rows() { return rows; }
    public String hash() { return hash; }

    public static BankDataset load(Path path) throws IOException {
        byte[] bytes = Files.readAllBytes(path);
        String hash;
        try { hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)); }
        catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
        List<Row> rows = new ArrayList<>();
        Set<List<String>> seen = new HashSet<>();
        try (BufferedReader reader = new BufferedReader(new StringReader(new String(bytes, StandardCharsets.UTF_8)))) {
            String header = reader.readLine();
            if (header == null || !parse(header.replace("\uFEFF", "")).equals(COLUMNS)) throw new IOException("Cabecera incorrecta: se esperan las 17 columnas originales, en su orden.");
            String line;
            while ((line = reader.readLine()) != null) {
                int id = rows.size() + 1; // Uno = primer registro, sin contar cabecera.
                List<String> fields = parse(line);
                if (fields.size() != COLUMNS.size()) throw new IOException("Registro " + id + ": número de columnas incorrecto.");
                Map<String, String> values = new LinkedHashMap<>();
                for (int i = 0; i < fields.size(); i++) {
                    if (fields.get(i).isBlank() || !fields.get(i).equals(fields.get(i).strip())) throw new IOException("Registro " + id + ": campo vacío o con espacios exteriores.");
                    values.put(COLUMNS.get(i), fields.get(i));
                }
                try {
                    validateInputs(values);
                    range(values, "day", 1, 31); range(values, "duration", 0, Integer.MAX_VALUE); range(values, "campaign", 1, Integer.MAX_VALUE);
                    if (!Set.of("jan","feb","mar","apr","may","jun","jul","aug","sep","oct","nov","dec").contains(values.get("month"))) throw new IllegalArgumentException("Mes inválido");
                    if (!Set.of("cellular","telephone","unknown").contains(values.get("contact"))) throw new IllegalArgumentException("Canal inválido");
                    if (!Set.of("yes", "no").contains(values.get("deposit"))) throw new IllegalArgumentException("Objetivo inválido");
                } catch (IllegalArgumentException e) { throw new IOException("Registro " + id + ": " + e.getMessage(), e); }
                if (!seen.add(List.copyOf(fields))) throw new IOException("Registro duplicado: " + id + ". Revisar antes de particionar.");
                rows.add(new Row(id, values, values.get("deposit").equals("yes") ? 1 : 0));
            }
        }
        if (rows.isEmpty()) throw new IOException("Dataset sin registros");
        return new BankDataset(rows, hash);
    }

    public static void validateInputs(Map<String, String> v) {
        for (String name : INPUTS) if (!v.containsKey(name) || v.get(name) == null || v.get(name).isBlank()) throw new IllegalArgumentException("Falta " + name);
        range(v, "age", 18, 120); integer(v, "balance"); range(v, "pdays", -1, Integer.MAX_VALUE); range(v, "previous", 0, Integer.MAX_VALUE);
        if ((integer(v, "pdays") == -1) != (integer(v, "previous") == 0)) throw new IllegalArgumentException("Historial incompatible: pdays=-1 debe coincidir con previous=0");
        for (String name : List.of("default", "housing", "loan")) if (!Set.of("yes", "no").contains(v.get(name))) throw new IllegalArgumentException(name + " debe ser yes/no");
        if (integer(v, "previous") == 0 && !v.get("poutcome").equals("unknown")) throw new IllegalArgumentException("Sin campaña previa, poutcome debe ser unknown");
    }
    public static int integer(Map<String, String> v, String name) {
        try { return Integer.parseInt(v.get(name)); }
        catch (RuntimeException e) { throw new IllegalArgumentException(name + " debe ser entero", e); }
    }
    private static void range(Map<String, String> v, String name, int min, int max) {
        int x = integer(v, name); if (x < min || x > max) throw new IllegalArgumentException(name + " fuera de rango");
    }
    // Soporta comas dentro de campos entrecomillados y comillas escapadas. No admite campos multilínea.
    static List<String> parse(String line) throws IOException {
        List<String> result = new ArrayList<>(); StringBuilder value = new StringBuilder();
        boolean quoted = false, closed = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (quoted) {
                if (c == '"') {
                    if (i + 1 < line.length() && line.charAt(i + 1) == '"') { value.append('"'); i++; }
                    else { quoted = false; closed = true; }
                } else value.append(c);
            } else if (c == ',') { result.add(value.toString()); value.setLength(0); closed = false; }
            else if (c == '"' && value.isEmpty() && !closed) quoted = true;
            else if (closed || c == '"') throw new IOException("CSV mal entrecomillado");
            else value.append(c);
        }
        if (quoted) throw new IOException("Campo entrecomillado sin cerrar; no se admiten saltos de línea internos");
        result.add(value.toString()); return result;
    }
}
