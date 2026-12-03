package es.bankgroup.agents;

import es.bankgroup.data.BankDataset;
import es.bankgroup.data.DataService;
import es.bankgroup.data.DataService.Batch;
import es.bankgroup.data.DataService.Operation;
import es.bankgroup.data.DataService.PredictionInput;
import es.bankgroup.data.DataService.Request;
import es.bankgroup.learning.Directory;
import es.bankgroup.learning.ForestLearner;
import es.bankgroup.learning.Learner;
import es.bankgroup.learning.LogisticLearner;
import es.bankgroup.protocol.LearnerProtocol;
import es.bankgroup.protocol.LearnerProtocol.*;
import jade.core.AID;
import jade.core.Agent;
import jade.core.behaviours.TickerBehaviour;
import jade.domain.DFService;
import jade.domain.FIPANames;
import jade.lang.acl.ACLMessage;
import jade.lang.acl.MessageTemplate;
import jade.proto.AchieveREInitiator;
import jade.proto.AchieveREResponder;

import java.util.List;
import java.util.Vector;

public final class LearnerAgent extends Agent {

    private Learner learner;
    private String evaluator;
    private AID data;

    @Override
    protected void setup() {

        Object[] args = getArguments();

        String model = "FOREST";
        evaluator = "evaluator";

        if (args != null) {

            if (args.length > 0) {
                model = args[0].toString();
            }

            if (args.length > 1) {
                evaluator = args[1].toString();
            }
        }

        try {
            learner = create(model);

        } catch (IllegalArgumentException e) {
            System.err.println(getLocalName() + ": " + e.getMessage());
            doDelete();
            return;
        }

        // Buscar el agente de datos hasta que este disponible
        addBehaviour(new TickerBehaviour(this, 500) {

            @Override
            protected void onTick() {

                List<AID> encontrados =
                        Directory.search(myAgent, DataService.ONTOLOGY);

                if (encontrados.isEmpty()) {
                    return;
                }

                data = encontrados.get(0);

                stop();
                startService();
            }
        });
    }

    // Crear el modelo correspondiente
    static Learner create(String model) {

        if (model.equalsIgnoreCase("FOREST")) {
            return new ForestLearner();

        } else if (model.equalsIgnoreCase("LOGISTIC")) {
            return new LogisticLearner();

        } else {
            throw new IllegalArgumentException(
                    "Modelo desconocido: " + model);
        }
    }

    private void startService() {

        try {
            Directory.register(
                    this,
                    LearnerProtocol.SERVICE_TYPE,
                    learner.model()
            );

        } catch (Exception e) {
            System.err.println(
                    getLocalName()
                    + ": no se pudo registrar en el DF: "
                    + e.getMessage()
            );

            doDelete();
            return;
        }

        MessageTemplate plantilla = MessageTemplate.and(
                MessageTemplate.MatchProtocol(
                        FIPANames.InteractionProtocol.FIPA_REQUEST),
                MessageTemplate.and(
                        MessageTemplate.MatchPerformative(ACLMessage.REQUEST),
                        MessageTemplate.MatchOntology(LearnerProtocol.ONTOLOGY)
                )
        );

        AchieveREResponder receptor =
                new AchieveREResponder(this, plantilla) {

            @Override
            protected ACLMessage handleRequest(ACLMessage request) {

                ACLMessage respuesta = request.createReply();

                try {
                    Order orden = readOrder(request);

                    if (orden.action() == Action.PREDICT) {

                        if (!learner.trained()) {
                            throw new IllegalStateException(
                                    "El modelo todavía no está entrenado");
                        }

                        BankDataset.validateInputs(orden.client());
                    }

                    respuesta.setPerformative(ACLMessage.AGREE);
                    respuesta.setContent(orden.action() + " aceptada");

                } catch (Exception e) {

                    respuesta.setPerformative(ACLMessage.REFUSE);
                    respuesta.setContent(
                            "Petición rechazada: " + e.getMessage());
                }

                return respuesta;
            }
        };

        receptor.registerPrepareResultNotification(new DataStep(receptor));

        addBehaviour(receptor);

        System.out.println(
                getLocalName()
                + " listo: "
                + learner.model()
                + " ["
                + learner.config()
                + "], datos en "
                + data.getLocalName()
        );
    }

    // Pedir los datos necesarios para entrenar o hacer una prediccion
    private final class DataStep extends AchieveREInitiator {

