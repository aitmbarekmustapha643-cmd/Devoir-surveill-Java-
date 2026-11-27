package ma.ensa.reservation.db;

import ma.ensa.reservation.model.Reservation;
import ma.ensa.reservation.model.Statistiques;

import java.sql.*;
import java.time.LocalDate;
import java.util.ArrayList;

/**
 * Opérations CRUD sur les réservations.
 *
 * Gestion des conflits garantie AU NIVEAU DE LA BASE :
 *   1. Transaction + SELECT ... FOR UPDATE sur la ligne de la Salle :
 *      deux transactions qui réservent la même salle sont sérialisées par InnoDB,
 *      la seconde attend que la première ait fait COMMIT, puis voit sa réservation.
 *   2. Vérification du chevauchement dans la même transaction.
 *   3. Triggers SQL (voir ReservationDB.sql) : filet de sécurité si quelqu'un
 *      insère directement en base sans passer par l'application.
 */
public class ReservationDAO {

    private static final String SELECT_JOIN =
            "SELECT r.*, u.nom AS nomUtilisateur, s.nom AS nomSalle " +
            "FROM Reservation r " +
            "JOIN Utilisateur u ON u.id = r.idUtilisateur " +
            "JOIN Salle s ON s.id = r.idSalle ";

    private static final String SQL_CONFLIT =
            "SELECT COUNT(*) FROM Reservation WHERE idSalle = ? AND date = ? AND statut = 'CONFIRMEE' " +
            "AND heureDebut < ? AND heureFin > ? AND id <> ?";

    // ------------------------------------------------------------------ CREATE
    public Reservation ajouter(Reservation r) throws SQLException, ConflitReservationException {
        valider(r);
        try (Connection c = DatabaseConnection.getConnection()) {
            c.setAutoCommit(false);
            c.setTransactionIsolation(Connection.TRANSACTION_READ_COMMITTED);
            try {
                verrouillerSalleEtVerifier(c, r, 0);
                String sql = "INSERT INTO Reservation (idUtilisateur, idSalle, date, heureDebut, heureFin, motif, statut) " +
                             "VALUES (?, ?, ?, ?, ?, ?, ?)";
                try (PreparedStatement ps = c.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
                    ps.setInt(1, r.getIdUtilisateur());
                    ps.setInt(2, r.getIdSalle());
                    ps.setDate(3, Date.valueOf(r.getDate()));
                    ps.setTime(4, Time.valueOf(r.getHeureDebut()));
                    ps.setTime(5, Time.valueOf(r.getHeureFin()));
                    ps.setString(6, r.getMotif());
                    ps.setString(7, Reservation.Statut.CONFIRMEE.name());
                    ps.executeUpdate();
                    try (ResultSet k = ps.getGeneratedKeys()) { if (k.next()) r.setId(k.getInt(1)); }
                }
                c.commit();
                r.setStatut(Reservation.Statut.CONFIRMEE);
                return r;
            } catch (ConflitReservationException e) {
                c.rollback();
                throw e;
            } catch (SQLException e) {
                c.rollback();
                if (estConflitTrigger(e)) // refus par le trigger SQL
                    throw new ConflitReservationException("Salle indisponible : chevauchement détecté par la base.");
                throw e;
            } finally {
                c.setAutoCommit(true);
            }
        }
    }

    // ------------------------------------------------------------------ READ
    public ArrayList<Reservation> lister() throws SQLException {
        return requete(SELECT_JOIN + "ORDER BY r.date DESC, r.heureDebut", null);
    }

    /** Recherche par mot-clé (salle, utilisateur, motif), date optionnelle et statut optionnel. */
    public ArrayList<Reservation> rechercher(String motCle, LocalDate date, String statut) throws SQLException {
        StringBuilder sql = new StringBuilder(SELECT_JOIN + "WHERE 1=1 ");
        ArrayList<Object> params = new ArrayList<>();
        if (motCle != null && !motCle.isBlank()) {
            sql.append("AND (s.nom LIKE ? OR u.nom LIKE ? OR r.motif LIKE ?) ");
            String like = "%" + motCle.trim() + "%";
            params.add(like); params.add(like); params.add(like);
        }
        if (date != null) { sql.append("AND r.date = ? "); params.add(Date.valueOf(date)); }
        if (statut != null && !statut.isBlank()) { sql.append("AND r.statut = ? "); params.add(statut); }
        sql.append("ORDER BY r.date DESC, r.heureDebut");
        return requete(sql.toString(), params);
    }

