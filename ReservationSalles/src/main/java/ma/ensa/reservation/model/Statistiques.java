package ma.ensa.reservation.model;

import java.io.Serializable;
import java.util.LinkedHashMap;
import java.util.Map;

/** Statistiques affichées dans le tableau de bord. */
public class Statistiques implements Serializable {
    private static final long serialVersionUID = 1L;

    public int nbSalles;
    public int nbSallesDisponibles;
    public int nbReservations;
    public int nbConfirmees;
    public int nbAnnulees;
    public int nbAujourdhui;
    public int nbUtilisateurs;
    /** Nombre de réservations confirmées par salle (nom -> nombre). */
    public Map<String, Integer> reservationsParSalle = new LinkedHashMap<>();
}
