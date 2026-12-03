package es.bankgroup.behaviours;

import java.util.Vector;

import es.bankgroup.agents.CoordinatorAgent;
import es.bankgroup.protocol.InterfaceProtocol;
import es.bankgroup.protocol.LearnerProtocol;
import es.bankgroup.protocol.InterfaceProtocol.PredictionRequest;
import es.bankgroup.protocol.InterfaceProtocol.PredictionResponse;
import es.bankgroup.protocol.LearnerProtocol.Prediction;
import jade.core.AID;
import jade.lang.acl.ACLMessage;
import jade.lang.acl.MessageTemplate;
import jade.domain.FIPANames;
import jade.proto.AchieveREInitiator;
import jade.proto.AchieveREResponder;

public class SolicitudPrediccionBehaviour extends AchieveREResponder {

    private CoordinatorAgent coordinador;

    public SolicitudPrediccionBehaviour(CoordinatorAgent agente) {

        super(agente, MessageTemplate.and(
                MessageTemplate.MatchProtocol(
                        FIPANames.InteractionProtocol.FIPA_REQUEST),
                MessageTemplate.and(
                        MessageTemplate.MatchPerformative(ACLMessage.REQUEST),
                        MessageTemplate.MatchOntology(
                                InterfaceProtocol.ONTOLOGY)
                )
        ));

        coordinador = agente;

        registerPrepareResultNotification(new ConsultaAprendiz(this));
    }

    @Override
    protected ACLMessage handleRequest(ACLMessage request) {

        ACLMessage respuesta = request.createReply();

        try {
            if (!(request.getContentObject() instanceof PredictionRequest)) {
                throw new IllegalArgumentException("Formato de petición incorrecto");
            }

            if (coordinador.getAprendizSeleccionado() == null) {
                throw new IllegalStateException("Todavía no hay un modelo seleccionado");
            }

            respuesta.setPerformative(ACLMessage.AGREE);
            respuesta.setContent("Solicitud de predicción aceptada");

        } catch (Exception e) {

            respuesta.setPerformative(ACLMessage.REFUSE);
            respuesta.setContent(e.getMessage());
        }

        return respuesta;
    }

    // Comportamiento que consulta al aprendiz seleccionado
    private class ConsultaAprendiz extends AchieveREInitiator {

        private AchieveREResponder responder;

        public ConsultaAprendiz(AchieveREResponder responder) {
            super(coordinador, null, responder.getDataStore());
            this.responder = responder;
        }

        @Override
        protected Vector prepareRequests(ACLMessage ignored) {

            ACLMessage peticionOriginal =
                    (ACLMessage) getDataStore().get(responder.REQUEST_KEY);

            Vector<ACLMessage> mensajes = new Vector<>();

            try {
                PredictionRequest solicitud =
                        (PredictionRequest) peticionOriginal.getContentObject();

                AID aprendiz = coordinador.getAprendizSeleccionado();

                mensajes.add(LearnerProtocol.request(
                        aprendiz,
                        LearnerProtocol.ONTOLOGY,
                        LearnerProtocol.Order.predict(solicitud.client())
                ));

            } catch (Exception e) {
                System.err.println("Error al consultar al aprendiz: " + e.getMessage());
            }

            return mensajes;
        }

        @Override
        protected void handleAllResultNotifications(Vector notificaciones) {

            ACLMessage peticionOriginal =
                    (ACLMessage) getDataStore().get(responder.REQUEST_KEY);

            try {
                Prediction prediccion = null;

                for (Object objeto : notificaciones) {
                    ACLMessage mensaje = (ACLMessage) objeto;

                    if (mensaje.getPerformative() == ACLMessage.INFORM) {
                        prediccion =
                                (Prediction) mensaje.getContentObject();
                    }
                }

                if (prediccion == null) {
                    throw new IllegalStateException("No se recibió ninguna predicción");
                }

                double probabilidad = prediccion.pYes();

                String resultado;

                if (probabilidad >= coordinador.getUmbralSeleccionado()) {
                    resultado = "Sí contratará el depósito";
                } else {
                    resultado = "No contratará el depósito";
                }

                PredictionResponse respuesta = new PredictionResponse(
                        prediccion.model(),
                        probabilidad,
                        resultado
                );

                ACLMessage respuestaACL = peticionOriginal.createReply();
                respuestaACL.setPerformative(ACLMessage.INFORM);
                respuestaACL.setContentObject(respuesta);

                getDataStore().put(
                        responder.RESULT_NOTIFICATION_KEY,
                        respuestaACL
                );

                System.out.println("Predicción realizada: " + resultado);

            } catch (Exception e) {

                ACLMessage fallo = peticionOriginal.createReply();
                fallo.setPerformative(ACLMessage.FAILURE);
                fallo.setContent("Error al obtener la predicción: " + e.getMessage());

                getDataStore().put(
                        responder.RESULT_NOTIFICATION_KEY,
                        fallo
                );
            }
        }
    }
}