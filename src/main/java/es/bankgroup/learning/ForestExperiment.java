package es.bankgroup.learning;

import es.bankgroup.data.BankDataset;
import es.bankgroup.data.DataService;
import es.bankgroup.data.DataService.Batch;
import es.bankgroup.data.DataService.Operation;
import es.bankgroup.data.DataService.Request;
import es.bankgroup.data.DataService.View;
import es.bankgroup.integration.SmileFrames;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.Random;
import java.util.stream.IntStream;
import smile.base.cart.SplitRule;
import smile.classification.RandomForest;
import smile.data.DataFrame;
import smile.data.formula.Formula;
import smile.validation.ClassificationMetrics;

//Entrenamiento inicial de Random Forest para comprobar su funcionamiento.
public final class ForestExperiment {
    static final long SEED = 42L;

    public static void main(String[] args) throws Exception {
        Path source = Path.of(args.length > 0 ? args[0] : "data/raw/bank.xls");
        BankDataset dataset = BankDataset.load(source);
        if (!dataset.hash().equals(BankDataset.EXPECTED_SHA256))
            throw new IllegalStateException("SHA-256 distinto del dataset acordado: " + dataset.hash());
        DataService service = new DataService(dataset);

        Batch train = (Batch) service.answer(Request.of(Operation.TRAIN, View.FOREST), false);
        DataFrame frame = SmileFrames.labeled(train);
        System.out.printf("datasetId: %s%nTRAIN FOREST: %d filas, %d variables%n",
                train.datasetId(), train.x().length, train.features().size());

        // Configuración base = valores por defecto de Smile, salvo las semillas.
        int ntrees = 100;
        RandomForest.Options options = new RandomForest.Options(
                ntrees, 0 , SplitRule.GINI,
                20 /* maxDepth */, 0 /* maxNodes */, 5 /* nodeSize */,
                1.0 /* subsample */, null,
                seeds(ntrees), null);

        long start = System.nanoTime();
        RandomForest forest = RandomForest.fit(Formula.lhs("deposit"), frame, options);
        double seconds = (System.nanoTime() - start) / 1e9;

        ClassificationMetrics oob = forest.metrics();
        System.out.printf("Entrenado: %d arboles en %.1f s%n", forest.size(), seconds);
        System.out.printf("OOB accuracy=%.4f (error=%.4f)%n", oob.accuracy(), 1 - oob.accuracy());

        double[] importance = forest.importance();
        System.out.println("Top 5 importancia (reduccion de Gini):");
        IntStream.range(0, importance.length).boxed()
                .sorted(Comparator.comparingDouble((Integer i) -> importance[i]).reversed()).limit(5)
                .forEach(i -> System.out.printf("  %-28s %.1f%n", train.features().get(i), importance[i]));
    }

    static long[] seeds(int ntrees) {
        Random random = new Random(SEED);
        return random.longs(ntrees).toArray();
    }
}
