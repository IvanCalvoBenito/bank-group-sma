package es.bankgroup.learning;

import jade.core.AID;
import jade.core.Agent;
import jade.domain.DFService;
import jade.domain.FIPAAgentManagement.DFAgentDescription;
import jade.domain.FIPAAgentManagement.ServiceDescription;
import jade.domain.FIPAException;
import java.util.Arrays;
import java.util.List;

/** Ayudas para el Directory Facilitator (páginas amarillas de JADE). */
public final class Directory {
    private Directory() { }

    public static void register(Agent agent, String type, String name) throws FIPAException {
        DFAgentDescription description = new DFAgentDescription();
        description.setName(agent.getAID());
        ServiceDescription service = new ServiceDescription();
        service.setType(type);
        service.setName(name);
        description.addServices(service);
        DFService.register(agent, description);
    }

    /** Agentes que ofrecen el servicio; lista vacía si aún no hay ninguno o el DF falla. */
    public static List<AID> search(Agent agent, String type) {
        DFAgentDescription template = new DFAgentDescription();
        ServiceDescription service = new ServiceDescription();
        service.setType(type);
        template.addServices(service);
        try {
            return Arrays.stream(DFService.search(agent, template)).map(DFAgentDescription::getName).toList();
        } catch (FIPAException e) {
            return List.of();
        }
    }
    
    public static List<AID> search(Agent agent, String type, String name) {

        DFAgentDescription template = new DFAgentDescription();

        ServiceDescription service = new ServiceDescription();
        service.setType(type);
        service.setName(name);

        template.addServices(service);

        try {
            return Arrays.stream(DFService.search(agent, template))
                    .map(DFAgentDescription::getName)
                    .toList();

        } catch (FIPAException e) {
            return List.of();
        }
    }
}
