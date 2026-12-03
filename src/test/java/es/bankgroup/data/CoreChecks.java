package es.bankgroup.data;

import java.io.*;
import java.nio.file.*;
import java.util.*;

/** Comprobaciones ejecutables sin bibliotecas externas y reutilizadas por JUnit. */
public final class CoreChecks {
    private static int checks;
    private static void check(boolean condition, String message) { checks++; if (!condition) throw new AssertionError(message); }
    private static void rejects(Runnable action, String message) { boolean rejected = false; try { action.run(); } catch (IllegalArgumentException e) { rejected = true; } check(rejected, message); }
    public static void main(String[] args) throws Exception {
        checks = 0;
        runSynthetic();
        Path original = Path.of(args.length > 0 ? args[0] : "data/raw/bank.xls");
        if (Files.exists(original)) runOriginal(original);
        System.out.println("OK: " + checks + " comprobaciones de datos/preprocesamiento. JADE y Smile requieren además Maven.");
    }
    private static void runSynthetic() throws Exception {
        Path fixture = Files.createTempFile("bank-fixture-", ".csv");
        try {
            List<String> lines = new ArrayList<>(List.of(String.join(",", BankDataset.COLUMNS)));
            for (int i = 0; i < 60; i++) lines.add((25+i%40) + ",admin.,single,secondary,no," + (i*101-500) + ",yes,no,cellular,5,may,100,1,-1,0,unknown," + (i < 30 ? "yes" : "no"));
            Files.write(fixture, lines);
            DataService service = new DataService(BankDataset.load(fixture));
            verify(service);
            check(BankDataset.parse("\"a,b\",\"c\"\"d\"").equals(List.of("a,b", "c\"d")), "Parser CSV entrecomillado");
            var train = service.split().train();
            Preprocessor p = service.processor();
            Map<String, String> novel = new HashMap<>(train.getFirst().values()); novel.put("job", "new-job"); novel.put("balance", "2000000000");
            double[] means = p.means(); List<String> columns = p.featureNames();
            double[] transformed = p.transform(novel, true);
            check(transformed[columns.indexOf("job=__UNSEEN__")] == 1, "Categoría nueva explícita");
            check(Arrays.equals(means, p.means()) && columns.equals(p.featureNames()), "Transform no aprende del test");
            double expected = train.stream().mapToInt(r -> BankDataset.integer(r.values(), "balance")).average().orElseThrow();
            check(Math.abs(expected - p.means()[1]) < 1e-9, "Media ajustada solo con entrenamiento");
            Map<String, String> changed = new HashMap<>(train.getFirst().values());
            changed.put("deposit", "no"); changed.put("duration", "999999"); changed.put("campaign", "9999"); changed.put("day", "31"); changed.put("month", "dec"); changed.put("contact", "unknown");
            check(Arrays.equals(p.transform(changed, true), p.transform(train.getFirst().values(), true)), "Objetivo y campaña actual no afectan X");
            Map<String, String> invalid = new HashMap<>(novel); invalid.put("pdays", "20");
            rejects(() -> p.transform(invalid, true), "Historial incompatible rechazado");
            final var missing = new HashMap<>(novel); missing.remove("age");
            rejects(() -> p.transform(missing, true), "Entrada incompleta rechazada");
            rejects(() -> service.answer(DataService.Request.of(DataService.Operation.TEST_LABELS, null), false), "Aprendiz no obtiene etiquetas de test");
            rejects(() -> service.answer(new DataService.Request(DataService.Operation.CV_TRAIN, DataService.View.LOGISTIC, 5, null), false), "Pliegue inválido rechazado");
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            try (ObjectOutputStream out = new ObjectOutputStream(buffer)) { out.writeObject(p); }
            try (ObjectInputStream in = new ObjectInputStream(new ByteArrayInputStream(buffer.toByteArray()))) {
                Preprocessor restored = (Preprocessor) in.readObject();
                check(Arrays.equals(transformed, restored.transform(novel, true)), "Preprocesador guardado conserva resultados");
            }
            // Una categoría que solo existe en validación no debe entrar en su vocabulario de entrenamiento.
            var foldRows = service.training(0); Map<String, String> onlyValidation = new HashMap<>(service.validation(0).getFirst().values()); onlyValidation.put("job", "validation-only");
            Preprocessor fold = Preprocessor.fit(foldRows); fold.transform(onlyValidation, true);
            check(!fold.levels().get("job").contains("validation-only"), "Vocabulario no aprende de validación");
        } finally { Files.deleteIfExists(fixture); }
    }
    private static void runOriginal(Path path) throws Exception {
        byte[] before = Files.readAllBytes(path); BankDataset data = BankDataset.load(path);
        check(data.hash().equals(BankDataset.EXPECTED_SHA256), "Hash original");
        check(data.rows().size() == 11162, "Dimensiones originales");
        DataService service = new DataService(data); verify(service);
        check(service.split().train().size() == 8929 && service.split().test().size() == 2233, "Tamaños 80/20");
        check(service.split().test().stream().filter(r -> r.label() == 1).count() == 1058, "Positivos test");
        check(service.split().test().stream().filter(r -> r.label() == 0).count() == 1175, "Negativos test");
        check(service.processor().featureNames().size() == 32, "32 variables transformadas");
        check(Arrays.equals(before, Files.readAllBytes(path)), "Original intacto");
    }
    private static void verify(DataService s) {
        var split = s.split(); Set<Integer> train = new HashSet<>(), test = new HashSet<>();
        split.train().forEach(r -> train.add(r.id())); split.test().forEach(r -> test.add(r.id()));
        check(Collections.disjoint(train, test), "Train/test disjuntos");
        check(train.size()+test.size() == s.dataset().rows().size(), "Todas las filas, exactamente una vez");
        var again = Partitions.stratified(s.dataset().rows());
        check(Arrays.equals(DataService.ids(split.train()), DataService.ids(again.train())) && Arrays.equals(DataService.ids(split.test()), DataService.ids(again.test())) && split.folds().equals(again.folds()), "Reproducibilidad de orden y pliegues");
        var logistic = (DataService.Batch) s.answer(DataService.Request.of(DataService.Operation.TEST, DataService.View.LOGISTIC), false);
        var forest = (DataService.Batch) s.answer(DataService.Request.of(DataService.Operation.TEST, DataService.View.FOREST), false);
        check(Arrays.equals(logistic.rowIds(), forest.rowIds()), "Mismas filas y orden para B/C");
        check(logistic.y() == null && forest.y() == null, "Test sin etiquetas");
        check(!logistic.features().contains("row_id") && !logistic.features().contains("deposit") && !logistic.features().contains("duration"), "Metadatos/fuga fuera de X");
        check(Arrays.stream(logistic.x()).flatMapToDouble(Arrays::stream).allMatch(Double::isFinite), "Matriz finita");
        Set<Integer> validationUnion = new HashSet<>();
        for (int fold = 0; fold < 5; fold++) {
            var tr = s.training(fold); var va = s.validation(fold); Set<Integer> ids = new HashSet<>(); tr.forEach(r -> ids.add(r.id()));
            check(va.stream().noneMatch(r -> ids.contains(r.id()) || test.contains(r.id())), "Validación disjunta " + fold);
            va.forEach(r -> { if (!validationUnion.add(r.id())) throw new AssertionError("Fila en varios pliegues"); });
            check(va.stream().anyMatch(r -> r.label() == 0) && va.stream().anyMatch(r -> r.label() == 1), "Ambas clases en pliegue " + fold);
            double mean = tr.stream().mapToInt(r -> BankDataset.integer(r.values(), "balance")).average().orElseThrow();
            check(Math.abs(mean-s.foldProcessor(fold).means()[1]) < 1e-8, "Escala ajustada dentro del pliegue " + fold);
        }
        check(validationUnion.equals(train), "Cada fila de train valida una sola vez");
    }
}
