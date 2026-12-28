package com.example.pharmacy.service;

import static com.example.pharmacy.TestAssertions.assertNotFound;
import com.example.pharmacy.entity.*;
import com.example.pharmacy.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class SaleServiceTest {

    @Mock private SaleRepository saleRepository;
    @Mock private SaleItemRepository saleItemRepository;
    @Mock private UserRepository userRepository;
    @Mock private MedicineRepository medicineRepository;
    @Mock private DeliveryRepository deliveryRepository;
    @Mock private DeliveryService deliveryService;

    @InjectMocks private SaleService saleService;

    private User alice;
    private Medicine aspirin;
    private Medicine ibuprofen;

    @BeforeEach
    void setUp() {
        alice = new User();
        alice.setId(1L);
        alice.setUsername("alice");
        aspirin = Medicine.builder().id(10L).name("Aspirin").price(new BigDecimal("2.50")).quantity(20).active(true).build();
        ibuprofen = Medicine.builder().id(11L).name("Ibuprofen").price(new BigDecimal("4.00")).quantity(5).active(true).build();
    }

    private Sale saleWithItem(SaleStatus status, Medicine medicine, int qty) {
        Sale sale = Sale.builder().id(100L).user(alice).status(status).totalAmount(BigDecimal.ZERO).build();
        sale.getItems().add(SaleItem.builder().sale(sale).medicine(medicine).quantity(qty).unitPrice(medicine.getPrice()).build());
        return sale;
    }

    @Nested
    @DisplayName("createSale")
    class CreateSale {

        @BeforeEach
        void stubSave() {
            lenient().when(saleRepository.save(any(Sale.class))).thenAnswer(inv -> inv.getArgument(0));
        }

        @Test
        void computesTotalAndDecreasesStockForEveryItem() {
            when(userRepository.findById(1L)).thenReturn(Optional.of(alice));
            when(medicineRepository.findById(10L)).thenReturn(Optional.of(aspirin));
            when(medicineRepository.findById(11L)).thenReturn(Optional.of(ibuprofen));

            Sale sale = saleService.createSale(1L, List.of(10L, 11L), List.of(3, 2));

            assertEquals(new BigDecimal("15.50"), sale.getTotalAmount()); // 3*2.50 + 2*4.00
            assertEquals(SaleStatus.PENDING, sale.getStatus());
            assertSame(alice, sale.getUser());
            assertEquals(2, sale.getItems().size());
            assertEquals(17, aspirin.getQuantity());
            assertEquals(3, ibuprofen.getQuantity());
            verify(medicineRepository).save(aspirin);
            verify(medicineRepository).save(ibuprofen);
        }

        @Test
        void itemKeepsThePriceAtTheTimeOfSale() {
            when(userRepository.findById(1L)).thenReturn(Optional.of(alice));
            when(medicineRepository.findById(10L)).thenReturn(Optional.of(aspirin));

            Sale sale = saleService.createSale(1L, List.of(10L), List.of(1));

            SaleItem item = sale.getItems().get(0);
            assertEquals(new BigDecimal("2.50"), item.getUnitPrice());
            assertSame(sale, item.getSale());
        }

        @Test
        void sellingExactlyTheAvailableStockLeavesZero() {
            when(userRepository.findById(1L)).thenReturn(Optional.of(alice));
            when(medicineRepository.findById(11L)).thenReturn(Optional.of(ibuprofen));

            saleService.createSale(1L, List.of(11L), List.of(5));

            assertEquals(0, ibuprofen.getQuantity());
        }

        @Test
        void rejectsQuantityAboveStock() {
            when(userRepository.findById(1L)).thenReturn(Optional.of(alice));
            when(medicineRepository.findById(11L)).thenReturn(Optional.of(ibuprofen));

            RuntimeException ex = assertThrows(RuntimeException.class,
                    () -> saleService.createSale(1L, List.of(11L), List.of(6)));

            assertTrue(ex.getMessage().contains("Insufficient stock"));
            assertEquals(5, ibuprofen.getQuantity());
            verify(saleRepository, never()).save(any());
        }

        @ParameterizedTest(name = "quantity {0} is rejected")
        @ValueSource(ints = {0, -1, -50})
        void rejectsNonPositiveQuantity(int quantity) {
            assertThrows(IllegalArgumentException.class,
                    () -> saleService.createSale(1L, List.of(10L), List.of(quantity)));

            assertEquals(20, aspirin.getQuantity(), "stock must not change");
            verifyNoInteractions(userRepository, medicineRepository, saleRepository);
        }

        @Test
        void rejectsNullQuantity() {
            List<Integer> quantities = new ArrayList<>();
            quantities.add(null);
            assertThrows(IllegalArgumentException.class,
                    () -> saleService.createSale(1L, List.of(10L), quantities));
        }

        @Test
        void oneInvalidQuantityRejectsTheWholeSale() {
            assertThrows(IllegalArgumentException.class,
                    () -> saleService.createSale(1L, List.of(10L, 11L), List.of(2, -1)));
            verify(medicineRepository, never()).save(any());
        }

        @Test
        void rejectsListsOfDifferentLength() {
            assertThrows(RuntimeException.class,
                    () -> saleService.createSale(1L, List.of(10L, 11L), List.of(1)));
            verifyNoInteractions(userRepository, medicineRepository, saleRepository);
        }

        @Test
        void rejectsUnknownUser() {
            when(userRepository.findById(99L)).thenReturn(Optional.empty());

            RuntimeException ex = assertThrows(RuntimeException.class,
                    () -> saleService.createSale(99L, List.of(10L), List.of(1)));
            assertTrue(ex.getMessage().contains("User not found"));
        }

        @Test
        void rejectsUnknownMedicine() {
            when(userRepository.findById(1L)).thenReturn(Optional.of(alice));
            when(medicineRepository.findById(404L)).thenReturn(Optional.empty());

            RuntimeException ex = assertThrows(RuntimeException.class,
                    () -> saleService.createSale(1L, List.of(404L), List.of(1)));
            assertTrue(ex.getMessage().contains("Medicine not found"));
        }

        @Test
        void emptySaleHasZeroTotal() {
            when(userRepository.findById(1L)).thenReturn(Optional.of(alice));

            Sale sale = saleService.createSale(1L, List.of(), List.of());

            assertEquals(BigDecimal.ZERO, sale.getTotalAmount());
            assertTrue(sale.getItems().isEmpty());
        }
    }

    @Nested
    @DisplayName("updateSaleStatus")
    class UpdateStatus {

        @BeforeEach
        void stubSave() {
            lenient().when(saleRepository.save(any(Sale.class))).thenAnswer(inv -> inv.getArgument(0));
        }

        @Test
        void completingAPendingSaleCreatesADelivery() {
            Sale sale = saleWithItem(SaleStatus.PENDING, aspirin, 1);
            when(saleRepository.findById(100L)).thenReturn(Optional.of(sale));
            when(deliveryRepository.findBySale(sale)).thenReturn(List.of());
            when(deliveryService.createDeliveryForSale(eq(sale), anyString()))
                    .thenReturn(Delivery.builder().id(7L).build());

            Sale updated = saleService.updateSaleStatus(100L, SaleStatus.COMPLETED);

            assertEquals(SaleStatus.COMPLETED, updated.getStatus());
            verify(deliveryService).createDeliveryForSale(sale, "Customer Address - alice");
        }

        @Test
        void noSecondDeliveryWhenOneAlreadyExists() {
            Sale sale = saleWithItem(SaleStatus.PENDING, aspirin, 1);
            when(saleRepository.findById(100L)).thenReturn(Optional.of(sale));
            when(deliveryRepository.findBySale(sale)).thenReturn(List.of(new Delivery()));

            saleService.updateSaleStatus(100L, SaleStatus.COMPLETED);

            verifyNoInteractions(deliveryService);
        }

        @Test
        void deliveryFailureDoesNotBlockTheStatusChange() {
            Sale sale = saleWithItem(SaleStatus.PENDING, aspirin, 1);
            when(saleRepository.findById(100L)).thenReturn(Optional.of(sale));
            when(deliveryRepository.findBySale(sale)).thenReturn(List.of());
            when(deliveryService.createDeliveryForSale(any(), anyString())).thenThrow(new RuntimeException("db down"));

            Sale updated = saleService.updateSaleStatus(100L, SaleStatus.COMPLETED);

            assertEquals(SaleStatus.COMPLETED, updated.getStatus());
            verify(saleRepository).save(sale);
        }

        @Test
        void otherTransitionsDoNotCreateDeliveries() {
            Sale sale = saleWithItem(SaleStatus.PENDING, aspirin, 1);
            when(saleRepository.findById(100L)).thenReturn(Optional.of(sale));

            saleService.updateSaleStatus(100L, SaleStatus.CANCELLED);

            assertEquals(SaleStatus.CANCELLED, sale.getStatus());
            verifyNoInteractions(deliveryService);
            verify(deliveryRepository, never()).findBySale(any());
        }

        @Test
        void unknownSaleIsReported() {
            when(saleRepository.findById(5L)).thenReturn(Optional.empty());
            assertNotFound("Sale", () -> saleService.updateSaleStatus(5L, SaleStatus.COMPLETED));
        }
    }

    @Nested
    @DisplayName("cancelSale")
    class Cancel {

        @Test
        void restoresStockAndDeletesDeliveriesItemsAndSale() {
            Sale sale = saleWithItem(SaleStatus.PENDING, aspirin, 4);
            List<Delivery> deliveries = List.of(new Delivery());
            when(saleRepository.findById(100L)).thenReturn(Optional.of(sale));
            when(deliveryRepository.findBySale(sale)).thenReturn(deliveries);

            saleService.cancelSale(100L);

            assertEquals(24, aspirin.getQuantity());
            var order = inOrder(medicineRepository, deliveryRepository, saleItemRepository, saleRepository);
            order.verify(medicineRepository).save(aspirin);
            order.verify(deliveryRepository).deleteAll(deliveries);
            order.verify(saleItemRepository).deleteAll(sale.getItems());
            order.verify(saleRepository).delete(sale);
        }

        @Test
        void saleWithoutDeliveriesOrItemsIsStillDeleted() {
            Sale sale = Sale.builder().id(100L).user(alice).items(new ArrayList<>()).build();
            when(saleRepository.findById(100L)).thenReturn(Optional.of(sale));
            when(deliveryRepository.findBySale(sale)).thenReturn(List.of());

            saleService.cancelSale(100L);

            verify(deliveryRepository, never()).deleteAll(any());
            verify(saleItemRepository, never()).deleteAll(any());
            verify(saleRepository).delete(sale);
        }
    }

    @Nested
    @DisplayName("queries")
    class Queries {

        @Test
        void salesByUserLooksUpTheUserFirst() {
            when(userRepository.findById(1L)).thenReturn(Optional.of(alice));
            when(saleRepository.findByUser(alice)).thenReturn(List.of(new Sale()));

            assertEquals(1, saleService.byUser(1L).size());
        }

        @Test
        void salesByUnknownUserFail() {
            when(userRepository.findById(2L)).thenReturn(Optional.empty());
            assertNotFound("User", () -> saleService.getSalesByUserId(2L));
            verify(saleRepository, never()).findByUser(any());
        }

        @Test
        void allSalesAreReturned() {
            when(saleRepository.findAll()).thenReturn(List.of(saleWithItem(SaleStatus.PENDING, aspirin, 1)));
            assertEquals(1, saleService.all().size());
        }

        @Test
        void getDelegatesToGetSaleById() {
            Sale sale = saleWithItem(SaleStatus.PENDING, aspirin, 1);
            when(saleRepository.findById(100L)).thenReturn(Optional.of(sale));
            assertSame(sale, saleService.get(100L));
        }
    }
}
