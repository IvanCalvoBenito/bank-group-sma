package es.bankgroup.agents;

import jade.core.AID;
import jade.core.Agent;
import jade.domain.DFService;
import jade.domain.FIPAAgentManagement.DFAgentDescription;
import jade.domain.FIPAAgentManagement.ServiceDescription;
import jade.domain.FIPANames;
import jade.lang.acl.ACLMessage;
import jade.proto.AchieveREInitiator;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Scanner;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import app.Consola;
import es.bankgroup.protocol.InterfaceProtocol;

public class InterfaceAgent extends Agent {

    // Datos del cliente de ejemplo
    private static final Map<String, String> EJEMPLO = Map.ofEntries(
            Map.entry("age", "35"),
            Map.entry("job", "management"),
            Map.entry("marital", "married"),
            Map.entry("education", "tertiary"),
            Map.entry("default", "no"),
            Map.entry("balance", "1500"),
            Map.entry("housing", "yes"),
            Map.entry("loan", "no"),
            Map.entry("pdays", "-1"),
            Map.entry("previous", "0"),
            Map.entry("poutcome", "unknown")
    );

    // Valores que podemos introducir en los campos de tipo categoria
    private static final Map<String, List<String>> OPCIONES = Map.of(
            "job", List.of(
                    "admin.", "blue-collar", "entrepreneur", "housemaid",
                    "management", "retired", "self-employed", "services",
                    "student", "technician", "unemployed", "unknown"
            ),
            "marital", List.of("divorced", "married", "single"),
            "education", List.of("primary", "secondary", "tertiary", "unknown"),
            "default", List.of("yes", "no"),
            "housing", List.of("yes", "no"),
            "loan", List.of("yes", "no"),
            "poutcome", List.of("failure", "other", "success", "unknown")
    );

    @Override
    protected void setup() {

        System.out.println("¡Agente de interfaz iniciado!");

        // Usamos otro hilo para leer la consola sin bloquear el agente
        Thread threadConsola = new Thread(() -> {

            Scanner scanner = new Scanner(System.in);

            while (true) {

                Consola.out.println("\n=== Predicción de depósito ===");
                Consola.out.println("0) Salir");
                Consola.out.println("1) Introducir cliente");
                Consola.out.println("2) Cliente de ejemplo");
                Consola.out.print("> ");

                String opcion = scanner.nextLine().trim();

                switch (opcion) {

                    case "0":
                        Consola.out.println("Saliendo del sistema...");
                        doDelete();
                        System.exit(0);
                        break;

                    case "1":
                        Map<String, String> clienteNuevo = pedirCliente(scanner);
                        enviarPrediccion(clienteNuevo);
                        break;

                    case "2":
                        Consola.out.println("Usando el cliente de ejemplo...");
                        enviarPrediccion(new LinkedHashMap<>(EJEMPLO));
                        break;

                    default:
                        Consola.out.println("Opción no válida.");
                }
            }
        });

        threadConsola.setDaemon(true);
        threadConsola.start();
    }

    // Pedir los datos del cliente por consola
    private Map<String, String> pedirCliente(Scanner scanner) {

        Map<String, String> cliente = new LinkedHashMap<>();

        Consola.out.println("Introduce los datos del cliente.");
        Consola.out.println(
                "Los campos obligatorios no se pueden dejar en blanco.");

        cliente.put("age",
                pedirEntero(scanner, "age", 18, 120, null));

        cliente.put("job",
                pedirCategoria(scanner, "job", "unknown"));

        cliente.put("marital",
                pedirCategoria(scanner, "marital", null));

        cliente.put("education",
                pedirCategoria(scanner, "education", "unknown"));

        cliente.put("default",
                pedirCategoria(scanner, "default", null));

        cliente.put("balance",
                pedirEntero(scanner, "balance (saldo medio anual de la cuenta en euros, puede ser negativo)",
                        Integer.MIN_VALUE, Integer.MAX_VALUE, null));

        cliente.put("housing",
                pedirCategoria(scanner, "housing", null));

        cliente.put("loan",
                pedirCategoria(scanner, "loan", null));

        // Si no hubo campañas anteriores, estos dos campos tienen valores fijos
        String previous = pedirEntero(
                scanner, "previous (número de contactos anteriores con el cliente)", 0, Integer.MAX_VALUE, "0");

        cliente.put("previous", previous);

        if (previous.equals("0")) {

            cliente.put("pdays", "-1");
            cliente.put("poutcome", "unknown");

            Consola.out.println(
                    "Sin campañas previas: pdays = -1 y poutcome = unknown.");

        } else {

            cliente.put("pdays",
                    pedirEntero(scanner, "pdays",
                            0, Integer.MAX_VALUE, null));

            cliente.put("poutcome",
                    pedirCategoria(scanner, "poutcome", "unknown"));
        }

        return cliente;
    }

    // Pedir un numero entero y comprobar que esta dentro del rango
    private String pedirEntero(
            Scanner scanner, String campo, int min, int max, String defecto) {

        String rango = "";

        if (min != Integer.MIN_VALUE && max != Integer.MAX_VALUE) {
            rango = ", " + min + "-" + max;

        } else if (min != Integer.MIN_VALUE) {
            rango = ", >= " + min;
        }

        String ayuda;

        if (defecto == null) {
            ayuda = "obligatorio" + rango;
        } else {
            ayuda = "en blanco = " + defecto + rango;
        }

        while (true) {

            Consola.out.print(campo + " (" + ayuda + "): ");

            String entrada = scanner.nextLine().trim();

            if (entrada.isEmpty()) {

                if (defecto != null) {
                    return defecto;
                }

                Consola.out.println("Este campo es obligatorio.");
                continue;
            }

            try {

                int numero = Integer.parseInt(entrada);

                if (numero >= min && numero <= max) {
                    return String.valueOf(numero);
                }

                Consola.out.println("Fuera de rango" + rango.replace(",", ":"));

            } catch (NumberFormatException e) {

                Consola.out.println("Tiene que ser un número entero.");
            }
        }
    }

