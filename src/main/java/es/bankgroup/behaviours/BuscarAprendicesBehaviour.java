package es.bankgroup.behaviours;

import java.util.List;

import jade.core.AID;
import jade.core.behaviours.TickerBehaviour;
import es.bankgroup.agents.CoordinatorAgent;
import es.bankgroup.learning.Directory;
import es.bankgroup.protocol.LearnerProtocol;


public class BuscarAprendicesBehaviour extends TickerBehaviour {

	public BuscarAprendicesBehaviour(CoordinatorAgent agente, long periodo) {
        super(agente, periodo);
    }

	@Override
	protected void onTick() {

	    CoordinatorAgent coordinador = (CoordinatorAgent) myAgent;

	    if (coordinador.getForestAgent() == null) {

	        List<AID> forest = Directory.search(
	                myAgent,
	                LearnerProtocol.SERVICE_TYPE,
	                "FOREST"
	        );

	        if (!forest.isEmpty()) {
	            coordinador.setForestAgent(forest.get(0));
	            System.out.println("Encontrado aprendiz FOREST.");
	        }
	    }

	    if (coordinador.getLogisticAgent() == null) {

	        List<AID> logistic = Directory.search(
	                myAgent,
	                LearnerProtocol.SERVICE_TYPE,
	                "LOGISTIC"
	        );

	        if (!logistic.isEmpty()) {
	            coordinador.setLogisticAgent(logistic.get(0));
	            System.out.println("Encontrado aprendiz LOGISTIC.");
	        }
	    }

	    if (coordinador.getForestAgent() != null
	            && coordinador.getLogisticAgent() != null) {

	        System.out.println("Se han encontrado los dos modelos.");

	        stop();

	        coordinador.iniciarEntrenamiento();
	    }
	}

}
