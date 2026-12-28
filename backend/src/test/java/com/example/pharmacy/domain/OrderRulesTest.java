package com.example.pharmacy.domain;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;

class OrderRulesTest {

    static Stream<Arguments> orders() {
        return Stream.of(
                Arguments.of(new int[]{}, -1),
                Arguments.of(new int[]{1}, -1),
                Arguments.of(new int[]{3, 1, 7}, -1),
                Arguments.of(new int[]{0}, 0),
                Arguments.of(new int[]{-50}, 0),
                Arguments.of(new int[]{2, 0, -1}, 1),
                Arguments.of(new int[]{2, 3, -1}, 2));
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @MethodSource("orders")
    void returnsTheFirstNonPositiveIndexOrMinusOne(int[] quantities, int expected) {
        assertEquals(expected, OrderRules.firstNonPositive(quantities));
    }
}
