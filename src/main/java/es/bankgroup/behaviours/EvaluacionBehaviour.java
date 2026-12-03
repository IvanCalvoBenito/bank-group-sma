package es.bankgroup.behaviours;

import jade.lang.acl.ACLMessage;
import jade.lang.acl.MessageTemplate;
import es.bankgroup.agents.CoordinatorAgent;
import es.bankgroup.protocol.EvaluationProtocol;
import es.bankgroup.protocol.EvaluationProtocol.ModelMetrics;
import jade.domain.FIPANames;
import jade.proto.AchieveREResponder;

public class EvaluacionBehaviour extends AchieveREResponder {

    private CoordinatorAgent coordinador;

    public EvaluacionBehaviour(CoordinatorAgent agente) {

        super(agente, MessageTemplate.and(
                MessageTemplate.MatchProtocol(
                        FIPANames.InteractionProtocol.FIPA_REQUEST),
                MessageTemplate.and(
                        MessageTemplate.MatchPerformative(ACLMessage.REQUEST),
                        MessageTemplate.MatchOntology(
                                EvaluationProtocol.ONTOLOGY)
                )
        ));

        coordinador = agente;
    }

    @Override
    protected ACLMessage handleRequest(ACLMessage request) {

        ACLMessage respuesta = request.createReply();

        try {
            ModelMetrics metricas =
                    (ModelMetrics) request.getContentObject();

            respuesta.setPerformative(ACLMessage.AGREE);
            respuesta.setContent("Métricas recibidas correctamente");

            coordinador.recibirMetricas(metricas);

        } catch (Exception e) {

            respuesta.setPerformative(ACLMessage.REFUSE);
            respuesta.setContent("Error al recibir métricas: " + e.getMessage());
        }

        return respuesta;
    }

    @Override
    protected ACLMessage prepareResultNotification(
            ACLMessage request, ACLMessage response) {

        ACLMessage resultado = request.createReply();

        resultado.setPerformative(ACLMessage.INFORM);
        resultado.setContent("Evaluación recibida por el coordinador");

        return resultado;
    }
}