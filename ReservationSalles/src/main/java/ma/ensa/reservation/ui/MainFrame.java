package ma.ensa.reservation.ui;

import ma.ensa.reservation.client.ReservationClient;
import ma.ensa.reservation.model.Reservation;
import ma.ensa.reservation.model.Utilisateur;
import ma.ensa.reservation.net.Request;
import ma.ensa.reservation.net.RequestType;
import ma.ensa.reservation.net.Response;
import ma.ensa.reservation.util.FileManager;

import javax.swing.*;
import javax.swing.filechooser.FileNameExtensionFilter;
import java.awt.*;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.File;
import java.util.ArrayList;

/** Fenêtre principale : tableau de bord, réservations, administration des salles. */
public class MainFrame extends JFrame {

    private final ReservationClient client;
    private final Utilisateur utilisateur;
    private final JLabel lblConnexion = new JLabel();
    private final DashboardPanel dashboard;
    private final ReservationPanel reservations;
    private SalleAdminPanel adminSalles;

    public MainFrame(ReservationClient client, Utilisateur utilisateur) {
        super("Réservation de salles — " + utilisateur.getNom() + " (" + utilisateur.getRole() + ")");
        this.client = client;
        this.utilisateur = utilisateur;
        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
        setSize(1100, 680);
        setMinimumSize(new Dimension(900, 560));
        setLocationRelativeTo(null);

        dashboard = new DashboardPanel(client);
        reservations = new ReservationPanel(client, utilisateur);

        JTabbedPane onglets = new JTabbedPane();
        onglets.addTab("Tableau de bord", dashboard);
        onglets.addTab("Réservations", reservations);
        if (utilisateur.isAdmin()) {
            adminSalles = new SalleAdminPanel(client, () -> { reservations.chargerSalles(); dashboard.rafraichir(); });
            onglets.addTab("Administration des salles", adminSalles);
        }
        onglets.addChangeListener(e -> {
            Component c = onglets.getSelectedComponent();
            if (c == dashboard) dashboard.rafraichir();
            else if (c == reservations) reservations.rafraichir();
            else if (c == adminSalles) adminSalles.rafraichir();
        });

        setJMenuBar(creerMenu());
        add(onglets, BorderLayout.CENTER);
        add(creerBarreEtat(), BorderLayout.SOUTH);

        Async.onConnexionPerdue = () -> etatConnexion(false);
        Async.onConnexionOk = () -> etatConnexion(true);
        etatConnexion(true);

        addWindowListener(new WindowAdapter() {
            @Override public void windowClosing(WindowEvent e) { quitter(); }
        });

        dashboard.rafraichir();
        reservations.chargerSalles();
        reservations.rafraichir();
    }

    private JMenuBar creerMenu() {
        JMenuBar mb = new JMenuBar();
        JMenu fichier = new JMenu("Fichier");

        JMenuItem csv = new JMenuItem("Exporter les réservations en CSV...");
        csv.addActionListener(e -> exporterCSV());
        JMenuItem sauver = new JMenuItem("Sauvegarder les réservations (binaire)...");
        sauver.addActionListener(e -> sauvegarderBinaire());
        JMenuItem lire = new JMenuItem("Ouvrir une sauvegarde binaire...");
        lire.addActionListener(e -> lireBinaire());
        JMenuItem deco = new JMenuItem("Se déconnecter");
        deco.addActionListener(e -> seDeconnecter());
        JMenuItem quitter = new JMenuItem("Quitter");
        quitter.addActionListener(e -> quitter());

        fichier.add(csv); fichier.add(sauver); fichier.add(lire);
        fichier.addSeparator(); fichier.add(deco); fichier.add(quitter);

        JMenu serveur = new JMenu("Serveur");
        JMenuItem ping = new JMenuItem("Tester la connexion");
        ping.addActionListener(e -> Async.run(this, () -> client.envoyer(new Request(RequestType.PING)),
                r -> JOptionPane.showMessageDialog(this, "Serveur joignable (" + r.getMessage() + ").")));
        serveur.add(ping);

        mb.add(fichier);
        mb.add(serveur);
        return mb;
    }

    private JPanel creerBarreEtat() {
        JPanel p = new JPanel(new BorderLayout());
        p.setBorder(BorderFactory.createEmptyBorder(4, 10, 4, 10));
        p.add(new JLabel("Connecté en tant que " + utilisateur.getEmail()), BorderLayout.WEST);
        p.add(lblConnexion, BorderLayout.EAST);
        return p;
    }

    private void etatConnexion(boolean ok) {
        lblConnexion.setText(ok ? "● Serveur " + client.getHote() + ":" + client.getPort() + " — connecté"
                                : "● Serveur injoignable — nouvelle tentative à la prochaine action");
        lblConnexion.setForeground(ok ? new Color(20, 130, 60) : new Color(190, 30, 30));
    }

    // ------------------------------------------------------------------ fichiers
    private ArrayList<Reservation> chargerToutesReservations() throws Exception {
        Response r = client.envoyer(new Request(RequestType.LISTER_RESERVATIONS));
        if (!r.isSucces()) throw new Exception(r.getMessage());
        return r.getData();
    }

    private void exporterCSV() {
        JFileChooser fc = new JFileChooser();
        fc.setSelectedFile(new File("reservations.csv"));
        fc.setFileFilter(new FileNameExtensionFilter("Fichier CSV", "csv"));
        if (fc.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) return;
        File f = fc.getSelectedFile();
        Async.run(this, () -> {
            ArrayList<Reservation> l = chargerToutesReservations();
            FileManager.exporterCSV(l, f);
            return l.size();
        }, n -> JOptionPane.showMessageDialog(this, n + " réservation(s) exportée(s) dans\n" + f.getAbsolutePath()));
    }

    private void sauvegarderBinaire() {
        JFileChooser fc = new JFileChooser();
        fc.setSelectedFile(new File("reservations.dat"));
        if (fc.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) return;
        File f = fc.getSelectedFile();
        Async.run(this, () -> {
            ArrayList<Reservation> l = chargerToutesReservations();
            FileManager.sauvegarderBinaire(l, f);
            return l.size();
        }, n -> JOptionPane.showMessageDialog(this, n + " réservation(s) sérialisée(s) dans\n" + f.getAbsolutePath()));
    }

    private void lireBinaire() {
        JFileChooser fc = new JFileChooser();
        if (fc.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) return;
        File f = fc.getSelectedFile();
        Async.run(this, () -> FileManager.lireBinaire(f), liste -> {
            ReservationTableModel m = new ReservationTableModel();
            m.setDonnees(liste);
            JTable t = new JTable(m);
            t.setAutoCreateRowSorter(true);
            JScrollPane sp = new JScrollPane(t);
            sp.setPreferredSize(new Dimension(850, 350));
            JOptionPane.showMessageDialog(this, sp,
                    "Sauvegarde " + f.getName() + " — " + liste.size() + " réservation(s)", JOptionPane.PLAIN_MESSAGE);
        });
    }

    // ------------------------------------------------------------------ session
    private void seDeconnecter() {
        new Thread(client::deconnecter).start();
        dispose();
        new LoginFrame(new ReservationClient(client.getHote(), client.getPort())).setVisible(true);
    }

    private void quitter() {
        if (JOptionPane.showConfirmDialog(this, "Quitter l'application ?", "Quitter",
                JOptionPane.YES_NO_OPTION) == JOptionPane.YES_OPTION) {
            client.deconnecter();
            System.exit(0);
        }
    }
}
