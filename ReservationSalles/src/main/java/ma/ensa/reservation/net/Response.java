package ma.ensa.reservation.net;

import java.io.Serializable;

/** Réponse renvoyée par le serveur au client. */
public class Response implements Serializable {
    private static final long serialVersionUID = 1L;

    private final boolean succes;
    private final String message;
    private final Serializable data;

    private Response(boolean succes, String message, Serializable data) {
        this.succes = succes; this.message = message; this.data = data;
    }

    public static Response ok(String message, Serializable data) { return new Response(true, message, data); }
    public static Response ok(Serializable data) { return new Response(true, "OK", data); }
    public static Response erreur(String message) { return new Response(false, message, null); }

    public boolean isSucces() { return succes; }
    public String getMessage() { return message; }

    @SuppressWarnings("unchecked")
    public <T> T getData() { return (T) data; }

    @Override public String toString() { return "Response[" + (succes ? "OK" : "ERREUR") + ", " + message + "]"; }
}
