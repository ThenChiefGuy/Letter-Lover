
package de.lmu.game;

import java.util.ArrayList;
import java.util.List;

/** Spielerzustand für eine Runde + Token-Score. */
public class Player {
    public final String name;
    public boolean alive = true;
    public boolean protectedByHandmaid = false;
    public final List<Card> hand = new ArrayList<>();
    public int tokens = 0;

    public Player(String name) { this.name = name; }

    public void resetRound() {
        alive = true;
        protectedByHandmaid = false;
        hand.clear();
    }

    public String handStringSecret() {
        return hand.isEmpty() ? "(empty)" : hand.toString();
    }
}
