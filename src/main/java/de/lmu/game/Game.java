
package de.lmu.game;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.function.Consumer;
import java.util.stream.Collectors;

/** Rundenlogik Love Letter + Zusatzkarten. Enthält AB3-Funktionen /save und /load. */
public class Game {
    private final Map<String, Player> players = new LinkedHashMap<>();
    private final List<String> order = new ArrayList<>();
    private final List<String> activeOccultists = new ArrayList<>();
    private final Map<String, Rank> phantomCurses = new HashMap<>();
    private final Map<String, String> blackMarks = new HashMap<>();
    private final Set<String> mirrorArmed = new HashSet<>();
    private final Consumer<String> out;
    private final Random rnd = new Random();

    private Deck deck;
    private boolean created = false;
    private boolean started = false;
    private int turnIndex = 0;

    public Game(Consumer<String> broadcaster) { this.out = broadcaster != null ? broadcaster : (s)->{}; }

    // === Lifecycle ===
    public synchronized boolean create() {
        if (created) return false;
        created = true;
        out.accept("Game created. /join zum Beitreten.");
        return true;
    }

    public synchronized String join(String name) {
        if (!created) return "Kein Spiel. /create";
        if (started) return "Schon gestartet.";
        if (players.containsKey(name)) return "Bereits beigetreten.";
        players.put(name, new Player(name));
        order.add(name);
        return "Beigetreten: " + name + ". Aktuell: " + order;
    }

    public synchronized String leave(String name) {
        Player p = players.get(name);
        if (p == null) return "Nicht im Spiel.";
        p.alive = false;
        out.accept(name + " verlässt die Runde und ist eliminiert.");
        checkRoundEnd();
        return "OK";
    }

    public synchronized void disconnect(String name) {
        leave(name);
    }

    public synchronized String start() {
        if (!created) return "Kein Spiel. /create";
        if (started) return "Schon gestartet.";
        if (players.size() < 2) return "Mindestens 2 Spielende.";
        started = true;
        startNewRound();
        return "Game started. Turn: " + currentTurnName();
    }

    private void startNewRound() {
        deck = new Deck();
        deck.reset();
        phantomCurses.clear();
        blackMarks.clear();
        activeOccultists.clear();
        mirrorArmed.clear();
        for (Player p : players.values()) p.resetRound();
        for (String n : order) players.get(n).hand.add(deck.draw());
        deck.draw(); // burn
        turnIndex = 0;
        out.accept("Neue Runde. Spieler: " + livingPlayers());
        for (String n : order) out.accept("(secret to " + n + "): Hand " + players.get(n).handStringSecret());
    }

    public synchronized String forceReset() {
        if (!created) return "Kein Spiel.";
        started = true;
        startNewRound();
        return "Runde neu gestartet.";
    }

    public synchronized String showHand(String name) {
        Player p = players.get(name);
        if (p == null) return "Nicht beigetreten.";
        return "Deine Hand: " + p.handStringSecret();
    }

    private String currentTurnName() { return order.get(turnIndex % order.size()); }

    private List<String> livingPlayers() {
        return order.stream().filter(n -> players.get(n).alive).toList();
    }

    private boolean isProtected(String name) {
        Player p = players.get(name);
        return p != null && p.protectedByHandmaid;
    }

    private void nextTurn() {
        // clear self Handmaid
        String cur = currentTurnName();
        players.get(cur).protectedByHandmaid = false;

        // Phantom trigger
        if (phantomCurses.containsKey(cur)) {
            Rank predicted = phantomCurses.remove(cur);
            Player p = players.get(cur);
            if (!p.hand.isEmpty() && p.hand.get(0).rank() == predicted) {
                out.accept("Phantom trifft! " + cur + " hatte " + predicted + " und scheidet aus.");
                eliminate(cur);
                checkRoundEnd();
                if (!started) return;
            } else {
                out.accept("Phantom auf " + cur + " wirkungslos.");
            }
        }

        // Draw
        Player p = players.get(cur);
        if (p.alive) {
            Card c = deck.draw();
            if (c != null) p.hand.add(c);
        }
        out.accept("Zug: " + cur);
    }

