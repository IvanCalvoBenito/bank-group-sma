package es.bankgroup.protocol;

import java.io.Serializable;
import java.util.Map;

public final class InterfaceProtocol {

    public static final String ONTOLOGY = "bank-interface-v1";

    // Petición de la interfaz al coordinador
    public record PredictionRequest(
            Map<String, String> client
    ) implements Serializable {

        public PredictionRequest {
            client = Map.copyOf(client);
        }
    }

    // Respuesta del coordinador a la interfaz
    public record PredictionResponse(
            String model,
            double probability,
            String result
    ) implements Serializable {}

    private InterfaceProtocol() {}
}
