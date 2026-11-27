package ma.ensa.reservation.ui;

import ma.ensa.reservation.client.ReservationClient;
import ma.ensa.reservation.model.Reservation;
import ma.ensa.reservation.model.Salle;
import ma.ensa.reservation.model.Utilisateur;
import ma.ensa.reservation.net.Request;
import ma.ensa.reservation.net.RequestType;
import ma.ensa.reservation.net.Response;

import javax.swing.*;
import javax.swing.table.DefaultTableCellRenderer;
import java.awt.*;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Date;

/** Gestion des réservations : ajout, modification, annulation, suppression, recherche, JTable. */
public class ReservationPanel extends JPanel {

    private final ReservationClient client;
    private final Utilisateur utilisateur;

    private final ReservationTableModel modele = new ReservationTableModel();
    private final JTable table = new JTable(modele);

    // recherche
    private final JTextField rechMotCle = new JTextField(14);
    private final JTextField rechDate = new JTextField(9);
    private final JComboBox<String> rechStatut = new JComboBox<>(new String[]{"Tous", "CONFIRMEE", "ANNULEE"});

    // formulaire
    private final JComboBox<Salle> champSalle = new JComboBox<>();
    private final JSpinner champDate = new JSpinner(new SpinnerDateModel());
    private final JComboBox<String> champDebut = new JComboBox<>(creneaux());
    private final JComboBox<String> champFin = new JComboBox<>(creneaux());
    private final JTextField champMotif = new JTextField(16);
    private final JComboBox<Reservation.Statut> champStatut = new JComboBox<>(Reservation.Statut.values());

