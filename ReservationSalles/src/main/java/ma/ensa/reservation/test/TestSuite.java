package ma.ensa.reservation.test;

import ma.ensa.reservation.client.ReservationClient;
import ma.ensa.reservation.db.ConflitReservationException;
import ma.ensa.reservation.db.DatabaseConnection;
import ma.ensa.reservation.db.ReservationDAO;
import ma.ensa.reservation.model.Reservation;
import ma.ensa.reservation.model.Salle;
import ma.ensa.reservation.net.Request;
import ma.ensa.reservation.net.RequestType;
import ma.ensa.reservation.net.Response;
import ma.ensa.reservation.server.ReservationServer;
import ma.ensa.reservation.util.FileManager;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Partie 6 — Tests et validation (exécutable en console, sans JUnit).
 * Lance un serveur intégré sur le port 5000 puis exécute les scénarios :
 *   1. authentification et CRUD
 *   2. au moins trois clients simultanés
 *   3. réservations concurrentes sur le même créneau
 *   4. génération de logs.txt, export CSV, sérialisation binaire
 *   5. comportement du client en cas de perte de connexion
 *
 * Prérequis : MySQL lancé et script sql/ReservationDB.sql exécuté.
 */
public class TestSuite {

    private static final int PORT = 5000;
    private static int reussis = 0, echoues = 0;
    private static ReservationServer serveur;

    public static void main(String[] args) throws Exception {
        System.out.println("============== TESTS — Réservation de salles ==============");
        if (!DatabaseConnection.testerConnexion()) { System.err.println("BD injoignable."); System.exit(1); }

        serveur = new ReservationServer(PORT);
        serveur.demarrerEnArrierePlan();
        Thread.sleep(500);

        // date de test unique (dans 30 jours) pour ne pas gêner les données de démo
        LocalDate jour = LocalDate.now().plusDays(30);
        nettoyer(jour);

        test1AuthEtCrud(jour);
        test2TroisClientsSimultanes();
        test3ReservationsConcurrentes(jour);
        test3bGarantieBaseDeDonnees(jour);
        test4Fichiers();
        test5PerteConnexion();

        nettoyer(jour);
        serveur.arreter();
        System.out.println("\n===========================================================");
        System.out.printf("RÉSULTAT : %d test(s) réussi(s), %d échoué(s)%n", reussis, echoues);
        System.exit(echoues == 0 ? 0 : 1);
    }

    // ------------------------------------------------------------------ 1
    static void test1AuthEtCrud(LocalDate jour) throws Exception {
        titre("1. Authentification et opérations CRUD");
        ReservationClient c = new ReservationClient("localhost", PORT);
        c.connecter();

        verifier("Login avec mauvais mot de passe refusé", !c.login("mustapha@ensa.ma", "faux").isSucces());
        verifier("Login inconnu refusé", !c.login("inconnu@ensa.ma", "user123").isSucces());
        verifier("Requête refusée avant authentification",
                !c.envoyer(new Request(RequestType.LISTER_SALLES)).isSucces());
        Response login = c.login("mustapha@ensa.ma", "user123");
        verifier("Login correct accepté (" + login.getMessage() + ")", login.isSucces());

        ArrayList<Salle> salles = c.envoyer(new Request(RequestType.LISTER_SALLES)).getData();
        verifier("Consultation des salles (" + salles.size() + " salles)", salles.size() >= 5);

        int idSalle = salle(salles, "Salle TD 2");
        // CREATE
        Reservation r = new Reservation(0, idSalle, jour, LocalTime.of(9, 0), LocalTime.of(10, 0), "Test CRUD");
        Response rc = c.envoyer(new Request(RequestType.AJOUTER_RESERVATION).with("reservation", r));
        verifier("CREATE réservation : " + rc.getMessage(), rc.isSucces());
        Reservation creee = rc.getData();

        // READ
        ArrayList<Reservation> trouvees = c.envoyer(new Request(RequestType.RECHERCHER_RESERVATIONS)
                .with("motCle", "Test CRUD").with("date", jour)).getData();
        verifier("READ / recherche retrouve la réservation", trouvees.size() == 1);

        // UPDATE
        creee.setHeureFin(LocalTime.of(11, 0));
        creee.setMotif("Test CRUD modifié");
        Response ru = c.envoyer(new Request(RequestType.MODIFIER_RESERVATION).with("reservation", creee));
        verifier("UPDATE réservation : " + ru.getMessage(), ru.isSucces());

        // Créneau invalide
        Reservation inv = new Reservation(0, idSalle, jour, LocalTime.of(12, 0), LocalTime.of(11, 0), "invalide");
        verifier("Créneau fin < début refusé",
                !c.envoyer(new Request(RequestType.AJOUTER_RESERVATION).with("reservation", inv)).isSucces());

        // Non-admin ne peut pas gérer les salles
        verifier("Utilisateur simple ne peut pas ajouter de salle",
                !c.envoyer(new Request(RequestType.AJOUTER_SALLE)
                        .with("salle", new Salle(0, "X", "TD", 10, true))).isSucces());

        // ANNULER puis DELETE
        Response ra = c.envoyer(new Request(RequestType.ANNULER_RESERVATION).with("id", creee.getId()));
        verifier("ANNULATION réservation", ra.isSucces());
        Response rd = c.envoyer(new Request(RequestType.SUPPRIMER_RESERVATION).with("id", creee.getId()));
        verifier("DELETE réservation", rd.isSucces());

        // CRUD salles par l'admin
        ReservationClient admin = new ReservationClient("localhost", PORT);
        admin.connecter();
        verifier("Login admin", admin.login("admin@ensa.ma", "admin123").isSucces());
        Response as = admin.envoyer(new Request(RequestType.AJOUTER_SALLE)
                .with("salle", new Salle(0, "Salle Test JUnit", "TD", 20, true)));
        verifier("Admin : ajout salle", as.isSucces());
        Salle s = as.getData();
        s.setCapacite(25);
        verifier("Admin : modification salle",
                admin.envoyer(new Request(RequestType.MODIFIER_SALLE).with("salle", s)).isSucces());
        verifier("Admin : suppression salle",
                admin.envoyer(new Request(RequestType.SUPPRIMER_SALLE).with("id", s.getId())).isSucces());

        c.deconnecter();
        admin.deconnecter();
    }

