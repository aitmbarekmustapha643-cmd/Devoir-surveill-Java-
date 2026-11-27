package ma.ensa.reservation.ui;

import ma.ensa.reservation.model.Reservation;

import javax.swing.table.AbstractTableModel;
import java.util.ArrayList;
import java.util.List;

public class ReservationTableModel extends AbstractTableModel {
    private static final String[] COLONNES = {"N°", "Utilisateur", "Salle", "Date", "Début", "Fin", "Motif", "Statut"};
    private List<Reservation> donnees = new ArrayList<>();

    public void setDonnees(List<Reservation> l) { donnees = l; fireTableDataChanged(); }
    public Reservation get(int ligneModele) { return donnees.get(ligneModele); }

    @Override public int getRowCount() { return donnees.size(); }
    @Override public int getColumnCount() { return COLONNES.length; }
    @Override public String getColumnName(int c) { return COLONNES[c]; }
    @Override public Class<?> getColumnClass(int c) { return c == 0 ? Integer.class : String.class; }

    @Override public Object getValueAt(int l, int c) {
        Reservation r = donnees.get(l);
        switch (c) {
            case 0: return r.getId();
            case 1: return r.getNomUtilisateur();
            case 2: return r.getNomSalle();
            case 3: return String.valueOf(r.getDate());
            case 4: return String.valueOf(r.getHeureDebut());
            case 5: return String.valueOf(r.getHeureFin());
            case 6: return r.getMotif();
            default: return r.getStatut() == Reservation.Statut.CONFIRMEE ? "Confirmée" : "Annulée";
        }
    }
}