    public ReservationPanel(ReservationClient client, Utilisateur utilisateur) {
        this.client = client;
        this.utilisateur = utilisateur;
        setLayout(new BorderLayout(10, 10));
        setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));

        // ---- barre de recherche ----
        JPanel rech = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
        rech.add(new JLabel("Recherche :")); rech.add(rechMotCle);
        rech.add(new JLabel("Date (aaaa-mm-jj) :")); rech.add(rechDate);
        rech.add(new JLabel("Statut :")); rech.add(rechStatut);
        JButton btnRech = new JButton("Rechercher"), btnTout = new JButton("Tout afficher");
        btnRech.addActionListener(e -> rechercher());
        btnTout.addActionListener(e -> { rechMotCle.setText(""); rechDate.setText(""); rechStatut.setSelectedIndex(0); rafraichir(); });
        rechMotCle.addActionListener(e -> rechercher());
        rech.add(btnRech); rech.add(btnTout);

        // ---- table ----
        table.setAutoCreateRowSorter(true);
        table.setRowHeight(24);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.getColumnModel().getColumn(0).setMaxWidth(50);
        table.getColumnModel().getColumn(7).setCellRenderer(new DefaultTableCellRenderer() {
            @Override public Component getTableCellRendererComponent(JTable t, Object v, boolean s, boolean f, int r, int c) {
                Component comp = super.getTableCellRendererComponent(t, v, s, f, r, c);
                if (!s) comp.setForeground("Annulée".equals(v) ? new Color(180, 40, 40) : new Color(20, 120, 50));
                return comp;
            }
        });
        table.getSelectionModel().addListSelectionListener(e -> { if (!e.getValueIsAdjusting()) remplirFormulaire(); });

        // ---- formulaire ----
        champDate.setEditor(new JSpinner.DateEditor(champDate, "yyyy-MM-dd"));
        champDebut.setSelectedItem("08:00");
        champFin.setSelectedItem("10:00");

        JPanel form = new JPanel(new GridBagLayout());
        form.setBorder(BorderFactory.createTitledBorder("Réservation"));
        GridBagConstraints g = new GridBagConstraints();
        g.insets = new Insets(5, 5, 5, 5); g.fill = GridBagConstraints.HORIZONTAL; g.anchor = GridBagConstraints.WEST;
        int y = 0;
        y = ligne(form, g, y, "Salle", champSalle);
        y = ligne(form, g, y, "Date", champDate);
        y = ligne(form, g, y, "Début", champDebut);
        y = ligne(form, g, y, "Fin", champFin);
        y = ligne(form, g, y, "Motif", champMotif);
        y = ligne(form, g, y, "Statut", champStatut);

        JButton ajouter = new JButton("Ajouter"), modifier = new JButton("Modifier"),
                annuler = new JButton("Annuler la résa."), supprimer = new JButton("Supprimer"),
                nouveau = new JButton("Nouveau"), rafraichir = new JButton("Rafraîchir");
        ajouter.addActionListener(e -> ajouter());
        modifier.addActionListener(e -> modifier());
        annuler.addActionListener(e -> annulerOuSupprimer(false));
        supprimer.addActionListener(e -> annulerOuSupprimer(true));
        nouveau.addActionListener(e -> { table.clearSelection(); viderFormulaire(); });
        rafraichir.addActionListener(e -> rafraichir());
        JPanel boutons = new JPanel(new GridLayout(3, 2, 6, 6));
        boutons.add(ajouter); boutons.add(modifier); boutons.add(annuler);
        boutons.add(supprimer); boutons.add(nouveau); boutons.add(rafraichir);
        g.gridx = 0; g.gridy = y++; g.gridwidth = 2; form.add(boutons, g);
        g.gridy = y; g.weighty = 1; form.add(Box.createVerticalGlue(), g);

        add(rech, BorderLayout.NORTH);
        add(new JScrollPane(table), BorderLayout.CENTER);
        add(form, BorderLayout.EAST);
    }

    private static int ligne(JPanel p, GridBagConstraints g, int y, String label, JComponent c) {
        g.gridwidth = 1; g.weighty = 0;
        g.gridx = 0; g.gridy = y; p.add(new JLabel(label), g);
        g.gridx = 1; p.add(c, g);
        return y + 1;
    }

    private static String[] creneaux() {
        ArrayList<String> l = new ArrayList<>();
        for (LocalTime t = LocalTime.of(7, 0); !t.isAfter(LocalTime.of(21, 0)); t = t.plusMinutes(15))
            l.add(t.toString());
        return l.toArray(new String[0]);
    }

    // ------------------------------------------------------------------ chargement
    public void chargerSalles() {
        Async.run(this, () -> client.envoyer(new Request(RequestType.LISTER_SALLES)), (Response r) -> {
            if (!r.isSucces()) return;
            ArrayList<Salle> salles = r.getData();
            champSalle.removeAllItems();
            for (Salle s : salles) if (s.isDisponible()) champSalle.addItem(s);
        });
    }

    public void rafraichir() {
        Async.run(this, () -> client.envoyer(new Request(RequestType.LISTER_RESERVATIONS)), this::afficher);
    }

    private void rechercher() {
        LocalDate d = null;
        if (!rechDate.getText().isBlank()) {
            try { d = LocalDate.parse(rechDate.getText().trim()); }
            catch (DateTimeParseException e) { JOptionPane.showMessageDialog(this, "Date invalide (format aaaa-mm-jj)."); return; }
        }
        String statut = rechStatut.getSelectedIndex() == 0 ? null : (String) rechStatut.getSelectedItem();
        Request req = new Request(RequestType.RECHERCHER_RESERVATIONS)
                .with("motCle", rechMotCle.getText()).with("date", d).with("statut", statut);
        Async.run(this, () -> client.envoyer(req), this::afficher);
    }

    private void afficher(Response r) {
        if (!r.isSucces()) { JOptionPane.showMessageDialog(this, r.getMessage()); return; }
        ArrayList<Reservation> l = r.getData();
        modele.setDonnees(l);
    }

    // ------------------------------------------------------------------ formulaire
    private Reservation selection() {
        int v = table.getSelectedRow();
        return v < 0 ? null : modele.get(table.convertRowIndexToModel(v));
    }

    private void remplirFormulaire() {
        Reservation r = selection();
        if (r == null) return;
        for (int i = 0; i < champSalle.getItemCount(); i++)
            if (champSalle.getItemAt(i).getId() == r.getIdSalle()) { champSalle.setSelectedIndex(i); break; }
        champDate.setValue(Date.from(r.getDate().atStartOfDay(ZoneId.systemDefault()).toInstant()));
        champDebut.setSelectedItem(r.getHeureDebut().toString());
        champFin.setSelectedItem(r.getHeureFin().toString());
        champMotif.setText(r.getMotif());
        champStatut.setSelectedItem(r.getStatut());
    }

    private void viderFormulaire() {
        champDate.setValue(new Date());
        champDebut.setSelectedItem("08:00");
        champFin.setSelectedItem("10:00");
        champMotif.setText("");
        champStatut.setSelectedItem(Reservation.Statut.CONFIRMEE);
    }

    private Reservation lireFormulaire() {
        Salle s = (Salle) champSalle.getSelectedItem();
        if (s == null) { JOptionPane.showMessageDialog(this, "Aucune salle disponible."); return null; }
        LocalDate d = ((Date) champDate.getValue()).toInstant().atZone(ZoneId.systemDefault()).toLocalDate();
        LocalTime debut = LocalTime.parse((String) champDebut.getSelectedItem());
        LocalTime fin = LocalTime.parse((String) champFin.getSelectedItem());
        if (!fin.isAfter(debut)) { JOptionPane.showMessageDialog(this, "L'heure de fin doit être après l'heure de début."); return null; }
        Reservation r = new Reservation(utilisateur.getId(), s.getId(), d, debut, fin, champMotif.getText().trim());
        r.setStatut((Reservation.Statut) champStatut.getSelectedItem());
        return r;
    }

    // ------------------------------------------------------------------ actions
    private void ajouter() {
        Reservation r = lireFormulaire();
        if (r == null) return;
        r.setStatut(Reservation.Statut.CONFIRMEE);
        envoyer(new Request(RequestType.AJOUTER_RESERVATION).with("reservation", r), true);
    }

    private void modifier() {
        Reservation sel = selection();
        if (sel == null) { JOptionPane.showMessageDialog(this, "Sélectionnez une réservation."); return; }
        Reservation r = lireFormulaire();
        if (r == null) return;
        r.setId(sel.getId());
        r.setIdUtilisateur(sel.getIdUtilisateur());
        envoyer(new Request(RequestType.MODIFIER_RESERVATION).with("reservation", r), true);
    }

    private void annulerOuSupprimer(boolean supprimer) {
        Reservation sel = selection();
        if (sel == null) { JOptionPane.showMessageDialog(this, "Sélectionnez une réservation."); return; }
        String quoi = supprimer ? "Supprimer définitivement" : "Annuler";
        if (JOptionPane.showConfirmDialog(this, quoi + " la réservation n°" + sel.getId() + " ?", "Confirmation",
                JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION) return;
        envoyer(new Request(supprimer ? RequestType.SUPPRIMER_RESERVATION : RequestType.ANNULER_RESERVATION)
                .with("id", sel.getId()), false);
    }

    private void envoyer(Request req, boolean afficherSucces) {
        Async.run(this, () -> client.envoyer(req), r -> {
            if (r.isSucces()) {
                if (afficherSucces) JOptionPane.showMessageDialog(this, r.getMessage(), "Succès", JOptionPane.INFORMATION_MESSAGE);
                rafraichir();
            } else {
                JOptionPane.showMessageDialog(this, r.getMessage(), "Opération refusée", JOptionPane.WARNING_MESSAGE);
            }
        });
    }
}
