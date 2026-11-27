# Gestion des réservations de salles — TP Java II

Application client/serveur Java : **Swing + Threads + Sockets TCP + Sérialisation + JDBC (MySQL) + Fichiers**.

Résultat des tests automatiques : **32/32 réussis** (voir `docs/resultats-tests.txt`).

---

## 1. Installation (5 minutes)

### a) Base de données
1. Lancer MySQL (XAMPP → *Start MySQL*, ou WAMP / MySQL Workbench).
2. Exécuter le script `sql/ReservationDB.sql`, au choix :
   - phpMyAdmin → onglet **Importer** → choisir le fichier → Exécuter
   - ou en ligne de commande : `mysql -u root -p < sql/ReservationDB.sql`
3. Si votre MySQL a un mot de passe, modifiez `db.properties` (à la racine du projet).

### b) Ouvrir le projet
Projet **Maven** : il s'ouvre directement dans IntelliJ, NetBeans ou Eclipse (*File → Open → pom.xml*).
Maven télécharge tout seul le driver `mysql-connector-j`.

> Sans Maven : téléchargez `mysql-connector-j-8.x.jar` et ajoutez-le aux *Libraries* du projet.

### c) Lancer l'application
Lancer dans cet ordre (clic droit → *Run*) :

| Ordre | Classe à exécuter | Rôle |
|---|---|---|
| 1 | `ma.ensa.reservation.server.ReservationServer` | Serveur TCP, port 5000 |
| 2 | `ma.ensa.reservation.client.ClientApp` | Client Swing (lancez-le **2 ou 3 fois** pour plusieurs clients) |
| — | `ma.ensa.reservation.test.TestSuite` | Tests de la partie 6 (**arrêtez d'abord le serveur**, la suite lance le sien) |

> Dans IntelliJ, pour lancer plusieurs clients : *Edit Configurations → Modify options → Allow multiple instances*.

**Comptes de test**

| Email | Mot de passe | Rôle |
|---|---|---|
| admin@ensa.ma | admin123 | ADMIN (gère les salles) |
| mustapha@ensa.ma | user123 | UTILISATEUR |
| othman@ensa.ma | user123 | UTILISATEUR |
| yassir@ensa.ma | user123 | UTILISATEUR |

---

## 2. Structure du projet

```
sql/ReservationDB.sql              Tables, clés PK/FK, triggers anti-chevauchement, données de test
src/main/java/ma/ensa/reservation/
├── model/      Utilisateur, Salle, Reservation, Statistiques   (Serializable)
├── net/        Request, Response, RequestType                  (protocole sérialisé)
├── db/         DatabaseConnection, UtilisateurDAO, SalleDAO, ReservationDAO (CRUD JDBC)
├── server/     ReservationServer (ServerSocket:5000), ClientHandler (Runnable)
├── client/     ReservationClient (Socket), ClientApp (main)
├── ui/         LoginFrame, MainFrame, DashboardPanel, ReservationPanel, SalleAdminPanel, Async (SwingWorker)
├── util/       FileLogger (logs.txt), FileManager (CSV + binaire), PasswordUtil (SHA-256)
└── test/       TestSuite (partie 6)
docs/           captures d'écran, résultats des tests, exemple de logs.txt
```

---

## 3. Correspondance avec l'énoncé

### Partie 1 — Base de données et JDBC
- Tables `Utilisateur`, `Salle`, `Reservation` avec **PRIMARY KEY**, **FOREIGN KEY** (`ON DELETE CASCADE`), `CHECK (heureFin > heureDebut)`.
- Mots de passe stockés hachés (SHA-256), jamais en clair.
- `DatabaseConnection` : une connexion par opération, donc chaque thread a la sienne (une `Connection` JDBC ne se partage pas entre threads).
- `ReservationDAO` : `ajouter`, `lister`, `rechercher`, `trouver`, `modifier`, `annuler`, `supprimer`, `statistiques`. Toutes les requêtes utilisent des `PreparedStatement` (pas d'injection SQL).

### Partie 2 — Réseau et sérialisation
- `ReservationServer` : `ServerSocket` sur le port **5000**.
- `ReservationClient` : `Socket`, avec un timeout de connexion (3 s) et de lecture (15 s).
- `Request` (type + paramètres) et `Response` (succès + message + données) implémentent `Serializable`.
- Échanges par `ObjectOutputStream` / `ObjectInputStream`. Le flux de sortie est créé **avant** le flux d'entrée, sinon client et serveur se bloquent mutuellement sur l'en-tête du flux. `out.reset()` évite de renvoyer des objets mis en cache.
- Opérations : `LOGIN`, `LISTER_SALLES`, `AJOUTER/MODIFIER/ANNULER/SUPPRIMER_RESERVATION`, `LISTER/RECHERCHER_RESERVATIONS`, plus la gestion des salles (admin) et `STATISTIQUES`.

### Partie 3 — Threads et synchronisation
- `ClientHandler implements Runnable`. Le serveur fait `new Thread(handler).start()` pour chaque `accept()`, donc **un thread indépendant par client**.
- **Cas à traiter (deux clients, même salle, créneaux qui se chevauchent).** Trois niveaux de protection :
  1. **Java** : un verrou par salle (`ConcurrentHashMap<Integer, Object>` + `synchronized`). Les réservations d'une même salle passent l'une après l'autre, celles de salles différentes restent en parallèle.
  2. **Base de données, la garantie demandée** : une transaction qui fait `SELECT … FROM Salle WHERE id=? FOR UPDATE`, vérifie le chevauchement, puis fait l'`INSERT` et le `COMMIT`. InnoDB fait attendre la 2ᵉ transaction jusqu'au commit de la 1ʳᵉ. La 2ᵉ voit alors la réservation et reçoit *« Salle indisponible »*. Ça reste vrai même avec plusieurs serveurs, ou sans le verrou Java : le test 3b le vérifie avec 10 threads.
  3. **Triggers SQL** (`BEFORE INSERT/UPDATE`) : ils refusent tout chevauchement, même pour un `INSERT` tapé à la main dans phpMyAdmin (`SIGNAL SQLSTATE '45000'`).
- Condition de chevauchement : `debutExistant < finNouvelle AND finExistante > debutNouvelle`.

### Partie 4 — Interface Swing
- `LoginFrame` : email et mot de passe.
- `DashboardPanel` : 6 indicateurs et un histogramme des réservations par salle (dessiné en `Graphics2D`).
- `ReservationPanel` : `JTable` triable, formulaire, boutons Ajouter / Modifier / Annuler / Supprimer, recherche par mot-clé, date et statut.
- `SalleAdminPanel` (onglet visible uniquement pour un ADMIN) : ajout, modification, suppression des salles.
- **Aucun blocage de l'interface** : tous les appels réseau passent par `Async.run(...)`, qui utilise un `SwingWorker`. `doInBackground()` tourne hors de l'EDT, `done()` met l'interface à jour dans l'EDT.

### Partie 5 — Fichiers
- `logs.txt` (côté serveur) : `date | utilisateur | opération | résultat`. La méthode est `synchronized` parce que plusieurs threads écrivent en même temps.
- Menu **Fichier → Exporter en CSV** : séparateur `;` et BOM UTF-8, pour que le fichier s'ouvre directement dans Excel avec les accents.
- Menu **Fichier → Sauvegarder (binaire)** / **Ouvrir une sauvegarde binaire** : `ObjectOutputStream.writeObject(ArrayList<Reservation>)`, puis relecture et affichage dans une `JTable`.

### Partie 6 — Tests (`TestSuite`)
| Test | Résultat |
|---|---|
| 1. Authentification (bon/mauvais mot de passe, accès sans login) + CRUD réservations et salles + droits admin | 16 OK |
| 2. 5 clients connectés simultanément, 20 requêtes chacun | 2 OK |
| 3. 4 clients réservent la même salle au même instant (`CyclicBarrier`) : 1 succès, 3 « indisponible » | 3 OK |
| 3b. 10 threads directement sur le DAO (sans verrou Java) + INSERT SQL brut bloqué par le trigger | 2 OK |
| 4. `logs.txt`, export CSV, sérialisation/désérialisation binaire | 5 OK |
| 5. Arrêt du serveur : message d'erreur propre en 7 ms, sans gel. Redémarrage : reconnexion et ré-authentification automatiques | 4 OK |

**Perte de connexion dans l'interface** : une boîte de dialogue *« Connexion au serveur perdue »* s'affiche, et la barre d'état passe au rouge. À l'action suivante, le client tente de se reconnecter et de se ré-authentifier tout seul.

---

## 4. Démonstration conseillée (soutenance)
1. Lancer le serveur, puis **3 clients** (admin, mustapha, othman). La console du serveur affiche « 3 client(s) actif(s) ».
2. Dans deux clients, préparer la même salle, la même date et des créneaux qui se chevauchent, puis cliquer sur *Ajouter* presque en même temps. Un client obtient la réservation, l'autre reçoit « Salle indisponible ».
3. Montrer `logs.txt`, puis l'export CSV ouvert dans Excel.
4. Arrêter le serveur, cliquer sur *Rafraîchir* dans un client (message d'erreur), relancer le serveur, re-cliquer : ça refonctionne.
