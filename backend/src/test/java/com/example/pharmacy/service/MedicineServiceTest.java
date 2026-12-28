package com.example.pharmacy.service;

import static com.example.pharmacy.TestAssertions.assertNotFound;
import com.example.pharmacy.entity.ExpiryStatus;
import com.example.pharmacy.entity.Medicine;
import com.example.pharmacy.entity.MedicineExpiry;
import com.example.pharmacy.repository.MedicineExpiryRepository;
import com.example.pharmacy.repository.MedicineRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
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
class MedicineServiceTest {

    @Mock private MedicineRepository medicineRepository;
    @Mock private MedicineExpiryRepository expiryRepository;
    @InjectMocks private MedicineService service;

    private Medicine medicine(int daysToExpiry) {
        Medicine m = Medicine.builder().id(1L).name("Aspirin").price(new BigDecimal("2.00")).quantity(30)
                .expiryDate(LocalDate.now().plusDays(daysToExpiry)).build();
        m.setActive(null);
        return m;
    }

    private MedicineExpiry savedExpiryRecord() {
        ArgumentCaptor<MedicineExpiry> captor = ArgumentCaptor.forClass(MedicineExpiry.class);
        verify(expiryRepository).save(captor.capture());
        return captor.getValue();
    }

    @Test
    void saveSetsDefaultsAndCreatesTheAutoExpiryRecord() {
        Medicine m = medicine(100);
        when(medicineRepository.save(m)).thenReturn(m);
        when(expiryRepository.findByMedicineIdAndBatchNumber(1L, "AUTO-1")).thenReturn(List.of());
        when(expiryRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        Medicine saved = service.save(m);

        assertTrue(saved.getActive());
        assertNotNull(saved.getCreatedAt());
        MedicineExpiry record = savedExpiryRecord();
        assertEquals("AUTO-1", record.getBatchNumber());
        assertEquals(30, record.getQuantity());
        assertEquals(m.getExpiryDate(), record.getExpiryDate());
        assertEquals(ExpiryStatus.ACTIVE, record.getStatus());
    }

    @Test
    void saveUpdatesAnExistingAutoExpiryRecord() {
        Medicine m = medicine(100);
        m.setQuantity(12);
        MedicineExpiry existing = MedicineExpiry.builder().id(9L).medicine(m).batchNumber("AUTO-1")
                .expiryDate(LocalDate.now()).quantity(1).build();
        when(medicineRepository.save(m)).thenReturn(m);
        when(expiryRepository.findByMedicineIdAndBatchNumber(1L, "AUTO-1")).thenReturn(List.of(existing));
        when(expiryRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        service.save(m);

        assertSame(existing, savedExpiryRecord());
        assertEquals(12, existing.getQuantity());
        assertEquals(m.getExpiryDate(), existing.getExpiryDate());
    }

    @ParameterizedTest(name = "expiry in {0} days -> {1}")
    @CsvSource({"-1, EXPIRED", "0, EXPIRING_SOON", "7, EXPIRING_SOON", "30, EXPIRING_SOON", "31, ACTIVE", "60, ACTIVE"})
    void autoRecordStatusFollowsTheExpiryDate(int days, ExpiryStatus expected) {
        Medicine m = medicine(days);
        when(medicineRepository.save(m)).thenReturn(m);
        when(expiryRepository.findByMedicineIdAndBatchNumber(1L, "AUTO-1")).thenReturn(List.of());
        when(expiryRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        service.save(m);

        assertEquals(expected, savedExpiryRecord().getStatus());
    }

    @Test
    void expirySyncFailureDoesNotFailTheMedicineSave() {
        Medicine m = medicine(100);
        when(medicineRepository.save(m)).thenReturn(m);
        when(expiryRepository.findByMedicineIdAndBatchNumber(any(), any())).thenThrow(new RuntimeException("db"));

        assertSame(m, service.save(m));
    }

    @Test
    void saveKeepsExistingCreationDateAndActiveFlag() {
        Medicine m = medicine(100);
        m.setActive(false);
        var created = java.time.Instant.parse("2025-01-01T00:00:00Z");
        m.setCreatedAt(created);
        when(medicineRepository.save(m)).thenReturn(m);
        when(expiryRepository.findByMedicineIdAndBatchNumber(any(), any())).thenReturn(List.of());

        service.save(m);

        assertFalse(m.getActive());
        assertEquals(created, m.getCreatedAt());
    }

    @Test
    void deleteIsSoftAndReactivateRestores() {
        Medicine m = medicine(10);
        m.setActive(true);
        when(medicineRepository.findById(1L)).thenReturn(Optional.of(m));
        when(medicineRepository.save(m)).thenReturn(m);

        service.delete(1L);
        assertFalse(m.getActive());
        verify(medicineRepository, never()).delete(any());

        assertTrue(service.reactivate(1L).getActive());
    }

    @Test
    void hardDeleteRemovesExpiryRecordsBeforeTheMedicine() {
        Medicine m = medicine(10);
        List<MedicineExpiry> records = List.of(new MedicineExpiry());
        when(medicineRepository.findById(1L)).thenReturn(Optional.of(m));
        when(expiryRepository.findByMedicineId(1L)).thenReturn(records);

        service.hardDelete(1L);

        var order = inOrder(expiryRepository, medicineRepository);
        order.verify(expiryRepository).deleteAll(records);
        order.verify(medicineRepository).delete(m);
    }

    @Test
    void missingMedicineIsReported() {
        when(medicineRepository.findById(5L)).thenReturn(Optional.empty());
        when(medicineRepository.findByIdAndActiveTrue(5L)).thenReturn(Optional.empty());
        assertAll(
                () -> assertNotFound("Medicine", () -> service.get(5L)),
                () -> assertNotFound("Medicine", () -> service.delete(5L)),
                () -> assertNotFound("Medicine", () -> service.reactivate(5L)),
                () -> assertNotFound("Medicine", () -> service.hardDelete(5L)));
    }

    @Test
    void queriesDelegateToTheRightRepositoryMethods() {
        when(medicineRepository.findByActiveTrue()).thenReturn(List.of(medicine(1)));
        when(medicineRepository.findAll()).thenReturn(List.of(medicine(1), medicine(2)));
        when(medicineRepository.findByActiveTrueAndQuantityGreaterThan(0)).thenReturn(List.of());
        when(medicineRepository.findByIdAndActiveTrue(1L)).thenReturn(Optional.of(medicine(1)));

        assertEquals(1, service.all().size());
        assertEquals(2, service.getAllIncludingInactive().size());
        assertTrue(service.availableForCustomers().isEmpty());
        assertEquals("Aspirin", service.get(1L).getName());
    }
}
