package ma.ensa.reservation.ui;

import ma.ensa.reservation.client.ReservationClient;
import ma.ensa.reservation.model.Statistiques;
import ma.ensa.reservation.net.Request;
import ma.ensa.reservation.net.RequestType;
import ma.ensa.reservation.net.Response;

import javax.swing.*;
import java.awt.*;
import java.util.LinkedHashMap;
import java.util.Map;

/** Tableau de bord : indicateurs clés + histogramme des réservations par salle. */
public class DashboardPanel extends JPanel {

    private final ReservationClient client;
    private final JLabel vSalles = valeur(), vDispo = valeur(), vRes = valeur(),
                         vConf = valeur(), vAnn = valeur(), vAuj = valeur();
    private final Histogramme histogramme = new Histogramme();

    public DashboardPanel(ReservationClient client) {
        this.client = client;
        setLayout(new BorderLayout(10, 10));
        setBorder(BorderFactory.createEmptyBorder(14, 14, 14, 14));

        JPanel cartes = new JPanel(new GridLayout(1, 6, 10, 10));
        cartes.add(carte("Salles", vSalles));
        cartes.add(carte("Salles disponibles", vDispo));
        cartes.add(carte("Réservations", vRes));
        cartes.add(carte("Confirmées", vConf));
        cartes.add(carte("Annulées", vAnn));
        cartes.add(carte("Aujourd'hui", vAuj));

        JPanel haut = new JPanel(new BorderLayout());
        JButton btn = new JButton("Rafraîchir");
        btn.addActionListener(e -> rafraichir());
        JPanel ligneBtn = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        ligneBtn.add(btn);
        haut.add(cartes, BorderLayout.CENTER);
        haut.add(ligneBtn, BorderLayout.SOUTH);

        histogramme.setBorder(BorderFactory.createTitledBorder("Réservations confirmées par salle"));
        add(haut, BorderLayout.NORTH);
        add(histogramme, BorderLayout.CENTER);
    }

    public void rafraichir() {
        Async.run(this, () -> client.envoyer(new Request(RequestType.STATISTIQUES)), (Response r) -> {
            if (!r.isSucces()) { JOptionPane.showMessageDialog(this, r.getMessage()); return; }
            Statistiques s = r.getData();
            vSalles.setText(String.valueOf(s.nbSalles));
            vDispo.setText(String.valueOf(s.nbSallesDisponibles));
            vRes.setText(String.valueOf(s.nbReservations));
            vConf.setText(String.valueOf(s.nbConfirmees));
            vAnn.setText(String.valueOf(s.nbAnnulees));
            vAuj.setText(String.valueOf(s.nbAujourdhui));
            histogramme.setDonnees(s.reservationsParSalle);
        });
    }

    private static JLabel valeur() {
        JLabel l = new JLabel("–", SwingConstants.CENTER);
        l.setFont(l.getFont().deriveFont(Font.BOLD, 28f));
        l.setForeground(new Color(30, 80, 160));
        return l;
    }

    private static JPanel carte(String titre, JLabel valeur) {
        JPanel p = new JPanel(new BorderLayout());
        p.setBackground(Color.WHITE);
        p.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(210, 215, 225)),
                BorderFactory.createEmptyBorder(10, 10, 10, 10)));
        JLabel t = new JLabel(titre, SwingConstants.CENTER);
        t.setForeground(Color.GRAY);
        p.add(t, BorderLayout.NORTH);
        p.add(valeur, BorderLayout.CENTER);
        return p;
    }

    /** Histogramme horizontal dessiné avec Graphics2D. */
    static class Histogramme extends JPanel {
        private Map<String, Integer> donnees = new LinkedHashMap<>();

        void setDonnees(Map<String, Integer> d) { donnees = d; repaint(); }

        @Override protected void paintComponent(Graphics g0) {
            super.paintComponent(g0);
            Graphics2D g = (Graphics2D) g0;
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            Insets in = getInsets();
            int x0 = in.left + 140, y = in.top + 16, largeurMax = getWidth() - x0 - in.right - 50;
            int max = donnees.values().stream().mapToInt(Integer::intValue).max().orElse(1);
            if (max == 0) max = 1;
            int hBarre = Math.max(14, Math.min(28, (getHeight() - in.top - in.bottom - 20) / Math.max(1, donnees.size()) - 8));
            FontMetrics fm = g.getFontMetrics();
            for (Map.Entry<String, Integer> e : donnees.entrySet()) {
                g.setColor(Color.DARK_GRAY);
                g.drawString(e.getKey(), in.left + 10, y + hBarre / 2 + fm.getAscent() / 2 - 2);
                int w = (int) ((double) e.getValue() / max * largeurMax);
                g.setColor(new Color(60, 120, 200));
                g.fillRoundRect(x0, y, Math.max(w, 2), hBarre, 6, 6);
                g.setColor(Color.DARK_GRAY);
                g.drawString(String.valueOf(e.getValue()), x0 + w + 8, y + hBarre / 2 + fm.getAscent() / 2 - 2);
                y += hBarre + 8;
            }
        }
    }
}
