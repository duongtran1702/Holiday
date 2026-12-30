# Spec Nghiệp Vụ Chức Năng Khuyến Mãi (Bản Hướng Đi & Hiện Trạng)

> Tài liệu này chỉ mô tả **ý tưởng, các hướng nghiệp vụ và trạng thái hoàn thiện thực tế**, không đi vào chi tiết mã nguồn, để bạn đối chiếu xem chức năng có đang đi đúng định hướng ban đầu hay chưa.

---

## 1. Giải đáp nhanh: "Hồi đầu có 3 loại promotion?"

Qua đối chiếu từ bản khởi tạo đầu tiên đến tài liệu yêu cầu chuẩn hóa của dự án:

- **Về hình thức giảm giá của Voucher:** Từ đầu đến nay chỉ có **2 loại**:
  1. **Giảm theo phần trăm (%)** giá trị đơn hàng *(bản chuẩn hóa sau này bổ sung thêm mức trần giảm tối đa)*.
  2. **Giảm một số tiền cố định (VNĐ)** trực tiếp vào đơn hàng.
  *(Chưa từng có loại thứ 3 như Miễn phí vận chuyển / Mua X tặng Y trong hệ thống).*

- **Chỗ có "3 loại" mà bạn có thể đang nhớ tới:**
  - **3 nhóm đối tượng phát voucher (sau khi bỏ kênh Đại lý B2B):**
    1. **Tất cả người dùng** trên hệ thống.
    2. **Chỉ Khách hàng mua lẻ.**
    3. **Danh sách tài khoản cụ thể** (nhập email từng người để tặng riêng).
    *(Ở bản đầu tiên trước khi bỏ B2B thì có thêm nhóm **Đại lý B2B**; nếu không tính "Tất cả" thì đúng 3 nhóm đối tượng cụ thể: Khách lẻ, Đại lý B2B, Email riêng).*
  - Hoặc **3 cơ chế ưu đãi của toàn sàn** (tính rộng ra ngoài voucher):
    1. Voucher giảm theo % đơn hàng.
    2. Voucher giảm tiền cố định đơn hàng.
    3. Chính sách giá theo đối tượng / sản phẩm *(trước là Chiết khấu bậc thang cho Đại lý B2B, nay thay bằng Giá Sale trực tiếp trên từng sản phẩm)*.

- **Cơ chế giới hạn hiệu lực (đây chính là 3 kiểu giới hạn + không giới hạn bạn nhớ):**
  Khi tạo voucher, Admin có 2 ô tick độc lập là **Giới hạn thời gian** và **Giới hạn số lượng**, tạo thành:
  1. **Chỉ theo thời gian:** Có ngày giờ hết hạn, không giới hạn số lượt dùng.
  2. **Chỉ theo số lượt:** Có tổng số lượt tối đa, không giới hạn thời gian.
  3. **Cả thời gian lẫn số lượt:** Bật cả hai — hết hạn hoặc hết lượt (điều kiện nào tới trước) thì mã tự ngưng.
  4. **Không giới hạn:** Bỏ tick cả hai — dùng vô thời hạn đến khi Admin tự tạm dừng.

> **Câu hỏi cần bạn chốt:** Bạn muốn giữ nguyên **2 loại giảm giá** (% và số tiền cố định) + **cơ chế giới hạn theo thời gian / theo lượt / cả hai / không giới hạn** như hiện tại, hay muốn mở rộng thêm hình thức giảm giá thứ 3 (ví dụ: Miễn phí vận chuyển / Giảm theo sản phẩm hoặc danh mục)?

---

## 2. Các hướng nghiệp vụ của chức năng Khuyến mãi

### Hướng 1 — Quản lý, Điều kiện giới hạn & Phát hành Voucher (Phía Admin)
- **Tạo & quản lý chương trình:** Admin tạo mã (không trùng lặp), chọn loại giảm (% hoặc tiền cố định), đặt giá trị đơn tối thiểu, bật/tắt **Giới hạn thời gian** và **Giới hạn số lượng** (theo thời gian, theo lượt, cả hai hoặc vô hạn), chọn đối tượng áp dụng và bật/tắt trạng thái Hoạt động / Tạm dừng hoặc xóa mã.
- **Tự động phát vào Ví Voucher của khách:** Ngay khi tạo mã mới, hệ thống tự tìm đúng nhóm người dùng mục tiêu để đưa voucher vào ví của họ và gửi thông báo chuông báo có ưu đãi mới.

**Hiện trạng thực tế:**
- **Cơ chế giới hạn theo thời gian / theo lượt / cả hai / không giới hạn ĐÃ CÓ ĐỦ** từ form tạo/sửa Admin, thẻ hiển thị (số lượt `đã dùng / tổng` và hạn dùng `ngày giờ` hoặc `Không giới hạn`) cho đến kiểm tra điều kiện khi khách áp mã.
- **Đang dở:** Màn hình tạo/sửa của Admin chưa cho nhập **Ngày bắt đầu** (mới có ngày kết thúc), **Mức giảm tối đa** (trần cho mã %) và **Giới hạn số lần dùng mỗi người** dù phía xử lý bên dưới đã hỗ trợ. Ngoài ra còn lỗi hiển thị sai giờ (lệch múi giờ) khi mở lại voucher để sửa.

---

### Hướng 2 — Ví Voucher & Trải nghiệm Khách hàng (Phía người mua)
- **Định hướng ban đầu:** Thiết kế theo mô hình **Ví Voucher** — khách không cần nhớ mã hay gõ tay dài dòng; cứ vào Ví Ưu Đãi hoặc bước Thanh toán là thấy danh sách voucher của mình, bấm chọn là áp dụng.
- **Khách đăng ký mới:** Phải thấy hoặc lưu được các voucher công khai đang chạy vào ví để dùng ngay đơn đầu tiên.

