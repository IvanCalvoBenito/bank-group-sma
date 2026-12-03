package es.bankgroup.evaluation;

import smile.validation.ClassificationMetrics;

public class EvaluationMetrics {

    public record Result(
            int tp,
            int tn,
            int fp,
            int fn,
            double accuracy,
            double precision,
            double recall,
            double f1,
            double rocAuc
    ) {}

    public static Result calcular(int[] reales, double[] probabilidades,
                                  double umbral) {
//reales para ver si cada cliente contrato el deposito (1) o si no lo hizo (0)
//probabilidades son las calculadas por el modelo
//umbral para determinar a partir de que prob consideramos prediccion positiva
        if (reales == null || probabilidades == null ||
                reales.length == 0 ||
                reales.length != probabilidades.length) {
            throw new IllegalArgumentException("Datos de evaluación incorrectos");
        }

        if (!Double.isFinite(umbral) || umbral < 0 || umbral > 1) {
            throw new IllegalArgumentException("Umbral incorrecto");
        }

        int tp = 0;
        int tn = 0;
        int fp = 0;
        int fn = 0;

        int[] predichas = new int[reales.length];

        for (int i = 0; i < reales.length; i++) {

            if ((reales[i] != 0 && reales[i] != 1) ||
                    !Double.isFinite(probabilidades[i]) ||
                    probabilidades[i] < 0 || probabilidades[i] > 1) {
                throw new IllegalArgumentException(
                        "Etiqueta o probabilidad incorrecta");
            }

            if (probabilidades[i] >= umbral) {
                predichas[i] = 1;
            } else {
                predichas[i] = 0;
            }

            if (reales[i] == 1 && predichas[i] == 1) {
                tp++;
            } else if (reales[i] == 0 && predichas[i] == 0) {
                tn++;
            } else if (reales[i] == 0 && predichas[i] == 1) {
                fp++;
            } else {
                fn++;
            }
        }

        double accuracy = (double) (tp + tn) / reales.length;

        double precision = 0;
        if (tp + fp > 0) {
            precision = (double) tp / (tp + fp);
        }

        double recall = 0;
        if (tp + fn > 0) {
            recall = (double) tp / (tp + fn);
        }

        double f1 = 0;
        if (precision + recall > 0) {
            f1 = 2 * precision * recall / (precision + recall);
        }
        //calculo roc auc
        double auc = ClassificationMetrics.binary(
                0, 0, reales, predichas, probabilidades).auc();

        return new Result(tp, tn, fp, fn,
                accuracy, precision, recall, f1, auc);
    }
}
