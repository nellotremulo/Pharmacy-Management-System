package com.example.pharmacy.domain;

/**
 * Units of a medicine in stock. Immutable value object: a sale removes
 * units, a cancelled sale gives them back, and the quantity can never
 * become negative (class invariant).
 */
public final class StockLevel {

    private /*@ spec_public @*/ final int quantity;

    //@ public invariant quantity >= 0;

    /*@ public normal_behavior
      @   requires quantity >= 0;
      @   ensures this.quantity == quantity;
      @ also public exceptional_behavior
      @   requires quantity < 0;
      @   signals_only IllegalArgumentException;
      @ pure
      @*/
    public StockLevel(int quantity) {
        if (quantity < 0) {
            throw new IllegalArgumentException("Stock cannot be negative: " + quantity);
        }
        this.quantity = quantity;
    }

    /*@ public normal_behavior
      @   ensures \result == quantity;
      @ pure
      @*/
    public int quantity() {
        return quantity;
    }

    /*@ public normal_behavior
      @   ensures \result <==> (0 < requested && requested <= quantity);
      @ pure
      @*/
    public boolean canRemove(int requested) {
        return requested > 0 && requested <= quantity;
    }

    /** Stock after selling {@code requested} units. */
    /*@ public normal_behavior
      @   requires 0 < requested && requested <= quantity;
      @   ensures \result != null && \result.quantity == quantity - requested;
      @ also public exceptional_behavior
      @   requires requested <= 0 || requested > quantity;
      @   signals_only IllegalArgumentException;
      @ pure
      @*/
    public StockLevel remove(int requested) {
        if (requested <= 0 || requested > quantity) {
            throw new IllegalArgumentException(
                    "Cannot remove " + requested + " units from a stock of " + quantity);
        }
        return new StockLevel(quantity - requested);
    }

    /** Stock after a cancelled sale gives back {@code returned} units. */
    /*@ public normal_behavior
      @   requires 0 < returned && returned <= Integer.MAX_VALUE - quantity;
      @   ensures \result != null && \result.quantity == quantity + returned;
      @ also public exceptional_behavior
      @   requires returned <= 0 || returned > Integer.MAX_VALUE - quantity;
      @   signals_only IllegalArgumentException;
      @ pure
      @*/
    public StockLevel add(int returned) {
        if (returned <= 0 || returned > Integer.MAX_VALUE - quantity) {
            throw new IllegalArgumentException(
                    "Cannot add " + returned + " units to a stock of " + quantity);
        }
        return new StockLevel(quantity + returned);
    }
}
