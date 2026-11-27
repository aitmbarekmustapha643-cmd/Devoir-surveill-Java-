package ma.ensa.reservation.client;

import ma.ensa.reservation.net.Request;
import ma.ensa.reservation.net.RequestType;
import ma.ensa.reservation.net.Response;

import java.io.*;
import java.net.InetSocketAddress;
import java.net.Socket;

/**
 * Client TCP : envoie des Request et reçoit des Response via les flux objets.
 * En cas de perte de connexion, une tentative de reconnexion automatique
 * (avec ré-authentification) est faite avant de signaler l'erreur.
 */
public class ReservationClient {

    /** Levée quand le serveur est injoignable. */
    public static class ConnexionPerdueException extends IOException {
        public ConnexionPerdueException(String m, Throwable cause) { super(m, cause); }
    }

    private final String hote;
    private final int port;
    private Socket socket;
    private ObjectOutputStream out;
    private ObjectInputStream in;

    // mémorisés pour la ré-authentification après reconnexion
    private String email, motDePasse;

    public ReservationClient(String hote, int port) { this.hote = hote; this.port = port; }

    public synchronized void connecter() throws IOException {
        fermerSilencieusement();
        socket = new Socket();
        socket.connect(new InetSocketAddress(hote, port), 3000); // timeout de connexion 3 s
        socket.setSoTimeout(15000);                              // timeout de lecture 15 s
        out = new ObjectOutputStream(socket.getOutputStream());
        out.flush();
        in = new ObjectInputStream(socket.getInputStream());
    }

    public synchronized boolean estConnecte() {
        return socket != null && socket.isConnected() && !socket.isClosed();
    }

    /** Envoi synchronisé (un seul échange à la fois sur le socket). */
    public synchronized Response envoyer(Request req) throws ConnexionPerdueException {
        try {
            if (!estConnecte()) throw new IOException("non connecté");
            return echanger(req);
        } catch (IOException | ClassNotFoundException premiereErreur) {
            // ---- tentative de reconnexion unique ----
            try {
                connecter();
                if (email != null && req.getType() != RequestType.LOGIN) {
                    Response r = echanger(new Request(RequestType.LOGIN)
                            .with("email", email).with("motDePasse", motDePasse));
                    if (!r.isSucces()) throw new IOException("ré-authentification refusée");
                }
                return echanger(req);
            } catch (IOException | ClassNotFoundException e) {
                fermerSilencieusement();
                throw new ConnexionPerdueException(
                        "Connexion au serveur perdue (" + hote + ":" + port + "). Vérifiez que le serveur est lancé.", e);
            }
        }
    }

    public Response login(String email, String motDePasse) throws ConnexionPerdueException {
        Response r = envoyer(new Request(RequestType.LOGIN).with("email", email).with("motDePasse", motDePasse));
        if (r.isSucces()) { this.email = email; this.motDePasse = motDePasse; }
        return r;
    }

    public synchronized void deconnecter() {
        try { if (estConnecte()) echanger(new Request(RequestType.LOGOUT)); }
        catch (Exception ignored) {}
        email = null; motDePasse = null;
        fermerSilencieusement();
    }

    private Response echanger(Request req) throws IOException, ClassNotFoundException {
        out.writeObject(req);
        out.reset();
        out.flush();
        return (Response) in.readObject();
    }

    private void fermerSilencieusement() {
        try { if (socket != null) socket.close(); } catch (IOException ignored) {}
        socket = null; out = null; in = null;
    }

    public String getHote() { return hote; }
    public int getPort() { return port; }
}
