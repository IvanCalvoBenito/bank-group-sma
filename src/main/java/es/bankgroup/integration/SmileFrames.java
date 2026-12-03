package es.bankgroup.integration;

import es.bankgroup.data.DataService.Batch;
import smile.data.DataFrame;
import smile.data.vector.IntVector;

/** Adaptador para C: no incluye IDs como predictores. B puede utilizar batch.x() y batch.y(). */
public final class SmileFrames {
    private SmileFrames() { }
    public static DataFrame predictors(Batch batch) { return DataFrame.of(batch.x(), batch.features().toArray(String[]::new)); }
    public static DataFrame labeled(Batch batch) {
        if (batch.y() == null) throw new IllegalArgumentException("El lote no contiene etiquetas");
        return predictors(batch).add(new IntVector("deposit", batch.y()));
    }
}