    // ------------------------------------------------------------------ 2
    static void test2TroisClientsSimultanes() throws Exception {
        titre("2. Connexion de plusieurs clients simultanés");
        int n = 5;
        String[][] comptes = {
                {"admin@ensa.ma", "admin123"}, {"mustapha@ensa.ma", "user123"}, {"othman@ensa.ma", "user123"},
                {"yassir@ensa.ma", "user123"}, {"mustapha@ensa.ma", "user123"}};
        List<ReservationClient> clients = new ArrayList<>();
        ExecutorService pool = Executors.newFixedThreadPool(n);
        CountDownLatch depart = new CountDownLatch(1);
        List<Future<Boolean>> res = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            ReservationClient c = new ReservationClient("localhost", PORT);
            clients.add(c);
            String[] cpt = comptes[i];
            res.add(pool.submit(() -> {
                c.connecter();
                depart.await();
                boolean ok = c.login(cpt[0], cpt[1]).isSucces();
                for (int k = 0; k < 10 && ok; k++)
                    ok = c.envoyer(new Request(RequestType.STATISTIQUES)).isSucces()
                      && c.envoyer(new Request(RequestType.LISTER_RESERVATIONS)).isSucces();
                return ok;
            }));
        }
        Thread.sleep(300);
        int connectes = ReservationServer.nbClientsConnectes();
        depart.countDown();
        int okCount = 0;
        for (Future<Boolean> f : res) if (f.get(20, TimeUnit.SECONDS)) okCount++;
        verifier(connectes + " clients connectés en même temps au serveur (≥ 3)", connectes >= 3);
        verifier(okCount + "/" + n + " clients servis correctement en parallèle (20 requêtes chacun)", okCount == n);
        for (ReservationClient c : clients) c.deconnecter();
        pool.shutdown();
    }

    // ------------------------------------------------------------------ 3
    static void test3ReservationsConcurrentes(LocalDate jour) throws Exception {
        titre("3. Réservations concurrentes (même salle, créneaux qui se chevauchent)");
        int idSalle = idSalleParNom("Amphi A");
        String[][] comptes = {{"mustapha@ensa.ma", "user123"}, {"othman@ensa.ma", "user123"},
                {"yassir@ensa.ma", "user123"}, {"admin@ensa.ma", "admin123"}};
        // créneaux qui se chevauchent DEUX À DEUX (tous contiennent 15:00-15:30)
        LocalTime[][] creneaux = {{LocalTime.of(14, 0), LocalTime.of(16, 0)}, {LocalTime.of(15, 0), LocalTime.of(17, 0)},
                {LocalTime.of(13, 30), LocalTime.of(15, 30)}, {LocalTime.of(14, 0), LocalTime.of(16, 0)}};

        int n = comptes.length;
        ExecutorService pool = Executors.newFixedThreadPool(n);
        CyclicBarrier barriere = new CyclicBarrier(n);   // tous envoient au même instant
        AtomicInteger succes = new AtomicInteger(), refus = new AtomicInteger();
        List<Future<?>> fs = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            final int k = i;
            fs.add(pool.submit(() -> {
                ReservationClient c = new ReservationClient("localhost", PORT);
                c.connecter();
                c.login(comptes[k][0], comptes[k][1]);
                Reservation r = new Reservation(0, idSalle, jour, creneaux[k][0], creneaux[k][1], "Concurrence " + k);
                barriere.await();
                Response rep = c.envoyer(new Request(RequestType.AJOUTER_RESERVATION).with("reservation", r));
                System.out.printf("     %-18s %s-%s -> %s%n", comptes[k][0], creneaux[k][0], creneaux[k][1], rep.getMessage());
                if (rep.isSucces()) succes.incrementAndGet(); else refus.incrementAndGet();
                c.deconnecter();
                return null;
            }));
        }
        for (Future<?> f : fs) f.get(20, TimeUnit.SECONDS);
        pool.shutdown();
        verifier("Un seul client obtient la réservation (" + succes.get() + " succès)", succes.get() == 1);
        verifier("Les autres reçoivent « indisponible » (" + refus.get() + " refus)", refus.get() == n - 1);
        verifier("En base : 1 seule réservation confirmée sur ce créneau", compterConfirmees(idSalle, jour) == 1);
    }

    /** Même test en appelant directement le DAO depuis 10 threads, SANS le verrou Java du serveur. */
    static void test3bGarantieBaseDeDonnees(LocalDate jour) throws Exception {
        titre("3b. Garantie au niveau de la base (10 threads, sans verrou Java)");
        int idSalle = idSalleParNom("Salle Réunion");
        ReservationDAO dao = new ReservationDAO();
        int n = 10;
        ExecutorService pool = Executors.newFixedThreadPool(n);
        CyclicBarrier barriere = new CyclicBarrier(n);
        AtomicInteger succes = new AtomicInteger();
        List<Future<?>> fs = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            fs.add(pool.submit(() -> {
                Reservation r = new Reservation(2, idSalle, jour, LocalTime.of(10, 0), LocalTime.of(11, 0), "DB lock");
                barriere.await();
                try { dao.ajouter(r); succes.incrementAndGet(); }
                catch (ConflitReservationException ignored) {}
                return null;
            }));
        }
        for (Future<?> f : fs) f.get(20, TimeUnit.SECONDS);
        pool.shutdown();
        verifier("Transaction + SELECT … FOR UPDATE : 1 seul succès sur " + n, succes.get() == 1);

        // Insertion SQL brute (hors application) : le trigger doit refuser
        boolean refuse = false;
        try (Connection c = DatabaseConnection.getConnection();
             PreparedStatement ps = c.prepareStatement(
                     "INSERT INTO Reservation (idUtilisateur, idSalle, date, heureDebut, heureFin, motif) VALUES (3, ?, ?, '10:30', '11:30', 'SQL direct')")) {
            ps.setInt(1, idSalle);
            ps.setDate(2, java.sql.Date.valueOf(jour));
            ps.executeUpdate();
        } catch (SQLException e) {
            refuse = "45000".equals(e.getSQLState());
            System.out.println("     Trigger : " + e.getMessage());
        }
        verifier("Trigger SQL bloque un INSERT direct qui chevauche", refuse);
    }

    // ------------------------------------------------------------------ 4
    static void test4Fichiers() throws Exception {
        titre("4. Fichiers : logs.txt, export CSV, sérialisation binaire");
        File logs = new File("logs.txt");
        List<String> lignes = Files.readAllLines(logs.toPath(), StandardCharsets.UTF_8);
        verifier("logs.txt existe (" + lignes.size() + " lignes)", logs.exists() && !lignes.isEmpty());
        verifier("logs.txt contient date | utilisateur | opération | résultat",
                lignes.stream().anyMatch(l -> l.matches("\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2} \\|.*\\|.*LOGIN.*\\|.*SUCCES.*")));
        verifier("logs.txt trace les refus de réservation",
                lignes.stream().anyMatch(l -> l.contains("AJOUTER_RESERVATION") && l.contains("REFUSE")));

        ReservationClient c = new ReservationClient("localhost", PORT);
        c.connecter();
        c.login("admin@ensa.ma", "admin123");
        ArrayList<Reservation> toutes = c.envoyer(new Request(RequestType.LISTER_RESERVATIONS)).getData();
        c.deconnecter();

        File csv = new File("reservations_test.csv");
        FileManager.exporterCSV(toutes, csv);
        List<String> l = Files.readAllLines(csv.toPath(), StandardCharsets.UTF_8);
        verifier("Export CSV : en-tête + " + (l.size() - 1) + " lignes", l.size() == toutes.size() + 1
                && l.get(0).contains("id;utilisateur;salle;date"));

        File bin = new File("reservations_test.dat");
        FileManager.sauvegarderBinaire(toutes, bin);
        ArrayList<Reservation> relues = FileManager.lireBinaire(bin);
        verifier("Sérialisation binaire : " + relues.size() + " réservations relues à l'identique",
                relues.size() == toutes.size()
                && relues.get(0).getId() == toutes.get(0).getId()
                && relues.get(0).getNomSalle().equals(toutes.get(0).getNomSalle()));
    }

    // ------------------------------------------------------------------ 5
    static void test5PerteConnexion() throws Exception {
        titre("5. Perte de connexion avec le serveur");
        ReservationClient c = new ReservationClient("localhost", PORT);
        c.connecter();
        verifier("Client connecté et authentifié", c.login("mustapha@ensa.ma", "user123").isSucces());

        serveur.arreter();                    // panne serveur
        Thread.sleep(300);
        boolean exceptionPropre = false;
        long t0 = System.currentTimeMillis();
        try { c.envoyer(new Request(RequestType.LISTER_SALLES)); }
        catch (ReservationClient.ConnexionPerdueException e) {
            exceptionPropre = true;
            System.out.println("     Message affiché au client : " + e.getMessage());
        }
        long duree = System.currentTimeMillis() - t0;
        verifier("Serveur arrêté → ConnexionPerdueException (pas de crash)", exceptionPropre);
        verifier("Détection rapide de la panne (" + duree + " ms, aucun gel)", duree < 5000);

        serveur = new ReservationServer(PORT);   // redémarrage
        serveur.demarrerEnArrierePlan();
        Thread.sleep(500);
        Response r = c.envoyer(new Request(RequestType.LISTER_SALLES));
        verifier("Serveur relancé → reconnexion + ré-authentification automatiques", r.isSucces());
        c.deconnecter();
    }

    // ------------------------------------------------------------------ utilitaires
    static void titre(String t) { System.out.println("\n--- " + t + " ---"); }

    static void verifier(String libelle, boolean ok) {
        if (ok) reussis++; else echoues++;
        System.out.println((ok ? "  [OK]    " : "  [ECHEC] ") + libelle);
    }

    static int salle(List<Salle> salles, String nom) {
        return salles.stream().filter(s -> s.getNom().equals(nom)).findFirst().orElseThrow().getId();
    }

    static int idSalleParNom(String nom) throws SQLException {
        try (Connection c = DatabaseConnection.getConnection();
             PreparedStatement ps = c.prepareStatement("SELECT id FROM Salle WHERE nom = ?")) {
            ps.setString(1, nom);
            var rs = ps.executeQuery();
            rs.next();
            return rs.getInt(1);
        }
    }

    static int compterConfirmees(int idSalle, LocalDate jour) throws SQLException {
        try (Connection c = DatabaseConnection.getConnection();
             PreparedStatement ps = c.prepareStatement(
                     "SELECT COUNT(*) FROM Reservation WHERE idSalle = ? AND date = ? AND statut = 'CONFIRMEE'")) {
            ps.setInt(1, idSalle);
            ps.setDate(2, java.sql.Date.valueOf(jour));
            var rs = ps.executeQuery();
            rs.next();
            return rs.getInt(1);
        }
    }

    static void nettoyer(LocalDate jour) throws SQLException {
        try (Connection c = DatabaseConnection.getConnection();
             PreparedStatement ps = c.prepareStatement("DELETE FROM Reservation WHERE date = ?")) {
            ps.setDate(1, java.sql.Date.valueOf(jour));
            ps.executeUpdate();
        }
    }
}
