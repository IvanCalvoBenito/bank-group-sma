package es.bankgroup.data;

import java.io.Serializable;
import java.util.*;
import static es.bankgroup.data.BankDataset.Row;

/** Partición por clase, Fisher-Yates con java.util.Random. Los IDs son metadatos, nunca predictores. */
public final class Partitions {
    public static final long SEED = 42L;
    public record Split(List<Row> train, List<Row> test, Map<Integer, Integer> folds) implements Serializable {
        public Split { train = List.copyOf(train); test = List.copyOf(test); folds = Map.copyOf(folds); }
    }
    private Partitions() { }
    public static Split stratified(List<Row> rows) {
        List<Row> train = new ArrayList<>(), test = new ArrayList<>(); Map<Integer, Integer> folds = new TreeMap<>();
        for (int label = 0; label <= 1; label++) {
            final int y = label;
            List<Row> group = new ArrayList<>(rows.stream().filter(r -> r.label() == y).sorted(Comparator.comparingInt(Row::id)).toList());
            if (group.size() < 10) throw new IllegalArgumentException("Se requieren al menos diez registros por clase");
            Collections.shuffle(group, new Random(SEED + label));
            int nTest = (int) Math.round(group.size() * .20);
            test.addAll(group.subList(0, nTest));
            List<Row> rest = group.subList(nTest, group.size()); train.addAll(rest);
            for (int i = 0; i < rest.size(); i++) folds.put(rest.get(i).id(), i % 5);
        }
        Collections.shuffle(train, new Random(SEED + 2)); Collections.shuffle(test, new Random(SEED + 3));
        return new Split(train, test, folds);
    }
}
