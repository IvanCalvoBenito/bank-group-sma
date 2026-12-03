package es.bankgroup.data;

import java.io.Serializable;
import java.util.*;
import static es.bankgroup.data.BankDataset.Row;

/** Contrato compartido por A, B, C y E. El test no participa en fit ni en la selección. */
public final class DataService {
    public static final String ONTOLOGY = "bank-data-v1", SCENARIO = "pre-campaign-v1";
    public enum View { LOGISTIC, FOREST }
    public enum Operation { TRAIN, TEST, TEST_LABELS, CV_TRAIN, CV_VALID, CV_VALID_LABELS, TRANSFORM }
    public record Request(Operation operation, View view, int fold, Map<String, String> client) implements Serializable {
        public Request { client = client == null ? Map.of() : Map.copyOf(client); }
        public static Request of(Operation op, View view) { return new Request(op, view, -1, Map.of()); }
    }
    public record Batch(String datasetId, String partition, List<String> features, int[] rowIds, double[][] x, int[] y) implements Serializable { }
    public record Labels(String datasetId, String partition, int[] rowIds, int[] y) implements Serializable { }
    public record PredictionInput(String datasetId, List<String> features, double[] x) implements Serializable { }
    private final BankDataset dataset;
    private final Partitions.Split split;
    private final Preprocessor processor;
    private final Map<Integer, Preprocessor> foldProcessors = new HashMap<>();
    public DataService(BankDataset dataset) {
        this.dataset = dataset; split = Partitions.stratified(dataset.rows()); processor = Preprocessor.fit(split.train());
    }
    public String id() { return dataset.hash() + ":" + SCENARIO + ":split-java-random-42-v1"; }
    public BankDataset dataset() { return dataset; }
    public Partitions.Split split() { return split; }
    public Preprocessor processor() { return processor; }
    public Serializable answer(Request request, boolean evaluator) {
        Objects.requireNonNull(request); Objects.requireNonNull(request.operation());
        if (request.operation() == Operation.TEST_LABELS || request.operation() == Operation.CV_VALID_LABELS) {
            if (!evaluator) throw new IllegalArgumentException("Las etiquetas de evaluación solo se entregan al agente evaluador configurado");
            List<Row> rows = request.operation() == Operation.TEST_LABELS ? split.test() : validation(request.fold());
            return new Labels(id(), request.operation() == Operation.TEST_LABELS ? "test" : "cv-valid-" + request.fold(), ids(rows), labels(rows));
        }
        Objects.requireNonNull(request.view(), "Falta la vista LOGISTIC/FOREST");
        boolean scaled = request.view() == View.LOGISTIC;
        return switch (request.operation()) {
            case TRAIN -> batch("train", split.train(), processor, scaled, true);
            case TEST -> batch("test", split.test(), processor, scaled, false);
            case CV_TRAIN -> batch("cv-train-" + request.fold(), training(request.fold()), foldProcessor(request.fold()), scaled, true);
            case CV_VALID -> batch("cv-valid-" + request.fold(), validation(request.fold()), foldProcessor(request.fold()), scaled, false);
            case TRANSFORM -> new PredictionInput(id(), processor.featureNames(), processor.transform(request.client(), scaled));
            default -> throw new IllegalArgumentException("Operación no soportada");
        };
    }
    public List<Row> training(int fold) { checkFold(fold); return split.train().stream().filter(r -> split.folds().get(r.id()) != fold).toList(); }
    public List<Row> validation(int fold) { checkFold(fold); return split.train().stream().filter(r -> split.folds().get(r.id()) == fold).toList(); }
    public Preprocessor foldProcessor(int fold) { checkFold(fold); return foldProcessors.computeIfAbsent(fold, f -> Preprocessor.fit(training(f))); }
    private static void checkFold(int fold) { if (fold < 0 || fold > 4) throw new IllegalArgumentException("fold debe estar entre 0 y 4"); }
    private Batch batch(String name, List<Row> rows, Preprocessor p, boolean scaled, boolean labeled) { return new Batch(id(), name, p.featureNames(), ids(rows), p.transform(rows, scaled), labeled ? labels(rows) : null); }
    static int[] ids(List<Row> rows) { return rows.stream().mapToInt(Row::id).toArray(); }
    static int[] labels(List<Row> rows) { return rows.stream().mapToInt(Row::label).toArray(); }
}
