package es.bankgroup.behaviours;

import java.util.Vector;

import es.bankgroup.agents.CoordinatorAgent;
import es.bankgroup.protocol.LearnerProtocol;
import es.bankgroup.protocol.LearnerProtocol.TrainReport;
import jade.core.AID;
import jade.proto.AchieveREInitiator;
import jade.lang.acl.ACLMessage;

public class EntrenarAprendizBehaviour extends AchieveREInitiator {

    public EntrenarAprendizBehaviour(CoordinatorAgent coordinador, AID aprendiz) {
        super(coordinador, crearPeticion(aprendiz));
    }

    private static ACLMessage crearPeticion(AID aprendiz) {
        try {
            return LearnerProtocol.request(
                    aprendiz,
                    LearnerProtocol.ONTOLOGY,
                    LearnerProtocol.Order.train()
            );
        } catch (Exception e) {
            throw new RuntimeException("Error al crear la petición", e);
        }
    }

    @Override
    protected void handleAgree(ACLMessage agree) {
        System.out.println(
                "Petición de entrenamiento aceptada por "
                + agree.getSender().getLocalName()
        );
    }

    @Override
    protected void handleInform(ACLMessage inform) {

        try {
            TrainReport informe =
                    (TrainReport) inform.getContentObject();

            System.out.println("Entrenamiento completado: "
                    + informe.model());

            ((CoordinatorAgent) myAgent).registrarEntrenamiento(informe);

        } catch (Exception e) {
            System.err.println("Error al recibir informe: " + e.getMessage());
        }
    }

    @Override
    protected void handleRefuse(ACLMessage refuse) {

        System.err.println(
            "El aprendiz ha rechazado el entrenamiento: "
            + refuse.getContent()
        );
    }

    @Override
    protected void handleFailure(ACLMessage failure) {

        System.err.println(
            "Error durante el entrenamiento: "
            + failure.getContent()
        );
    }

    @Override
    protected void handleNotUnderstood(ACLMessage notUnderstood) {

        System.err.println(
            "El aprendiz no ha entendido la petición."
        );
    }
}