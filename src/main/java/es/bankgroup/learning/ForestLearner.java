package es.bankgroup.learning;

import es.bankgroup.data.DataService.Batch;
import es.bankgroup.data.DataService.PredictionInput;
import es.bankgroup.data.DataService.View;
import es.bankgroup.integration.SmileFrames;
import java.util.List;
import java.util.Objects;
import smile.classification.RandomForest;
import smile.data.DataFrame;
import smile.data.formula.Formula;

/** Random Forest de Smile para la parte C. Recibe la vista FOREST (magnitudes sin escalar). */
public final class ForestLearner implements Learner {

    /** Fijada en ForestCrossValidation (regla de 1 error estándar): 300 árboles, mtry 5, profundidad 8, hoja 5. */
    public static final ForestCrossValidation.Config DEFAULT_CONFIG =
            new ForestCrossValidation.Config("profundidad 8", 300, 0, 8, 5);

    private final ForestCrossValidation.Config config;
    private RandomForest forest;
    private String datasetId;
    private List<String> features;

    public ForestLearner() { this(DEFAULT_CONFIG); }
    ForestLearner(ForestCrossValidation.Config config) { this.config = Objects.requireNonNull(config); }

    @Override public String model() { return "FOREST"; }
    @Override public View view() { return View.FOREST; }
    @Override public String config() {
        return "ntrees=" + config.ntrees() + ", mtry=" + (config.mtry() == 0 ? "sqrt(p)" : config.mtry())
                + ", maxDepth=" + config.maxDepth() + ", nodeSize=" + config.nodeSize() + ", seed=" + ForestExperiment.SEED;
    }
    @Override public boolean trained() { return forest != null; }
    public double oobAccuracy() { checkTrained(); return forest.metrics().accuracy(); }

    @Override public void fit(Batch train) {
        Objects.requireNonNull(train, "Falta el lote de entrenamiento");
        forest = RandomForest.fit(Formula.lhs("deposit"), SmileFrames.labeled(train), config.options());
        datasetId = train.datasetId();
        features = List.copyOf(train.features());
    }

    @Override public double[] predictProba(Batch batch) {
        checkCompatible(batch.datasetId(), batch.features());
        return probabilities(SmileFrames.predictors(batch));
    }

    @Override public double predictProba(PredictionInput input) {
        checkCompatible(input.datasetId(), input.features());
        return probabilities(DataFrame.of(new double[][]{input.x()}, input.features().toArray(String[]::new)))[0];
    }

    private double[] probabilities(DataFrame x) {
        double[] result = new double[x.nrow()];
        double[] posterior = new double[2];
        for (int i = 0; i < result.length; i++) {
            forest.predict(x.get(i), posterior);
            result[i] = posterior[1]; // P(yes=1), como pide el contrato
        }
        return result;
    }

    /** Evita predecir con columnas o con una partición distintas de las usadas al entrenar. */
    private void checkCompatible(String id, List<String> names) {
        checkTrained();
        if (!datasetId.equals(id)) throw new IllegalArgumentException("datasetId distinto del de entrenamiento: " + id);
        if (!features.equals(names)) throw new IllegalArgumentException("Las variables no coinciden con las de entrenamiento");
    }
    private void checkTrained() { if (forest == null) throw new IllegalStateException("El modelo no está entrenado"); }
}
