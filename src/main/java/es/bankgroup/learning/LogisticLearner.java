package es.bankgroup.learning;

import es.bankgroup.data.DataService.Batch;
import es.bankgroup.data.DataService.PredictionInput;
import es.bankgroup.data.DataService.View;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import smile.classification.LogisticRegression;

/**
 * Regresión logística binaria de Smile para la parte B.
 * Recibe la vista LOGISTIC: A ya ha hecho el one-hot y la estandarización, así que aquí
 * no se vuelve a preprocesar ni se añade columna de unos (Smile incluye el intercepto).
 */
public final class LogisticLearner implements Learner {

    /** Hiperparámetros de Smile: lambda (regularización L2), tolerancia y máximo de iteraciones. */
    public record Config(String name, double lambda, double tol, int maxIter) {
        LogisticRegression.Options options() { return new LogisticRegression.Options(lambda, tol, maxIter); }
    }

    /**
     * Fijada en LogisticCrossValidation con los 5 pliegues de A (regla de 1 error estándar):
     * lambda=100 es la más regularizada cuya AUC media (0.7063) no es peor que la mejor (0.7091, lambda=10) - 1 SE.
     */
    public static final Config DEFAULT_CONFIG = new Config("lambda 100", 100.0, 1e-5, 500);
    
    
    private final Config config;
    private LogisticRegression.Binomial model;
    private String datasetId;
    private List<String> features;

    public LogisticLearner() { this(DEFAULT_CONFIG); }
    LogisticLearner(Config config) { this.config = Objects.requireNonNull(config); }

    // Nombre con el que D busca este aprendiz en el DF y compara en TrainReport
    @Override public String model() { return "LOGISTIC"; }
    @Override public View view() { return View.LOGISTIC; }
    @Override public String config() {
        return String.format(Locale.ROOT, "lambda=%s, tol=%s, maxIter=%d, umbral=0.5",
                config.lambda(), config.tol(), config.maxIter());
    }
    @Override public boolean trained() { return model != null; }

    @Override public void fit(Batch train) {
        // 1. Comprobar el lote antes de entrenar (no entrenar con datos parciales o mal formados)
        validate(train, true);
        // 2. Entrenar; el modelo anterior solo se sustituye si el ajuste termina bien
        LogisticRegression.Binomial fitted = LogisticRegression.binomial(train.x(), train.y(), config.options());
        // 3. Guardar junto al modelo el dataset y el esquema con los que se ha entrenado
        model = fitted;
        datasetId = train.datasetId();
        features = List.copyOf(train.features());
    }

    @Override public double[] predictProba(Batch batch) {
        validate(batch, false);
        checkCompatible(batch.datasetId(), batch.features());
        double[] result = new double[batch.x().length];
        for (int i = 0; i < result.length; i++)
            result[i] = probability(batch.x()[i]);
        return result;
    }

    @Override public double predictProba(PredictionInput input) {
        Objects.requireNonNull(input, "Falta el cliente transformado");
        checkCompatible(input.datasetId(), input.features());
        checkRow(input.x(), features.size(), "cliente");
        return probability(input.x());
    }

    /** Coeficientes del modelo (p+1 valores; el último es el intercepto). Para interpretar en la memoria. */
    public double[] coefficients() {
        checkTrained();
        return model.coefficients();
    }

    /** P(yes=1): Smile ordena las clases 0 y 1, así que la posición 1 es "yes". */
    private double probability(double[] x) {
        double[] posterior = new double[2];
        model.predict(x, posterior);
        return posterior[1];
    }

    /** Comprobaciones de la guía de A: X no vacía, ancho constante, sin NaN/infinitos, IDs y etiquetas alineados. */
    static void validate(Batch batch, boolean labeled) {
        Objects.requireNonNull(batch, "Falta el lote");
        if (batch.x() == null || batch.x().length == 0) throw new IllegalArgumentException("Lote vacío");
        int n = batch.x().length, p = batch.features().size();
        for (int i = 0; i < n; i++) checkRow(batch.x()[i], p, "fila " + i);
        if (batch.rowIds() == null || batch.rowIds().length != n)
            throw new IllegalArgumentException("El número de IDs no coincide con el de filas");
        if (!labeled) return;
        if (batch.y() == null || batch.y().length != n)
            throw new IllegalArgumentException("Faltan etiquetas o no hay una por fila");
        boolean hasNo = false, hasYes = false;
        for (int label : batch.y()) {
            if (label == 0) hasNo = true;
            else if (label == 1) hasYes = true;
            else throw new IllegalArgumentException("Etiqueta distinta de 0/1: " + label);
        }
        if (!hasNo || !hasYes) throw new IllegalArgumentException("El entrenamiento necesita las dos clases");
    }

    private static void checkRow(double[] row, int width, String where) {
        if (row == null || row.length != width)
            throw new IllegalArgumentException(where + ": dimensión distinta del número de variables (" + width + ")");
        for (double v : row)
            if (!Double.isFinite(v)) throw new IllegalArgumentException(where + ": valor NaN o infinito");
    }

    /** Evita predecir con un dataset o un esquema distintos de los del entrenamiento. */
    private void checkCompatible(String id, List<String> names) {
        checkTrained();
        if (!datasetId.equals(id)) throw new IllegalArgumentException("datasetId distinto del de entrenamiento: " + id);
        if (!features.equals(names)) throw new IllegalArgumentException("Las variables no coinciden con las de entrenamiento");
    }

    private void checkTrained() { if (model == null) throw new IllegalStateException("El modelo no está entrenado"); }
}