        private final AchieveREResponder receptor;

        DataStep(AchieveREResponder receptor) {
            super(LearnerAgent.this, null, receptor.getDataStore());
            this.receptor = receptor;
        }

        private ACLMessage order() {
            return (ACLMessage) getDataStore().get(receptor.REQUEST_KEY);
        }

        @Override
        protected Vector prepareRequests(ACLMessage ignored) {

            ACLMessage request = order();

            // Respuesta por defecto si no llegan los datos
            setResult(failure(
                    request,
                    "Sin respuesta válida del agente de datos"
            ));

            Vector<ACLMessage> mensajes = new Vector<>();

            try {

                Order orden = readOrder(request);

                if (orden.action() == Action.TRAIN) {

                    // Pedir entrenamiento y test
                    mensajes.add(LearnerProtocol.request(
                            data,
                            DataService.ONTOLOGY,
                            Request.of(Operation.TRAIN, learner.view())
                    ));

                    mensajes.add(LearnerProtocol.request(
                            data,
                            DataService.ONTOLOGY,
                            Request.of(Operation.TEST, learner.view())
                    ));

                    // Pedir los cinco pliegues
                    for (int i = 0; i < 5; i++) {

                        mensajes.add(LearnerProtocol.request(
                                data,
                                DataService.ONTOLOGY,
                                new Request(
                                        Operation.CV_TRAIN,
                                        learner.view(),
                                        i,
                                        null
                                )
                        ));

                        mensajes.add(LearnerProtocol.request(
                                data,
                                DataService.ONTOLOGY,
                                new Request(
                                        Operation.CV_VALID,
                                        learner.view(),
                                        i,
                                        null
                                )
                        ));
                    }

                } else {

                    mensajes.add(LearnerProtocol.request(
                            data,
                            DataService.ONTOLOGY,
                            new Request(
                                    Operation.TRANSFORM,
                                    learner.view(),
                                    -1,
                                    orden.client()
                            )
                    ));
                }

            } catch (Exception e) {
                setResult(failure(request, e.getMessage()));
            }

            return mensajes;
        }

        @Override
        protected void handleAllResultNotifications(Vector notifications) {

            ACLMessage request = order();

            try {

                Order orden = readOrder(request);

                ACLMessage respuesta = request.createReply();
                respuesta.setPerformative(ACLMessage.INFORM);

                if (orden.action() == Action.TRAIN) {

                    Batch train = null;
                    Batch test = null;

                    Batch[] cvTrain = new Batch[5];
                    Batch[] cvValid = new Batch[5];

                    // Recuperar los lotes que envia DataAgent
                    for (Object objeto : notifications) {

                        ACLMessage mensaje = (ACLMessage) objeto;

                        if (mensaje.getPerformative() != ACLMessage.INFORM) {
                            continue;
                        }

                        Batch batch = (Batch) mensaje.getContentObject();

                        if ("train".equals(batch.partition())) {

                            train = batch;

                        } else if ("test".equals(batch.partition())) {

                            test = batch;

                        } else if (batch.partition().startsWith("cv-train-")) {

                            int fold = Integer.parseInt(
                                    batch.partition().substring(9));

                            cvTrain[fold] = batch;

                        } else if (batch.partition().startsWith("cv-valid-")) {

                            int fold = Integer.parseInt(
                                    batch.partition().substring(9));

                            cvValid[fold] = batch;
                        }
                    }

                    // Comprobar que tenemos todos los datos
                    if (train == null || test == null) {
                        System.out.println(
                                "No se han recibido todos los datos de entrenamiento");
                        return;
                    }

                    for (int i = 0; i < 5; i++) {

                        if (cvTrain[i] == null || cvValid[i] == null) {
                            System.out.println("Faltan datos del pliegue " + i);
                            return;
                        }
                    }

                    // Entrenar cada pliegue y enviar las predicciones
                    for (int i = 0; i < 5; i++) {

                        Learner modeloCV = create(learner.view().name());

                        modeloCV.fit(cvTrain[i]);

                        double[] probabilidades =
                                modeloCV.predictProba(cvValid[i]);

                        myAgent.addBehaviour(new SendToEvaluator(
                                new TestPredictions(
                                        getLocalName(),
                                        learner.model(),
                                        cvValid[i].datasetId(),
                                        cvValid[i].partition(),
                                        cvValid[i].rowIds(),
                                        probabilidades
                                )
                        ));

                        System.out.println(
                                getLocalName()
                                + ": predicciones CV del pliegue "
                                + i
                                + " enviadas al evaluador"
                        );
                    }

                    // Entrenar el modelo definitivo
                    learner.fit(train);

                    double[] probabilidadesTest =
                            learner.predictProba(test);

                    myAgent.addBehaviour(new SendToEvaluator(
                            new TestPredictions(
                                    getLocalName(),
                                    learner.model(),
                                    test.datasetId(),
                                    test.partition(),
                                    test.rowIds(),
                                    probabilidadesTest
                            )
                    ));

                    respuesta.setContentObject(new TrainReport(
                            getLocalName(),
                            learner.model(),
                            learner.config(),
                            train.datasetId(),
                            train.rowIds().length,
                            test.rowIds().length
                    ));

                    System.out.println(
                            getLocalName()
                            + ": entrenamiento definitivo completado"
                    );

                } else {

                    // Transformar los datos de un cliente nuevo
                    PredictionInput input = null;

                    for (Object objeto : notifications) {

                        ACLMessage mensaje = (ACLMessage) objeto;

                        if (mensaje.getPerformative() == ACLMessage.INFORM) {
                            input = (PredictionInput) mensaje.getContentObject();
                        }
                    }

                    if (input == null) {
                        return;
                    }

                    respuesta.setContentObject(new Prediction(
                            getLocalName(),
                            learner.model(),
                            input.datasetId(),
                            learner.predictProba(input)
                    ));
                }

                setResult(respuesta);

            } catch (Exception e) {

                setResult(failure(
                        request,
                        "No se pudo preparar el resultado: " + e.getMessage()
                ));
            }
        }

