package ma.ensa.reservation.util;

import ma.ensa.reservation.model.Reservation;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** Export CSV et sauvegarde/lecture binaire (sérialisation Java) des réservations. */
public final class FileManager {
    private FileManager() {}

    /** Export CSV (séparateur ';' pour une ouverture directe dans Excel FR). */
    public static void exporterCSV(List<Reservation> reservations, File fichier) throws IOException {
        try (PrintWriter pw = new PrintWriter(new OutputStreamWriter(new FileOutputStream(fichier), StandardCharsets.UTF_8))) {
            pw.print('﻿'); // BOM : Excel reconnaît l'UTF-8 (accents)
            pw.println("id;utilisateur;salle;date;heureDebut;heureFin;motif;statut");
            for (Reservation r : reservations) {
                pw.println(String.join(";",
                        String.valueOf(r.getId()), csv(r.getNomUtilisateur()), csv(r.getNomSalle()),
                        String.valueOf(r.getDate()), String.valueOf(r.getHeureDebut()),
                        String.valueOf(r.getHeureFin()), csv(r.getMotif()), r.getStatut().name()));
            }
        }
    }

    /** Sauvegarde binaire de la liste via ObjectOutputStream. */
    public static void sauvegarderBinaire(List<Reservation> reservations, File fichier) throws IOException {
        try (ObjectOutputStream oos = new ObjectOutputStream(new BufferedOutputStream(new FileOutputStream(fichier)))) {
            oos.writeObject(new ArrayList<>(reservations));
        }
    }

    /** Relecture de la sauvegarde binaire via ObjectInputStream. */
    @SuppressWarnings("unchecked")
    public static ArrayList<Reservation> lireBinaire(File fichier) throws IOException, ClassNotFoundException {
        try (ObjectInputStream ois = new ObjectInputStream(new BufferedInputStream(new FileInputStream(fichier)))) {
            return (ArrayList<Reservation>) ois.readObject();
        }
    }

    private static String csv(String v) {
        if (v == null) return "";
        if (v.contains(";") || v.contains("\"") || v.contains("\n"))
            return "\"" + v.replace("\"", "\"\"") + "\"";
        return v;
    }
}
