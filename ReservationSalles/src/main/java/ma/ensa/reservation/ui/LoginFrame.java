package ma.ensa.reservation.ui;

import ma.ensa.reservation.client.ReservationClient;
import ma.ensa.reservation.model.Utilisateur;
import ma.ensa.reservation.net.Response;

import javax.swing.*;
import java.awt.*;

/** Fenêtre d'authentification (email + mot de passe). */
public class LoginFrame extends JFrame {

    private final ReservationClient client;
    private final JTextField champEmail = new JTextField(22);
    private final JPasswordField champMdp = new JPasswordField(22);
    private final JButton btnConnexion = new JButton("Se connecter");
    private final JLabel lblEtat = new JLabel(" ");

    public LoginFrame(ReservationClient client) {
        super("Réservation de salles — Connexion");
        this.client = client;
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setResizable(false);

        JPanel p = new JPanel(new GridBagLayout());
        p.setBorder(BorderFactory.createEmptyBorder(24, 32, 20, 32));
        GridBagConstraints g = new GridBagConstraints();
        g.insets = new Insets(6, 6, 6, 6);
        g.fill = GridBagConstraints.HORIZONTAL;

        JLabel titre = new JLabel("Gestion des réservations de salles", SwingConstants.CENTER);
        titre.setFont(titre.getFont().deriveFont(Font.BOLD, 18f));
        g.gridx = 0; g.gridy = 0; g.gridwidth = 2; p.add(titre, g);

        JLabel sous = new JLabel("Serveur : " + client.getHote() + ":" + client.getPort(), SwingConstants.CENTER);
        sous.setForeground(Color.GRAY);
        g.gridy = 1; p.add(sous, g);

        g.gridwidth = 1;
        g.gridy = 2; g.gridx = 0; p.add(new JLabel("Email :"), g);
        g.gridx = 1; p.add(champEmail, g);
        g.gridy = 3; g.gridx = 0; p.add(new JLabel("Mot de passe :"), g);
        g.gridx = 1; p.add(champMdp, g);

        g.gridy = 4; g.gridx = 0; g.gridwidth = 2; p.add(btnConnexion, g);
        lblEtat.setForeground(new Color(180, 30, 30));
        g.gridy = 5; p.add(lblEtat, g);

        JLabel aide = new JLabel("<html><small>Comptes de test : admin@ensa.ma / admin123 — mustapha@ensa.ma / user123</small></html>");
        aide.setForeground(Color.GRAY);
        g.gridy = 6; p.add(aide, g);

        setContentPane(p);
        getRootPane().setDefaultButton(btnConnexion);
        btnConnexion.addActionListener(e -> seConnecter());
        pack();
        setLocationRelativeTo(null);
    }

    private void seConnecter() {
        String email = champEmail.getText().trim();
        String mdp = new String(champMdp.getPassword());
        if (email.isEmpty() || mdp.isEmpty()) { lblEtat.setText("Veuillez saisir l'email et le mot de passe."); return; }

        btnConnexion.setEnabled(false);
        lblEtat.setForeground(Color.DARK_GRAY);
        lblEtat.setText("Connexion en cours...");

        Async.run(this, () -> {
            if (!client.estConnecte()) client.connecter();
            return client.login(email, mdp);
        }, (Response rep) -> {
            if (rep.isSucces()) {
                Utilisateur u = rep.getData();
                new MainFrame(client, u).setVisible(true);
                dispose();
            } else {
                lblEtat.setForeground(new Color(180, 30, 30));
                lblEtat.setText(rep.getMessage());
            }
        }, () -> {
            btnConnexion.setEnabled(true);
            if ("Connexion en cours...".equals(lblEtat.getText())) {
                lblEtat.setForeground(new Color(180, 30, 30));
                lblEtat.setText("Serveur injoignable.");
            }
        });
    }
}
