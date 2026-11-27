package ma.ensa.reservation.db;

/** Levée quand une salle est déjà réservée sur un créneau qui chevauche. */
public class ConflitReservationException extends Exception {
    public ConflitReservationException(String message) { super(message); }
}
