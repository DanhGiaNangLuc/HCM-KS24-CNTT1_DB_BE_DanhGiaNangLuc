# Bài làm CinemaBox – Database + Backend

Họ tên: Bùi Xuân Huy Đức
Mã sinh viên: 101102
Lớp: HCM-KS24-CNTT1

## Pha 1 (không dùng AI)

Tự đánh dấu phần đã xong trước mốc 1 (chỉ để GV tham khảo, không thay cho kết quả chấm):

- [x] I1  - [x] I2  - [x] I3  - [x] Endpoint GET /api/rooms/{id}
- [x] F1  - [x] F2  - [x] F3  - [x] API khách hàng (tạo, xem, danh sách, validate, lỗi)

Ghi chú (nếu có):

## Pha 2 (được dùng AI)

### Cách bạn chống bán vượt số ghế khi nhiều người đặt cùng lúc

- Sử dụng **khoá bi quan (Pessimistic Write Lock)** qua `@Lock(LockModeType.PESSIMISTIC_WRITE)` trên `ShowtimeRepository.findByIdForUpdate` (`SELECT ... FOR UPDATE`) bên trong `@Transactional` của `BookingService.create`.
- Khi nhiều request cùng đặt vào một suất chiếu, CSDL tuần tự hoá trên từng dòng `showtimes` tương ứng (các suất chiếu khác nhau vẫn chạy song song), tránh đọc/trừ ghế đè nhau và tránh từ chối nhầm (`409 NOT_ENOUGH_SEATS`) trong lúc một giao dịch khác đang gọi `PaymentGateway` và có thể bị lỗi thanh toán.
- Kết hợp tầng CSDL bằng ràng buộc `CONSTRAINT ck_showtimes_available_seats CHECK (available_seats >= 0)` trong `schema.sql` để bảo vệ ở mức bảng.
- Đã kiểm chứng bằng các test đa luồng (`BookingApiTest.datVeDongThoi_motSuat_khongVuotGheVaKhongTuChoiNham` với 25 luồng và `datVeDongThoi_haiSuatLanThanhToanLoi_duLieuVaMaTraVeDung` với 16 luồng trên 2 suất chiếu).

### Cách bạn hoàn tác khi thanh toán lỗi

- Phương thức `BookingService.create` chạy trong `@Transactional`. Sau khi trừ `availableSeats` trên entity `Showtime` đã được khoá, hàm gọi `paymentGateway.charge(customerId, totalAmount)`.
- Nếu cổng thanh toán từ chối và ném `PaymentFailedException` (một `RuntimeException`), Spring tự động **rollback toàn bộ transaction**, hoàn tác thay đổi `available_seats`, giải phóng khoá dòng trên `showtimes` và không lưu bản ghi `Booking` nào.
- `GlobalExceptionHandler` bắt `PaymentFailedException` và trả về HTTP `402 PAYMENT_FAILED` theo đúng cấu trúc `ApiError`.

### Test bạn đã viết (tên lớp, tên test, mỗi test kiểm tra điều gì)

- **`SqlPhase1Test`** (`src/test/java/vn/rikkei/cinemabox/SqlPhase1Test.java`):
  - `i1_phimKhoiChieuThang11`, `i2_suatChieuBuoiToiConGhe`, `i3_veDaXacNhanCuaKhachGold`: kiểm tra 3 câu truy vấn SQL tầng Intern (tên cột, lọc biên, sắp xếp).
  - `f1_bangEmployeesVaRangBuoc`: kiểm tra `CREATE TABLE employees` (tự tăng, mặc định `hired_at`, `room_id` NULL, chặn trùng email, sai role, salary < 4.000.000, `room_id` không tồn tại, cột bắt buộc NULL).
  - `f2_soPhimVaSoVeTheoTheLoai`, `f3_khachMuaNhieuVe`: kiểm tra đếm phim không trùng, thể loại chưa có vé trả `0`, lọc `HAVING >= 6`.
- **`RoomAndCustomerApiTest`** (`src/test/java/vn/rikkei/cinemabox/RoomAndCustomerApiTest.java`):
  - `getRoom_thanhCongVaKhongTonTai`: kiểm tra `GET /api/rooms/{id}` (có suất chiếu, chưa có suất chiếu = 0, `404 NOT_FOUND`, `400 BAD_REQUEST`).
  - `taoKhachHang_hopLeVaMacDinhStandard`, `taoKhachHang_saiDuLieuTra400ValidationFailed`, `taoKhachHang_emailTrungTra409Conflict`, `taoKhachHang_jsonHongTra400KhongTra500`, `xemChiTietVaPhanTrangKhachHang`: kiểm tra đầy đủ 3 endpoint khách hàng, validation trim `fullName`, phân trang và xử lý lỗi.
