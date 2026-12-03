package es.bankgroup.evaluation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import org.junit.jupiter.api.Test;

public class EvaluationMetricsTest {

    @Test
    public void comprobarMetricas() {

        int[] reales = {1, 0, 1, 0};
        double[] probabilidades = {0.9, 0.6, 0.4, 0.1};

        EvaluationMetrics.Result resultado =
                EvaluationMetrics.calcular(reales, probabilidades, 0.5);

        assertEquals(1, resultado.tp()); //comprobamos que verdaderos positivos hay 1 
        assertEquals(1, resultado.tn());
        assertEquals(1, resultado.fp());
        assertEquals(1, resultado.fn());

        assertEquals(0.5, resultado.accuracy(), 0.0001);
        assertEquals(0.5, resultado.precision(), 0.0001);
        assertEquals(0.5, resultado.recall(), 0.0001);
        assertEquals(0.5, resultado.f1(), 0.0001);
        assertEquals(0.75, resultado.rocAuc(), 0.0001);
    }
}