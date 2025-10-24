
package de.lmu.server;

import de.lmu.game.Game;

import java.io.*;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * TCP Chat + Love Letter Server (AB3-Upgrade).
 * Ein Prozess hostet genau ein Spiel. Mehrere Clients können verbinden.
 */
public class Server {
    private final int port;
    private final ExecutorService pool = Executors.newCachedThreadPool();
    private final Map<String, ClientHandler> clients = new ConcurrentHashMap<>();
    private final Game game = new Game(this::broadcast);

    private volatile String admin = null; // Wer /create ausgeführt hat

    public Server(int port) { this.port = port; }

    public static void main(String[] args) throws Exception {
        int port = (args.length > 0) ? Integer.parseInt(args[0]) : 8080;
        new Server(port).start();
    }

    public void start() throws IOException {
        try (ServerSocket ss = new ServerSocket(port)) {
            System.out.println("Server listening on " + port);
            while (true) pool.submit(new ClientHandler(ss.accept()));
        }
    }

    /** Sende eine Server-Nachricht an alle. */
    public void broadcast(String msg) {
        for (ClientHandler ch : clients.values()) ch.sendLine("[SERVER] " + msg);
    }

    private final class ClientHandler implements Runnable {
        private final Socket socket;
        private String name = null;
        private BufferedReader in;
        private BufferedWriter out;

        ClientHandler(Socket socket) { this.socket = socket; }

        void sendLine(String s) {
            try {
                out.write(s); out.write("\n"); out.flush();
            } catch (IOException ignored) {}
        }

        @Override public void run() {
            try (socket;
                 var inr = new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8);
                 var outr = new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8)) {
                in = new BufferedReader(inr);
                out = new BufferedWriter(outr);

                sendLine("Willkommen! /help zeigt Hilfe. Erst /nick <name> setzen.");
                String line;
                while ((line = in.readLine()) != null) {
                    if (line.equalsIgnoreCase("bye")) break;
                    if (line.startsWith("/")) handleCommand(line);
                    else if (name != null) broadcast(name + ": " + line);
                    else sendLine("Bitte zuerst /nick <name> setzen.");
                }
            } catch (Exception e) {
                e.printStackTrace();
            } finally {
                if (name != null) {
                    clients.remove(name);
                    broadcast(name + " hat den Raum verlassen.");
                    game.disconnect(name);
                }
            }
        }

        private void handleCommand(String raw) {
            String[] parts = raw.trim().split("\\s+");
            String cmd = parts[0].toLowerCase();

            switch (cmd) {
                case "/help" -> sendLine("""
                    Befehle:
                    /nick <name>
                    /list
                    /dm <name> <message>
                    /create
                    /join
                    /leave
                    /start
                    /reset
                    /hand
                    /play <RANK> [targetName] [guessRank]
                    /score
                    /save
                    /load
                    bye
                    """);
                case "/nick" -> {
                    if (parts.length < 2) { sendLine("Usage: /nick <name>"); return; }
                    String newName = parts[1];
                    if (clients.containsKey(newName)) { sendLine("Name belegt."); return; }
                    if (name != null) clients.remove(name);
                    name = newName;
                    clients.put(name, this);
                    sendLine("Hallo " + name + "!");
                }
                case "/list" -> sendLine("Angemeldet: " + String.join(", ", clients.keySet()));
                case "/dm" -> {
                    if (!needNick()) return;
                    if (parts.length < 3) { sendLine("Usage: /dm <name> <message>"); return; }
                    String to = parts[1];
                    ClientHandler ch = clients.get(to);
                    if (ch == null) { sendLine("Kein User: " + to); return; }
                    String msg = raw.substring(raw.indexOf(to) + to.length()).trim();
                    ch.sendLine("(DM von " + name + "): " + msg);
                    sendLine("(DM an " + to + "): " + msg);
                }
                case "/create" -> {
                    if (!needNick()) return;
                    boolean ok = game.create();
                    if (ok) { admin = name; sendLine("Game created."); }
                    else sendLine("Spiel existiert bereits / gestartet.");
                }
                case "/join" -> {
                    if (!needNick()) return;
                    sendLine(game.join(name));
                }
                case "/leave" -> {
                    if (!needNick()) return;
                    sendLine(game.leave(name));
                }
                case "/start" -> {
                    if (!needNick()) return;
                    sendLine(game.start());
                }
                case "/reset" -> {
                    if (!needNick()) return;
                    if (!name.equals(admin)) { sendLine("Nur Admin (" + admin + ") darf /reset."); return; }
                    sendLine(game.forceReset());
                }
                case "/hand" -> {
                    if (!needNick()) return;
                    sendLine(game.showHand(name));
                }
                case "/play" -> {
                    if (!needNick()) return;
                    if (parts.length < 2) { sendLine("Usage: /play <RANK> [target] [guessRank]"); return; }
                    String rank = parts[1];
                    String target = (parts.length >= 3) ? parts[2] : null;
                    String guess = (parts.length >= 4) ? parts[3] : null;
                    sendLine(game.play(name, rank, target, guess));
                }
                case "/score" -> sendLine(game.scoreboard());
                case "/save" -> sendLine(game.saveScores());
                case "/load" -> sendLine(game.loadScores());
                default -> sendLine("Unknown. /help");
            }
        }

        private boolean needNick() {
            if (name == null) { sendLine("Bitte erst /nick <name>."); return false; }
            return true;
        }
    }
}
