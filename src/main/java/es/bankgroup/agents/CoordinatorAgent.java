package es.bankgroup.agents;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import es.bankgroup.behaviours.BuscarAprendicesBehaviour;
import es.bankgroup.behaviours.EntrenarAprendizBehaviour;
import es.bankgroup.behaviours.EvaluacionBehaviour;
import es.bankgroup.behaviours.SolicitudPrediccionBehaviour;
import es.bankgroup.learning.Directory;
import es.bankgroup.protocol.EvaluationProtocol;
import es.bankgroup.protocol.LearnerProtocol;
import es.bankgroup.protocol.EvaluationProtocol.EvaluationPhase;
import es.bankgroup.protocol.EvaluationProtocol.ModelMetrics;
import es.bankgroup.protocol.EvaluationProtocol.ModelSelection;
import es.bankgroup.protocol.LearnerProtocol.TrainReport;
import jade.content.lang.sl.SLCodec;
import jade.core.AID;
import jade.core.Agent;
import jade.domain.DFService;
import jade.domain.FIPAException;
import jade.domain.FIPAAgentManagement.DFAgentDescription;
import jade.domain.FIPAAgentManagement.ServiceDescription;
import jade.lang.acl.ACLMessage;
import jade.proto.AchieveREInitiator;

public class CoordinatorAgent extends Agent {

    private AID forestAgent;
    private AID logisticAgent;

    private final Map<String, Map<Integer, ModelMetrics>> metricasCV =
            new HashMap<>();

    private String mejorModelo;
    private double umbralSeleccionado = Double.NaN;

    private boolean forestEntrenado = false;
    private boolean logisticEntrenado = false;

    private String configForest;
    private String configLogistic;

    private boolean seleccionEnviada = false;

    public void setForestAgent(AID agente) {
        forestAgent = agente;
    }

    public void setLogisticAgent(AID agente) {
        logisticAgent = agente;
    }

    public AID getForestAgent() {
        return forestAgent;
    }

    public AID getLogisticAgent() {
        return logisticAgent;
    }

    public double getUmbralSeleccionado() {
        return umbralSeleccionado;
    }

    @Override
    protected void setup() {

        System.out.println("Agente coordinador iniciado: " + getLocalName());

        // Registrar el coordinador en el DF
        DFAgentDescription dfd = new DFAgentDescription();
        dfd.setName(getAID());

        ServiceDescription sd = new ServiceDescription();
        sd.setName("coordinator");
        sd.setType("coordinator");
        sd.addLanguages(new SLCodec().getName());

        dfd.addServices(sd);

        try {
            DFService.register(this, dfd);
            System.out.println("Servicio de coordinacion registrado.");

        } catch (FIPAException e) {
            e.printStackTrace();
        }

        // Comportamientos del coordinador
        addBehaviour(new BuscarAprendicesBehaviour(this, 2000));
        addBehaviour(new EvaluacionBehaviour(this));
        addBehaviour(new SolicitudPrediccionBehaviour(this));
    }

    @Override
    protected void takeDown() {

        try {
            DFService.deregister(this);
            System.out.println("Agente coordinador finalizado.");

        } catch (FIPAException e) {
            e.printStackTrace();
        }
    }

    public void iniciarEntrenamiento() {

        System.out.println("Solicitando entrenamiento a los aprendices...");

        addBehaviour(new EntrenarAprendizBehaviour(this, forestAgent));
        addBehaviour(new EntrenarAprendizBehaviour(this, logisticAgent));
    }

    public void recibirMetricas(ModelMetrics metricas) {

        System.out.println("Métricas recibidas: " + metricas.model()
                + " | Fase: " + metricas.phase()
                + " | Fold: " + metricas.fold());

        // Las metricas de TEST no se usan para elegir el modelo
        if (metricas.phase() == EvaluationPhase.TEST) {
            System.out.println("Métricas TEST recibidas. "
                    + "Solo se utilizarán para informar del rendimiento final.");
            return;
        }

        String modelo = metricas.model().toUpperCase();

        if (!modelo.equals("FOREST") && !modelo.equals("LOGISTIC")) {
            System.out.println("Modelo desconocido: " + modelo);
            return;
        }

        if (metricas.fold() < 0 || metricas.fold() > 4) {
            System.out.println("Número de pliegue no válido");
            return;
        }

        // Guardar las metricas de cada fold
        Map<Integer, ModelMetrics> metricasModelo = metricasCV.get(modelo);

        if (metricasModelo == null) {
            metricasModelo = new HashMap<>();
            metricasCV.put(modelo, metricasModelo);
        }

        if (!metricasModelo.containsKey(metricas.fold())) {
            metricasModelo.put(metricas.fold(), metricas);
        }

        System.out.println("Pliegues recibidos de " + modelo + ": "
                + metricasModelo.size() + "/5");

        // Elegir el modelo cuando tengamos los diez resultados
        if (metricasCV.containsKey("FOREST")
                && metricasCV.containsKey("LOGISTIC")
                && metricasCV.get("FOREST").size() == 5
                && metricasCV.get("LOGISTIC").size() == 5
                && mejorModelo == null) {

            seleccionarMejorModelo();
        }
    }

