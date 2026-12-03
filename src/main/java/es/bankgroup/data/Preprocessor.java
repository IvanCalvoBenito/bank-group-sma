package es.bankgroup.data;

import java.io.Serializable;
import java.util.*;
import static es.bankgroup.data.BankDataset.*;

/** Estado ajustado exclusivamente sobre entrenamiento; transform no aprende ni modifica el estado. */
public final class Preprocessor implements Serializable {
    private static final long serialVersionUID = 1L;
    private static final String UNSEEN = "__UNSEEN__";
    private static final List<String> CATEGORICAL = List.of("job", "marital", "education", "poutcome");
    private final Map<String, List<String>> levels;
    private final List<String> names;
    private final double[] mean, scale;
    private Preprocessor(Map<String, List<String>> levels, List<String> names, double[] mean, double[] scale) {
        this.levels = Collections.unmodifiableMap(new LinkedHashMap<>(levels)); this.names = List.copyOf(names); this.mean = mean.clone(); this.scale = scale.clone();
    }
    public static Preprocessor fit(List<Row> training) {
        if (training.isEmpty()) throw new IllegalArgumentException("Entrenamiento vacío");
        Map<String, List<String>> levels = new LinkedHashMap<>();
        List<String> names = new ArrayList<>(List.of("age", "balance", "pdays_value", "previous", "had_previous_contact", "default", "housing", "loan"));
        for (String c : CATEGORICAL) {
            TreeSet<String> values = new TreeSet<>();
            for (Row r : training) { validateInputs(r.values()); values.add(category(r.values(), c)); }
            if (values.contains(UNSEEN)) throw new IllegalArgumentException("Categoría reservada " + UNSEEN);
            List<String> ordered = new ArrayList<>(values); ordered.add(UNSEEN); levels.put(c, List.copyOf(ordered));
            for (int j = 1; j < ordered.size(); j++) names.add(c + "=" + ordered.get(j));
        }
        // Solo las primeras cuatro columnas son magnitudes numéricas; binarias y one-hot no se escalan.
        double[] mean = new double[4], m2 = new double[4], scale = new double[4]; int n = 0;
        for (Row r : training) {
            double[] x = numeric(r.values()); n++;
            for (int j = 0; j < 4; j++) { double delta = x[j] - mean[j]; mean[j] += delta / n; m2[j] += delta * (x[j] - mean[j]); }
        }
        for (int j = 0; j < 4; j++) { scale[j] = Math.sqrt(m2[j] / n); if (scale[j] == 0) scale[j] = 1; }
        return new Preprocessor(levels, names, mean, scale);
    }
    public List<String> featureNames() { return names; }
    public Map<String, List<String>> levels() { return levels; }
    public double[] means() { return mean.clone(); }
    public double[] scales() { return scale.clone(); }
    public double[] transform(Map<String, String> values, boolean standardized) {
        validateInputs(values);
        double[] x = new double[names.size()]; double[] numeric = numeric(values);
        System.arraycopy(numeric, 0, x, 0, 4);
        if (standardized) for (int j = 0; j < 4; j++) x[j] = (x[j] - mean[j]) / scale[j];
        x[4] = integer(values, "previous") > 0 ? 1 : 0;
        x[5] = values.get("default").equals("yes") ? 1 : 0;
        x[6] = values.get("housing").equals("yes") ? 1 : 0;
        x[7] = values.get("loan").equals("yes") ? 1 : 0;
        int offset = 8;
        for (String c : CATEGORICAL) {
            List<String> list = levels.get(c); String value = category(values, c);
            int index = list.indexOf(value); if (index < 0) index = list.size() - 1;
            if (index > 0) x[offset + index - 1] = 1;
            offset += list.size() - 1;
        }
        return x;
    }
    public double[][] transform(List<Row> rows, boolean standardized) { return rows.stream().map(r -> transform(r.values(), standardized)).toArray(double[][]::new); }
    private static double[] numeric(Map<String, String> v) { return new double[]{integer(v,"age"), integer(v,"balance"), Math.max(0, integer(v,"pdays")), integer(v,"previous")}; }
    private static String category(Map<String, String> v, String c) { return c.equals("poutcome") && integer(v,"previous") == 0 ? "no_previous_campaign" : v.get(c); }
}