    private void eliminate(String name) {
        Player p = players.get(name);
        if (p == null || !p.alive) return;
        p.alive = false;

        // Occultist Revival
        if (!activeOccultists.isEmpty() && !isProtected(name)) {
            String caster = activeOccultists.remove(0);
            out.accept("Occultist von " + caster + " belebt " + name + " wieder!");
            p.alive = true;
            p.hand.clear();
            Card c1 = deck.draw(), c2 = deck.draw();
            int sum = (c1==null?0:c1.rank().value) + (c2==null?0:c2.rank().value);
            out.accept(name + " zieht zwei neue Karten (" + c1 + ", " + c2 + "), Summe=" + sum);
            for (String other : livingPlayers()) {
                if (other.equals(name)) continue;
                if (isProtected(other)) continue;
                Player q = players.get(other);
                int qv = q.hand.stream().mapToInt(h -> h.rank().value).max().orElse(0);
                if (qv > sum) {
                    out.accept(other + " eliminiert (Occultist-Kaskade; " + qv + " > " + sum + ")");
                    q.alive = false;
                }
            }
        }

        // Black Mark Sieg
        for (Map.Entry<String,String> e : blackMarks.entrySet()) {
            String caster = e.getKey();
            String target = e.getValue();
            if (Objects.equals(target, name)) {
                out.accept("Black Mark erfüllt! " + caster + " gewinnt die Runde.");
                players.get(caster).tokens++;
                endRoundStartNext();
                return;
            }
        }
    }

    private void checkRoundEnd() {
        List<String> alive = livingPlayers();
        if (alive.size() <= 1 || deck.isEmpty()) {
            String winner;
            if (alive.size() == 1) {
                winner = alive.get(0);
                out.accept("Runde endet durch Eliminierung. Gewinner: " + winner);
            } else {
                int best = -1; List<String> bestNames = new ArrayList<>();
                for (String n : alive) {
                    int v = players.get(n).hand.stream().mapToInt(c -> c.rank().value).max().orElse(0);
                    if (v > best) { best = v; bestNames.clear(); bestNames.add(n); }
                    else if (v == best) bestNames.add(n);
                }
                winner = bestNames.get(rnd.nextInt(bestNames.size()));
                out.accept("Runde endet (Deck leer). Gewinner (höchste Karte): " + winner);
            }
            players.get(winner).tokens++;
            endRoundStartNext();
        }
    }

    private void endRoundStartNext() {
        started = true;
        startNewRound();
    }

    public synchronized String scoreboard() {
        return players.values().stream().map(p -> p.name + "=" + p.tokens)
                .collect(Collectors.joining(", "));
    }

    // === Persistenz (AB3) ===
    public synchronized String saveScores() {
        try {
            var obj = new LinkedHashMap<String, Integer>();
            for (var e : players.entrySet()) obj.put(e.getKey(), e.getValue().tokens);
            String json = obj.entrySet().stream()
                    .map(e -> String.format("\"%s\":%d", e.getKey(), e.getValue()))
                    .collect(Collectors.joining(",", "{", "}"));
            Files.writeString(Path.of("score.json"), json);
            return "Scores gespeichert -> score.json";
        } catch (IOException e) {
            return "Fehler beim Speichern: " + e.getMessage();
        }
    }

    public synchronized String loadScores() {
        try {
            String json = Files.readString(Path.of("score.json")).trim();
            if (json.startsWith("{") && json.endsWith("}")) {
                String inner = json.substring(1, json.length()-1).trim();
                if (!inner.isEmpty()) {
                    for (String kv : inner.split(",")) {
                        String[] p = kv.split(":");
                        String k = p[0].trim().replaceAll("^\"|\"$", "");
                        int v = Integer.parseInt(p[1].trim());
                        players.computeIfAbsent(k, Player::new).tokens = v;
                        if (!order.contains(k)) order.add(k);
                    }
                }
            }
            return "Scores geladen.";
        } catch (IOException e) {
            return "Fehler beim Laden: " + e.getMessage();
        }
    }

