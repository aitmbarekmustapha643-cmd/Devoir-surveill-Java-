package ma.ensa.reservation.server;

import ma.ensa.reservation.db.DatabaseConnection;
import ma.ensa.reservation.util.FileLogger;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Serveur TCP multi-clients sur le port 5000.
 * Chaque client connecté est servi par un thread indépendant (ClientHandler).
 */
public class ReservationServer {

    public static final int PORT = 5000;
    private static final AtomicInteger clientsConnectes = new AtomicInteger();

    private final int port;
    private ServerSocket serverSocket;
    private volatile boolean actif;
    /** Sockets ouverts, pour pouvoir tout fermer à l'arrêt. */
    private final Set<Socket> sockets = ConcurrentHashMap.newKeySet();

    public ReservationServer(int port) { this.port = port; }

    public static void main(String[] args) {
        int port = args.length > 0 ? Integer.parseInt(args[0]) : PORT;
        System.out.println("=== Serveur de réservation de salles ===");
        System.out.println("Base : " + DatabaseConnection.getUrl());
        if (!DatabaseConnection.testerConnexion()) {
            System.err.println("Arrêt : vérifiez que MySQL est lancé et que ReservationDB existe (sql/ReservationDB.sql).");
            System.exit(1);
        }
        try {
            new ReservationServer(port).demarrer(); // bloquant
        } catch (IOException e) {
            System.err.println("Impossible d'ouvrir le port " + port + " : " + e.getMessage());
        }
    }

    /** Boucle d'acceptation (bloquante). */
    public void demarrer() throws IOException {
        serverSocket = new ServerSocket(port);
        actif = true;
        System.out.println("En écoute sur le port " + port + "...");
        FileLogger.log("SERVEUR", "DEMARRAGE", "port " + port);
        int numero = 0;
        try {
            while (actif) {
                Socket socket = serverSocket.accept();                // bloquant
                numero++;
                sockets.add(socket);
                ClientHandler handler = new ClientHandler(socket, numero, () -> sockets.remove(socket));
                Thread t = new Thread(handler, "Client-" + numero);  // 1 thread indépendant par client
                t.start();
            }
        } catch (SocketException e) {
            if (actif) throw e; // sinon : fermeture volontaire via arreter()
        }
    }

    /** Démarre le serveur dans un thread d'arrière-plan (utilisé par les tests). */
    public Thread demarrerEnArrierePlan() {
        Thread t = new Thread(() -> {
            try { demarrer(); } catch (IOException e) { System.err.println("Serveur : " + e.getMessage()); }
        }, "ReservationServer");
        t.setDaemon(true);
        t.start();
        return t;
    }

    /** Arrête le serveur et ferme toutes les connexions clientes. */
    public void arreter() {
        actif = false;
        try { if (serverSocket != null) serverSocket.close(); } catch (IOException ignored) {}
        for (Socket s : sockets) { try { s.close(); } catch (IOException ignored) {} }
        sockets.clear();
        FileLogger.log("SERVEUR", "ARRET", "port " + port);
    }

    public boolean estActif() { return actif && serverSocket != null && !serverSocket.isClosed(); }

    static int clientConnecte()   { return clientsConnectes.incrementAndGet(); }
    static int clientDeconnecte() { return clientsConnectes.decrementAndGet(); }
    public static int nbClientsConnectes() { return clientsConnectes.get(); }
}
