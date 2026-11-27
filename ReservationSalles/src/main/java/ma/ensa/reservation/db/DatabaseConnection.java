package ma.ensa.reservation.db;

import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Properties;

/**
 * Fournit les connexions JDBC vers ReservationDB.
 * Paramètres lus (par ordre de priorité) :
 *   1. propriétés système  -Ddb.url=...  -Ddb.user=...  -Ddb.password=...
 *   2. fichier db.properties dans le répertoire courant
 *   3. valeurs par défaut (XAMPP : root sans mot de passe)
 *
 * Chaque thread (ClientHandler) obtient sa propre connexion : une Connection JDBC
 * n'est pas faite pour être partagée entre threads.
 */
public final class DatabaseConnection {

    private static final String URL;
    private static final String USER;
    private static final String PASSWORD;

    static {
        Properties p = new Properties();
        Path f = Path.of("db.properties");
        if (Files.exists(f)) {
            try (InputStream in = new FileInputStream(f.toFile())) { p.load(in); }
            catch (IOException e) { System.err.println("db.properties illisible : " + e.getMessage()); }
        }
        URL = System.getProperty("db.url", p.getProperty("db.url",
                "jdbc:mysql://localhost:3306/ReservationDB?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC"));
        USER = System.getProperty("db.user", p.getProperty("db.user", "root"));
        PASSWORD = System.getProperty("db.password", p.getProperty("db.password", ""));
    }

    private DatabaseConnection() {}

    public static Connection getConnection() throws SQLException {
        return DriverManager.getConnection(URL, USER, PASSWORD);
    }

    /** Vérifie que la base est joignable (utilisé au démarrage du serveur). */
    public static boolean testerConnexion() {
        try (Connection c = getConnection()) { return c.isValid(2); }
        catch (SQLException e) {
            System.err.println("Connexion BD impossible : " + e.getMessage());
            return false;
        }
    }

    public static String getUrl() { return URL; }
}