    // === Spielzug ===
    public synchronized String play(String actor, String rankStr, String target, String guessRank) {
        if (!started) return "Nicht gestartet. /start";
        if (!currentTurnName().equals(actor)) return "Nicht dein Zug.";
        Player p = players.get(actor);
        if (!p.alive) return "Du bist eliminiert.";
        Rank r = Rank.from(rankStr);
        if (r == null) return "Unbekannter Rang: " + rankStr;

        // Karte suchen
        int idx = -1;
        for (int i = 0; i < p.hand.size(); i++) if (p.hand.get(i).rank() == r) { idx = i; break; }
        if (idx < 0) return "Du hast " + r + " nicht.";
        Card played = p.hand.remove(idx);
        out.accept(actor + " spielt " + played);

        switch (r) {
            case Handmaid -> { p.protectedByHandmaid = true; out.accept(actor + " ist geschützt bis zum nächsten eigenen Zug."); }
            case Guard -> {
                if (target == null || guessRank == null) return "Usage: /play GUARD <target> <rank>";
                if (target.equals(actor)) return "Kein Selbstziel.";
                if (isProtected(target)) { out.accept(target + " ist geschützt."); break; }
                Player t = players.get(target);
                if (t == null || !t.alive) { out.accept("Ungültiges Ziel."); break; }
                Rank gr = Rank.from(guessRank);
                if (gr == null || gr == Rank.Guard) { out.accept("Ungültiger Tipp."); break; }
                boolean hit = t.hand.stream().anyMatch(c -> c.rank() == gr);
                if (hit) { out.accept("Treffer! " + target + " hatte " + gr + ". Eliminierung."); eliminate(target); }
                else out.accept("Vorbei. " + target + " hat nicht " + gr + ".");
            }
            case Priest -> {
                if (target == null) return "Usage: /play PRIEST <target>";
                if (isProtected(target)) { out.accept(target + " ist geschützt."); break; }
                Player t = players.get(target);
                if (t == null || !t.alive) { out.accept("Ungültiges Ziel."); break; }
                out.accept("(secret to " + actor + "): " + target + " Hand: " + t.handStringSecret());
            }
            case Baron -> {
                if (target == null) return "Usage: /play BARON <target>";
                if (target.equals(actor)) return "Kein Selbstvergleich.";
                if (isProtected(target)) { out.accept(target + " ist geschützt."); break; }
                Player t = players.get(target);
                if (t == null || !t.alive) { out.accept("Ungültiges Ziel."); break; }
                int av = p.hand.stream().mapToInt(c -> c.rank().value).max().orElse(0);
                int tv = t.hand.stream().mapToInt(c -> c.rank().value).max().orElse(0);
                if (av > tv) { out.accept(target + " eliminiert (Baron)."); eliminate(target); }
                else if (tv > av) { out.accept(actor + " eliminiert (Baron)."); eliminate(actor); }
                else out.accept("Gleichstand (Baron).");
            }
            case Prince -> {
                if (target == null) return "Usage: /play PRINCE <target>";
                Player t = players.get(target);
                if (t == null || !t.alive) { out.accept("Ungültiges Ziel."); break; }
                if (isProtected(target)) { out.accept(target + " ist geschützt."); break; }
                if (!t.hand.isEmpty()) {
                    Card dc = t.hand.remove(0);
                    out.accept(target + " wirft ab: " + dc);
                    if (dc.rank() == Rank.Princess) {
                        out.accept(target + " hat Princess abgeworfen und ist eliminiert!");
                        eliminate(target);
                    } else {
                        Card newc = deck.draw();
                        if (newc != null) t.hand.add(newc);
                    }
                }
            }
            case King -> {
                if (target == null) return "Usage: /play KING <target>";
                if (target.equals(actor)) return "Kein Selbsttausch.";
                if (isProtected(target)) { out.accept(target + " ist geschützt."); break; }
                Player t = players.get(target);
                if (t == null || !t.alive) { out.accept("Ungültiges Ziel."); break; }
                var tmp = new ArrayList<>(p.hand);
                p.hand.clear(); p.hand.addAll(t.hand);
                t.hand.clear(); t.hand.addAll(tmp);
                out.accept(actor + " und " + target + " tauschen Hände.");
            }
            case Countess -> out.accept("Countess gespielt (kein Soforteffekt).");
            case Princess -> { out.accept(actor + " spielt Princess und ist eliminiert."); eliminate(actor); }
            case Phantom -> {
                if (target == null || guessRank == null) return "Usage: /play PHANTOM <target> <rank>";
                if (isProtected(target)) { out.accept(target + " ist geschützt."); break; }
                Rank pred = Rank.from(guessRank);
                if (pred == null) return "Unbekannter Rang: " + guessRank;
                phantomCurses.put(target, pred);
                out.accept("Phantomfluch auf " + target + " (Vorhersage: " + pred + "). Triggert beim nächsten Zugstart von " + target + ".");
            }
            case Occultist -> { activeOccultists.add(actor); out.accept("Occultist liegt offen von " + actor + ". Nächster Eliminierter wird wiederbelebt."); }
            case Mirror -> { mirrorArmed.add(actor); out.accept(actor + " rüstet Mirror. Nächster Effekt auf sie/ihn reflektiert einmalig."); }
            case BlackMark -> {
                if (target == null) return "Usage: /play BLACKMARK <target>";
                if (isProtected(target)) { out.accept(target + " ist geschützt."); break; }
                blackMarks.put(actor, target);
                out.accept(actor + " markiert " + target + " mit Black Mark. Scheidet " + target + " vor dem nächsten Zug von " + actor + " aus, gewinnt " + actor + " sofort.");
            }
            case Doppelganger -> {
                if (target == null) return "Usage: /play DOPPELGANGER <target>";
                if (target.equals(actor)) return "Kein Selbstziel.";
                if (isProtected(target)) { out.accept(target + " ist geschützt."); break; }
                Player t = players.get(target);
                if (t == null || !t.alive) { out.accept("Ungültiges Ziel."); break; }
                int aDays = rnd.nextInt(31), tDays = rnd.nextInt(31);
                out.accept("Doppelganger: " + actor + "=" + aDays + " vs " + target + "=" + tDays);
                if (aDays > tDays) {
                    if (!t.hand.isEmpty()) {
                        Rank toCopy = t.hand.get(0).rank();
                        out.accept(actor + " kopiert " + target + " Karte: " + toCopy);
                        if (toCopy != Rank.Mirror) applyCopiedEffect(actor, toCopy, target);
                        else out.accept("Mirror kann nicht gegen Doppelganger reflektieren (Regel).");
                    }
                } else {
                    out.accept(actor + " verliert den Vergleich (Doppelganger) und scheidet aus.");
                    eliminate(actor);
                }
            }
        }

        // End of turn & progress
        if (started) {
            blackMarks.remove(actor); // Markierung gilt bis zum nächsten eigenen Zug
            turnIndex = (turnIndex + 1) % order.size();
            int guard = 0;
            while (guard++ < order.size() && !players.get(currentTurnName()).alive) {
                turnIndex = (turnIndex + 1) % order.size();
            }
            nextTurn();
            checkRoundEnd();
        }
        return "OK";
    }

