package es.bankgroup.learning;

import es.bankgroup.data.BankDataset;
import es.bankgroup.data.DataService;
import es.bankgroup.data.DataService.Batch;
import es.bankgroup.data.DataService.Labels;
import es.bankgroup.data.DataService.Operation;
import es.bankgroup.data.DataService.Request;
import es.bankgroup.data.DataService.View;
import es.bankgroup.integration.SmileFrames;
import java.nio.file.Path;
import java.util.*;
import smile.base.cart.SplitRule;
import smile.classification.RandomForest;
import smile.data.DataFrame;
import smile.data.formula.Formula;
import smile.validation.ClassificationMetrics;

/**
 * Parte C, paso 2: elección de hiperparámetros del Random Forest con los 5 pliegues de A.
 * Experimento OFFLINE de diseño: lee CV_VALID_LABELS directamente de DataService para puntuar,
 * pero solo de pliegues de entrenamiento. El test no participa.
 */
public final class ForestCrossValidation {

    /** Una configuración de la rejilla. mtry=0 significa floor(sqrt(p)) = 5 con 32 variables. */
    record Config(String name, int ntrees, int mtry, int maxDepth, int nodeSize) {
        RandomForest.Options options() {
            return new RandomForest.Options(ntrees, mtry, SplitRule.GINI, maxDepth, 0, nodeSize,
                    1.0, null, ForestExperiment.seeds(ntrees), null);
        }
        /** Orden de simplicidad: menos árboles, menos profundidad, hojas más grandes, menos mtry. */
        static final Comparator<Config> SIMPLER = Comparator.comparingInt(Config::ntrees)
                .thenComparingInt(Config::maxDepth)
                .thenComparing(Comparator.comparingInt(Config::nodeSize).reversed())
                .thenComparingInt(c -> c.mtry() == 0 ? 5 : c.mtry());
    }

    /** Base = valores por defecto de Smile; el resto cambia un único parámetro respecto a la base. */
    static final List<Config> GRID = List.of(
            new Config("base (Smile)",     100, 0, 20, 5),
            new Config("mas arboles",      300, 0, 20, 5),
            new Config("profundidad 8",    300, 0,  8, 5),
            new Config("profundidad 12",   300, 0, 12, 5),
            new Config("hojas >= 20",      300, 0, 20, 20),
            new Config("prof 12, hoja 20", 300, 0, 12, 20),
            new Config("mtry 3",           300, 3, 20, 5),
            new Config("mtry 8",           300, 8, 20, 5));

    record Result(Config config, double[] auc, double[] accuracy, double[] f1, double seconds) {
        double meanAuc() { return mean(auc); }
        double seAuc() { return sd(auc) / Math.sqrt(auc.length); } // error estándar de la media
    }

    public static void main(String[] args) throws Exception {
        Path source = Path.of(args.length > 0 ? args[0] : "data/raw/bank.xls");
        BankDataset dataset = BankDataset.load(source);
        if (!dataset.hash().equals(BankDataset.EXPECTED_SHA256))
            throw new IllegalStateException("SHA-256 distinto del dataset acordado: " + dataset.hash());
        DataService service = new DataService(dataset);

        // Los pliegues se piden una vez y se reutilizan para todas las configuraciones.
        List<Fold> folds = new ArrayList<>();
        for (int k = 0; k < 5; k++) folds.add(Fold.load(service, k));

        List<Result> results = new ArrayList<>();
        System.out.printf("%-18s %6s %4s %5s %5s | %-15s %-15s %-15s %6s%n",
                "config", "trees", "mtry", "depth", "node", "AUC media+-sd", "accuracy@0.5", "F1@0.5", "seg");
        for (Config config : GRID) {
            Result r = evaluate(config, folds);
            results.add(r);
            System.out.printf("%-18s %6d %4s %5d %5d | %.4f +- %.4f %.4f +- %.4f %.4f +- %.4f %6.1f%n",
                    config.name(), config.ntrees(), config.mtry() == 0 ? "5" : config.mtry(),
                    config.maxDepth(), config.nodeSize(), r.meanAuc(), sd(r.auc()),
                    mean(r.accuracy()), sd(r.accuracy()), mean(r.f1()), sd(r.f1()), r.seconds());
        }

        // Regla de 1 error estándar: la más simple cuya AUC no sea peor que (mejor - 1 SE).
        Result best = results.stream().max(Comparator.comparingDouble(Result::meanAuc)).orElseThrow();
        double threshold = best.meanAuc() - best.seAuc();
        Result chosen = results.stream().filter(r -> r.meanAuc() >= threshold)
                .min(Comparator.comparing(Result::config, Config.SIMPLER)).orElseThrow();
        System.out.printf("%nMejor AUC media: %s (%.4f, SE=%.4f). Umbral 1-SE: %.4f%n",
                best.config().name(), best.meanAuc(), best.seAuc(), threshold);
        System.out.printf("Elegida (mas simple dentro de 1 SE): %s -> %s%n", chosen.config().name(), chosen.config());
    }

    /** Entrena en CV_TRAIN(k) y puntúa en CV_VALID(k) para los 5 pliegues. */
    static Result evaluate(Config config, List<Fold> folds) {
        double[] auc = new double[folds.size()], acc = new double[folds.size()], f1 = new double[folds.size()];
        long start = System.nanoTime();
        for (int k = 0; k < folds.size(); k++) {
            Fold fold = folds.get(k);
            RandomForest forest = RandomForest.fit(Formula.lhs("deposit"), fold.train(), config.options());
            int n = fold.valid().nrow();
            int[] predicted = new int[n];
            double[] pYes = new double[n];
            double[] posterior = new double[2];
            for (int i = 0; i < n; i++) {
                predicted[i] = forest.predict(fold.valid().get(i), posterior); // clase con umbral 0.5
                pYes[i] = posterior[1];                                          // P(yes=1)
            }
            ClassificationMetrics m = ClassificationMetrics.binary(0, 0, fold.truth(), predicted, pYes);
            auc[k] = m.auc(); acc[k] = m.accuracy(); f1[k] = m.f1();
        }
        return new Result(config, auc, acc, f1, (System.nanoTime() - start) / 1e9);
    }

    /** Un pliegue: entrenamiento etiquetado, validación sin etiquetas y etiquetas alineadas por row_id. */
    record Fold(DataFrame train, DataFrame valid, int[] truth) {
        static Fold load(DataService service, int k) {
            Batch train = (Batch) service.answer(new Request(Operation.CV_TRAIN, View.FOREST, k, null), false);
            Batch valid = (Batch) service.answer(new Request(Operation.CV_VALID, View.FOREST, k, null), false);
            Labels labels = (Labels) service.answer(new Request(Operation.CV_VALID_LABELS, null, k, null), true);
            // Como hará E: comprobar que predicciones y etiquetas se refieren a las mismas filas.
            if (!Arrays.equals(valid.rowIds(), labels.rowIds()))
                throw new IllegalStateException("Pliegue " + k + ": row_id de validación y etiquetas no coinciden");
            return new Fold(SmileFrames.labeled(train), SmileFrames.predictors(valid), labels.y());
        }
    }

    static double mean(double[] v) { return Arrays.stream(v).average().orElse(Double.NaN); }
    static double sd(double[] v) { // desviación típica muestral
        double m = mean(v);
        return Math.sqrt(Arrays.stream(v).map(x -> (x - m) * (x - m)).sum() / (v.length - 1));
    }
}
