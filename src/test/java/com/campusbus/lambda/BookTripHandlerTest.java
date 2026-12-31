package com.campusbus.lambda;

import com.campusbus.entity.Booking;
import com.campusbus.entity.Student;
import com.campusbus.entity.Trip;
import com.campusbus.repository.BookingRepository;
import com.campusbus.repository.StudentRepository;
import com.campusbus.repository.TripRepository;
import com.campusbus.util.AuthTokenUtil;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@SuppressWarnings("unchecked")
class BookTripHandlerTest {

    private static final String STUDENT_ID = "S12345678";
    private static final String TRIP_ID = "T12AB34CD";

    private final BookTripHandler handler = new BookTripHandler();
    private StudentRepository students;
    private TripRepository trips;
    private BookingRepository bookings;
    private RedisTemplate<String, Object> redis;
    private ValueOperations<String, Object> redisValues;
    private Trip trip;

    @BeforeEach
    void setUp() {
        students = mock(StudentRepository.class);
        trips = mock(TripRepository.class);
        bookings = mock(BookingRepository.class);
        redis = mock(RedisTemplate.class);
        redisValues = mock(ValueOperations.class);

        // The handler keeps its Spring beans in static fields so warm Lambdas can reuse them.
        inject("context", mock(ConfigurableApplicationContext.class));
        inject("studentRepository", students);
        inject("tripRepository", trips);
        inject("bookingRepository", bookings);
        inject("redisTemplate", redis);

        trip = new Trip(TRIP_ID, "CAMPUS_TO_CITY", LocalDate.now().plusDays(1), LocalTime.of(8, 30));
        when(students.findById(STUDENT_ID)).thenReturn(Optional.of(student()));
        when(trips.findById(TRIP_ID)).thenReturn(Optional.of(trip));
        when(bookings.findByStudentIdAndTripId(STUDENT_ID, TRIP_ID)).thenReturn(Optional.empty());
        when(bookings.findActiveBookingByStudentIdAndRoute(STUDENT_ID, "CAMPUS_TO_CITY")).thenReturn(Optional.empty());
        when(redis.opsForValue()).thenReturn(redisValues);
        when(redisValues.setIfAbsent(anyString(), any(), any(java.time.Duration.class))).thenReturn(true);
    }

    @Test
    void rejectsRequestsWithAnInvalidToken() {
        Map<String, Object> event = Map.of("headers", Map.of("Authorization", "Bearer nope"));

        assertEquals(401, handler.handleRequest(event, null).get("statusCode"));
    }

    @Test
    void rejectsBlockedStudents() {
        Student blocked = student();
        blocked.setPenaltyCount(3);
        blocked.setBlockedUntil(LocalDateTime.now().plusDays(1));
        when(students.findById(STUDENT_ID)).thenReturn(Optional.of(blocked));

        assertResponse(403, "blocked due to penalties");
    }

    @Test
    void rejectsUnknownTrips() {
        when(trips.findById(TRIP_ID)).thenReturn(Optional.empty());

        assertResponse(404, "Trip not found");
    }

    @Test
    void rejectsDuplicateBookings() {
        when(bookings.findByStudentIdAndTripId(STUDENT_ID, TRIP_ID))
                .thenReturn(Optional.of(new Booking("B12345678", STUDENT_ID, TRIP_ID, "CONFIRMED")));

        assertResponse(400, "Already booked");
    }

    @Test
    void confirmsWhenSeatsAreAvailable() {
        when(bookings.countConfirmedAndScannedBookings(TRIP_ID)).thenReturn(0);

        assertResponse(201, "CONFIRMED");
        verify(bookings).save(any(Booking.class));
        verify(redis).delete("booking:" + TRIP_ID);
    }

    @Test
    void waitlistsWhenTheTripIsFull() {
        when(bookings.countConfirmedAndScannedBookings(TRIP_ID)).thenReturn(trip.getCapacity());
        when(bookings.getWaitlistCount(TRIP_ID)).thenReturn(3);

        assertResponse(201, "WAITLIST");
        verify(bookings).setWaitlistPosition(eq(TRIP_ID), anyString(), anyInt());
    }

    @Test
    void asksToRetryWhenAnotherBookingHoldsTheLock() {
        when(redisValues.setIfAbsent(anyString(), any(), any(java.time.Duration.class))).thenReturn(false);

        assertResponse(409, "Booking in progress");
        verify(bookings, never()).save(any(Booking.class));
    }

    private void assertResponse(int status, String bodyPart) {
        String token = AuthTokenUtil.generateAuthToken(STUDENT_ID, "test@lnmiit.ac.in");
        Map<String, Object> response = handler.handleRequest(Map.of(
                "headers", Map.of("Authorization", "Bearer " + token),
                "body", "{\"tripId\":\"" + TRIP_ID + "\"}"), null);

        String body = response.get("body").toString();
        assertEquals(status, response.get("statusCode"), body);
        assertTrue(body.contains(bodyPart), body);
    }

    private static Student student() {
        return new Student(STUDENT_ID, "test@lnmiit.ac.in", "Test Student", "A101", "9876543210");
    }

    private static void inject(String field, Object value) {
        ReflectionTestUtils.setField(BookTripHandler.class, field, value);
    }
}
