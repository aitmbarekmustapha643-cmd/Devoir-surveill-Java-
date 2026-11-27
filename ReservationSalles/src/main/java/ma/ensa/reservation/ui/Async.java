package ma.ensa.reservation.ui;

import ma.ensa.reservation.client.ReservationClient;

import javax.swing.*;
import java.awt.*;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;

/**
 * Exécute un appel réseau dans un SwingWorker (thread d'arrière-plan)
 * puis met à jour l'interface dans l'EDT : l'interface ne se fige jamais.
 */
public final class Async {
    private Async() {}

    /** Callback global appelé en cas de perte de connexion (ex. mise à jour de la barre d'état). */
    public static volatile Runnable onConnexionPerdue = () -> {};
    public static volatile Runnable onConnexionOk = () -> {};

    public static <T> void run(Component parent, Callable<T> tache, Consumer<T> succes) {
        run(parent, tache, succes, null);
    }

    public static <T> void run(Component parent, Callable<T> tache, Consumer<T> succes, Runnable apres) {
        Cursor ancien = parent != null ? parent.getCursor() : null;
        if (parent != null) parent.setCursor(Cursor.getPredefinedCursor(Cursor.WAIT_CURSOR));

        new SwingWorker<T, Void>() {
            @Override protected T doInBackground() throws Exception { return tache.call(); } // hors EDT

            @Override protected void done() {                                               // dans l'EDT
                if (parent != null) parent.setCursor(ancien);
                try {
                    T resultat = get();
                    onConnexionOk.run();
                    if (succes != null) succes.accept(resultat);
                } catch (ExecutionException e) {
                    Throwable cause = e.getCause();
                    if (cause instanceof ReservationClient.ConnexionPerdueException) {
                        onConnexionPerdue.run();
                        JOptionPane.showMessageDialog(parent, cause.getMessage(),
                                "Connexion perdue", JOptionPane.ERROR_MESSAGE);
                    } else {
                        JOptionPane.showMessageDialog(parent, "Erreur : " + cause.getMessage(),
                                "Erreur", JOptionPane.ERROR_MESSAGE);
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } finally {
                    if (apres != null) apres.run();
                }
            }
        }.execute();
    }
}
