package es.bankgroup.learning;

import es.bankgroup.data.BankDataset;
import es.bankgroup.data.DataService;
import es.bankgroup.data.DataService.Batch;
import es.bankgroup.data.DataService.Labels;
import es.bankgroup.data.DataService.Operation;
import es.bankgroup.data.DataService.Request;
import es.bankgroup.data.DataService.View;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import smile.validation.ClassificationMetrics;

/**
 * Parte B, paso 2: elección de lambda de la regresión logística con los 5 pliegues de A.
 * Experimento OFFLINE de diseño (mismo método que ForestCrossValidation): lee CV_VALID_LABELS
 * directamente de DataService para puntuar, pero solo de pliegues de entrenamiento. El test no participa.
 */
public final class LogisticCrossValidation {

    /**
     * Rejilla de lambda (regularización L2); tolerancia e iteraciones fijas.
     * Se amplió hasta 10000 porque con {0.01..10} la mejor quedaba en el borde de la rejilla.
     */
    static final List<LogisticLearner.Config> GRID = List.of(
            new LogisticLearner.Config("lambda 0.01", 0.01, 1e-5, 500),
            new LogisticLearner.Config("lambda 0.1",  0.1,  1e-5, 500),
            new LogisticLearner.Config("lambda 1",    1.0,  1e-5, 500),
            new LogisticLearner.Config("lambda 10",   10.0, 1e-5, 500),
            new LogisticLearner.Config("lambda 100",  100.0, 1e-5, 500),
            new LogisticLearner.Config("lambda 1000", 1000.0, 1e-5, 500),
            new LogisticLearner.Config("lambda 10000", 10000.0, 1e-5, 500));

    record Result(LogisticLearner.Config config, double[] auc, double[] accuracy, double[] f1, double seconds) {
        double meanAuc() { return ForestCrossValidation.mean(auc); }
        double seAuc() { return ForestCrossValidation.sd(auc) / Math.sqrt(auc.length); } // error estándar de la media
    }

    /** Un pliegue: lotes de A tal cual (vista LOGISTIC) y etiquetas de validación alineadas por row_id. */
    record Fold(int k, Batch train, Batch valid, int[] truth) {
        static Fold load(DataService service, int k) {
            Batch train = (Batch) service.answer(new Request(Operation.CV_TRAIN, View.LOGISTIC, k, null), false);
            Batch valid = (Batch) service.answer(new Request(Operation.CV_VALID, View.LOGISTIC, k, null), false);
            Labels labels = (Labels) service.answer(new Request(Operation.CV_VALID_LABELS, null, k, null), true);
            // Como hará E: comprobar que predicciones y etiquetas se refieren a las mismas filas
            if (!Arrays.equals(valid.rowIds(), labels.rowIds()))
                throw new IllegalStateException("Pliegue " + k + ": row_id de validación y etiquetas no coinciden");
            return new Fold(k, train, valid, labels.y());
        }
    }

    public static void main(String[] args) throws Exception {
        // 1. Cargar el original y comprobar que es exactamente el acordado
        Path source = Path.of(args.length > 0 ? args[0] : "data/raw/bank.xls");
        BankDataset dataset = BankDataset.load(source);
        if (!dataset.hash().equals(BankDataset.EXPECTED_SHA256))
            throw new IllegalStateException("SHA-256 distinto del dataset acordado: " + dataset.hash());
        DataService service = new DataService(dataset);

        // 2. Pedir los 5 pliegues una vez y reutilizarlos para todas las configuraciones
        List<Fold> folds = new ArrayList<>();
        for (int k = 0; k < 5; k++) folds.add(Fold.load(service, k));
        System.out.printf("Pliegue 0: %d filas de entrenamiento, %d de validación, %d variables%n",
                folds.get(0).train().x().length, folds.get(0).valid().x().length, folds.get(0).train().features().size());

        // 3. Evaluar cada lambda en los 5 pliegues y guardar sus predicciones
        List<String> csv = new ArrayList<>(List.of("config,lambda,fold,dataset_id,row_id,p_yes,pred"));
        List<Result> results = new ArrayList<>();
        System.out.printf("%-13s %8s | %-17s %-17s %-17s %6s%n", "config", "lambda", "AUC media+-sd", "accuracy@0.5", "F1@0.5", "seg");
        for (LogisticLearner.Config config : GRID) {
            Result r = evaluate(config, folds, csv);
            results.add(r);
            System.out.printf(Locale.ROOT, "%-13s %8.2f | %.4f +- %.4f   %.4f +- %.4f   %.4f +- %.4f   %6.1f%n",
                    config.name(), config.lambda(), r.meanAuc(), ForestCrossValidation.sd(r.auc()),
                    ForestCrossValidation.mean(r.accuracy()), ForestCrossValidation.sd(r.accuracy()),
                    ForestCrossValidation.mean(r.f1()), ForestCrossValidation.sd(r.f1()), r.seconds());
        }

        // 4. Regla de 1 error estándar: entre las que no son peores que (mejor - 1 SE), la de MAYOR lambda (más regularizada)
        Result best = results.stream().max(Comparator.comparingDouble(Result::meanAuc)).orElseThrow();
        double threshold = best.meanAuc() - best.seAuc();
        Result chosen = results.stream().filter(r -> r.meanAuc() >= threshold)
                .max(Comparator.comparingDouble(r -> r.config().lambda())).orElseThrow();
        System.out.printf(Locale.ROOT, "%nMejor AUC media: %s (%.4f, SE=%.4f). Umbral 1-SE: %.4f%n",
                best.config().name(), best.meanAuc(), best.seAuc(), threshold);
        System.out.printf("Elegida (más regularizada dentro de 1 SE): %s -> %s%n", chosen.config().name(), chosen.config());

        // 5. Predicciones de validación para E (target/ no se sube a Git)
        Path out = Path.of("target", "logistic_cv_predictions.csv");
        Files.createDirectories(out.getParent());
        Files.write(out, csv, StandardCharsets.UTF_8);
        System.out.printf("%d predicciones de validación guardadas en %s%n", csv.size() - 1, out);
    }

    /** Entrena un modelo NUEVO en CV_TRAIN(k) y puntúa en CV_VALID(k), para los 5 pliegues. */
    static Result evaluate(LogisticLearner.Config config, List<Fold> folds, List<String> csv) {
        double[] auc = new double[folds.size()], acc = new double[folds.size()], f1 = new double[folds.size()];
        long start = System.nanoTime();
        for (Fold fold : folds) {
            LogisticLearner learner = new LogisticLearner(config);   // nunca se reutiliza entre pliegues
            learner.fit(fold.train());
            double[] pYes = learner.predictProba(fold.valid());
            int[] predicted = new int[pYes.length];
            for (int i = 0; i < pYes.length; i++) {
                predicted[i] = pYes[i] >= 0.5 ? 1 : 0;               // umbral inicial 0.5
                csv.add(String.format(Locale.ROOT, "%s,%s,%d,%s,%d,%.6f,%d", config.name(), config.lambda(), fold.k(),
                        fold.valid().datasetId(), fold.valid().rowIds()[i], pYes[i], predicted[i]));
            }
            ClassificationMetrics m = ClassificationMetrics.binary(0, 0, fold.truth(), predicted, pYes);
            auc[fold.k()] = m.auc(); acc[fold.k()] = m.accuracy(); f1[fold.k()] = m.f1();
        }
        return new Result(config, auc, acc, f1, (System.nanoTime() - start) / 1e9);
    }
}