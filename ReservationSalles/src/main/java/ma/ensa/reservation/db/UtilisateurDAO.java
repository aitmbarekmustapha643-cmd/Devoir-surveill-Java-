package ma.ensa.reservation.db;

import ma.ensa.reservation.model.Utilisateur;
import ma.ensa.reservation.util.PasswordUtil;

import java.sql.*;

public class UtilisateurDAO {

    /** Retourne l'utilisateur si email/mot de passe sont corrects, sinon null. */
    public Utilisateur authentifier(String email, String motDePasse) throws SQLException {
        String sql = "SELECT id, nom, email, role FROM Utilisateur WHERE email = ? AND motDePasse = ?";
        try (Connection c = DatabaseConnection.getConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, email);
            ps.setString(2, PasswordUtil.sha256(motDePasse));
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return new Utilisateur(rs.getInt("id"), rs.getString("nom"), rs.getString("email"),
                            Utilisateur.Role.valueOf(rs.getString("role")));
                }
                return null;
            }
        }
    }

    public int compter() throws SQLException {
        try (Connection c = DatabaseConnection.getConnection();
             Statement st = c.createStatement();
             ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM Utilisateur")) {
            rs.next();
            return rs.getInt(1);
        }
    }
}
