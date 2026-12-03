package es.bankgroup.learning;

import es.bankgroup.data.DataService.Batch;
import es.bankgroup.data.DataService.PredictionInput;
import es.bankgroup.data.DataService.View;

/**
 * Lo que el agente aprendiz necesita de un modelo, sin saber cuál es.
 * C implementa ForestLearner; B podría implementar la regresión logística con la misma interfaz
 * y así compartir un único LearnerAgent con varias instancias.
 */
public interface Learner {
    /** Nombre del modelo, p. ej. "RandomForest". */
    String model();
    /** Vista de datos que hay que pedir a A: FOREST o LOGISTIC. */
    View view();
    /** Descripción de la configuración, para informar a D. */
    String config();
    /** Entrena con un lote etiquetado (TRAIN). */
    void fit(Batch train);
    boolean trained();
    /** P(yes=1) para cada fila del lote, en el mismo orden. */
    double[] predictProba(Batch batch);
    /** P(yes=1) para un cliente ya transformado por A (TRANSFORM). */
    double predictProba(PredictionInput input);
}
