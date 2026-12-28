package com.example.pharmacy.domain;

/** Validation rules for the quantities of an order. */
public final class OrderRules {

    private OrderRules() {
    }

    /**
     * Index of the first quantity that is not positive, or -1 if every
     * quantity is positive (a sale of 0 or -50 units must be rejected:
     * it would leave stock unchanged or even increase it).
     */
    /*@ public normal_behavior
      @   requires quantities != null;
      @   ensures -1 <= \result && \result < quantities.length;
      @   ensures \result == -1 <==> (\forall int i; 0 <= i && i < quantities.length; quantities[i] > 0);
      @   ensures \result >= 0 ==> quantities[\result] <= 0
      @        && (\forall int i; 0 <= i && i < \result; quantities[i] > 0);
      @ pure
      @*/
    public static int firstNonPositive(int[] quantities) {
        //@ maintaining 0 <= k && k <= quantities.length;
        //@ maintaining (\forall int i; 0 <= i && i < k; quantities[i] > 0);
        //@ decreases quantities.length - k;
        for (int k = 0; k < quantities.length; k++) {
            if (quantities[k] <= 0) {
                return k;
            }
        }
        return -1;
    }
}