    public Reservation trouver(int id) throws SQLException {
        ArrayList<Object> p = new ArrayList<>();
        p.add(id);
        ArrayList<Reservation> l = requete(SELECT_JOIN + "WHERE r.id = ?", p);
        return l.isEmpty() ? null : l.get(0);
    }

    // ------------------------------------------------------------------ UPDATE
    public boolean modifier(Reservation r) throws SQLException, ConflitReservationException {
        valider(r);
        try (Connection c = DatabaseConnection.getConnection()) {
            c.setAutoCommit(false);
            c.setTransactionIsolation(Connection.TRANSACTION_READ_COMMITTED);
            try {
                if (r.getStatut() == Reservation.Statut.CONFIRMEE) verrouillerSalleEtVerifier(c, r, r.getId());
                String sql = "UPDATE Reservation SET idSalle = ?, date = ?, heureDebut = ?, heureFin = ?, motif = ?, statut = ? " +
                             "WHERE id = ?";
                int n;
                try (PreparedStatement ps = c.prepareStatement(sql)) {
                    ps.setInt(1, r.getIdSalle());
                    ps.setDate(2, Date.valueOf(r.getDate()));
                    ps.setTime(3, Time.valueOf(r.getHeureDebut()));
                    ps.setTime(4, Time.valueOf(r.getHeureFin()));
                    ps.setString(5, r.getMotif());
                    ps.setString(6, r.getStatut().name());
                    ps.setInt(7, r.getId());
                    n = ps.executeUpdate();
                }
                c.commit();
                return n == 1;
            } catch (ConflitReservationException e) {
                c.rollback();
                throw e;
            } catch (SQLException e) {
                c.rollback();
                if (estConflitTrigger(e)) // refus par le trigger SQL
                    throw new ConflitReservationException("Salle indisponible : chevauchement détecté par la base.");
                throw e;
            } finally {
                c.setAutoCommit(true);
            }
        }
    }

    /** Annulation = passage au statut ANNULEE (la ligne est conservée pour l'historique). */
    public boolean annuler(int id) throws SQLException {
        try (Connection c = DatabaseConnection.getConnection();
             PreparedStatement ps = c.prepareStatement("UPDATE Reservation SET statut = 'ANNULEE' WHERE id = ?")) {
            ps.setInt(1, id);
            return ps.executeUpdate() == 1;
        }
    }

    // ------------------------------------------------------------------ DELETE
    public boolean supprimer(int id) throws SQLException {
        try (Connection c = DatabaseConnection.getConnection();
             PreparedStatement ps = c.prepareStatement("DELETE FROM Reservation WHERE id = ?")) {
            ps.setInt(1, id);
            return ps.executeUpdate() == 1;
        }
    }

    // ------------------------------------------------------------------ STATS
    public Statistiques statistiques() throws SQLException {
        Statistiques s = new Statistiques();
        try (Connection c = DatabaseConnection.getConnection(); Statement st = c.createStatement()) {
            try (ResultSet rs = st.executeQuery(
                    "SELECT COUNT(*), COALESCE(SUM(disponible),0) FROM Salle")) {
                rs.next(); s.nbSalles = rs.getInt(1); s.nbSallesDisponibles = rs.getInt(2);
            }
            try (ResultSet rs = st.executeQuery(
                    "SELECT COUNT(*), COALESCE(SUM(statut='CONFIRMEE'),0), COALESCE(SUM(statut='ANNULEE'),0), " +
                    "COALESCE(SUM(date = CURDATE() AND statut='CONFIRMEE'),0) FROM Reservation")) {
                rs.next();
                s.nbReservations = rs.getInt(1); s.nbConfirmees = rs.getInt(2);
                s.nbAnnulees = rs.getInt(3); s.nbAujourdhui = rs.getInt(4);
            }
            try (ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM Utilisateur")) {
                rs.next(); s.nbUtilisateurs = rs.getInt(1);
            }
            try (ResultSet rs = st.executeQuery(
                    "SELECT s.nom, COUNT(r.id) FROM Salle s LEFT JOIN Reservation r " +
                    "ON r.idSalle = s.id AND r.statut = 'CONFIRMEE' GROUP BY s.id, s.nom ORDER BY COUNT(r.id) DESC, s.nom")) {
                while (rs.next()) s.reservationsParSalle.put(rs.getString(1), rs.getInt(2));
            }
        }
        return s;
    }

