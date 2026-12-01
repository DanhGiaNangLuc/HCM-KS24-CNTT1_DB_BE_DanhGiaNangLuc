package vn.rikkei.cinemabox;

import static org.junit.jupiter.api.Assertions.*;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Date;
import java.sql.Timestamp;
import java.util.List;
import java.util.Map;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.FileSystemResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;

class SqlPhase1Test {

    private DataSource dataSource;
    private JdbcTemplate jdbc;

    @BeforeEach
    void setUp() {
        dataSource = new DriverManagerDataSource(
                "jdbc:h2:mem:sql_phase1_verify;MODE=MySQL;DB_CLOSE_DELAY=-1", "sa", "");
        ResourceDatabasePopulator populator = new ResourceDatabasePopulator();
        populator.setSqlScriptEncoding("UTF-8");
        populator.addScript(new FileSystemResource("src/main/resources/schema.sql"));
        populator.addScript(new FileSystemResource("src/main/resources/data.sql"));
        populator.execute(dataSource);
        jdbc = new JdbcTemplate(dataSource);
    }

    @AfterEach
    void tearDown() {
        jdbc.execute("DROP ALL OBJECTS");
    }

    private String readSql(String relativePath) throws Exception {
        String content = Files.readString(Path.of(relativePath), StandardCharsets.UTF_8);
        return content.trim();
    }

    private List<String> columnNames(List<Map<String, Object>> rows) {
        return rows.get(0).keySet().stream().map(String::toLowerCase).toList();
    }

    @Test
    void i1_phimKhoiChieuThang11() throws Exception {
        String sql = readSql("sql/intern/i1_phim_thang_11.sql");
        List<Map<String, Object>> rows = jdbc.queryForList(sql);

        // data.sql có 3 phim tháng 11/2026: Chú Mèo Phi Hành Gia (07), Biệt Đội Sấm Sét (14), Ngôi Nhà Trong Sương (28)
        assertEquals(3, rows.size());
        assertEquals(List.of("title", "genre", "release_date"), columnNames(rows));
        assertEquals("Chú Mèo Phi Hành Gia", rows.get(0).get("title"));
        assertEquals("Biệt Đội Sấm Sét", rows.get(1).get("title"));
        assertEquals("Ngôi Nhà Trong Sương", rows.get(2).get("title"));
        assertEquals(Date.valueOf("2026-11-07"), rows.get(0).get("release_date"));
    }

    @Test
    void i2_suatChieuBuoiToiConGhe() throws Exception {
        // Thêm suất chiếu cùng giờ khác phòng để kiểm tra sắp xếp room_name và biên 18:00:00, 23:59:59
        jdbc.update("INSERT INTO showtimes (movie_id, room_id, start_time, price, available_seats) VALUES "
                + "(1, 2, '2026-12-04 18:00:00', 100000, 1), "
                + "(1, 1, '2026-12-04 18:00:00', 100000, 1), "
                + "(1, 3, '2026-12-04 23:59:59', 100000, 1), "
                + "(1, 3, '2026-12-04 17:59:59', 100000, 10), "
                + "(1, 3, '2026-12-04 21:00:00', 100000, 0)");

        String sql = readSql("sql/intern/i2_suat_buoi_toi.sql");
        List<Map<String, Object>> rows = jdbc.queryForList(sql);

        // data.sql có 6 suất từ 18:00-23:59:59 còn ghế + 3 suất vừa thêm = 9
        assertEquals(9, rows.size());
        assertEquals(List.of("title", "room_name", "start_time", "available_seats"), columnNames(rows));
        // Cùng start_time 18:00:00: Phòng 1 trước Phòng 2
        assertEquals("Phòng 1", rows.get(0).get("room_name"));
        assertEquals("Phòng 2", rows.get(1).get("room_name"));
        assertEquals(Timestamp.valueOf("2026-12-04 18:00:00"), rows.get(0).get("start_time"));
        assertEquals("Phòng 3", rows.get(4).get("room_name"));
        assertEquals(Timestamp.valueOf("2026-12-04 23:59:59"), rows.get(4).get("start_time"));
    }

    @Test
    void i3_veDaXacNhanCuaKhachGold() throws Exception {
        String sql = readSql("sql/intern/i3_ve_khach_gold.sql");
        List<Map<String, Object>> rows = jdbc.queryForList(sql);

        // data.sql: khách GOLD (id 1, 3, 6) có 6 vé CONFIRMED (id 1, 2, 6, 7, 11, 13); vé id 3 là CANCELLED
        assertEquals(6, rows.size());
        assertEquals(List.of("booking_id", "full_name", "title", "total_amount"), columnNames(rows));
        assertEquals(11L, ((Number) rows.get(0).get("booking_id")).longValue());
        assertEquals(540000L, ((Number) rows.get(0).get("total_amount")).longValue());
        assertEquals(13L, ((Number) rows.get(5).get("booking_id")).longValue());
    }

