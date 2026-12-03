package es.bankgroup.learning;

import es.bankgroup.data.DataService.Batch;
import es.bankgroup.data.DataService.PredictionInput;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** Datos sintéticos: yes=1 cuando x0 > 0; x1 es ruido. Así el test no depende del dataset real. */
class LogisticLearnerTest {
    static final List<String> FEATURES = List.of("x0", "x1");
    static final LogisticLearner.Config CONFIG = new LogisticLearner.Config("test", 0.1, 1e-5, 500);

    /** Lote con valores en [-1, 1], ya "estandarizados" como los que entrega A en la vista LOGISTIC. */
    static Batch batch(int n, long seed, boolean labeled) {
        Random random = new Random(seed);
        double[][] x = new double[n][2];
        int[] y = new int[n], ids = new int[n];
        for (int i = 0; i < n; i++) {
            x[i][0] = 2 * random.nextDouble() - 1; x[i][1] = 2 * random.nextDouble() - 1;
            y[i] = x[i][0] > 0 ? 1 : 0; ids[i] = i + 1;
        }
        return new Batch("fixture", labeled ? "train" : "test", FEATURES, ids, x, labeled ? y : null);
    }

    @Test void learnsSimpleRuleAndReturnsProbabilityOfYes() {
        LogisticLearner learner = new LogisticLearner(CONFIG);
        assertFalse(learner.trained());
        learner.fit(batch(300, 1, true));
        assertTrue(learner.trained());
        assertEquals("LOGISTIC", learner.model());

        double high = learner.predictProba(new PredictionInput("fixture", FEATURES, new double[]{0.8, 0.0}));
        double low = learner.predictProba(new PredictionInput("fixture", FEATURES, new double[]{-0.8, 0.0}));
        assertTrue(high > 0.8, "P(yes) alta esperada: " + high);
        assertTrue(low < 0.2, "P(yes) baja esperada: " + low);

        double[] p = learner.predictProba(batch(50, 2, false));
        assertEquals(50, p.length);
        for (double v : p) assertTrue(v >= 0 && v <= 1, "Probabilidad fuera de [0,1]: " + v);
    }

    @Test void coefficientsHaveExpectedSignAndIntercept() {
        LogisticLearner learner = new LogisticLearner(CONFIG);
        learner.fit(batch(300, 1, true));
        double[] w = learner.coefficients();
        assertEquals(FEATURES.size() + 1, w.length, "p coeficientes + intercepto");
        assertTrue(w[0] > 0, "x0 debe empujar hacia yes: " + w[0]);
        assertTrue(Math.abs(w[1]) < Math.abs(w[0]), "x1 es ruido: debe pesar menos que x0");
    }

    @Test void rejectsUntrainedOrIncompatibleInput() {
        LogisticLearner learner = new LogisticLearner(CONFIG);
        // Sin entrenar: rechazo controlado
        assertThrows(IllegalStateException.class, () -> learner.predictProba(batch(5, 2, false)));
        learner.fit(batch(300, 1, true));
        // Otro dataset, otro orden de columnas o dimensión incorrecta: nunca una predicción silenciosa
        assertThrows(IllegalArgumentException.class,
                () -> learner.predictProba(new PredictionInput("otro-dataset", FEATURES, new double[]{0.5, 0.5})));
        assertThrows(IllegalArgumentException.class,
                () -> learner.predictProba(new PredictionInput("fixture", List.of("x1", "x0"), new double[]{0.5, 0.5})));
        assertThrows(IllegalArgumentException.class,
                () -> learner.predictProba(new PredictionInput("fixture", FEATURES, new double[]{0.5})));
    }

    @Test void rejectsInvalidTrainingBatches() {
        LogisticLearner learner = new LogisticLearner(CONFIG);
        double[][] x = {{0.1, 0.2}, {-0.3, 0.4}, {0.5, -0.6}};
        int[] ids = {1, 2, 3};
        // NaN en X
        double[][] withNaN = {{0.1, Double.NaN}, {-0.3, 0.4}, {0.5, -0.6}};
        assertThrows(IllegalArgumentException.class,
                () -> learner.fit(new Batch("fixture", "train", FEATURES, ids, withNaN, new int[]{0, 1, 0})));
        // Solo una clase
        assertThrows(IllegalArgumentException.class,
                () -> learner.fit(new Batch("fixture", "train", FEATURES, ids, x, new int[]{1, 1, 1})));
        // Etiqueta que no es 0/1
        assertThrows(IllegalArgumentException.class,
                () -> learner.fit(new Batch("fixture", "train", FEATURES, ids, x, new int[]{0, 2, 1})));
        // Un fallo de validación no deja un modelo a medias
        assertFalse(learner.trained());
    }
}