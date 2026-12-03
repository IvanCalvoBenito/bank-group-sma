package es.bankgroup.agents;

import es.bankgroup.data.DataService;
import es.bankgroup.data.DataService.Labels;
import es.bankgroup.data.DataService.Operation;
import es.bankgroup.data.DataService.Request;
import es.bankgroup.evaluation.EvaluationMetrics;
import es.bankgroup.evaluation.EvaluationMetrics.Result;
import es.bankgroup.learning.Directory;
import es.bankgroup.protocol.EvaluationProtocol;
import es.bankgroup.protocol.LearnerProtocol;
import es.bankgroup.protocol.EvaluationProtocol.EvaluationPhase;
import es.bankgroup.protocol.EvaluationProtocol.ModelMetrics;
import es.bankgroup.protocol.EvaluationProtocol.ModelSelection;
import es.bankgroup.protocol.LearnerProtocol.TestPredictions;
import jade.core.Agent;
import jade.core.AID;
import jade.domain.FIPANames;
import jade.lang.acl.ACLMessage;
import jade.lang.acl.MessageTemplate;
import jade.proto.AchieveREInitiator;
import jade.proto.AchieveREResponder;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Vector;

public class EvaluatorAgent extends Agent {

    private TestPredictions testLogistic;
    private TestPredictions testForest;
    private ModelSelection seleccion;

    private boolean testEnCurso = false;
    private boolean testEvaluado = false;

