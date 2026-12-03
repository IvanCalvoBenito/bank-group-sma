package es.bankgroup.protocol;

import jade.core.AID;
import jade.domain.FIPANames;
import jade.lang.acl.ACLMessage;
import java.io.IOException;
import java.io.Serializable;
import java.util.Date;
import java.util.Map;
import java.util.UUID;


public final class LearnerProtocol {
    public static final String ONTOLOGY = "bank-learner-v1";
    public static final String SERVICE_TYPE = ONTOLOGY;
    public static final long TIMEOUT_MS = 60_000;

    public enum Action { TRAIN, PREDICT }

    public record Order(Action action, Map<String, String> client) implements Serializable {
        public Order { client = client == null ? Map.of() : Map.copyOf(client); }
        public static Order train() { return new Order(Action.TRAIN, null); }
        public static Order predict(Map<String, String> client) { return new Order(Action.PREDICT, client); }
    }
   
    public record TrainReport(String learner, String model, String config, String datasetId,
                              int trainRows, int testRowsSentToEvaluator) implements Serializable { }
   
    public record Prediction(String learner, String model, String datasetId, double pYes) implements Serializable { }
    
    public record TestPredictions(String learner, String model, String datasetId, String partition,
                                  int[] rowIds, double[] pYes) implements Serializable { }

    private LearnerProtocol() { }

    public static ACLMessage request(AID receiver, String ontology, Serializable content) throws IOException {
        ACLMessage message = new ACLMessage(ACLMessage.REQUEST);
        message.addReceiver(receiver);
        message.setProtocol(FIPANames.InteractionProtocol.FIPA_REQUEST);
        message.setOntology(ontology);
        message.setConversationId(UUID.randomUUID().toString());
        message.setReplyWith(UUID.randomUUID().toString());
        message.setReplyByDate(new Date(System.currentTimeMillis() + TIMEOUT_MS));
        message.setContentObject(content);
        return message;
    }
}
