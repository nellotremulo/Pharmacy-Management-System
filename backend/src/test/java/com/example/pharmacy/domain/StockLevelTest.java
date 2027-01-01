package com.example.pharmacy.domain;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.*;

public class StockLevelTest {

    @Test
    public void negativeStockCannotExist() {
        assertEquals(0, new StockLevel(0).quantity());
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> new StockLevel(-1));
        assertEquals("Stock cannot be negative: -1", e.getMessage());
    }

    @ParameterizedTest(name = "stock 10, remove {0} -> {1}")
    @CsvSource({"1, 9", "9, 1", "10, 0"})
    public void removeSubtractsWithinTheAvailableStock(int requested, int left) {
        StockLevel stock = new StockLevel(10);
        assertTrue(stock.canRemove(requested));
        assertEquals(left, stock.remove(requested).quantity());
        assertEquals(10, stock.quantity(), "immutable: the original is unchanged");
    }

    @ParameterizedTest(name = "stock 10, remove {0} is rejected")
    @ValueSource(ints = {0, -1, -50, 11, Integer.MAX_VALUE, Integer.MIN_VALUE})
    public void removeOutsideTheStockIsRejected(int requested) {
        StockLevel stock = new StockLevel(10);
        assertFalse(stock.canRemove(requested));
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> stock.remove(requested));
        assertEquals("Cannot remove " + requested + " units from a stock of 10", e.getMessage());
    }

    @Test
    public void addGivesUnitsBack() {
        assertEquals(15, new StockLevel(10).add(5).quantity());
        assertEquals(Integer.MAX_VALUE, new StockLevel(Integer.MAX_VALUE - 1).add(1).quantity());
    }

    @ParameterizedTest(name = "add {0} is rejected")
    @ValueSource(ints = {0, -3})
    public void addOfNonPositiveIsRejected(int returned) {
        assertThrows(IllegalArgumentException.class, () -> new StockLevel(10).add(returned));
    }

    @Test
    public void addThatWouldOverflowIsRejectedInsteadOfWrappingNegative() {
        StockLevel almostFull = new StockLevel(Integer.MAX_VALUE - 1);
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> almostFull.add(2));
        assertEquals("Cannot add 2 units to a stock of " + (Integer.MAX_VALUE - 1), e.getMessage());
    }
}
