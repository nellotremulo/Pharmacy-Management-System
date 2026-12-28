package com.example.pharmacy.domain;

import com.example.pharmacy.entity.ExpiryStatus;

/**
 * Exercises the JML-specified domain classes when they are compiled with
 * OpenJML's Runtime Assertion Checker (openjml -rac): every call checks
 * preconditions, postconditions and invariants at runtime.
 * Not part of the application (src/jml is not compiled by Maven).
 *
 *   ./jml/run-rac.sh            all contracts respected -> no RAC messages
 *   ./jml/run-rac.sh misuse     also calls a method outside its precondition
 */
public final class JmlRacDriver {

    private JmlRacDriver() {
    }

    public static void main(String[] args) {
        int checks = 0;

        // ExpiryPolicy on every boundary, plus the extremes of long
        long[] days = {Long.MIN_VALUE, -1, 0, 1, 7, 8, 29, 30, 31, Long.MAX_VALUE};
        for (long d : days) {
            ExpiryStatus s = ExpiryPolicy.statusFor(d);
            ExpiryPolicy.isNearExpiry(d);
            System.out.println("statusFor(" + d + ") = " + s);
            checks += 2;
        }

        // StockLevel: normal and exceptional behaviour, including the overflow edge
        StockLevel stock = new StockLevel(10);
        stock = stock.remove(10);
        stock = stock.add(Integer.MAX_VALUE);
        checks += 3;
        checks += expectRejected(() -> new StockLevel(-1));
        checks += expectRejected(() -> new StockLevel(5).remove(6));
        checks += expectRejected(() -> new StockLevel(5).remove(0));
        checks += expectRejected(() -> new StockLevel(Integer.MAX_VALUE).add(1));
        System.out.println("stock after remove(10) and add(MAX) = " + stock.quantity());

        // OrderRules with valid and invalid orders
        System.out.println("firstNonPositive([3,1,7]) = " + OrderRules.firstNonPositive(new int[]{3, 1, 7}));
        System.out.println("firstNonPositive([2,0,-1]) = " + OrderRules.firstNonPositive(new int[]{2, 0, -1}));
        System.out.println("firstNonPositive([]) = " + OrderRules.firstNonPositive(new int[]{}));
        checks += 3;

        if (args.length > 0 && args[0].equals("misuse")) {
            // Violates "requires quantities != null": RAC reports the caller's fault
            OrderRules.firstNonPositive(null);
        }
        System.out.println("RAC driver finished: " + checks + " contract-checked calls");
    }

    private static int expectRejected(Runnable call) {
        try {
            call.run();
            throw new AssertionError("expected IllegalArgumentException");
        } catch (IllegalArgumentException expected) {
            System.out.println("rejected as specified: " + expected.getMessage());
            return 1;
        }
    }
}
