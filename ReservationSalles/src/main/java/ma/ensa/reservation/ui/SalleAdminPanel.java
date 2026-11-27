package ma.ensa.reservation.ui;

import ma.ensa.reservation.client.ReservationClient;
import ma.ensa.reservation.model.Salle;
import ma.ensa.reservation.net.Request;
import ma.ensa.reservation.net.RequestType;
import ma.ensa.reservation.net.Response;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.util.ArrayList;

/** Interface administrateur : ajout, modification et suppression des salles. */
public class SalleAdminPanel extends JPanel {

    private final ReservationClient client;
    private final Runnable apresModification;
    private final DefaultTableModel modele = new DefaultTableModel(
            new String[]{"ID", "Nom", "Type", "Capacité", "Disponible"}, 0) {
        @Override public boolean isCellEditable(int r, int c) { return false; }
        @Override public Class<?> getColumnClass(int c) {
            return c == 0 || c == 3 ? Integer.class : c == 4 ? Boolean.class : String.class;
        }
    };
    private final JTable table = new JTable(modele);
    private final JTextField champNom = new JTextField(16);
    private final JComboBox<String> champType = new JComboBox<>(new String[]{"Amphithéâtre", "TD", "TP", "Réunion"});
    private final JSpinner champCapacite = new JSpinner(new SpinnerNumberModel(30, 1, 1000, 1));
    private final JCheckBox champDispo = new JCheckBox("Disponible", true);
    private ArrayList<Salle> salles = new ArrayList<>();

    public SalleAdminPanel(ReservationClient client, Runnable apresModification) {
        this.client = client;
        this.apresModification = apresModification;
        setLayout(new BorderLayout(10, 10));
        setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
        champType.setEditable(true);

        table.setAutoCreateRowSorter(true);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setRowHeight(24);
        table.getSelectionModel().addListSelectionListener(e -> { if (!e.getValueIsAdjusting()) remplirFormulaire(); });

        JPanel form = new JPanel(new GridBagLayout());
        form.setBorder(BorderFactory.createTitledBorder("Salle"));
        GridBagConstraints g = new GridBagConstraints();
        g.insets = new Insets(5, 5, 5, 5); g.anchor = GridBagConstraints.WEST; g.fill = GridBagConstraints.HORIZONTAL;
        int y = 0;
        g.gridx = 0; g.gridy = y; form.add(new JLabel("Nom"), g);       g.gridx = 1; form.add(champNom, g);
        g.gridx = 0; g.gridy = ++y; form.add(new JLabel("Type"), g);    g.gridx = 1; form.add(champType, g);
        g.gridx = 0; g.gridy = ++y; form.add(new JLabel("Capacité"), g); g.gridx = 1; form.add(champCapacite, g);
        g.gridx = 1; g.gridy = ++y; form.add(champDispo, g);

        JButton ajouter = new JButton("Ajouter"), modifier = new JButton("Modifier"),
                supprimer = new JButton("Supprimer"), vider = new JButton("Nouveau");
        ajouter.addActionListener(e -> ajouter());
        modifier.addActionListener(e -> modifier());
        supprimer.addActionListener(e -> supprimer());
        vider.addActionListener(e -> { table.clearSelection(); viderFormulaire(); });
        JPanel boutons = new JPanel(new GridLayout(2, 2, 6, 6));
        boutons.add(ajouter); boutons.add(modifier); boutons.add(supprimer); boutons.add(vider);
        g.gridx = 0; g.gridy = ++y; g.gridwidth = 2; form.add(boutons, g);
        g.gridy = ++y; g.weighty = 1; form.add(Box.createVerticalGlue(), g);

        add(new JScrollPane(table), BorderLayout.CENTER);
        add(form, BorderLayout.EAST);
    }

    public void rafraichir() {
        Async.run(this, () -> client.envoyer(new Request(RequestType.LISTER_SALLES)), (Response r) -> {
            if (!r.isSucces()) { JOptionPane.showMessageDialog(this, r.getMessage()); return; }
            salles = r.getData();
            modele.setRowCount(0);
            for (Salle s : salles)
                modele.addRow(new Object[]{s.getId(), s.getNom(), s.getType(), s.getCapacite(), s.isDisponible()});
        });
    }

    private Salle selection() {
        int v = table.getSelectedRow();
        if (v < 0) return null;
        int id = (Integer) modele.getValueAt(table.convertRowIndexToModel(v), 0);
        return salles.stream().filter(s -> s.getId() == id).findFirst().orElse(null);
    }

    private void remplirFormulaire() {
        Salle s = selection();
        if (s == null) return;
        champNom.setText(s.getNom());
        champType.setSelectedItem(s.getType());
        champCapacite.setValue(s.getCapacite());
        champDispo.setSelected(s.isDisponible());
    }

    private void viderFormulaire() {
        champNom.setText(""); champType.setSelectedIndex(0); champCapacite.setValue(30); champDispo.setSelected(true);
    }

    private Salle lireFormulaire(int id) {
        String nom = champNom.getText().trim();
        Object type = champType.getSelectedItem();
        if (nom.isEmpty() || type == null || type.toString().isBlank()) {
            JOptionPane.showMessageDialog(this, "Le nom et le type sont obligatoires.");
            return null;
        }
        return new Salle(id, nom, type.toString().trim(), (Integer) champCapacite.getValue(), champDispo.isSelected());
    }

    private void ajouter() {
        Salle s = lireFormulaire(0);
        if (s != null) envoyer(new Request(RequestType.AJOUTER_SALLE).with("salle", s));
    }

    private void modifier() {
        Salle sel = selection();
        if (sel == null) { JOptionPane.showMessageDialog(this, "Sélectionnez une salle."); return; }
        Salle s = lireFormulaire(sel.getId());
        if (s != null) envoyer(new Request(RequestType.MODIFIER_SALLE).with("salle", s));
    }

    private void supprimer() {
        Salle sel = selection();
        if (sel == null) { JOptionPane.showMessageDialog(this, "Sélectionnez une salle."); return; }
        if (JOptionPane.showConfirmDialog(this, "Supprimer « " + sel.getNom() + " » ?\n"
                + "Ses réservations seront aussi supprimées.", "Confirmation", JOptionPane.YES_NO_OPTION)
                == JOptionPane.YES_OPTION)
            envoyer(new Request(RequestType.SUPPRIMER_SALLE).with("id", sel.getId()));
    }

    private void envoyer(Request req) {
        Async.run(this, () -> client.envoyer(req), r -> {
            if (r.isSucces()) { viderFormulaire(); rafraichir(); apresModification.run(); }
            else JOptionPane.showMessageDialog(this, r.getMessage(), "Erreur", JOptionPane.ERROR_MESSAGE);
        });
    }
}