    public AID getAprendizSeleccionado() {

        if (mejorModelo == null) {
            return null;
        }

        if (mejorModelo.equals("FOREST")) {
            return forestAgent;
        }

        if (mejorModelo.equals("LOGISTIC")) {
            return logisticAgent;
        }

        return null;
    }

    public void registrarEntrenamiento(TrainReport informe) {

        if (informe.model().equalsIgnoreCase("FOREST")) {

            forestEntrenado = true;
            configForest = informe.config();

        } else if (informe.model().equalsIgnoreCase("LOGISTIC")) {

            logisticEntrenado = true;
            configLogistic = informe.config();
        }

        System.out.println("Modelo entrenado: " + informe.model());

        if (forestEntrenado && logisticEntrenado) {
            System.out.println("Los dos modelos han terminado el entrenamiento.");
            System.out.println("Esperando las metricas del evaluador...");
        }

        enviarSeleccionSiLista();
    }

    private void seleccionarMejorModelo() {

        double aucForest = calcularMediaRocAuc("FOREST");
        double aucLogistic = calcularMediaRocAuc("LOGISTIC");

        System.out.println("ROC-AUC medio FOREST: " + aucForest);
        System.out.println("ROC-AUC medio LOGISTIC: " + aucLogistic);

        if (aucForest >= aucLogistic) {
            mejorModelo = "FOREST";
        } else {
            mejorModelo = "LOGISTIC";
        }

        // Utilizar el umbral que envio el evaluador durante CV
        umbralSeleccionado = obtenerUmbralCV(mejorModelo);

        System.out.println("Mejor modelo seleccionado: " + mejorModelo);
        System.out.println("Umbral seleccionado: " + umbralSeleccionado);

        enviarSeleccionSiLista();
    }

    private void enviarSeleccionSiLista() {

        if (seleccionEnviada || mejorModelo == null
                || !forestEntrenado || !logisticEntrenado) {
            return;
        }

        String configuracion;

        if (mejorModelo.equals("FOREST")) {
            configuracion = configForest;
        } else {
            configuracion = configLogistic;
        }

        try {

            ModelSelection seleccion = new ModelSelection(
                    mejorModelo,
                    configuracion,
                    umbralSeleccionado
            );

            ACLMessage mensaje = LearnerProtocol.request(
                    new AID("evaluator", AID.ISLOCALNAME),
                    EvaluationProtocol.ONTOLOGY,
                    seleccion
            );

            addBehaviour(new AchieveREInitiator(this, mensaje) {

                @Override
                protected void handleInform(ACLMessage respuesta) {
                    System.out.println("Evaluador confirma la seleccion: "
                            + respuesta.getContent());
                }

                @Override
                protected void handleRefuse(ACLMessage respuesta) {
                    System.out.println("Evaluador rechaza la seleccion: "
                            + respuesta.getContent());
                }

                @Override
                protected void handleFailure(ACLMessage respuesta) {
                    System.out.println("Error al enviar la seleccion: "
                            + respuesta.getContent());
                }
            });

            seleccionEnviada = true;

            System.out.println("Seleccion enviada al evaluador: " + mejorModelo);

        } catch (Exception e) {
            System.out.println("No se pudo enviar la seleccion: "
                    + e.getMessage());
        }
    }

    private double calcularMediaRocAuc(String modelo) {

        Map<Integer, ModelMetrics> resultados = metricasCV.get(modelo);

        double suma = 0;

        for (ModelMetrics metricas : resultados.values()) {
            suma += metricas.rocAuc();
        }

        return suma / resultados.size();
    }

    private double obtenerUmbralCV(String modelo) {

        Map<Integer, ModelMetrics> resultados = metricasCV.get(modelo);

        double umbral = resultados.get(0).threshold();

        // Comprobar que todos los folds usan el mismo umbral
        for (ModelMetrics metricas : resultados.values()) {

            if (Math.abs(metricas.threshold() - umbral) > 1e-9) {
                throw new IllegalStateException(
                        "Los umbrales CV no coinciden para " + modelo);
            }
        }

        return umbral;
    }
}