package vn.rikkei.cinemabox;

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.startsWith;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import vn.rikkei.cinemabox.booking.Booking;
import vn.rikkei.cinemabox.booking.BookingRepository;
import vn.rikkei.cinemabox.customer.Customer;
import vn.rikkei.cinemabox.customer.CustomerRepository;
import vn.rikkei.cinemabox.movie.MovieRepository;
import vn.rikkei.cinemabox.showtime.RoomRepository;
import vn.rikkei.cinemabox.showtime.Showtime;
import vn.rikkei.cinemabox.showtime.ShowtimeRepository;

@SpringBootTest
@AutoConfigureMockMvc
class BookingApiTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private BookingRepository bookingRepository;

    @Autowired
    private ShowtimeRepository showtimeRepository;

    @Autowired
    private CustomerRepository customerRepository;

    @Autowired
    private MovieRepository movieRepository;

    @Autowired
    private RoomRepository roomRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private final List<Long> createdBookingIds = new ArrayList<>();
    private final List<Long> createdShowtimeIds = new ArrayList<>();
    private final List<Long> createdCustomerIds = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        for (Long showtimeId : createdShowtimeIds) {
            jdbcTemplate.update("DELETE FROM bookings WHERE showtime_id = ?", showtimeId);
        }
        if (!createdBookingIds.isEmpty()) {
            for (Long id : createdBookingIds) {
                jdbcTemplate.update("DELETE FROM bookings WHERE id = ?", id);
            }
            createdBookingIds.clear();
        }
        for (Long showtimeId : createdShowtimeIds) {
            jdbcTemplate.update("DELETE FROM showtimes WHERE id = ?", showtimeId);
        }
        createdShowtimeIds.clear();
        for (Long customerId : createdCustomerIds) {
            jdbcTemplate.update("DELETE FROM customers WHERE id = ?", customerId);
        }
        createdCustomerIds.clear();
    }

    private Showtime newShowtime(long price, int availableSeats) {
        Showtime s = new Showtime();
        s.setMovie(movieRepository.findById(1L).orElseThrow());
        s.setRoom(roomRepository.findById(1L).orElseThrow());
        s.setStartTime(LocalDateTime.of(2026, 12, 20, 19, 30));
        s.setPrice(price);
        s.setAvailableSeats(availableSeats);
        Showtime saved = showtimeRepository.save(s);
        createdShowtimeIds.add(saved.getId());
        return saved;
    }

    private Customer newCustomer(String email, String memberLevel) {
        Customer c = new Customer();
        c.setFullName("Khách Test");
        c.setEmail(email);
        c.setPhone("0909999999");
        c.setMemberLevel(memberLevel);
        Customer saved = customerRepository.save(c);
        createdCustomerIds.add(saved.getId());
        return saved;
    }

    @Test
    void datVe_hopLe_giamGiaGoldVaDatHetGhe() throws Exception {
        Customer standard = newCustomer("std.booking@example.com", "STANDARD");
        Customer gold = newCustomer("gold.booking@example.com", "GOLD");
        Showtime showtime = newShowtime(101L, 5);

        mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "customerId": %d, "showtimeId": %d, "quantity": 2 }
                                """.formatted(standard.getId(), showtime.getId())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.customerId").value(standard.getId()))
                .andExpect(jsonPath("$.showtimeId").value(showtime.getId()))
                .andExpect(jsonPath("$.quantity").value(2))
                .andExpect(jsonPath("$.totalAmount").value(202))
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.paymentRef", startsWith("PAY-")))
                .andExpect(jsonPath("$.createdAt").isNotEmpty());

        mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "customerId": %d, "showtimeId": %d, "quantity": 3 }
                                """.formatted(gold.getId(), showtime.getId())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.totalAmount").value(242))
                .andExpect(jsonPath("$.status").value("CONFIRMED"));

        Showtime updated = showtimeRepository.findById(showtime.getId()).orElseThrow();
        assertEquals(0, updated.getAvailableSeats());

        mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "customerId": %d, "showtimeId": %d, "quantity": 1 }
                                """.formatted(standard.getId(), showtime.getId())))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.error").value("NOT_ENOUGH_SEATS"));
    }

    @Test
    void datVe_duLieuSaiVaKhongTonTai() throws Exception {
        Showtime showtime = newShowtime(100000L, 10);

        mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "customerId": null, "showtimeId": %d, "quantity": 7 }
                                """.formatted(showtime.getId())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.details[*].field", containsInAnyOrder("customerId", "quantity")));

        mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "customerId": 1, "showtimeId": %d, "quantity": 0 }
                                """.formatted(showtime.getId())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("VALIDATION_FAILED"));

        mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{broken"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("BAD_REQUEST"));

        mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "customerId": 99999, "showtimeId": %d, "quantity": 1 }
                                """.formatted(showtime.getId())))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("NOT_FOUND"));

        mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "customerId": 1, "showtimeId": 99999, "quantity": 1 }
                                """))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("NOT_FOUND"));
    }

    @Test
    void datVe_thanhToanBiTuChoi_hoanTacDuLieu() throws Exception {
        Customer standard = newCustomer("failpay@example.com", "STANDARD");
        Showtime showtime = newShowtime(300_000L, 10);

        mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "customerId": %d, "showtimeId": %d, "quantity": 4 }
                                """.formatted(standard.getId(), showtime.getId())))
                .andExpect(status().isPaymentRequired())
                .andExpect(jsonPath("$.status").value(402))
                .andExpect(jsonPath("$.error").value("PAYMENT_FAILED"));

        Showtime after = showtimeRepository.findById(showtime.getId()).orElseThrow();
        assertEquals(10, after.getAvailableSeats());
        Integer bookingCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM bookings WHERE showtime_id = ?",
                Integer.class,
                showtime.getId());
        assertEquals(0, bookingCount);
    }

    @Test
    void huyVe_hoanGheVaChanHuyLai() throws Exception {
        Customer standard = newCustomer("cancel@example.com", "STANDARD");
        Showtime showtime = newShowtime(100_000L, 10);

        MvcResult createResult = mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "customerId": %d, "showtimeId": %d, "quantity": 3 }
                                """.formatted(standard.getId(), showtime.getId())))
                .andExpect(status().isCreated())
                .andReturn();

        Long bookingId = jdbcTemplate.queryForObject(
                "SELECT id FROM bookings WHERE showtime_id = ?",
                Long.class,
                showtime.getId());
        assertNotNull(bookingId);
        assertEquals(7, showtimeRepository.findById(showtime.getId()).orElseThrow().getAvailableSeats());

        mvc.perform(post("/api/bookings/" + bookingId + "/cancel"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(bookingId))
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.quantity").value(3));

        assertEquals(10, showtimeRepository.findById(showtime.getId()).orElseThrow().getAvailableSeats());

        mvc.perform(post("/api/bookings/" + bookingId + "/cancel"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.error").value("INVALID_STATE"));

        assertEquals(10, showtimeRepository.findById(showtime.getId()).orElseThrow().getAvailableSeats());

        mvc.perform(post("/api/bookings/999999/cancel"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("NOT_FOUND"));
    }

    @Test
    void rangBuocCsdl_chanAvailableSeatsAm() {
        Showtime showtime = newShowtime(100_000L, 2);
        assertThrows(Exception.class, () -> jdbcTemplate.update(
                "UPDATE showtimes SET available_seats = -1 WHERE id = ?", showtime.getId()));
        assertEquals(2, showtimeRepository.findById(showtime.getId()).orElseThrow().getAvailableSeats());
    }

    @Test
    void datVeDongThoi_motSuat_khongVuotGheVaKhongTuChoiNham() throws Exception {
        Customer standard = newCustomer("conc1@example.com", "STANDARD");
        int initialSeats = 10;
        Showtime showtime = newShowtime(100_000L, initialSeats);

        int threadCount = 25;
        ExecutorService pool = Executors.newFixedThreadPool(threadCount);
        CountDownLatch ready = new CountDownLatch(threadCount);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Integer>> futures = new ArrayList<>();

        for (int i = 0; i < threadCount; i++) {
            Callable<Integer> task = () -> {
                ready.countDown();
                start.await();
                MvcResult res = mvc.perform(post("/api/bookings")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("""
                                        { "customerId": %d, "showtimeId": %d, "quantity": 1 }
                                        """.formatted(standard.getId(), showtime.getId())))
                        .andReturn();
                return res.getResponse().getStatus();
            };
            futures.add(pool.submit(task));
        }

        ready.await();
        start.countDown();

        int ok201 = 0;
        int conflict409 = 0;
        for (Future<Integer> f : futures) {
            int code = f.get();
            if (code == 201) {
                ok201++;
            } else if (code == 409) {
                conflict409++;
            } else {
                fail("Mã trạng thái không mong muốn: " + code);
            }
        }
        pool.shutdown();

        assertEquals(initialSeats, ok201);
        assertEquals(threadCount - initialSeats, conflict409);

        Showtime after = showtimeRepository.findById(showtime.getId()).orElseThrow();
        assertEquals(0, after.getAvailableSeats());

        List<Booking> bookings = bookingRepository.findAll().stream()
                .filter(b -> b.getShowtime().getId().equals(showtime.getId()))
                .toList();
        assertEquals(initialSeats, bookings.size());
        assertTrue(bookings.stream().allMatch(b -> "CONFIRMED".equals(b.getStatus()) && b.getPaymentRef() != null));
    }

    @Test
    void datVeDongThoi_haiSuatLanThanhToanLoi_duLieuVaMaTraVeDung() throws Exception {
        Customer standard = newCustomer("conc2@example.com", "STANDARD");
        Showtime showtimeA = newShowtime(100_000L, 5);
        Showtime showtimeB = newShowtime(300_000L, 4);

        int totalThreads = 16;
        ExecutorService pool = Executors.newFixedThreadPool(totalThreads);
        CountDownLatch ready = new CountDownLatch(totalThreads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Integer>> futuresA = new ArrayList<>();
        List<Future<Integer>> futuresBValid = new ArrayList<>();
        List<Future<Integer>> futuresBOverLimit = new ArrayList<>();

        for (int i = 0; i < 8; i++) {
            futuresA.add(pool.submit(() -> {
                ready.countDown();
                start.await();
                return mvc.perform(post("/api/bookings")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("""
                                        { "customerId": %d, "showtimeId": %d, "quantity": 1 }
                                        """.formatted(standard.getId(), showtimeA.getId())))
                        .andReturn().getResponse().getStatus();
            }));
        }
        for (int i = 0; i < 4; i++) {
            futuresBValid.add(pool.submit(() -> {
                ready.countDown();
                start.await();
                return mvc.perform(post("/api/bookings")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("""
                                        { "customerId": %d, "showtimeId": %d, "quantity": 1 }
                                        """.formatted(standard.getId(), showtimeB.getId())))
                        .andReturn().getResponse().getStatus();
            }));
        }
        for (int i = 0; i < 4; i++) {
            futuresBOverLimit.add(pool.submit(() -> {
                ready.countDown();
                start.await();
                return mvc.perform(post("/api/bookings")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("""
                                        { "customerId": %d, "showtimeId": %d, "quantity": 4 }
                                        """.formatted(standard.getId(), showtimeB.getId())))
                        .andReturn().getResponse().getStatus();
            }));
        }

        ready.await();
        start.countDown();

        int a201 = 0, a409 = 0;
        for (Future<Integer> f : futuresA) {
            int code = f.get();
            if (code == 201) a201++;
            else if (code == 409) a409++;
            else fail("Suất A trả về mã lạ: " + code);
        }
        assertEquals(5, a201);
        assertEquals(3, a409);

        for (Future<Integer> f : futuresBValid) {
            assertEquals(201, f.get());
        }
        for (Future<Integer> f : futuresBOverLimit) {
            int code = f.get();
            assertTrue(code == 402 || code == 409, "Kỳ vọng 402 hoặc 409 nhưng nhận " + code);
        }
        pool.shutdown();

        Showtime afterA = showtimeRepository.findById(showtimeA.getId()).orElseThrow();
        Showtime afterB = showtimeRepository.findById(showtimeB.getId()).orElseThrow();
        assertEquals(0, afterA.getAvailableSeats());
        assertEquals(0, afterB.getAvailableSeats());

        Integer soldA = jdbcTemplate.queryForObject(
                "SELECT COALESCE(SUM(quantity), 0) FROM bookings WHERE showtime_id = ? AND status = 'CONFIRMED'",
                Integer.class, showtimeA.getId());
        Integer soldB = jdbcTemplate.queryForObject(
                "SELECT COALESCE(SUM(quantity), 0) FROM bookings WHERE showtime_id = ? AND status = 'CONFIRMED'",
                Integer.class, showtimeB.getId());
        assertEquals(5, soldA);
        assertEquals(4, soldB);
    }
}
