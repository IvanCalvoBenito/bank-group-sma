package es.bankgroup.agents;

import es.bankgroup.data.BankDataset;
import es.bankgroup.data.DataService;

import jade.core.Agent;
import jade.domain.DFService;
import jade.domain.FIPANames;
import jade.domain.FIPAAgentManagement.DFAgentDescription;
import jade.domain.FIPAAgentManagement.ServiceDescription;
import jade.lang.acl.ACLMessage;
import jade.lang.acl.MessageTemplate;
import jade.proto.AchieveREResponder;

import java.io.Serializable;
import java.nio.file.Path;

public final class DataAgent extends Agent {

    private DataService service;
    private String evaluator;

    @Override
    protected void setup() {

        try {

            Object[] args = getArguments();

            String ruta = "data/raw/bank.xls";
            evaluator = "evaluator";

            if (args != null) {

                if (args.length > 0) {
                    ruta = args[0].toString();
                }

                if (args.length > 1) {
                    evaluator = args[1].toString();
                }
            }

            // Cargar los datos y comprobar que son los esperados
            BankDataset datos = BankDataset.load(Path.of(ruta));

            if (!datos.hash().equals(BankDataset.EXPECTED_SHA256)) {
                throw new IllegalArgumentException(
                        "SHA-256 distinto del dataset acordado");
            }

            service = new DataService(datos);

            // Registrar el servicio de datos en el DF
            DFAgentDescription descripcion = new DFAgentDescription();
            descripcion.setName(getAID());

            ServiceDescription servicio = new ServiceDescription();
            servicio.setType(DataService.ONTOLOGY);
            servicio.setName("bank-data");

            descripcion.addServices(servicio);
            DFService.register(this, descripcion);

            // Recibir las peticiones de otros agentes
            MessageTemplate plantilla = MessageTemplate.and(
                    MessageTemplate.MatchProtocol(
                            FIPANames.InteractionProtocol.FIPA_REQUEST),
                    MessageTemplate.MatchPerformative(ACLMessage.REQUEST)
            );

            addBehaviour(new AchieveREResponder(this, plantilla) {

                @Override
                protected ACLMessage handleRequest(ACLMessage request) {

                    ACLMessage respuesta = request.createReply();

                    try {

                        readRequest(request);

                        respuesta.setPerformative(ACLMessage.AGREE);
                        respuesta.setContent("Solicitud aceptada");

                    } catch (Exception e) {

                        respuesta.setPerformative(ACLMessage.REFUSE);
                        respuesta.setContent(
                                "Solicitud inválida: " + e.getMessage());
                    }

                    return respuesta;
                }

                @Override
                protected ACLMessage prepareResultNotification(
                        ACLMessage request, ACLMessage response) {

                    ACLMessage resultado = request.createReply();

                    try {

                        DataService.Request solicitud = readRequest(request);

                        boolean esEvaluador =
                                request.getSender().getLocalName().equals(evaluator);

                        Serializable respuesta =
                                service.answer(solicitud, esEvaluador);

                        resultado.setPerformative(ACLMessage.INFORM);
                        resultado.setContentObject(respuesta);

                    } catch (Exception e) {

                        resultado.setPerformative(ACLMessage.FAILURE);
                        resultado.setContent(
                                "No se pudo preparar la respuesta: " + e.getMessage());
                    }

                    return resultado;
                }
            });

            System.out.println(getLocalName() + " listo: " + service.id());

        } catch (Exception e) {

            System.err.println(
                    "No se pudo iniciar DataAgent: " + e.getMessage());

            doDelete();
        }
    }

    // Comprobar que la peticion es valida
    private DataService.Request readRequest(ACLMessage mensaje)
            throws Exception {

        if (!DataService.ONTOLOGY.equals(mensaje.getOntology())) {
            throw new IllegalArgumentException(
                    "Ontología esperada: " + DataService.ONTOLOGY);
        }

        Object contenido = mensaje.getContentObject();

        if (!(contenido instanceof DataService.Request)) {
            throw new IllegalArgumentException(
                    "Se espera DataService.Request");
        }

        DataService.Request solicitud = (DataService.Request) contenido;

        if (solicitud.operation() == null) {
            throw new IllegalArgumentException(
                    "La operacion no puede ser null");
        }

        // Las etiquetas de CV y TEST solo se entregan al evaluador
        boolean pideEtiquetas =
                solicitud.operation() == DataService.Operation.TEST_LABELS
                || solicitud.operation() == DataService.Operation.CV_VALID_LABELS;

        boolean esEvaluador =
                mensaje.getSender().getLocalName().equals(evaluator);

        if (pideEtiquetas && !esEvaluador) {
            throw new IllegalArgumentException(
                    "Petición de etiquetas reservada al evaluador");
        }

        if (!pideEtiquetas && solicitud.view() == null) {
            throw new IllegalArgumentException("Falta vista");
        }

        if (solicitud.operation().name().startsWith("CV_")) {

            if (solicitud.fold() < 0 || solicitud.fold() > 4) {
                throw new IllegalArgumentException(
                        "fold debe estar entre 0 y 4");
            }
        }

        return solicitud;
    }

    @Override
    protected void takeDown() {

        try {
            DFService.deregister(this);

        } catch (Exception e) {
            System.err.println(
                    "Error al eliminar servicio del DF: " + e.getMessage());
        }
    }
}