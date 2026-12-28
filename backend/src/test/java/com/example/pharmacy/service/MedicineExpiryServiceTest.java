package com.example.pharmacy.service;

import static com.example.pharmacy.TestAssertions.assertNotFound;
import com.example.pharmacy.dto.*;
import com.example.pharmacy.entity.ExpiryStatus;
import com.example.pharmacy.entity.Medicine;
import com.example.pharmacy.entity.MedicineExpiry;
import com.example.pharmacy.repository.MedicineExpiryRepository;
import com.example.pharmacy.repository.MedicineRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class MedicineExpiryServiceTest {

    @Mock private MedicineExpiryRepository expiryRepository;
    @Mock private MedicineRepository medicineRepository;
    @InjectMocks private MedicineExpiryService service;

    private Medicine aspirin;

    @BeforeEach
    void setUp() {
        aspirin = Medicine.builder().id(1L).name("Aspirin").price(new BigDecimal("2.00")).quantity(10).build();
    }

    private MedicineExpiry batch(long id, int daysToExpiry, int qty, String price) {
        return MedicineExpiry.builder().id(id).medicine(aspirin).batchNumber("B" + id)
                .expiryDate(LocalDate.now().plusDays(daysToExpiry)).manufactureDate(LocalDate.now().minusYears(1))
                .quantity(qty).purchasePrice(price == null ? null : new BigDecimal(price)).build();
    }

    @Test
    void createUsesTheRequestAndDefaultsStatusToActive() {
        when(medicineRepository.findById(1L)).thenReturn(Optional.of(aspirin));
        when(expiryRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        MedicineExpiryRequest req = MedicineExpiryRequest.builder().medicineId(1L).batchNumber("LOT-9")
                .expiryDate(LocalDate.now().plusDays(60)).manufactureDate(LocalDate.now()).quantity(40)
                .purchasePrice(new BigDecimal("1.20")).supplierName("Acme").build();

        MedicineExpiryResponse res = service.createMedicineExpiry(req);

        assertEquals("Aspirin", res.getMedicineName());
        assertEquals("LOT-9", res.getBatchNumber());
        assertEquals(40, res.getQuantity());
        assertEquals(ExpiryStatus.ACTIVE, res.getStatus());
        assertEquals(60, res.getDaysUntilExpiry());
        assertFalse(res.isExpired());
    }

    @Test
    void createFailsForUnknownMedicine() {
        when(medicineRepository.findById(9L)).thenReturn(Optional.empty());
        MedicineExpiryRequest req = MedicineExpiryRequest.builder().medicineId(9L).build();
        assertNotFound("Medicine", () -> service.createMedicineExpiry(req));
        verify(expiryRepository, never()).save(any());
    }

    @Test
    void updateChangesOnlyTheFieldsPresentInTheRequest() {
        MedicineExpiry existing = batch(5, 50, 10, "3.00");
        existing.setSupplierName("Old");
        when(expiryRepository.findById(5L)).thenReturn(Optional.of(existing));
        when(expiryRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        service.updateMedicineExpiry(5L, MedicineExpiryRequest.builder().quantity(3).notes("recount").build());

        assertEquals(3, existing.getQuantity());
        assertEquals("recount", existing.getNotes());
        assertEquals("Old", existing.getSupplierName());
        assertEquals(new BigDecimal("3.00"), existing.getPurchasePrice());
        verifyNoInteractions(medicineRepository);
    }

    @Test
    void updateCanMoveTheBatchToAnotherMedicine() {
        Medicine other = Medicine.builder().id(2L).name("Other").build();
        MedicineExpiry existing = batch(5, 50, 10, "3.00");
        when(expiryRepository.findById(5L)).thenReturn(Optional.of(existing));
        when(medicineRepository.findById(2L)).thenReturn(Optional.of(other));
        when(expiryRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        MedicineExpiryResponse res = service.updateMedicineExpiry(5L, MedicineExpiryRequest.builder().medicineId(2L).build());

        assertEquals("Other", res.getMedicineName());
    }

    @Test
    void operationsOnAMissingRecordFail() {
        when(expiryRepository.findById(77L)).thenReturn(Optional.empty());
        assertAll(
                () -> assertNotFound("Medicine expiry record", () -> service.getMedicineExpiryById(77L)),
                () -> assertNotFound("Medicine expiry record", () -> service.deleteMedicineExpiry(77L)),
                () -> assertNotFound("Medicine expiry record", () -> service.updateStatus(77L, ExpiryStatus.DISPOSED)),
                () -> assertNotFound("Medicine expiry record",
                        () -> service.updateMedicineExpiry(77L, new MedicineExpiryRequest())));
    }

    @Test
    void expiredListIgnoresTheStoredStatusAndUsesTheDate() {
        MedicineExpiry expired = batch(1, -2, 5, "1.00");      // stored status still ACTIVE
        MedicineExpiry today = batch(2, 0, 5, "1.00");
        MedicineExpiry future = batch(3, 10, 5, "1.00");
        when(expiryRepository.findAll()).thenReturn(List.of(expired, today, future));

        List<MedicineExpiryResponse> res = service.getExpiredMedicines();

        assertEquals(List.of(1L), res.stream().map(MedicineExpiryResponse::getId).toList());
    }

    @Test
    void nearExpiryIsTheNextSevenDaysSortedByDate() {
        when(expiryRepository.findAll()).thenReturn(List.of(
                batch(1, 6, 1, "1"), batch(2, 0, 1, "1"), batch(3, 7, 1, "1"), batch(4, -1, 1, "1"), batch(5, 2, 1, "1")));

        List<Long> ids = service.getMedicinesNearExpiry().stream().map(MedicineExpiryResponse::getId).toList();

        assertEquals(List.of(2L, 5L, 1L, 3L), ids); // [today, today+7] as in ExpiryPolicy, expired excluded
    }

    @Test
    void searchByNameThenFiltersExpired() {
        when(expiryRepository.findByMedicineNameContaining("asp")).thenReturn(List.of(batch(1, -5, 1, "1"), batch(2, 5, 1, "1")));

        List<MedicineExpiryResponse> res = service.searchMedicineExpiry(
                ExpirySearchRequest.builder().medicineName("asp").expired(true).build());

        assertEquals(1, res.size());
        assertTrue(res.get(0).isExpired());
    }

    @Test
    void searchPicksTheRepositoryQueryFromTheFirstCriterion() {
        when(expiryRepository.findByBatchNumberContainingIgnoreCase("lot")).thenReturn(List.of());
        when(expiryRepository.findBySupplierNameContainingIgnoreCase("acme")).thenReturn(List.of());
        LocalDate from = LocalDate.now(), to = from.plusDays(5);
        when(expiryRepository.findByExpiryDateBetween(from, to)).thenReturn(List.of());
        when(expiryRepository.findByStatusOrderByExpiryDateAsc(ExpiryStatus.ACTIVE)).thenReturn(List.of());

        service.searchMedicineExpiry(ExpirySearchRequest.builder().medicineName("  ").batchNumber("lot").build());
        service.searchMedicineExpiry(ExpirySearchRequest.builder().supplierName("acme").build());
        service.searchMedicineExpiry(ExpirySearchRequest.builder().expiryDateFrom(from).expiryDateTo(to).build());
        service.searchMedicineExpiry(ExpirySearchRequest.builder().expiryDateFrom(from).build()); // incomplete range

        verify(expiryRepository).findByBatchNumberContainingIgnoreCase("lot");
        verify(expiryRepository).findBySupplierNameContainingIgnoreCase("acme");
        verify(expiryRepository).findByExpiryDateBetween(from, to);
        verify(expiryRepository).findByStatusOrderByExpiryDateAsc(ExpiryStatus.ACTIVE);
        verify(expiryRepository, never()).findByMedicineNameContaining(any());
    }

    @Test
    void searchCanFilterExpiringSoonAndNearExpiry() {
        when(expiryRepository.findByStatusOrderByExpiryDateAsc(ExpiryStatus.ACTIVE))
                .thenReturn(List.of(batch(1, 3, 1, "1"), batch(2, 20, 1, "1"), batch(3, 60, 1, "1")));

        assertEquals(2, service.searchMedicineExpiry(ExpirySearchRequest.builder().expiringSoon(true).build()).size());
        assertEquals(1, service.searchMedicineExpiry(ExpirySearchRequest.builder().nearExpiry(true).build()).size());
    }

    @Test
    void dashboardAggregatesCountsAndValueAtRisk() {
        when(expiryRepository.count()).thenReturn(12L);
        when(expiryRepository.countByStatus(ExpiryStatus.ACTIVE)).thenReturn(8L);
        when(expiryRepository.countByStatus(ExpiryStatus.DISPOSED)).thenReturn(1L);
        when(expiryRepository.countExpiredMedicines()).thenReturn(2L);
        when(expiryRepository.countMedicinesExpiringWithinDays(any())).thenReturn(4L, 1L);
        when(expiryRepository.findMedicinesExpiringSoon(any()))
                .thenReturn(List.of(batch(1, 5, 4, "2.50"), batch(2, 9, 3, null), batch(3, 20, 2, "1.00")));
        when(expiryRepository.findLowStockMedicines(10)).thenReturn(List.of(batch(4, 90, 2, "1")));

        ExpiryDashboardResponse d = service.getDashboardData();

        assertEquals(12, d.getTotalMedicines());
        assertEquals(8, d.getActiveMedicines());
        assertEquals(2, d.getExpiredMedicines());
        assertEquals(4, d.getExpiringSoonMedicines());
        assertEquals(1, d.getNearExpiryMedicines());
        assertEquals(1, d.getDisposedMedicines());
        assertEquals(12.0, d.getTotalValueAtRisk(), 1e-9); // 4*2.50 + 2*1.00, batch without price ignored
        assertEquals(1, d.getLowStockCount());
    }

    @Test
    void automaticStatusUpdateMarksExpiredAndExpiringSoon() {
        MedicineExpiry expired = batch(1, -1, 1, "1");
        MedicineExpiry soon = batch(2, 15, 1, "1");
        MedicineExpiry fine = batch(3, 90, 1, "1");
        List<MedicineExpiry> active = List.of(expired, soon, fine);
        when(expiryRepository.findByStatus(ExpiryStatus.ACTIVE)).thenReturn(active);

        service.updateExpiryStatuses();

        assertEquals(ExpiryStatus.EXPIRED, expired.getStatus());
        assertEquals(ExpiryStatus.EXPIRING_SOON, soon.getStatus());
        assertEquals(ExpiryStatus.ACTIVE, fine.getStatus());
        verify(expiryRepository).saveAll(active);
    }

    @Test
    void bulkUpdateSetsTheStatusOnEveryRecord() {
        List<MedicineExpiry> records = List.of(batch(1, 5, 1, "1"), batch(2, 5, 1, "1"));
        when(expiryRepository.findAllById(List.of(1L, 2L))).thenReturn(records);

        service.bulkUpdateStatus(List.of(1L, 2L), ExpiryStatus.RECALLED);

        assertTrue(records.stream().allMatch(r -> r.getStatus() == ExpiryStatus.RECALLED));
        verify(expiryRepository).saveAll(records);
    }

    @Test
    void deleteRemovesTheRecord() {
        MedicineExpiry record = batch(1, 5, 1, "1");
        when(expiryRepository.findById(1L)).thenReturn(Optional.of(record));
        service.deleteMedicineExpiry(1L);
        verify(expiryRepository).delete(record);
    }

    @Test
    void simpleQueriesConvertEveryRecord() {
        when(expiryRepository.findByStatusOrderByExpiryDateAsc(ExpiryStatus.ACTIVE)).thenReturn(List.of(batch(1, 5, 1, "1")));
        when(expiryRepository.findByMedicineId(1L)).thenReturn(List.of(batch(2, 5, 1, "1"), batch(3, 5, 1, "1")));
        when(expiryRepository.findMedicinesExpiringSoon(any())).thenReturn(List.of());

        assertEquals(1, service.getAllMedicineExpiry().size());
        assertEquals(2, service.getMedicineExpiryByMedicineId(1L).size());
        assertTrue(service.getMedicinesExpiringSoon().isEmpty());
    }

    @Test
    void updateWithEveryFieldOverwritesThemAll() {
        MedicineExpiry existing = batch(5, 50, 10, "3.00");
        when(expiryRepository.findById(5L)).thenReturn(Optional.of(existing));
        when(expiryRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        LocalDate exp = LocalDate.now().plusDays(90), made = LocalDate.now().minusDays(10);

        MedicineExpiryResponse res = service.updateMedicineExpiry(5L, MedicineExpiryRequest.builder()
                .batchNumber("NEW").expiryDate(exp).manufactureDate(made).quantity(1)
                .purchasePrice(new BigDecimal("9.99")).supplierName("Acme").status(ExpiryStatus.DISPOSED)
                .notes("n").build());

        assertAll(
                () -> assertEquals("NEW", existing.getBatchNumber()),
                () -> assertEquals(exp, existing.getExpiryDate()),
                () -> assertEquals(made, existing.getManufactureDate()),
                () -> assertEquals(new BigDecimal("9.99"), existing.getPurchasePrice()),
                () -> assertEquals("Acme", existing.getSupplierName()),
                () -> assertEquals(ExpiryStatus.DISPOSED, existing.getStatus()),
                () -> assertEquals("NEW", res.getBatchNumber()),
                () -> assertEquals(90, res.getDaysUntilExpiry()));
    }

    @Test
    void updateWithAnEmptyRequestChangesNothing() {
        MedicineExpiry existing = batch(5, 50, 10, "3.00");
        existing.setStatus(ExpiryStatus.ACTIVE);
        LocalDate exp = existing.getExpiryDate(), made = existing.getManufactureDate();
        when(expiryRepository.findById(5L)).thenReturn(Optional.of(existing));
        when(expiryRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        service.updateMedicineExpiry(5L, new MedicineExpiryRequest());

        assertEquals("B5", existing.getBatchNumber());
        assertEquals(exp, existing.getExpiryDate());
        assertEquals(made, existing.getManufactureDate());
        assertEquals(ExpiryStatus.ACTIVE, existing.getStatus());
    }

    @Test
    void updateStatusReturnsTheRecordWithTheNewStatus() {
        MedicineExpiry existing = batch(5, 50, 10, "3.00");
        when(expiryRepository.findById(5L)).thenReturn(Optional.of(existing));
        when(expiryRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        assertEquals(ExpiryStatus.DISPOSED, service.updateStatus(5L, ExpiryStatus.DISPOSED).getStatus());
        assertEquals(ExpiryStatus.DISPOSED, existing.getStatus());
    }
}
