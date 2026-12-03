package es.bankgroup.data;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** Genera derivados separados del original. No requiere JADE ni Smile para preparar los datos. */
public final class PrepareData {
    public static void main(String[] args) throws Exception {
        Path source = Path.of(args.length > 0 ? args[0] : "data/raw/bank.xls");
        Path destination = Path.of(args.length > 1 ? args[1] : "data/processed");
        BankDataset dataset = BankDataset.load(source);
        if (!dataset.hash().equals(BankDataset.EXPECTED_SHA256)) throw new IOException("El archivo no coincide con la versión acordada. Revisar hash antes de generar otra partición.");
        if (Files.exists(destination)) throw new IOException("El directorio de salida ya existe. Usa otro destino para no mezclar versiones.");
        DataService service = new DataService(dataset);
        export(service, destination);
        System.out.printf("Preparado: %d entrenamiento, %d prueba, %d variables. ID: %s%n", service.split().train().size(), service.split().test().size(), service.processor().featureNames().size(), service.id());
    }
    public static void export(DataService service, Path out) throws IOException {
        Files.createDirectories(out.resolve("evaluator"));
        List<String> manifest = new ArrayList<>(List.of("row_id,partition,cv_fold"));
        for (var row : service.dataset().rows()) manifest.add(row.id() + "," + (service.split().folds().containsKey(row.id()) ? "train," + service.split().folds().get(row.id()) : "test,"));
        Files.write(out.resolve("split_manifest.csv"), manifest, StandardCharsets.UTF_8);
        for (DataService.View view : DataService.View.values()) {
            String name = view.name().toLowerCase(Locale.ROOT);
            writeBatch(out.resolve("train_" + name + ".csv"), (DataService.Batch) service.answer(DataService.Request.of(DataService.Operation.TRAIN, view), false));
            writeBatch(out.resolve("test_" + name + ".csv"), (DataService.Batch) service.answer(DataService.Request.of(DataService.Operation.TEST, view), false));
        }
        var labels = (DataService.Labels) service.answer(DataService.Request.of(DataService.Operation.TEST_LABELS, null), true);
        List<String> target = new ArrayList<>(List.of("row_id,deposit"));
        for (int i = 0; i < labels.y().length; i++) target.add(labels.rowIds()[i] + "," + labels.y()[i]);
        Files.write(out.resolve("evaluator/test_labels.csv"), target, StandardCharsets.UTF_8);
        try (ObjectOutputStream stream = new ObjectOutputStream(Files.newOutputStream(out.resolve("preprocessor.ser")))) { stream.writeObject(service.processor()); }
        StringBuilder description = new StringBuilder("dataset_id=" + service.id() + "\nsource_sha256=" + service.dataset().hash() + "\nscenario=" + DataService.SCENARIO + "\nseed=42\nnegative=no:0\npositive=yes:1\n");
        description.append("numeric_means=").append(Arrays.toString(service.processor().means())).append("\nnumeric_scales=").append(Arrays.toString(service.processor().scales())).append('\n');
        service.processor().levels().forEach((key, value) -> description.append(key).append("_levels=").append(value).append('\n'));
        for (int i = 0; i < service.processor().featureNames().size(); i++) description.append("feature.").append(i).append('=').append(service.processor().featureNames().get(i)).append('\n');
        Files.writeString(out.resolve("metadata.txt"), description, StandardCharsets.UTF_8);
    }
    private static void writeBatch(Path path, DataService.Batch batch) throws IOException {
        try (BufferedWriter writer = Files.newBufferedWriter(path, StandardCharsets.UTF_8)) {
            writer.write("row_id," + String.join(",", batch.features().stream().map(PrepareData::quote).toList()) + (batch.y() != null ? ",deposit" : "")); writer.newLine();
            for (int i = 0; i < batch.x().length; i++) {
                writer.write(Integer.toString(batch.rowIds()[i]));
                for (double value : batch.x()[i]) writer.write("," + Double.toString(value));
                if (batch.y() != null) writer.write("," + batch.y()[i]); writer.newLine();
            }
        }
    }
    private static String quote(String s) { return "\"" + s.replace("\"", "\"\"") + "\""; }
}
