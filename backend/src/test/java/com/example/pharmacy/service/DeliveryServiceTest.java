package com.example.pharmacy.service;

import static com.example.pharmacy.TestAssertions.assertNotFound;
import com.example.pharmacy.entity.*;
import com.example.pharmacy.repository.DeliveryRepository;
import com.example.pharmacy.repository.SaleRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class DeliveryServiceTest {

    @Mock private DeliveryRepository deliveryRepository;
    @Mock private SaleRepository saleRepository;
    @InjectMocks private DeliveryService service;

    private Sale sale;

    @BeforeEach
    void setUp() {
        User u = new User();
        u.setUsername("alice");
        sale = Sale.builder().id(3L).user(u).build();
        lenient().when(deliveryRepository.save(any(Delivery.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    private Delivery delivery(DeliveryStatus status) {
        return Delivery.builder().id(1L).sale(sale).address("Via Roma 1").status(status).createdAt(Instant.now()).build();
    }

    @Test
    void createStartsAsPendingForAnExistingSale() {
        when(saleRepository.findById(3L)).thenReturn(Optional.of(sale));

        Delivery d = service.create(3L, "Via Roma 1");

        assertSame(sale, d.getSale());
        assertEquals("Via Roma 1", d.getAddress());
        assertEquals(DeliveryStatus.PENDING, d.getStatus());
        assertNotNull(d.getCreatedAt());
        assertNull(d.getDeliveryDate());
    }

    @Test
    void createUsesADefaultAddressWhenNoneIsGiven() {
        when(saleRepository.findById(3L)).thenReturn(Optional.of(sale));
        assertEquals("Default delivery address", service.create(3L, null).getAddress());
    }

    @Test
    void createForUnknownSaleFails() {
        when(saleRepository.findById(8L)).thenReturn(Optional.empty());
        assertNotFound("Sale", () -> service.create(8L, "x"));
        verify(deliveryRepository, never()).save(any());
    }

    @Test
    void createDeliveryForSaleDoesNotQueryTheSaleAgain() {
        Delivery d = service.createDeliveryForSale(sale, null);
        assertEquals("Default delivery address", d.getAddress());
        assertEquals(DeliveryStatus.PENDING, d.getStatus());
        verifyNoInteractions(saleRepository);
    }

    @Test
    void markingDeliveredSetsTheDeliveryDateOnce() {
        Delivery d = delivery(DeliveryStatus.PENDING);
        when(deliveryRepository.findById(1L)).thenReturn(Optional.of(d));

        service.update(1L, DeliveryStatus.DELIVERED, null);
        Instant first = d.getDeliveryDate();
        assertNotNull(first);

        service.update(1L, DeliveryStatus.DELIVERED, null);
        assertEquals(first, d.getDeliveryDate(), "delivery date must not be overwritten");
    }

    @Test
    void otherStatusesDoNotSetTheDeliveryDate() {
        Delivery d = delivery(DeliveryStatus.PENDING);
        when(deliveryRepository.findById(1L)).thenReturn(Optional.of(d));

        service.update(1L, DeliveryStatus.SHIPPED, null);

        assertEquals(DeliveryStatus.SHIPPED, d.getStatus());
        assertNull(d.getDeliveryDate());
    }

    @ParameterizedTest(name = "address [{0}] is ignored")
    @NullAndEmptySource
    @ValueSource(strings = {"   "})
    void blankAddressDoesNotOverwrite(String address) {
        Delivery d = delivery(DeliveryStatus.PENDING);
        when(deliveryRepository.findById(1L)).thenReturn(Optional.of(d));

        service.update(1L, null, address);

        assertEquals("Via Roma 1", d.getAddress());
        assertEquals(DeliveryStatus.PENDING, d.getStatus());
    }

    @Test
    void newAddressIsApplied() {
        Delivery d = delivery(DeliveryStatus.PENDING);
        when(deliveryRepository.findById(1L)).thenReturn(Optional.of(d));
        service.update(1L, null, "Via Napoli 2");
        assertEquals("Via Napoli 2", d.getAddress());
    }

    @Test
    void missingDeliveryIsReported() {
        when(deliveryRepository.findById(5L)).thenReturn(Optional.empty());
        assertAll(
                () -> assertNotFound("Delivery", () -> service.get(5L)),
                () -> assertNotFound("Delivery", () -> service.update(5L, DeliveryStatus.DELIVERED, null)),
                () -> assertNotFound("Delivery", () -> service.delete(5L)));
    }

    @Test
    void deleteRemovesTheDelivery() {
        Delivery d = delivery(DeliveryStatus.PENDING);
        when(deliveryRepository.findById(1L)).thenReturn(Optional.of(d));
        service.delete(1L);
        verify(deliveryRepository).delete(d);
    }

    @Test
    void queriesDelegateToTheRepository() {
        Delivery d = delivery(DeliveryStatus.PENDING);
        Delivery orphan = Delivery.builder().id(2L).build();
        when(deliveryRepository.findAll()).thenReturn(List.of(d, orphan));
        when(deliveryRepository.findById(1L)).thenReturn(Optional.of(d));
        when(deliveryRepository.findBySale(sale)).thenReturn(List.of(d));
        when(deliveryRepository.findByStatus(DeliveryStatus.PENDING)).thenReturn(List.of(d));

        assertEquals(2, service.all().size());
        assertSame(d, service.get(1L));
        assertEquals(1, service.getDeliveriesBySale(sale).size());
        assertEquals(1, service.getDeliveriesByStatus(DeliveryStatus.PENDING).size());
    }
}