    // ------------------------------------------------------------------ interne
    /**
     * Verrouille la salle (FOR UPDATE) puis vérifie disponibilité et chevauchement.
     * Le verrou est conservé jusqu'au commit/rollback de la transaction appelante.
     */
    private void verrouillerSalleEtVerifier(Connection c, Reservation r, int idAExclure)
            throws SQLException, ConflitReservationException {
        try (PreparedStatement ps = c.prepareStatement("SELECT disponible FROM Salle WHERE id = ? FOR UPDATE")) {
            ps.setInt(1, r.getIdSalle());
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) throw new ConflitReservationException("Salle introuvable.");
                if (!rs.getBoolean(1)) throw new ConflitReservationException("Salle indisponible (hors service).");
            }
        }
        try (PreparedStatement ps = c.prepareStatement(SQL_CONFLIT)) {
            ps.setInt(1, r.getIdSalle());
            ps.setDate(2, Date.valueOf(r.getDate()));
            ps.setTime(3, Time.valueOf(r.getHeureFin()));
            ps.setTime(4, Time.valueOf(r.getHeureDebut()));
            ps.setInt(5, idAExclure);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                if (rs.getInt(1) > 0)
                    throw new ConflitReservationException(
                            "Salle indisponible : déjà réservée sur ce créneau (" + r.getDate() + " "
                            + r.getHeureDebut() + "-" + r.getHeureFin() + ").");
            }
        }
    }

    private void valider(Reservation r) throws ConflitReservationException {
        if (r.getDate() == null || r.getHeureDebut() == null || r.getHeureFin() == null)
            throw new ConflitReservationException("Date et heures obligatoires.");
        if (!r.getHeureFin().isAfter(r.getHeureDebut()))
            throw new ConflitReservationException("L'heure de fin doit être après l'heure de début.");
    }

    private ArrayList<Reservation> requete(String sql, ArrayList<Object> params) throws SQLException {
        ArrayList<Reservation> res = new ArrayList<>();
        try (Connection c = DatabaseConnection.getConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            if (params != null) for (int i = 0; i < params.size(); i++) ps.setObject(i + 1, params.get(i));
            try (ResultSet rs = ps.executeQuery()) { while (rs.next()) res.add(map(rs)); }
        }
        return res;
    }

    private Reservation map(ResultSet rs) throws SQLException {
        Reservation r = new Reservation();
        r.setId(rs.getInt("id"));
        r.setIdUtilisateur(rs.getInt("idUtilisateur"));
        r.setIdSalle(rs.getInt("idSalle"));
        r.setDate(rs.getDate("date").toLocalDate());
        r.setHeureDebut(rs.getTime("heureDebut").toLocalTime());
        r.setHeureFin(rs.getTime("heureFin").toLocalTime());
        r.setMotif(rs.getString("motif"));
        r.setStatut(Reservation.Statut.valueOf(rs.getString("statut")));
        r.setNomUtilisateur(rs.getString("nomUtilisateur"));
        r.setNomSalle(rs.getString("nomSalle"));
        return r;
    }

    /** Le trigger SQL lève SQLSTATE 45000 en cas de chevauchement. */
    private static boolean estConflitTrigger(SQLException e) { return "45000".equals(e.getSQLState()); }
}