    private void applyCopiedEffect(String actor, Rank eff, String target) {
        switch (eff) {
            case Priest -> {
                if (target == null || isProtected(target)) return;
                Player t = players.get(target);
                if (t == null || !t.alive) return;
                out.accept("(secret to " + actor + "): " + target + " Hand: " + t.handStringSecret());
            }
            case Baron -> {
                if (target == null || target.equals(actor) || isProtected(target)) return;
                Player t = players.get(target);
                if (t == null || !t.alive) return;
                int av = players.get(actor).hand.stream().mapToInt(c -> c.rank().value).max().orElse(0);
                int tv = t.hand.stream().mapToInt(c -> c.rank().value).max().orElse(0);
                if (av > tv) { out.accept(target + " eliminiert (kopiert Baron)."); t.alive = false; }
                else if (tv > av) { out.accept(actor + " eliminiert (kopiert Baron)."); players.get(actor).alive = false; }
            }
            case Prince -> {
                if (target == null || isProtected(target)) return;
                Player t = players.get(target);
                if (t == null || !t.alive) return;
                if (!t.hand.isEmpty()) {
                    Card dc = t.hand.remove(0);
                    out.accept("(kopiert Prince) " + target + " wirft ab: " + dc);
                    if (dc.rank() == Rank.Princess) t.alive = false;
                    else {
                        Card newc = deck.draw();
                        if (newc != null) t.hand.add(newc);
                    }
                }
            }
            case King -> {
                if (target == null || target.equals(actor) || isProtected(target)) return;
                Player t = players.get(target);
                if (t == null || !t.alive) return;
                var tmp = new ArrayList<>(players.get(actor).hand);
                players.get(actor).hand.clear(); players.get(actor).hand.addAll(t.hand);
                t.hand.clear(); t.hand.addAll(tmp);
                out.accept("(kopiert King) Hände getauscht.");
            }
            default -> {}
        }
    }
}
