package es.bankgroup.protocol;

import java.io.Serializable;

public final class EvaluationProtocol {

    public static final String ONTOLOGY = "bank-evaluation-v1";

    public enum EvaluationPhase {
        CV,
        TEST
    }

    public record ModelMetrics(
            String model,
            EvaluationPhase phase,
            int fold,
            double accuracy,
            double precision,
            double recall,
            double f1,
            double rocAuc,
            double threshold
    ) implements Serializable {}

    public record ModelSelection(
            String model,
            String config,
            double threshold
    ) implements Serializable {}

    private EvaluationProtocol() {}
}
