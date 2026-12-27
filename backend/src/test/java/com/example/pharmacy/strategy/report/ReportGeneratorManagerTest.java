package com.example.pharmacy.strategy.report;

import com.example.pharmacy.entity.Report;
import com.example.pharmacy.entity.ReportType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ReportGeneratorManagerTest {

    private ReportGenerator sales, lowStock, lowStockBackup;

    private static void resetSingleton() {
        org.springframework.test.util.ReflectionTestUtils.setField(ReportGeneratorManager.class, "instance", null);
    }

    private static ReportGeneratorManager create(List<ReportGenerator> generators) throws Exception {
        Constructor<ReportGeneratorManager> c = ReportGeneratorManager.class.getDeclaredConstructor(List.class);
        c.setAccessible(true);
        try {
            return c.newInstance(generators);
        } catch (InvocationTargetException e) {
            throw (Exception) e.getCause();
        }
    }

    private static ReportGenerator generator(ReportType type, String name, int priority) {
        ReportGenerator g = mock(ReportGenerator.class);
        lenient().when(g.getReportType()).thenReturn(type);
        lenient().when(g.getGeneratorName()).thenReturn(name);
        lenient().when(g.getPriority()).thenReturn(priority);
        lenient().when(g.getDescription()).thenReturn(name + " description");
        lenient().when(g.getRequiredParameters()).thenReturn(new String[]{});
        lenient().when(g.getOptionalParameters()).thenReturn(new String[]{"p"});
        return g;
    }

    @BeforeEach
    void setUp() {
        resetSingleton();
        sales = generator(ReportType.SALES_SUMMARY, "SALES", 100);
        lowStock = generator(ReportType.LOW_STOCK, "LOW", 80);
        lowStockBackup = generator(ReportType.LOW_STOCK, "LOW_BACKUP", 10);
    }

    @AfterEach
    void tearDown() {
        resetSingleton();
    }

    @Test
    void delegatesGenerationToTheGeneratorOfThatType() throws Exception {
        ReportGeneratorManager m = create(List.of(sales, lowStock));
        Report report = new Report();
        when(sales.generateReport(Map.of())).thenReturn(report);

        assertSame(report, m.generateReport(ReportType.SALES_SUMMARY, Map.of()));
        verify(lowStock, never()).generateReport(any());
    }

    @Test
    void highestPriorityWinsWhenTwoGeneratorsHandleTheSameType() throws Exception {
        ReportGeneratorManager m = create(List.of(lowStockBackup, lowStock));
        assertSame(lowStock, m.getGenerator(ReportType.LOW_STOCK));
        assertEquals(2, m.getAllGenerators().size());
        assertEquals(1, m.getAvailableReportTypes().size());
    }

    @Test
    void missingTypeIsRejected() throws Exception {
        ReportGeneratorManager m = create(List.of(sales));
        assertFalse(m.hasGenerator(ReportType.INVENTORY_REPORT));
        assertThrows(IllegalArgumentException.class, () -> m.generateReport(ReportType.INVENTORY_REPORT, Map.of()));
        assertThrows(IllegalArgumentException.class, () -> m.getGeneratorInfo(ReportType.INVENTORY_REPORT));
    }

    @Test
    void generatorExceptionsArePropagated() throws Exception {
        ReportGeneratorManager m = create(List.of(sales));
        when(sales.generateReport(any())).thenThrow(new IllegalStateException("boom"));
        assertThrows(IllegalStateException.class, () -> m.generateReport(ReportType.SALES_SUMMARY, null));
    }

    @Test
    void infoAndStatisticsDescribeTheGenerators() throws Exception {
        ReportGeneratorManager m = create(List.of(lowStock, sales));

        assertEquals("SALES", m.getGeneratorInfo(ReportType.SALES_SUMMARY).get("generatorName"));
        assertEquals("SALES", m.getAllGeneratorsInfo().get(0).get("generatorName")); // by priority
        assertEquals(List.of(sales, lowStock), m.getGeneratorsByPriority());
        assertEquals(2, m.getSystemStatistics().get("totalGenerators"));
        assertArrayEquals(new String[]{"p"}, m.getOptionalParameters(ReportType.LOW_STOCK));
        assertEquals(0, m.getRequiredParameters(ReportType.LOW_STOCK).length);
    }

    @Test
    void validationIsDelegated() throws Exception {
        ReportGeneratorManager m = create(List.of(lowStock));
        when(lowStock.validateParameters(Map.of("threshold", 1))).thenReturn(true);
        assertTrue(m.validateParameters(ReportType.LOW_STOCK, Map.of("threshold", 1)));
    }

    @Test
    void singletonCannotBeCreatedTwiceAndIsReachableStatically() throws Exception {
        assertFalse(ReportGeneratorManager.isInitialized());
        assertThrows(IllegalStateException.class, ReportGeneratorManager::getInstance);

        ReportGeneratorManager m = create(List.of(sales));

        assertTrue(ReportGeneratorManager.isInitialized());
        assertSame(m, ReportGeneratorManager.getInstance());
        assertEquals(true, m.getSingletonInfo().get("isSameInstance"));
        assertThrows(IllegalStateException.class, () -> create(List.of(sales)));
    }

    @Test
    void cloningIsForbidden() throws Exception {
        ReportGeneratorManager m = create(List.of(sales));
        var clone = ReportGeneratorManager.class.getDeclaredMethod("clone");
        clone.setAccessible(true);
        InvocationTargetException e = assertThrows(InvocationTargetException.class, () -> clone.invoke(m));
        assertInstanceOf(CloneNotSupportedException.class, e.getCause());
    }
}
