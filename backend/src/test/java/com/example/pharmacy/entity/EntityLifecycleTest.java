package com.example.pharmacy.entity;

import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.*;

/** JPA @PrePersist hooks and the bidirectional Sale-SaleItem association. */
class EntityLifecycleTest {

    @Test
    void medicineAndUserGetACreationTimestampOnlyIfMissing() {
        Medicine fresh = new Medicine();
        fresh.onCreate();
        assertNotNull(fresh.getCreatedAt());

        Instant old = Instant.parse("2020-01-01T00:00:00Z");
        Medicine imported = Medicine.builder().createdAt(old).build();
        imported.onCreate();
        assertEquals(old, imported.getCreatedAt());

        User u = new User();
        u.onCreate();
        assertNotNull(u.getCreatedAt());
        User existing = User.builder().createdAt(old).build();
        existing.onCreate();
        assertEquals(old, existing.getCreatedAt());
    }

    @Test
    void addAndRemoveItemKeepBothSidesInSync() {
        Sale sale = new Sale();
        SaleItem item = new SaleItem();

        sale.addItem(item);
        assertSame(sale, item.getSale());
        assertTrue(sale.getItems().contains(item));

        sale.removeItem(item);
        assertNull(item.getSale());
        assertTrue(sale.getItems().isEmpty());
    }
}