    @Override
    protected void setup() {

        System.out.println("Agente evaluador iniciado: " + getLocalName());

        // Recibir predicciones de los aprendices
        MessageTemplate plantilla = MessageTemplate.and(
                MessageTemplate.MatchProtocol(
                        FIPANames.InteractionProtocol.FIPA_REQUEST),
                MessageTemplate.and(
                        MessageTemplate.MatchPerformative(ACLMessage.REQUEST),
                        MessageTemplate.MatchOntology(LearnerProtocol.ONTOLOGY)
                )
        );

        AchieveREResponder receptor = new AchieveREResponder(this, plantilla) {

            @Override
            protected ACLMessage handleRequest(ACLMessage mensaje) {

                ACLMessage respuesta = mensaje.createReply();

                try {

                    Object contenido = mensaje.getContentObject();

                    if (!(contenido instanceof TestPredictions)) {
                        throw new IllegalArgumentException(
                                "El mensaje no contiene predicciones");
                    }

                    TestPredictions p = (TestPredictions) contenido;

                    if (p.rowIds() == null || p.pYes() == null ||
                            p.rowIds().length == 0 ||
                            p.rowIds().length != p.pYes().length) {

                        throw new IllegalArgumentException(
                                "Predicciones incorrectas");
                    }

                    // Comprobar el modelo
                    if (!p.model().equalsIgnoreCase("LOGISTIC") &&
                            !p.model().equalsIgnoreCase("FOREST") &&
                            !p.model().equalsIgnoreCase("RandomForest")) {

                        throw new IllegalArgumentException("Modelo desconocido");
                    }

                    // Comprobar la particion
                    if (!"test".equals(p.partition()) &&
                            !"cv-valid-0".equals(p.partition()) &&
                            !"cv-valid-1".equals(p.partition()) &&
                            !"cv-valid-2".equals(p.partition()) &&
                            !"cv-valid-3".equals(p.partition()) &&
                            !"cv-valid-4".equals(p.partition())) {

                        throw new IllegalArgumentException("Particion desconocida");
                    }

                    // Guardar las predicciones del test
                    if ("test".equals(p.partition())) {

                        if (p.model().equalsIgnoreCase("LOGISTIC")) {
                            testLogistic = p;
                        } else {
                            testForest = p;
                        }

                        System.out.println(
                                "Predicciones TEST guardadas: " + p.model());

                        // Si ya tenemos la seleccion, podemos evaluar
                        intentarEvaluarTest();

                    } else {

                        System.out.println(
                                "Predicciones CV recibidas: "
                                + p.model() + " - " + p.partition());
                    }

                    respuesta.setPerformative(ACLMessage.AGREE);

                } catch (Exception e) {

                    respuesta.setPerformative(ACLMessage.REFUSE);
                    respuesta.setContent(e.getMessage());
                }

                return respuesta;
            }
        };

        // Solicitar las etiquetas de validacion cruzada
        receptor.registerPrepareResultNotification(
                new AchieveREInitiator(this, null, receptor.getDataStore()) {

            @Override
            protected Vector prepareRequests(ACLMessage mensaje) {

                Vector<ACLMessage> peticiones = new Vector<>();

                ACLMessage original =
                        (ACLMessage) getDataStore().get(receptor.REQUEST_KEY);

                ACLMessage fallo = original.createReply();
                fallo.setPerformative(ACLMessage.FAILURE);
                fallo.setContent("No se pudo completar la evaluacion");

                getDataStore().put(receptor.RESULT_NOTIFICATION_KEY, fallo);

                try {

                    TestPredictions p =
                            (TestPredictions) original.getContentObject();

                    // El test se evalua por separado
                    if ("test".equals(p.partition())) {

                        ACLMessage respuesta = original.createReply();
                        respuesta.setPerformative(ACLMessage.INFORM);
                        respuesta.setContent("Predicciones TEST guardadas");

                        getDataStore().put(
                                receptor.RESULT_NOTIFICATION_KEY, respuesta);

                        return peticiones;
                    }

                    List<AID> agentesDatos =
                            Directory.search(myAgent, DataService.ONTOLOGY);

                    if (agentesDatos.isEmpty()) {
                        System.out.println("No se ha encontrado DataAgent");
                        return peticiones;
                    }

                    int fold = Integer.parseInt(
                            p.partition().substring(9));

                    Request solicitud = new Request(
                            Operation.CV_VALID_LABELS,
                            null,
                            fold,
                            null
                    );

                    ACLMessage peticion = LearnerProtocol.request(
                            agentesDatos.get(0),
                            DataService.ONTOLOGY,
                            solicitud
                    );

                    peticiones.add(peticion);

                } catch (Exception e) {

                    System.out.println("Error al solicitar etiquetas: "
                            + e.getMessage());
                }

                return peticiones;
            }

            @Override
            protected void handleInform(ACLMessage mensaje) {

                ACLMessage original =
                        (ACLMessage) getDataStore().get(receptor.REQUEST_KEY);

                try {

                    TestPredictions predicciones =
                            (TestPredictions) original.getContentObject();

                    Labels etiquetas = (Labels) mensaje.getContentObject();

                    // Calculamos las metricas del pliegue
                    double umbral = 0.5;

                    EvaluationMetrics.Result resultado =
                            calcularMetricas(predicciones, etiquetas, umbral);

                    String modelo = predicciones.model();

                    if (modelo.equalsIgnoreCase("RandomForest")) {
                        modelo = "FOREST";
                    }

                    int fold = Integer.parseInt(
                            predicciones.partition().substring(9));

                    ModelMetrics metricas = new ModelMetrics(
                            modelo,
                            EvaluationPhase.CV,
                            fold,
                            resultado.accuracy(),
                            resultado.precision(),
                            resultado.recall(),
                            resultado.f1(),
                            resultado.rocAuc(),
                            umbral
                    );

                    System.out.println("----------------------------");
                    System.out.println("MODELO: " + modelo);
                    System.out.println("PLIEGUE: " + fold);
                    System.out.println("Accuracy: " + resultado.accuracy());
                    System.out.println("Precision: " + resultado.precision());
                    System.out.println("Recall: " + resultado.recall());
                    System.out.println("F1: " + resultado.f1());
                    System.out.println("ROC-AUC: " + resultado.rocAuc());
                    System.out.println("----------------------------");

                    enviarMetricas(metricas);

                    ACLMessage respuesta = original.createReply();
                    respuesta.setPerformative(ACLMessage.INFORM);
                    respuesta.setContent("Evaluacion CV completada");

                    getDataStore().put(
                            receptor.RESULT_NOTIFICATION_KEY, respuesta);

                } catch (Exception e) {

                    System.out.println("Error al evaluar CV: " + e.getMessage());

                    ACLMessage fallo = original.createReply();
                    fallo.setPerformative(ACLMessage.FAILURE);
                    fallo.setContent("Error al evaluar: " + e.getMessage());

                    getDataStore().put(
                            receptor.RESULT_NOTIFICATION_KEY, fallo);
                }
            }

            @Override
            protected void handleRefuse(ACLMessage mensaje) {
                System.out.println(
                        "DataAgent rechaza: " + mensaje.getContent());
            }

            @Override
            protected void handleFailure(ACLMessage mensaje) {
                System.out.println(
                        "Error de DataAgent: " + mensaje.getContent());
            }
        });

        addBehaviour(receptor);

        // Recibir la seleccion del coordinador
        MessageTemplate plantillaSeleccion = MessageTemplate.and(
                MessageTemplate.MatchProtocol(
                        FIPANames.InteractionProtocol.FIPA_REQUEST),
                MessageTemplate.and(
                        MessageTemplate.MatchPerformative(ACLMessage.REQUEST),
                        MessageTemplate.MatchOntology(EvaluationProtocol.ONTOLOGY)
                )
        );

        AchieveREResponder receptorSeleccion =
                new AchieveREResponder(this, plantillaSeleccion) {

            @Override
            protected ACLMessage handleRequest(ACLMessage mensaje) {

                ACLMessage respuesta = mensaje.createReply();

                try {

                    Object contenido = mensaje.getContentObject();

                    if (!(contenido instanceof ModelSelection)) {
                        throw new IllegalArgumentException(
                                "Se esperaba ModelSelection");
                    }

                    ModelSelection recibida = (ModelSelection) contenido;

                    if (recibida.model() == null ||
                            (!recibida.model().equalsIgnoreCase("LOGISTIC") &&
                             !recibida.model().equalsIgnoreCase("FOREST"))) {

                        throw new IllegalArgumentException("Modelo desconocido");
                    }

                    if (!Double.isFinite(recibida.threshold()) ||
                            recibida.threshold() < 0 ||
                            recibida.threshold() > 1) {

                        throw new IllegalArgumentException("Umbral incorrecto");
                    }

                    seleccion = recibida;

                    System.out.println("================================");
                    System.out.println("SELECCION RECIBIDA DEL COORDINADOR");
                    System.out.println("Modelo: " + seleccion.model());
                    System.out.println("Configuracion: " + seleccion.config());
                    System.out.println("Umbral: " + seleccion.threshold());
                    System.out.println("================================");

                    respuesta.setPerformative(ACLMessage.AGREE);

                    // Evaluar cuando tengamos seleccion y predicciones
                    intentarEvaluarTest();

                } catch (Exception e) {

                    respuesta.setPerformative(ACLMessage.REFUSE);
                    respuesta.setContent(e.getMessage());
                }

                return respuesta;
            }

            @Override
            protected ACLMessage prepareResultNotification(
                    ACLMessage mensaje, ACLMessage respuestaAnterior) {

                ACLMessage respuesta = mensaje.createReply();
                respuesta.setPerformative(ACLMessage.INFORM);
                respuesta.setContent("Seleccion guardada correctamente");

                return respuesta;
            }
        };

        addBehaviour(receptorSeleccion);
    }

