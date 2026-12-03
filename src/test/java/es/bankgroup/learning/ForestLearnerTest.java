package es.bankgroup.learning;

import es.bankgroup.data.DataService.Batch;
import es.bankgroup.data.DataService.PredictionInput;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** Datos sintéticos: yes=1 cuando x0 > 0.5. Así el test no depende del dataset real. */
class ForestLearnerTest {
    static final List<String> FEATURES = List.of("x0", "x1");
    static final ForestCrossValidation.Config SMALL = new ForestCrossValidation.Config("test", 30, 0, 4, 2);

    static Batch batch(int n, long seed, boolean labeled) {
        Random random = new Random(seed);
        double[][] x = new double[n][2];
        int[] y = new int[n], ids = new int[n];
        for (int i = 0; i < n; i++) {
            x[i][0] = random.nextDouble(); x[i][1] = random.nextDouble();
            y[i] = x[i][0] > 0.5 ? 1 : 0; ids[i] = i + 1;
        }
        return new Batch("fixture", labeled ? "train" : "test", FEATURES, ids, x, labeled ? y : null);
    }

    @Test void learnsSimpleRuleAndReturnsProbabilityOfYes() {
        ForestLearner learner = new ForestLearner(SMALL);
        learner.fit(batch(300, 1, true));
        double high = learner.predictProba(new PredictionInput("fixture", FEATURES, new double[]{0.9, 0.5}));
        double low = learner.predictProba(new PredictionInput("fixture", FEATURES, new double[]{0.1, 0.5}));
        assertTrue(high > 0.8, "P(yes) alta esperada: " + high);
        assertTrue(low < 0.2, "P(yes) baja esperada: " + low);
        double[] p = learner.predictProba(batch(50, 2, false));
        assertEquals(50, p.length);
        for (double v : p) assertTrue(v >= 0 && v <= 1);
    }

    @Test void isReproducibleWithFixedSeeds() {
        ForestLearner a = new ForestLearner(SMALL), b = new ForestLearner(SMALL);
        a.fit(batch(300, 1, true)); b.fit(batch(300, 1, true));
        assertArrayEquals(a.predictProba(batch(50, 2, false)), b.predictProba(batch(50, 2, false)));
    }

    @Test void rejectsUntrainedOrIncompatibleInput() {
        ForestLearner learner = new ForestLearner(SMALL);
        assertThrows(IllegalStateException.class, () -> learner.predictProba(batch(5, 2, false)));
        learner.fit(batch(300, 1, true));
        assertThrows(IllegalArgumentException.class,
                () -> learner.predictProba(new PredictionInput("otro-dataset", FEATURES, new double[]{0.5, 0.5})));
        assertThrows(IllegalArgumentException.class,
                () -> learner.predictProba(new PredictionInput("fixture", List.of("x1", "x0"), new double[]{0.5, 0.5})));
    }
}
