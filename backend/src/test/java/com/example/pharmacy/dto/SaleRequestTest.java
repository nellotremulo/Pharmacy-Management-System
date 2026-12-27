package com.example.pharmacy.dto;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

class SaleRequestTest {

    static Stream<Arguments> requests() {
        return Stream.of(
                Arguments.of(List.of(1L), List.of(2), true),
                Arguments.of(List.of(1L, 2L), List.of(2, 3), true),
                Arguments.of(null, List.of(2), false),
                Arguments.of(List.of(1L), null, false),
                Arguments.of(List.of(), List.of(), false),
                Arguments.of(List.of(1L), List.of(), false),
                Arguments.of(List.of(1L, 2L), List.of(2), false));
    }

    @ParameterizedTest(name = "ids={0} quantities={1} -> valid={2}")
    @MethodSource("requests")
    void validRequestsHaveNonEmptyListsOfTheSameSize(List<Long> ids, List<Integer> quantities, boolean valid) {
        SaleRequest request = new SaleRequest();
        request.setMedicineIds(ids);
        request.setQuantities(quantities);
        assertEquals(valid, request.isValid());
        assertTrue(request.toString().startsWith("SaleRequest{"));
        assertEquals(valid, new SaleRequest(ids, quantities).isValid());
    }
}