    // Evalua el test solo cuando ya tenemos la seleccion
    private void intentarEvaluarTest() {

        if (seleccion == null || testEnCurso || testEvaluado) {
            return;
        }

        TestPredictions predicciones;

        if (seleccion.model().equalsIgnoreCase("LOGISTIC")) {
            predicciones = testLogistic;
        } else {
            predicciones = testForest;
        }

        // Puede que aun no hayan llegado las predicciones
        if (predicciones == null) {
            return;
        }

        List<AID> agentesDatos = Directory.search(this, DataService.ONTOLOGY);

        if (agentesDatos.isEmpty()) {
            System.out.println("No se ha encontrado DataAgent para TEST");
            return;
        }

        try {

            Request solicitud = Request.of(Operation.TEST_LABELS, null);

            ACLMessage peticion = LearnerProtocol.request(
                    agentesDatos.get(0),
                    DataService.ONTOLOGY,
                    solicitud
            );

            testEnCurso = true;

            System.out.println(
                    "Solicitando etiquetas TEST del modelo "
                    + seleccion.model());

            // Solicitamos las etiquetas reales del test
            addBehaviour(new AchieveREInitiator(this, peticion) {

                @Override
                protected void handleInform(ACLMessage mensaje) {

                    try {

                        Labels etiquetas = (Labels) mensaje.getContentObject();

                        EvaluationMetrics.Result resultado =
                                calcularMetricas(
                                        predicciones,
                                        etiquetas,
                                        seleccion.threshold()
                                );

                        System.out.println("================================");
                        System.out.println("EVALUACION FINAL DEL TEST");
                        System.out.println("MODELO: " + seleccion.model());
                        System.out.println("Accuracy: " + resultado.accuracy());
                        System.out.println("Precision: " + resultado.precision());
                        System.out.println("Recall: " + resultado.recall());
                        System.out.println("F1: " + resultado.f1());
                        System.out.println("ROC-AUC: " + resultado.rocAuc());
                        System.out.println("================================");

                        ModelMetrics metricas = new ModelMetrics(
                                seleccion.model().toUpperCase(),
                                EvaluationPhase.TEST,
                                0,
                                resultado.accuracy(),
                                resultado.precision(),
                                resultado.recall(),
                                resultado.f1(),
                                resultado.rocAuc(),
                                seleccion.threshold()
                        );

                        enviarMetricas(metricas);

                        testEvaluado = true;

                    } catch (Exception e) {

                        System.out.println(
                                "Error al evaluar TEST: " + e.getMessage());
                    }

                    testEnCurso = false;
                }

                @Override
                protected void handleRefuse(ACLMessage mensaje) {

                    System.out.println(
                            "DataAgent rechaza TEST: " + mensaje.getContent());

                    testEnCurso = false;
                }

                @Override
                protected void handleFailure(ACLMessage mensaje) {

                    System.out.println(
                            "Error al solicitar TEST: " + mensaje.getContent());

                    testEnCurso = false;
                }
            });

        } catch (Exception e) {

            testEnCurso = false;

            System.out.println(
                    "Error al preparar TEST: " + e.getMessage());
        }
    }

