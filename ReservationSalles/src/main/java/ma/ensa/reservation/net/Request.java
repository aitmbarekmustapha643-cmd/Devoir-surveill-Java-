package ma.ensa.reservation.net;

import java.io.Serializable;
import java.util.HashMap;
import java.util.Map;

/** Requête envoyée par le client au serveur (sérialisée via ObjectOutputStream). */
public class Request implements Serializable {
    private static final long serialVersionUID = 1L;

    private final RequestType type;
    private final Map<String, Serializable> params = new HashMap<>();

    public Request(RequestType type) { this.type = type; }

    public Request with(String key, Serializable value) { params.put(key, value); return this; }

    public RequestType getType() { return type; }

    @SuppressWarnings("unchecked")
    public <T> T get(String key) { return (T) params.get(key); }

    @Override public String toString() { return "Request[" + type + ", " + params.keySet() + "]"; }
}