    // Mostrar las categorias y pedir una opcion valida
    private String pedirCategoria(
            Scanner scanner, String campo, String defecto) {

        List<String> opciones = OPCIONES.get(campo);

        String ayuda;

        if (defecto == null) {
            ayuda = "obligatorio";
        } else {
            ayuda = "en blanco = " + defecto;
        }

        Consola.out.println(campo + " (" + ayuda + "):");

        mostrarOpciones(opciones);

        while (true) {

            Consola.out.print("> ");

            String entrada = scanner.nextLine().trim();

            if (entrada.isEmpty()) {

                if (defecto != null) {
                    return defecto;
                }

                Consola.out.println("Este campo es obligatorio.");
                continue;
            }

            String valor = elegirOpcion(entrada, opciones);

            if (valor != null) {
                return valor;
            }

            Consola.out.println(
                    "Valor no válido, escribe el número o el nombre de una opción.");
        }
    }

    // Mostrar cuatro opciones por linea
    private void mostrarOpciones(List<String> opciones) {

        StringBuilder linea = new StringBuilder();

        for (int i = 0; i < opciones.size(); i++) {

            linea.append(
                    String.format("  %2d) %-15s", i + 1, opciones.get(i)));

            if ((i + 1) % 4 == 0 || i == opciones.size() - 1) {

                Consola.out.println(linea);
                linea.setLength(0);
            }
        }
    }

    // Se puede escribir el numero de la opcion o su nombre
    private String elegirOpcion(String entrada, List<String> opciones) {

        try {

            int numero = Integer.parseInt(entrada);

            if (numero >= 1 && numero <= opciones.size()) {
                return opciones.get(numero - 1);
            }

            return null;

        } catch (NumberFormatException e) {
            // Si no es un numero, comprobamos el nombre
        }

        for (String opcion : opciones) {

            if (opcion.equalsIgnoreCase(entrada)
                    || opcion.equalsIgnoreCase(entrada + ".")) {

                return opcion;
            }
        }

        return null;
    }

    // Enviar los datos del cliente al coordinador
    private void enviarPrediccion(Map<String, String> cliente) {

        AID coordinador = null;

        // Buscar el coordinador en el DF
        DFAgentDescription plantilla = new DFAgentDescription();

        ServiceDescription servicio = new ServiceDescription();
        servicio.setType("coordinator");

        plantilla.addServices(servicio);

        try {

            DFAgentDescription[] resultados =
                    DFService.search(this, plantilla);

            if (resultados.length > 0) {
                coordinador = resultados[0].getName();
            }

        } catch (Exception e) {

            System.out.println(
                    "No se pudo buscar el coordinador: " + e.getMessage());
        }

        // Si no aparece en el DF, intentamos usar su nombre local
        if (coordinador == null) {

            System.out.println(
                    "Coordinador no encontrado en el DF. "
                    + "Buscando el agente local.");

            coordinador = new AID("coordinator", AID.ISLOCALNAME);
        }

        // Esperar la respuesta antes de volver a mostrar el menu
        CountDownLatch respuestaRecibida = new CountDownLatch(1);

        try {

            ACLMessage mensaje = new ACLMessage(ACLMessage.REQUEST);

            mensaje.addReceiver(coordinador);
            mensaje.setProtocol(
                    FIPANames.InteractionProtocol.FIPA_REQUEST);

            mensaje.setOntology(InterfaceProtocol.ONTOLOGY);

            mensaje.setContentObject(
                    new InterfaceProtocol.PredictionRequest(cliente));

            addBehaviour(new AchieveREInitiator(this, mensaje) {

                @Override
                protected void handleAgree(ACLMessage agree) {

                    Consola.out.println(
                            "El coordinador aceptó la petición. Procesando...");
                }

                @Override
                protected void handleRefuse(ACLMessage refuse) {

                    Consola.out.println(
                            "El coordinador rechazó: " + refuse.getContent());

                    respuestaRecibida.countDown();
                }

                @Override
                protected void handleFailure(ACLMessage failure) {

                    Consola.out.println(
                            "Fallo en la comunicación: " + failure.getContent());

                    respuestaRecibida.countDown();
                }

                @Override
                protected void handleInform(ACLMessage inform) {

                    try {

                        InterfaceProtocol.PredictionResponse respuesta =
                                (InterfaceProtocol.PredictionResponse)
                                        inform.getContentObject();

                        Consola.out.println("\n-------- RESULTADO --------");
                        Consola.out.println(
                                "Modelo usado : " + respuesta.model());

                        Consola.out.printf(
                                "P(depósito)  : %.1f %%%n",
                                respuesta.probability() * 100);

                        Consola.out.println(
                                "Conclusión   : " + respuesta.result());

                        Consola.out.println("---------------------------");

                    } catch (Exception e) {

                        Consola.out.println(
                                "Error al leer la respuesta: " + e.getMessage());
                    }

                    respuestaRecibida.countDown();
                }
            });

        } catch (Exception e) {

            Consola.out.println(
                    "Error al enviar el mensaje: " + e.getMessage());

            return;
        }

        // Esperar como maximo 60 segundos
        try {

            Consola.out.println("Esperando respuesta del coordinador...");

            if (!respuestaRecibida.await(60, TimeUnit.SECONDS)) {

                Consola.out.println(
                        "Sin respuesta en 60 s. "
                        + "El resultado se mostrará cuando llegue.");
            }

        } catch (InterruptedException e) {

            Thread.currentThread().interrupt();
        }
    }
}