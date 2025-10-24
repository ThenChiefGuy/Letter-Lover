
package de.lmu.game;

import java.util.*;

public class Deck {
    private final Deque<Card> stack = new ArrayDeque<>();
    private final Random rnd = new Random();

    public void reset() {
        List<Card> all = new ArrayList<>();
        add(all, Rank.Guard, 5);
        add(all, Rank.Priest, 2);
        add(all, Rank.Baron, 2);
        add(all, Rank.Handmaid, 2);
        add(all, Rank.Prince, 2);
        add(all, Rank.King, 1);
        add(all, Rank.Countess, 1);
        add(all, Rank.Princess, 1);
        add(all, Rank.Phantom, 3);
        add(all, Rank.Occultist, 3);
        add(all, Rank.Mirror, 4);
        add(all, Rank.BlackMark, 4);
        add(all, Rank.Doppelganger, 2);
        Collections.shuffle(all, rnd);
        stack.clear();
        for (Card c : all) stack.push(c);
    }

    private static void add(List<Card> list, Rank r, int count) {
        for (int i = 0; i < count; i++) list.add(new Card(r));
    }

    public boolean isEmpty() { return stack.isEmpty(); }
    public Card draw() { return stack.poll(); }
    public int size() { return stack.size(); }
}
