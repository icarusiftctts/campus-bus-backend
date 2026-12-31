package com.campusbus.lambda;

import com.campusbus.entity.Booking;
import com.campusbus.repository.BookingRepository;
import com.campusbus.util.QRCodeGenerator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Map;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@SuppressWarnings("unchecked")
class ValidateQRHandlerTest {

    private static final String BOOKING_ID = "B12345678";
    private static final String STUDENT_ID = "S12345678";
    private static final String TRIP_ID = "T12AB34CD";

    private final ValidateQRHandler handler = new ValidateQRHandler();
    private BookingRepository bookings;
    private RedisTemplate<String, String> redis;

    @BeforeEach
    void setUp() {
        bookings = mock(BookingRepository.class);
        redis = mock(RedisTemplate.class);
        ValueOperations<String, String> values = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(values);
        when(values.setIfAbsent(anyString(), anyString(), anyLong(), any(TimeUnit.class))).thenReturn(true);

        ReflectionTestUtils.setField(ValidateQRHandler.class, "context", mock(ConfigurableApplicationContext.class));
        ReflectionTestUtils.setField(ValidateQRHandler.class, "bookingRepository", bookings);
        ReflectionTestUtils.setField(ValidateQRHandler.class, "redisTemplate", redis);
    }

    @Test
    void marksAConfirmedBookingAsScanned() {
        bookingWithStatus("CONFIRMED");
        when(bookings.markBookingScanned(BOOKING_ID, TRIP_ID)).thenReturn(1);

        assertResponse(scan(validToken(), TRIP_ID), 200, "\"SCANNED\"");
        verify(redis).delete("scan:" + BOOKING_ID);
    }

    @Test
    void reportsASecondScanWithoutUpdatingTheBooking() {
        bookingWithStatus("SCANNED");

        assertResponse(scan(validToken(), TRIP_ID), 200, "ALREADY_SCANNED");
        verify(bookings, never()).markBookingScanned(anyString(), anyString());
    }

    @Test
    void rejectsForgedTokens() {
        assertResponse(scan("not-a-real-token", TRIP_ID), 400, "Invalid QR code");
    }

    @Test
    void rejectsTokensIssuedForAnotherTrip() {
        assertResponse(scan(validToken(), "T99999999"), 400, "not valid for this trip");
    }

    @Test
    void rejectsUnknownBookings() {
        assertResponse(scan(validToken(), TRIP_ID), 400, "Booking not found");
    }

    private void bookingWithStatus(String status) {
        when(bookings.findBookingForValidation(BOOKING_ID, TRIP_ID))
                .thenReturn(new Booking(BOOKING_ID, STUDENT_ID, TRIP_ID, status));
    }

    private static String validToken() {
        return QRCodeGenerator.generateQRToken(BOOKING_ID, TRIP_ID, STUDENT_ID);
    }

    private Map<String, Object> scan(String token, String tripId) {
        return handler.handleRequest(
                Map.of("body", "{\"qrToken\":\"" + token + "\",\"tripId\":\"" + tripId + "\"}"), null);
    }

    private static void assertResponse(Map<String, Object> response, int status, String bodyPart) {
        String body = response.get("body").toString();
        assertEquals(status, response.get("statusCode"), body);
        assertTrue(body.contains(bodyPart), body);
    }
}
