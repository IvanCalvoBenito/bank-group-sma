package es.bankgroup.data;

import es.bankgroup.integration.SmileFrames;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SmileFramesTest {
    @Test void preservesIntegerTargetAndExcludesRowIds() {
        var batch = new DataService.Batch("fixture", "train", java.util.List.of("age", "balance"),
                new int[]{900, 901}, new double[][]{{30, 100}, {50, -20}}, new int[]{0, 1});
        var frame = SmileFrames.labeled(batch);
        assertArrayEquals(new String[]{"age", "balance", "deposit"}, frame.names());
        assertEquals(2, frame.nrow());
        assertEquals(1, frame.column("deposit").getInt(1));
        assertEquals(-20.0, frame.column("balance").getDouble(1));
        var test = new DataService.Batch("fixture", "test", batch.features(), batch.rowIds(), batch.x(), null);
        assertThrows(IllegalArgumentException.class, () -> SmileFrames.labeled(test));
    }
}