        @Override
        protected void handleRefuse(ACLMessage refuse) {
            System.err.println(
                    getLocalName()
                    + ": DataAgent rechazó: "
                    + refuse.getContent()
            );
        }

        @Override
        protected void handleFailure(ACLMessage mensaje) {
            System.err.println(
                    getLocalName()
                    + ": Error de DataAgent: "
                    + mensaje.getContent()
            );
        }

        private void setResult(ACLMessage mensaje) {
            getDataStore().put(
                    receptor.RESULT_NOTIFICATION_KEY,
                    mensaje
            );
        }
    }

    // Enviar las predicciones al evaluador
    private final class SendToEvaluator extends AchieveREInitiator {

        SendToEvaluator(TestPredictions predictions) {
            super(LearnerAgent.this, build(predictions));
        }

        @Override
        protected void handleInform(ACLMessage inform) {
            System.out.println(
                    getLocalName()
                    + ": evaluador confirma: "
                    + inform.getContent()
            );
        }

        @Override
        protected void handleRefuse(ACLMessage refuse) {
            System.err.println(
                    getLocalName()
                    + ": evaluador rechazó: "
                    + refuse.getContent()
            );
        }

        @Override
        protected void handleFailure(ACLMessage failure) {
            System.err.println(
                    getLocalName()
                    + ": fallo al entregar a "
                    + evaluator
                    + ": "
                    + failure.getContent()
            );
        }
    }

    private ACLMessage build(TestPredictions predictions) {

        try {
            return LearnerProtocol.request(
                    new AID(evaluator, AID.ISLOCALNAME),
                    LearnerProtocol.ONTOLOGY,
                    predictions
            );

        } catch (Exception e) {
            throw new IllegalStateException(
                    "No se pudieron enviar las predicciones", e);
        }
    }

    private static Order readOrder(ACLMessage mensaje) throws Exception {

        if (!(mensaje.getContentObject() instanceof Order orden)
                || orden.action() == null) {

            throw new IllegalArgumentException(
                    "Se esperaba LearnerProtocol.Order");
        }

        return orden;
    }

    private static ACLMessage failure(
            ACLMessage request, String motivo) {

        ACLMessage fallo = request.createReply();

        fallo.setPerformative(ACLMessage.FAILURE);
        fallo.setContent("No se pudo completar: " + motivo);

        return fallo;
    }

    @Override
    protected void takeDown() {

        try {
            DFService.deregister(this);

        } catch (Exception e) {
            System.err.println(
                    "Error al eliminar el aprendiz del DF: "
                    + e.getMessage()
            );
        }
    }
}