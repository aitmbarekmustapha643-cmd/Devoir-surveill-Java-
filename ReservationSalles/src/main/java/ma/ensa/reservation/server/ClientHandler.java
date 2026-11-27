package ma.ensa.reservation.server;

import ma.ensa.reservation.db.*;
import ma.ensa.reservation.model.*;
import ma.ensa.reservation.net.Request;
import ma.ensa.reservation.net.RequestType;
import ma.ensa.reservation.net.Response;
import ma.ensa.reservation.util.FileLogger;

import java.io.*;
import java.net.Socket;
import java.net.SocketException;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.concurrent.ConcurrentHashMap;

/** Traite toutes les requêtes d'un client connecté, dans son propre thread. */
public class ClientHandler implements Runnable {

    /**
     * Verrou Java par salle : deux threads qui réservent la même salle passent l'un après l'autre.
     * (1er niveau de synchronisation ; le 2e niveau, garanti, est la transaction FOR UPDATE en base.)
     */
    private static final ConcurrentHashMap<Integer, Object> VERROUS_SALLES = new ConcurrentHashMap<>();

    private final Socket socket;
    private final int numero;
    private final Runnable aLaFin;
    private Utilisateur utilisateur; // null tant que non authentifié

    private final UtilisateurDAO utilisateurDAO = new UtilisateurDAO();
    private final SalleDAO salleDAO = new SalleDAO();
    private final ReservationDAO reservationDAO = new ReservationDAO();

    public ClientHandler(Socket socket, int numero, Runnable aLaFin) {
        this.socket = socket;
        this.numero = numero;
        this.aLaFin = aLaFin;
    }

    @Override
    public void run() {
        String adresse = socket.getRemoteSocketAddress().toString();
        System.out.println("[Client-" + numero + "] connecté depuis " + adresse
                + " (" + ReservationServer.clientConnecte() + " client(s) actif(s))");
        // ObjectOutputStream AVANT ObjectInputStream (sinon blocage sur l'en-tête de flux)
        try (ObjectOutputStream out = new ObjectOutputStream(socket.getOutputStream());
             ObjectInputStream in = new ObjectInputStream(socket.getInputStream())) {
            out.flush();
            while (true) {
                Request req = (Request) in.readObject();
                Response rep = traiter(req);
                out.writeObject(rep);
                out.reset();   // évite que le flux renvoie d'anciennes versions d'objets en cache
                out.flush();
                if (req.getType() == RequestType.LOGOUT) break;
            }
        } catch (EOFException | SocketException e) {
            // le client a fermé la connexion (ou l'a perdue)
        } catch (IOException | ClassNotFoundException e) {
            System.err.println("[Client-" + numero + "] erreur : " + e.getMessage());
        } finally {
            try { socket.close(); } catch (IOException ignored) {}
            aLaFin.run();
            FileLogger.log(nomCourant(), "DECONNEXION", "Client-" + numero);
            System.out.println("[Client-" + numero + "] déconnecté ("
                    + ReservationServer.clientDeconnecte() + " client(s) actif(s))");
        }
    }

    private Response traiter(Request req) {
        try {
            switch (req.getType()) {
                case PING:   return Response.ok("pong", null);
                case LOGIN:  return login(req);
                case LOGOUT:
                    FileLogger.log(nomCourant(), "LOGOUT", "OK");
                    return Response.ok("Au revoir", null);
                default: break;
            }
            if (utilisateur == null) return Response.erreur("Non authentifié.");

            switch (req.getType()) {
                case LISTER_SALLES:
                    return Response.ok(salleDAO.lister());
                case AJOUTER_SALLE:      return adminSalle(req, "AJOUTER_SALLE");
                case MODIFIER_SALLE:     return adminSalle(req, "MODIFIER_SALLE");
                case SUPPRIMER_SALLE:    return adminSalle(req, "SUPPRIMER_SALLE");
                case LISTER_RESERVATIONS:
                    return Response.ok(reservationDAO.lister());
                case RECHERCHER_RESERVATIONS:
                    return Response.ok(reservationDAO.rechercher(req.get("motCle"), req.get("date"), req.get("statut")));
                case AJOUTER_RESERVATION:   return ajouterReservation(req.get("reservation"));
                case MODIFIER_RESERVATION:  return modifierReservation(req.get("reservation"));
                case ANNULER_RESERVATION:   return annulerOuSupprimer((Integer) req.get("id"), false);
                case SUPPRIMER_RESERVATION: return annulerOuSupprimer((Integer) req.get("id"), true);
                case STATISTIQUES:
                    return Response.ok(reservationDAO.statistiques());
                default:
                    return Response.erreur("Opération inconnue : " + req.getType());
            }
        } catch (SQLException e) {
            FileLogger.log(nomCourant(), req.getType().name(), "ERREUR SQL : " + e.getMessage());
            return Response.erreur("Erreur base de données : " + e.getMessage());
        } catch (Exception e) {
            FileLogger.log(nomCourant(), req.getType().name(), "ERREUR : " + e.getMessage());
            return Response.erreur("Erreur serveur : " + e.getMessage());
        }
    }