**Hiện trạng thực tế:**
- Khách đã mở được Ví Ưu Đãi để xem và xóa voucher cũ; màn hình Thanh toán đã có ô nhập mã kiểm tra hợp lệ.
- **Đang dở / lệch hướng:**
  1. **Tài khoản mới không có voucher:** Vì hệ thống chỉ phát vào ví 1 lần tại thời điểm Admin tạo mã, ai đăng ký sau đó ví sẽ trống trơn và không dùng được cả mã công khai (như mã chào bạn mới).
  2. **Chưa chọn voucher từ ví ngay lúc Thanh toán:** Khách vẫn phải nhớ và tự gõ tay mã vào ô thanh toán; nút *"Dùng ngay"* trong trang Ví Voucher chỉ đẩy về trang chủ mà không tự điền hay áp mã.
  3. **Thông tin trên Ví thiếu chi tiết:** Chưa hiện mức giảm tối đa, ngày bắt đầu hiệu lực, số lượt được dùng của mỗi người.

---

### Hướng 3 — Áp dụng Giảm giá, Đặt hàng & Bảo toàn Lượt dùng
- **Tính tiền minh bạch:** Khi kiểm tra mã ở bước Thanh toán, số tiền được giảm hiển thị cho khách phải khớp tuyệt đối với số tiền thực tế bị trừ khi tạo đơn (kể cả khi đặt PayOS QR).
- **An toàn khi nhiều người dùng cùng lúc:** Nếu mã chỉ còn 1 lượt mà nhiều khách đặt cùng thời điểm, chỉ 1 người đặt được thành công, không bị âm hoặc vượt quá giới hạn tổng và giới hạn từng người.
- **Hoàn lượt khi hủy đơn:** Khách tự hủy, Admin hủy hoặc đơn PayOS quá hạn thanh toán 15 phút thì voucher phải tự động mở lại trạng thái khả dụng trong ví và trả lại lượt dùng cho chương trình.
- **Liên kết Đổi trả / Hoàn tiền:** Khi khách trả hàng một phần hoặc toàn bộ đơn có dùng voucher, tiền hoàn được tính theo đúng số tiền thực trả sau giảm giá (phân bổ phần giảm giá theo tỷ lệ từng món).

**Hiện trạng thực tế:**
- **Phần xử lý đơn, chống tranh chấp đồng thời, hoàn lượt khi hủy/quá hạn 15 phút và tính hoàn tiền đổi trả đang chạy đúng hướng.**
- **Đang dở / lỗi nghiêm trọng ở giao diện:**
  1. **Sai tiền hiển thị với mã giảm %:** Tại bước Thanh toán, nếu áp mã giảm theo % (ví dụ giảm 10% hoặc 20%), màn hình đang hiện **`Giảm 0 đ`** và tổng thanh toán không trừ tiền, trong khi khi bấm Đặt hàng thì hệ thống lại trừ tiền thật → gây lệch số tiền hiển thị với khách.
  2. **Giỏ hàng vẫn còn mã giả:** Khung Giỏ hàng vẫn giữ một ô nhập mã giả cố định giảm 10% (chỉ mang tính minh họa cũ), không kết nối với hệ thống khuyến mãi thật.
  3. **Hỏng giới hạn dùng nhiều lần/người:** Nếu Admin đặt một mã được dùng 2–3 lần mỗi người, hệ thống hiện lại khóa ví của khách ngay sau lần dùng đầu tiên nên khách không dùng được lần thứ 2.
  4. **Một số lỗi ẩn:** Nếu Admin xóa một chương trình đã phát trước đó, khách nào từng nhận mã đó sẽ bị lỗi không mở được toàn bộ Ví Voucher; và phần kiểm tra danh tính người dùng ở API khách hàng vẫn còn khe hở tin vào header gửi kèm.

---

## 3. Tóm tắt đánh giá: Có đang đi đúng hướng không?

| Hạng mục | Đúng hướng? | Nhận xét ngắn |
| :--- | :---: | :--- |
| Kiến trúc Ví Voucher + Bỏ B2B + Chống tranh chấp lượt dùng | **Đúng hướng** | Nền tảng xử lý lõi, hoàn trả lượt khi hủy đơn và liên kết đổi trả đã bám sát mục tiêu. |
| Quy tắc mới (trần giảm tối đa, ngày bắt đầu, giới hạn/người) | **Đang làm dở** | Phần xử lý bên dưới đã làm, nhưng giao diện Admin và Khách hàng chưa đồng bộ lên. |
| Trải nghiệm khách chọn voucher & thanh toán | **Bị lệch / lỗi** | Checkout bị hiện `Giảm 0 đ` cho mã %, Giỏ hàng còn mã giả, tài khoản mới không có voucher, chưa chọn nhanh từ ví. |

> **Hướng tiếp theo:** Nếu bạn đồng ý giữ **2 loại giảm giá (% và tiền cố định)** + **3 nhóm đối tượng (Tất cả / Khách hàng / Email cụ thể)** và bổ sung cơ chế cho **tài khoản mới nhận/áp được mã công khai**, thì toàn bộ phần còn lại chỉ cần hoàn thiện ghép nối theo [bản kế hoạch triển khai](file:///d:/Holiday/docs/superpowers/plans/2026-12-16-promotions.md) mà không phải đập đi làm lại. Nếu bạn muốn thêm loại giảm giá thứ 3 (như Freeship hoặc giảm theo danh mục/sản phẩm), mình sẽ cập nhật bổ sung vào spec và kế hoạch trước khi bắt tay vào sửa.
