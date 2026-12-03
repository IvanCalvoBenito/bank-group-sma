package app;

import java.io.FileOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/*
 Separa lo que ve el usuario (menu y resultados) de los mensajes internos de los agentes.
  Consola.out es siempre la consola real; System.out y System.err pasan al fichero de log.
 */
public final class Consola {

    
    public static final PrintStream out = System.out;

    private Consola() {}

 // Guardar los mensajes del sistema en un fichero.
    public static void redirigirLogs(Path fichero) {
        try {
            if (fichero.getParent() != null) Files.createDirectories(fichero.getParent());
            PrintStream log = new PrintStream(new FileOutputStream(fichero.toFile(), false), true, StandardCharsets.UTF_8);
            System.setOut(log);
            System.setErr(log);
            out.println("Mensajes del sistema en: " + fichero.toAbsolutePath());
        } catch (IOException e) {
            out.println("[Aviso] No se pudo crear el log (" + e.getMessage() + "), los mensajes saldrán por consola.");
        }
    }
}
