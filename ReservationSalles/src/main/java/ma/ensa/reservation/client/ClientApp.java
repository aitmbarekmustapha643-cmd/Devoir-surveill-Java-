package ma.ensa.reservation.client;

import ma.ensa.reservation.ui.LoginFrame;

import javax.swing.*;

/** Point d'entrée du client graphique. Arguments optionnels : hôte port. */
public class ClientApp {
    public static void main(String[] args) {
        String hote = args.length > 0 ? args[0] : "localhost";
        int port = args.length > 1 ? Integer.parseInt(args[1]) : 5000;
        try {
            for (UIManager.LookAndFeelInfo i : UIManager.getInstalledLookAndFeels())
                if ("Nimbus".equals(i.getName())) { UIManager.setLookAndFeel(i.getClassName()); break; }
        } catch (Exception ignored) {}
        SwingUtilities.invokeLater(() -> new LoginFrame(new ReservationClient(hote, port)).setVisible(true));
    }
}
