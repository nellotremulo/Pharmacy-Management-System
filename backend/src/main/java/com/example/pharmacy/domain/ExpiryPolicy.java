package com.example.pharmacy.domain;

import com.example.pharmacy.entity.ExpiryStatus;

/**
 * The single definition of "expired", "expiring soon" and "near expiry",
 * on the number of days left before the expiry date (negative = already expired).
 *
 * Before Lab 5 the code had four different windows (0-6, 1-30, 1-29 days...),
 * so a batch expiring today was "expired" for nobody and "expiring soon" for
 * only some classes. The JML contract below fixes one rule and OpenJML checks
 * that the implementation follows it.
 */
public final class ExpiryPolicy {

    /** Near expiry: from today up to this many days. */
    public static final int NEAR_EXPIRY_DAYS = 7;

    /** Expiring soon: from today up to this many days. */
    public static final int EXPIRING_SOON_DAYS = 30;

    private ExpiryPolicy() {
    }

    /*@ public normal_behavior
      @   ensures \result <==> daysUntilExpiry < 0;
      @ pure
      @*/
    public static boolean isExpired(long daysUntilExpiry) {
        return daysUntilExpiry < 0;
    }

    /*@ public normal_behavior
      @   ensures \result <==> (0 <= daysUntilExpiry && daysUntilExpiry <= EXPIRING_SOON_DAYS);
      @ pure
      @*/
    public static boolean isExpiringSoon(long daysUntilExpiry) {
        return daysUntilExpiry >= 0 && daysUntilExpiry <= EXPIRING_SOON_DAYS;
    }

    /*@ public normal_behavior
      @   ensures \result <==> (0 <= daysUntilExpiry && daysUntilExpiry <= NEAR_EXPIRY_DAYS);
      @   // near expiry is a sub-window of expiring soon
      @   ensures \result ==> isExpiringSoon(daysUntilExpiry);
      @ pure
      @*/
    public static boolean isNearExpiry(long daysUntilExpiry) {
        return daysUntilExpiry >= 0 && daysUntilExpiry <= NEAR_EXPIRY_DAYS;
    }

    /**
     * Status of a batch. The three cases form a partition: every number of
     * days gets exactly one of EXPIRED, EXPIRING_SOON, ACTIVE.
     */
    /*@ public normal_behavior
      @   ensures \result != null;
      @   ensures (\result == ExpiryStatus.EXPIRED)       <==> isExpired(daysUntilExpiry);
      @   ensures (\result == ExpiryStatus.EXPIRING_SOON) <==> isExpiringSoon(daysUntilExpiry);
      @   ensures (\result == ExpiryStatus.ACTIVE)        <==> daysUntilExpiry > EXPIRING_SOON_DAYS;
      @ pure
      @*/
    public static ExpiryStatus statusFor(long daysUntilExpiry) {
        if (isExpired(daysUntilExpiry)) {
            return ExpiryStatus.EXPIRED;
        }
        if (isExpiringSoon(daysUntilExpiry)) {
            return ExpiryStatus.EXPIRING_SOON;
        }
        return ExpiryStatus.ACTIVE;
    }
}
