package vn.rikkei.cinemabox;

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import vn.rikkei.cinemabox.showtime.Room;
import vn.rikkei.cinemabox.showtime.RoomRepository;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class RoomAndCustomerApiTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private RoomRepository roomRepository;

    @Test
    void getRoom_thanhCongVaKhongTonTai() throws Exception {
        mvc.perform(get("/api/rooms/4"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(4))
                .andExpect(jsonPath("$.name").value("Phòng IMAX"))
                .andExpect(jsonPath("$.totalSeats").value(150))
                .andExpect(jsonPath("$.showtimeCount").value(4));

        Room emptyRoom = new Room();
        emptyRoom.setName("Phòng Mới");
        emptyRoom.setTotalSeats(50);
        emptyRoom = roomRepository.save(emptyRoom);

        mvc.perform(get("/api/rooms/" + emptyRoom.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.showtimeCount").value(0));

        mvc.perform(get("/api/rooms/9999"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.error").value("NOT_FOUND"))
                .andExpect(jsonPath("$.path").value("/api/rooms/9999"));

        mvc.perform(get("/api/rooms/abc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("BAD_REQUEST"));
    }

    @Test
    void taoKhachHang_hopLeVaMacDinhStandard() throws Exception {
        String body = """
                {
                  "fullName": "  Trần Thị Thu  ",
                  "email": "thu.tran@example.com",
                  "phone": "0912345678"
                }
                """;

        mvc.perform(post("/api/customers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.fullName").value("Trần Thị Thu"))
                .andExpect(jsonPath("$.email").value("thu.tran@example.com"))
                .andExpect(jsonPath("$.phone").value("0912345678"))
                .andExpect(jsonPath("$.memberLevel").value("STANDARD"))
                .andExpect(jsonPath("$.createdAt").isNotEmpty());
    }

    @Test
    void taoKhachHang_saiDuLieuTra400ValidationFailed() throws Exception {
        String body = """
                {
                  "fullName": "  A  ",
                  "email": "not-an-email",
                  "phone": "12345",
                  "memberLevel": "VIP"
                }
                """;

        mvc.perform(post("/api/customers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.details[*].field",
                        containsInAnyOrder("fullName", "email", "phone", "memberLevel")));

        String maxTrimmedNameBody = """
                {
                  "fullName": "  %s  ",
                  "email": "max80@example.com",
                  "memberLevel": "GOLD"
                }
                """.formatted("a".repeat(80));
        mvc.perform(post("/api/customers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(maxTrimmedNameBody))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.fullName").value("a".repeat(80)))
                .andExpect(jsonPath("$.memberLevel").value("GOLD"));
    }

    @Test
    void taoKhachHang_emailTrungTra409Conflict() throws Exception {
        String body = """
                {
                  "fullName": "Người Dùng Mới",
                  "email": "an.nguyen@example.com"
                }
                """;

        mvc.perform(post("/api/customers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.error").value("CONFLICT"));
    }

    @Test
    void taoKhachHang_jsonHongTra400KhongTra500() throws Exception {
        mvc.perform(post("/api/customers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{invalid json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("BAD_REQUEST"));
    }

    @Test
    void xemChiTietVaPhanTrangKhachHang() throws Exception {
        mvc.perform(get("/api/customers/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.email").value("an.nguyen@example.com"));

        mvc.perform(get("/api/customers/9999"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.error").value("NOT_FOUND"));

        mvc.perform(get("/api/customers"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(8))
                .andExpect(jsonPath("$.totalElements").value(8))
                .andExpect(jsonPath("$.totalPages").value(1))
                .andExpect(jsonPath("$.content[0].email").value("an.nguyen@example.com"))
                .andExpect(jsonPath("$.content[7].email").value("lan.bui@example.com"));

        mvc.perform(get("/api/customers?page=5&size=8"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(0)))
                .andExpect(jsonPath("$.totalElements").value(8));

        mvc.perform(get("/api/customers?page=-1&size=8"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("BAD_REQUEST"));

        mvc.perform(get("/api/customers?page=0&size=31"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("BAD_REQUEST"));

        mvc.perform(get("/api/customers?page=0&size=0"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("BAD_REQUEST"));

        mvc.perform(get("/api/customers?page=abc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("BAD_REQUEST"));
    }
}