    // ------------------------------------------------------------------ authentification
    private Response login(Request req) throws SQLException {
        String email = req.get("email");
        Utilisateur u = utilisateurDAO.authentifier(email, req.get("motDePasse"));
        if (u == null) {
            FileLogger.log(email, "LOGIN", "ECHEC");
            return Response.erreur("Email ou mot de passe incorrect.");
        }
        utilisateur = u;
        FileLogger.log(u.getEmail(), "LOGIN", "SUCCES (" + u.getRole() + ")");
        return Response.ok("Bienvenue " + u.getNom(), u);
    }

    // ------------------------------------------------------------------ salles (admin)
    private Response adminSalle(Request req, String op) throws SQLException {
        if (!utilisateur.isAdmin()) {
            FileLogger.log(nomCourant(), op, "REFUSE (non admin)");
            return Response.erreur("Action réservée aux administrateurs.");
        }
        switch (op) {
            case "AJOUTER_SALLE": {
                Salle s = salleDAO.ajouter(req.get("salle"));
                FileLogger.log(nomCourant(), op, "SUCCES " + s.getNom());
                return Response.ok("Salle ajoutée.", s);
            }
            case "MODIFIER_SALLE": {
                Salle s = req.get("salle");
                boolean ok = salleDAO.modifier(s);
                FileLogger.log(nomCourant(), op, (ok ? "SUCCES " : "ECHEC ") + s.getNom());
                return ok ? Response.ok("Salle modifiée.", s) : Response.erreur("Salle introuvable.");
            }
            default: {
                int id = req.get("id");
                boolean ok = salleDAO.supprimer(id);
                FileLogger.log(nomCourant(), op, (ok ? "SUCCES" : "ECHEC") + " id=" + id);
                return ok ? Response.ok("Salle supprimée.", null) : Response.erreur("Salle introuvable.");
            }
        }
    }

    // ------------------------------------------------------------------ réservations
    private Response ajouterReservation(Reservation r) throws SQLException {
        r.setIdUtilisateur(utilisateur.getId()); // on ne fait pas confiance à l'id envoyé par le client
        if (r.getDate() != null && r.getDate().isBefore(LocalDate.now()))
            return Response.erreur("Impossible de réserver dans le passé.");

        Object verrou = VERROUS_SALLES.computeIfAbsent(r.getIdSalle(), k -> new Object());
        synchronized (verrou) {
            try {
                Reservation creee = reservationDAO.ajouter(r);
                FileLogger.log(nomCourant(), "AJOUTER_RESERVATION",
                        "SUCCES id=" + creee.getId() + " salle=" + r.getIdSalle() + " " + r.getDate()
                        + " " + r.getHeureDebut() + "-" + r.getHeureFin());
                return Response.ok("Réservation confirmée (n°" + creee.getId() + ").", creee);
            } catch (ConflitReservationException e) {
                FileLogger.log(nomCourant(), "AJOUTER_RESERVATION", "REFUSE : " + e.getMessage());
                return Response.erreur(e.getMessage());
            }
        }
    }

    private Response modifierReservation(Reservation r) throws SQLException {
        Reservation existante = reservationDAO.trouver(r.getId());
        if (existante == null) return Response.erreur("Réservation introuvable.");
        if (!peutModifier(existante)) {
            FileLogger.log(nomCourant(), "MODIFIER_RESERVATION", "REFUSE (pas propriétaire) id=" + r.getId());
            return Response.erreur("Vous ne pouvez modifier que vos propres réservations.");
        }
        Object verrou = VERROUS_SALLES.computeIfAbsent(r.getIdSalle(), k -> new Object());
        synchronized (verrou) {
            try {
                boolean ok = reservationDAO.modifier(r);
                FileLogger.log(nomCourant(), "MODIFIER_RESERVATION", (ok ? "SUCCES" : "ECHEC") + " id=" + r.getId());
                return ok ? Response.ok("Réservation modifiée.", r) : Response.erreur("Réservation introuvable.");
            } catch (ConflitReservationException e) {
                FileLogger.log(nomCourant(), "MODIFIER_RESERVATION", "REFUSE : " + e.getMessage());
                return Response.erreur(e.getMessage());
            }
        }
    }

    private Response annulerOuSupprimer(int id, boolean supprimer) throws SQLException {
        String op = supprimer ? "SUPPRIMER_RESERVATION" : "ANNULER_RESERVATION";
        Reservation existante = reservationDAO.trouver(id);
        if (existante == null) return Response.erreur("Réservation introuvable.");
        if (!peutModifier(existante)) {
            FileLogger.log(nomCourant(), op, "REFUSE (pas propriétaire) id=" + id);
            return Response.erreur("Vous ne pouvez agir que sur vos propres réservations.");
        }
        boolean ok = supprimer ? reservationDAO.supprimer(id) : reservationDAO.annuler(id);
        FileLogger.log(nomCourant(), op, (ok ? "SUCCES" : "ECHEC") + " id=" + id);
        return ok ? Response.ok(supprimer ? "Réservation supprimée." : "Réservation annulée.", null)
                  : Response.erreur("Opération impossible.");
    }

    private boolean peutModifier(Reservation r) {
        return utilisateur.isAdmin() || r.getIdUtilisateur() == utilisateur.getId();
    }

    private String nomCourant() { return utilisateur == null ? "anonyme" : utilisateur.getEmail(); }
}