- **`BookingApiTest`** (`src/test/java/vn/rikkei/cinemabox/BookingApiTest.java`):
  - `datVe_hopLe_giamGiaGoldVaDatHetGhe`: kiểm tra đặt vé `201`, giảm giá 20% làm tròn xuống cho khách `GOLD`, đặt đúng số ghế còn lại và trả `409 NOT_ENOUGH_SEATS` khi hết ghế.
  - `datVe_duLieuSaiVaKhongTonTai`: kiểm tra `quantity` ngoài 1..6 (`400 VALIDATION_FAILED`), JSON hỏng (`400 BAD_REQUEST`), khách hoặc suất chiếu không tồn tại (`404 NOT_FOUND`).
  - `datVe_thanhToanBiTuChoi_hoanTacDuLieu`: kiểm tra khi `totalAmount > 1.000.000` trả `402 PAYMENT_FAILED`, `available_seats` giữ nguyên và không có vé `CONFIRMED` được lưu.
  - `huyVe_hoanGheVaChanHuyLai`: kiểm tra `POST /api/bookings/{id}/cancel` (`200 CANCELLED` + hoàn ghế, huỷ lại trả `409 INVALID_STATE`, không tồn tại trả `404 NOT_FOUND`).
  - `rangBuocCsdl_chanAvailableSeatsAm`: kiểm tra CSDL tự chặn `available_seats < 0`.
  - `datVeDongThoi_motSuat_khongVuotGheVaKhongTuChoiNham`: 25 luồng đặt cùng 1 suất 10 ghế -> đúng 10 thành công (`201`), 15 `409`, `available_seats = 0`, đủ `payment_ref`.
  - `datVeDongThoi_haiSuatLanThanhToanLoi_duLieuVaMaTraVeDung`: 16 luồng đặt đồng thời vào 2 suất chiếu, lẫn các request bị từ chối thanh toán (`402`) -> kiểm tra mã trả về và tổng số ghế còn lại + số vé `CONFIRMED` khớp hoàn toàn.

### Nhật ký dùng AI

| # | Bạn hỏi AI điều gì | AI gợi ý gì | Bạn giữ / sửa / bỏ, vì sao |
|---|---|---|---|
| 1 | Cách chống oversell khi nhiều request đặt vé đồng thời và vẫn có giao dịch thanh toán lỗi (80ms) | So sánh Optimistic Lock (`@Version`), cập nhật nguyên tử có điều kiện và Pessimistic Lock (`SELECT ... FOR UPDATE`) | Giữ Pessimistic Lock (`findByIdForUpdate`) kết hợp `CHECK (available_seats >= 0)`. Bỏ Optimistic Lock vì khi nhiều luồng tranh chấp, luồng thua sẽ ném `OptimisticLockException` và có nguy cơ từ chối nhầm khi còn ghế. Đã kiểm chứng bằng test 25 luồng trong `BookingApiTest`. |
| 2 | Cách hoàn tác dữ liệu khi `PaymentGateway.charge` ném `PaymentFailedException` và thiết kế API huỷ vé `POST /api/bookings/{id}/cancel` | Đặt `@Transactional` trên `BookingService.create` để tự rollback khi có `RuntimeException`, dùng `findByIdForUpdate` cho cả `Booking` và `Showtime` khi huỷ vé | Giữ toàn bộ cơ chế rollback mặc định của `@Transactional`, đồng thời bổ sung `BookingRepository.findByIdForUpdate` khi huỷ để tránh 2 request huỷ đồng thời cộng ghế 2 lần. |
| 3 | Sinh bộ JUnit 5 test kiểm tra các tình huống khó (thanh toán lỗi, ràng buộc CSDL, đồng thời đa luồng) | Dùng `ExecutorService` + `CountDownLatch` gọi `MockMvc` đồng thời trên các suất chiếu tách biệt và dọn dữ liệu ở `@AfterEach` | Giữ cấu trúc test đa luồng, sửa để dùng `Showtime` và `Customer` tạo mới riêng cho từng test và xoá sạch ở `@AfterEach` nhằm không làm sai lệch dữ liệu mẫu của `TuKiemTraTest` và `RoomAndCustomerApiTest`. |