    @Test
    void f1_bangEmployeesVaRangBuoc() throws Exception {
        ResourceDatabasePopulator f1 = new ResourceDatabasePopulator();
        f1.setSqlScriptEncoding("UTF-8");
        f1.addScript(new FileSystemResource("sql/fresher/f1_employees.sql"));
        f1.execute(dataSource);

        // Chèn hợp lệ không truyền hired_at và room_id = NULL
        jdbc.update("INSERT INTO employees (full_name, email, role, room_id, salary) VALUES "
                + "('Nguyễn Văn A', 'nva@cinemabox.vn', 'CASHIER', NULL, 4000000)");
        // Chèn hợp lệ có room_id tồn tại
        jdbc.update("INSERT INTO employees (full_name, email, role, room_id, salary) VALUES "
                + "('Trần Thị B', 'ttb@cinemabox.vn', 'MANAGER', 1, 12000000)");

        Map<String, Object> emp1 = jdbc.queryForMap("SELECT * FROM employees WHERE email = 'nva@cinemabox.vn'");
        assertNotNull(emp1.get("id"));
        assertNotNull(emp1.get("hired_at"));
        assertNull(emp1.get("room_id"));

        // Trùng email -> lỗi
        assertThrows(Exception.class, () -> jdbc.update(
                "INSERT INTO employees (full_name, email, role, room_id, salary) VALUES "
                        + "('Khác', 'nva@cinemabox.vn', 'TECHNICIAN', NULL, 5000000)"));

        // Role sai -> lỗi
        assertThrows(Exception.class, () -> jdbc.update(
                "INSERT INTO employees (full_name, email, role, room_id, salary) VALUES "
                        + "('C', 'c@cinemabox.vn', 'ADMIN', NULL, 5000000)"));

        // Salary < 4000000 -> lỗi
        assertThrows(Exception.class, () -> jdbc.update(
                "INSERT INTO employees (full_name, email, role, room_id, salary) VALUES "
                        + "('D', 'd@cinemabox.vn', 'CASHIER', NULL, 3999999)"));

        // room_id không tồn tại -> lỗi
        assertThrows(Exception.class, () -> jdbc.update(
                "INSERT INTO employees (full_name, email, role, room_id, salary) VALUES "
                        + "('E', 'e@cinemabox.vn', 'TECHNICIAN', 999, 5000000)"));

        // Các cột bắt buộc NULL -> lỗi
        assertThrows(Exception.class, () -> jdbc.update(
                "INSERT INTO employees (full_name, email, role, room_id, salary) VALUES "
                        + "(NULL, 'f@cinemabox.vn', 'CASHIER', NULL, 5000000)"));
        assertThrows(Exception.class, () -> jdbc.update(
                "INSERT INTO employees (full_name, email, role, room_id, salary, hired_at) VALUES "
                        + "('G', 'g@cinemabox.vn', 'CASHIER', NULL, 5000000, NULL)"));
    }

    @Test
    void f2_soPhimVaSoVeTheoTheLoai() throws Exception {
        // Thêm thể loại SCI_FI chưa có vé nào
        jdbc.update("INSERT INTO movies (title, genre, duration_min, age_rating, release_date) VALUES "
                + "('Sao Băng', 'SCI_FI', 120, 'T13', '2026-12-20')");

        String sql = readSql("sql/fresher/f2_ve_theo_the_loai.sql");
        List<Map<String, Object>> rows = jdbc.queryForList(sql);

        assertEquals(6, rows.size());
        assertEquals(List.of("genre", "so_phim", "so_ve"), columnNames(rows));

        // ACTION: 4 phim, CONFIRMED: booking 1(2)+4(4)+6(3)+7(2)+9(5)+10(1)+11(6) = 23 vé
        assertEquals("ACTION", rows.get(0).get("genre"));
        assertEquals(4L, ((Number) rows.get(0).get("so_phim")).longValue());
        assertEquals(23L, ((Number) rows.get(0).get("so_ve")).longValue());

        // SCI_FI phải có so_phim = 1 và so_ve = 0 (không NULL)
        Map<String, Object> sciFi = rows.stream()
                .filter(r -> "SCI_FI".equals(r.get("genre")))
                .findFirst()
                .orElseThrow();
        assertEquals(1L, ((Number) sciFi.get("so_phim")).longValue());
        assertEquals(0L, ((Number) sciFi.get("so_ve")).longValue());
    }

    @Test
    void f3_khachMuaNhieuVe() throws Exception {
        String sql = readSql("sql/fresher/f3_khach_mua_nhieu.sql");
        List<Map<String, Object>> rows = jdbc.queryForList(sql);

        // data.sql:
        // id 2 (binh.tran): 4+2+2 = 8
        // id 5 (duc.hoang): 5+1 = 6
        // id 6 (ha.vu): 6
        // id 1 (an.nguyen): 2+1+1 = 4 (vé id 3 là CANCELLED không tính)
        // id 3 (cuong.le): 3+2 = 5
        assertEquals(3, rows.size());
        assertEquals(List.of("full_name", "email", "tong_ve"), columnNames(rows));
        assertEquals("binh.tran@example.com", rows.get(0).get("email"));
        assertEquals(8L, ((Number) rows.get(0).get("tong_ve")).longValue());
        // Bằng nhau (6 vé): duc.hoang trước ha.vu theo email tăng dần
        assertEquals("duc.hoang@example.com", rows.get(1).get("email"));
        assertEquals(6L, ((Number) rows.get(1).get("tong_ve")).longValue());
        assertEquals("ha.vu@example.com", rows.get(2).get("email"));
        assertEquals(6L, ((Number) rows.get(2).get("tong_ve")).longValue());
    }
}
