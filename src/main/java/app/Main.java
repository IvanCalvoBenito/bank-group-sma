package app;

import jade.core.Profile;
import jade.core.ProfileImpl;
import jade.core.Runtime;
import jade.wrapper.ContainerController;

import java.nio.file.Paths;


public class Main {

    public static void main(String[] args) {
    	// Los agentes y los mensajes de JADE se envían al archivo de registro (log), mientras que la consola se reserva para el menú.
    	// Esto debe hacerse antes de iniciar JADE, ya que su sistema de registro captura System.err cuando se inicia.
        Consola.redirigirLogs(Paths.get("logs", "sma.log"));

        Runtime rt = Runtime.instance();

        Profile p = new ProfileImpl();

        p.setParameter(Profile.GUI, "true");

        ContainerController cc = rt.createMainContainer(p);
        if (cc == null) {
            Consola.out.println("No se pudo iniciar JADE. Comprueba si ya esta abierto.");
            return;
        }
        try {
            // dataAgent
            cc.createNewAgent("data", "es.bankgroup.agents.DataAgent", new Object[]{"data/raw/bank.xls", "evaluator"}).start();
            Thread.sleep(2000);
            //logisticAgent
            cc.createNewAgent("logistic", "es.bankgroup.agents.LearnerAgent", new Object[]{"LOGISTIC", "evaluator"}).start();
            //forestAgent
            cc.createNewAgent("forest", "es.bankgroup.agents.LearnerAgent", new Object[]{"FOREST", "evaluator"}).start();
            //coordinator
            cc.createNewAgent("coordinator","es.bankgroup.agents.CoordinatorAgent",null).start();
            //evaluator
            cc.createNewAgent("evaluator", "es.bankgroup.agents.EvaluatorAgent", null).start();
            //interfaceAgent
            cc.createNewAgent("interface", "es.bankgroup.agents.InterfaceAgent", null).start();
        } catch (Exception e) {
            Consola.out.println("Error al arrancar los agentes: " + e.getMessage() + " (ver logs/sma.log)");
            e.printStackTrace();
        }
    }

}

