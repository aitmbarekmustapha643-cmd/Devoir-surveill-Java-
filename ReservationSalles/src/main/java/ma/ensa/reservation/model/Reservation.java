package ma.ensa.reservation.model;

import java.io.Serializable;
import java.time.LocalDate;
import java.time.LocalTime;

/** Réservation d'une salle par un utilisateur sur un créneau. */
public class Reservation implements Serializable {
    private static final long serialVersionUID = 1L;

    public enum Statut { CONFIRMEE, ANNULEE }

    private int id;
    private int idUtilisateur;
    private int idSalle;
    private LocalDate date;
    private LocalTime heureDebut;
    private LocalTime heureFin;
    private String motif;
    private Statut statut = Statut.CONFIRMEE;

    // Champs d'affichage (remplis par jointure, non stockés dans la table)
    private String nomUtilisateur;
    private String nomSalle;

    public Reservation() {}

    public Reservation(int idUtilisateur, int idSalle, LocalDate date,
                       LocalTime heureDebut, LocalTime heureFin, String motif) {
        this.idUtilisateur = idUtilisateur; this.idSalle = idSalle; this.date = date;
        this.heureDebut = heureDebut; this.heureFin = heureFin; this.motif = motif;
    }

    /** Vrai si les deux créneaux se chevauchent (même salle, même jour). */
    public boolean chevauche(Reservation o) {
        return idSalle == o.idSalle && date.equals(o.date)
                && heureDebut.isBefore(o.heureFin) && heureFin.isAfter(o.heureDebut);
    }

    public int getId() { return id; }
    public void setId(int id) { this.id = id; }
    public int getIdUtilisateur() { return idUtilisateur; }
    public void setIdUtilisateur(int idUtilisateur) { this.idUtilisateur = idUtilisateur; }
    public int getIdSalle() { return idSalle; }
    public void setIdSalle(int idSalle) { this.idSalle = idSalle; }
    public LocalDate getDate() { return date; }
    public void setDate(LocalDate date) { this.date = date; }
    public LocalTime getHeureDebut() { return heureDebut; }
    public void setHeureDebut(LocalTime heureDebut) { this.heureDebut = heureDebut; }
    public LocalTime getHeureFin() { return heureFin; }
    public void setHeureFin(LocalTime heureFin) { this.heureFin = heureFin; }
    public String getMotif() { return motif; }
    public void setMotif(String motif) { this.motif = motif; }
    public Statut getStatut() { return statut; }
    public void setStatut(Statut statut) { this.statut = statut; }
    public String getNomUtilisateur() { return nomUtilisateur; }
    public void setNomUtilisateur(String nomUtilisateur) { this.nomUtilisateur = nomUtilisateur; }
    public String getNomSalle() { return nomSalle; }
    public void setNomSalle(String nomSalle) { this.nomSalle = nomSalle; }

    @Override public String toString() {
        return "Reservation#" + id + " [" + nomSalle + " " + date + " " + heureDebut + "-" + heureFin
                + ", " + nomUtilisateur + ", " + statut + "]";
    }
}