    // Calcular las metricas utilizando las etiquetas reales
    private EvaluationMetrics.Result calcularMetricas(
            TestPredictions predicciones,
            Labels etiquetas,
            double umbral) {

        if (!predicciones.datasetId().equals(etiquetas.datasetId())) {
            throw new IllegalArgumentException("datasetId distinto");
        }

        if (!predicciones.partition().equals(etiquetas.partition())) {
            throw new IllegalArgumentException("Particiones distintas");
        }

        if (etiquetas.rowIds() == null || etiquetas.y() == null ||
                etiquetas.rowIds().length != etiquetas.y().length) {

            throw new IllegalArgumentException("Etiquetas incorrectas");
        }

        // Relacionar cada fila con su etiqueta
        Map<Integer, Integer> realesPorId = new HashMap<>();

        for (int i = 0; i < etiquetas.rowIds().length; i++) {

            int id = etiquetas.rowIds()[i];
            int valor = etiquetas.y()[i];

            if (realesPorId.put(id, valor) != null) {
                throw new IllegalArgumentException(
                        "row_id repetido en etiquetas");
            }
        }

        int[] reales = new int[predicciones.rowIds().length];

        Map<Integer, Boolean> idsRecibidos = new HashMap<>();

        for (int i = 0; i < predicciones.rowIds().length; i++) {

            int id = predicciones.rowIds()[i];

            if (idsRecibidos.put(id, true) != null) {
                throw new IllegalArgumentException(
                        "row_id repetido en predicciones");
            }

            Integer valor = realesPorId.get(id);

            if (valor == null) {
                throw new IllegalArgumentException(
                        "No existe etiqueta para row_id " + id);
            }

            reales[i] = valor;
        }

        if (reales.length != realesPorId.size()) {
            throw new IllegalArgumentException(
                    "Faltan predicciones de la particion");
        }

        return EvaluationMetrics.calcular(
                reales,
                predicciones.pYes(),
                umbral
        );
    }

    // Enviar las metricas al coordinador
    private void enviarMetricas(ModelMetrics metricas) {

        List<AID> coordinadores =
                Directory.search(this, "coordinator");

        if (coordinadores.isEmpty()) {
            System.out.println("No se ha encontrado el coordinador");
            return;
        }

        try {

            ACLMessage mensaje = LearnerProtocol.request(
                    coordinadores.get(0),
                    EvaluationProtocol.ONTOLOGY,
                    metricas
            );

            addBehaviour(new AchieveREInitiator(this, mensaje) {

                @Override
                protected void handleInform(ACLMessage respuesta) {

                    System.out.println(
                            "Coordinador confirma las metricas: "
                            + respuesta.getContent());
                }

                @Override
                protected void handleRefuse(ACLMessage respuesta) {

                    System.out.println(
                            "Coordinador rechaza las metricas: "
                            + respuesta.getContent());
                }

                @Override
                protected void handleFailure(ACLMessage respuesta) {

                    System.out.println(
                            "Error al enviar metricas: "
                            + respuesta.getContent());
                }
            });

        } catch (Exception e) {
            System.out.println(
                    "Error al enviar metricas: " + e.getMessage());
        }
    }
    @Override
    protected void takeDown() {

        System.out.println(
                "Agente evaluador finalizado: " + getLocalName());
    }
}