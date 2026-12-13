package com.mediqueue.ai.agent;

import com.mediqueue.Service.AdminService;
import com.mediqueue.dto.AverageWaitResponse;
import com.mediqueue.dto.NoShowRateResponse;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AdminAnalyticsToolsTest {

    @Mock AdminService adminService;
    @InjectMocks AdminAnalyticsTools tools;

    @Test
    void noShowRatesReturnsWhatTheServiceReturns() {
        List<NoShowRateResponse> data = List.of(new NoShowRateResponse("Cardiology", 15L, 42L));
        when(adminService.getNoShowRates(30)).thenReturn(data);

        assertEquals(data, tools.noShowRates(30));
        verify(adminService).getNoShowRates(30);
        verifyNoMoreInteractions(adminService);
    }

    @Test
    void averageWaitTimeReturnsWhatTheServiceReturns() {
        List<AverageWaitResponse> data = List.of(new AverageWaitResponse("Orthopedics", 5, 22.5));
        when(adminService.getAverageWait(7)).thenReturn(data);

        assertEquals(data, tools.averageWaitTime(7));
    }

    @Test
    void daysOutsideOneToNinetyAreRejectedBeforeAnyQuery() {
        assertThrows(IllegalArgumentException.class, () -> tools.peakBookingHours(0));
        assertThrows(IllegalArgumentException.class, () -> tools.noShowRates(91));
        assertThrows(IllegalArgumentException.class, () -> tools.averageWaitTime(-5));
        assertThrows(IllegalArgumentException.class, () -> tools.waitTimeEstimateAccuracy(365));
        verifyNoInteractions(adminService);   // nothing reached the database
    }

    @Test
    void boundaryValuesOneAndNinetyAreAllowed() {
        tools.peakBookingHours(1);
        tools.peakBookingHours(90);
        verify(adminService).getPeakHours(1);
        verify(adminService).getPeakHours(90);
    }

    // Read-only guarantee: the ONLY thing the tools can touch is AdminService,
    // which is @Transactional(readOnly = true). No repository, no writer.
    @Test
    void toolsDependOnlyOnTheReadOnlyAdminService() {
        List<Class<?>> fieldTypes = Arrays.stream(AdminAnalyticsTools.class.getDeclaredFields())
                .filter(f -> !java.lang.reflect.Modifier.isStatic(f.getModifiers()))
                .map(Field::getType)
                .toList();
        assertEquals(List.of(AdminService.class), fieldTypes);

        org.springframework.transaction.annotation.Transactional tx =
                AdminService.class.getAnnotation(org.springframework.transaction.annotation.Transactional.class);
        assertNotNull(tx);
        assertTrue(tx.readOnly(), "AdminService must stay readOnly = true");
    }
}