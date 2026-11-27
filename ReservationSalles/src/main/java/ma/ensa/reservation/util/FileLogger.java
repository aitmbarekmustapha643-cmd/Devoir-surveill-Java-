package ma.ensa.reservation.util;

import java.io.BufferedWriter;
import java.io.FileWriter;
import java.io.IOException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * Journal des opérations dans logs.txt :
 *   date | utilisateur | opération | résultat
 * synchronized : plusieurs ClientHandler écrivent en même temps.
 */
public final class FileLogger {
    private static final String FICHIER = "logs.txt";
    private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private FileLogger() {}

    public static synchronized void log(String utilisateur, String operation, String resultat) {
        String ligne = String.format("%s | %-22s | %-24s | %s",
                LocalDateTime.now().format(FMT),
                utilisateur == null ? "anonyme" : utilisateur, operation, resultat);
        try (BufferedWriter w = new BufferedWriter(new FileWriter(FICHIER, true))) { // true = ajout en fin
            w.write(ligne);
            w.newLine();
        } catch (IOException e) {
            System.err.println("Écriture logs impossible : " + e.getMessage());
        }
        System.out.println("[LOG] " + ligne);
    }
}
