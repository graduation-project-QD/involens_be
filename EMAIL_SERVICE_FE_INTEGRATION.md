# Dịch vụ gửi email và hướng dẫn tích hợp FE

Tài liệu mô tả hành vi trong mã nguồn backend tại thời điểm 17/11/2026. Chưa xác nhận cấu hình môi trường triển khai hoặc kiểm thử gửi email thực tế.

## 1. Tổng quan

Backend dùng **Brevo SMTP** thông qua Spring `JavaMailSender` để gửi email văn bản thuần. Use case hiện tại là gửi OTP khôi phục mật khẩu.

FE gọi API backend. Thông tin đăng nhập SMTP và khóa SMTP chỉ được cấu hình ở backend, không đưa vào FE.

Các thành phần liên quan:

| Thành phần | Trách nhiệm |
|---|---|
| `AuthController` | Cung cấp API yêu cầu OTP và đặt lại mật khẩu |
| `PasswordRecoveryService` | Sinh, lưu hash, kiểm tra và tiêu thụ OTP |
| `EmailService` | Gửi nội dung email qua SMTP |
| `AuthService` | Thay mật khẩu và thu hồi hiệu lực các phiên đăng nhập cũ |

Hiện không có API gửi email tùy ý hoặc API xác minh OTP riêng cho FE. OTP được kiểm tra cùng yêu cầu đặt lại mật khẩu.

## 2. Cấu hình dịch vụ mail ở backend

Các giá trị dưới đây lấy từ `src/main/resources/application.properties`:

| Cấu hình | Giá trị / ý nghĩa |
|---|---|
| SMTP host | `smtp-relay.brevo.com` |
| SMTP port | `587` |
| Xác thực SMTP | Bật |
| STARTTLS | Bật và bắt buộc |
| Encoding | UTF-8 |
| Connection / read / write timeout | Mỗi loại 5.000 ms |
| `BREVO_SMTP_USERNAME` | Tài khoản đăng nhập SMTP của Brevo |
| `BREVO_SMTP_KEY` | SMTP key, không phải API key |
| `BREVO_FROM_EMAIL` | Địa chỉ gửi đã được xác minh trong tài khoản Brevo |

Ứng dụng cần nhận được các biến môi trường này khi chạy. Tài liệu không xác nhận rằng chỉ tạo file `.env` là đủ để tiến trình ứng dụng tự nạp các biến.

Email khôi phục mật khẩu hiện có:

- Tiêu đề: `Involens - Password recovery OTP`.
- Nội dung: `Your password recovery OTP is: <OTP>`, tiếp theo là thông báo mã hết hạn sau 5 phút và chỉ dùng một lần.
- Không trả OTP trong response API.

## 3. Quy ước gọi API

- `BASE_URL`: địa chỉ backend của môi trường FE đang tích hợp; thay bằng địa chỉ triển khai thực tế.
- Header: `Content-Type: application/json`.
- Hai API bên dưới là public, không yêu cầu đăng nhập. FE nên gọi không kèm Bearer token, tránh token cũ hoặc hết hạn ảnh hưởng request.
- `status` trong JSON là trạng thái nghiệp vụ: `0` thành công, `1` lỗi; không phải HTTP status.

## 4. Gửi OTP hoặc gửi lại OTP

**POST `{BASE_URL}/api/v1/auth/forgot-password`**

Request:

```json
{
  "email": "user@example.com"
}
```

Email bắt buộc, đúng định dạng và thuộc tài khoản đang `ACTIVE`. Backend tìm email không phân biệt chữ hoa/chữ thường.

Response HTTP `200`:

```json
{
  "status": 0,
  "error": {
    "code": "00",
    "message": "If the email is registered, you will receive password recovery instructions"
  },
  "data": null
}
```

### Quy tắc OTP

- OTP gồm 6 chữ số, có thể bắt đầu bằng `0`.
- Có hiệu lực 5 phút, tính từ thời điểm backend ghi nhận gửi thành công.
- Chỉ dùng một lần.
- Gửi lại bằng cùng endpoint, cách lần gửi thành công trước tối thiểu 60 giây.
- Gửi lại thành công tạo mã mới khác mã trước, vô hiệu mã cũ và đặt lại số lần nhập sai.
- Nhập sai OTP 5 lần khiến challenge hiện tại không thể tiếp tục sử dụng; cần yêu cầu mã mới theo quy tắc gửi lại.

### Ý nghĩa của response thành công

HTTP `200` không đảm bảo email đến hộp thư người nhận. Nếu thiếu địa chỉ gửi hoặc SMTP phát sinh lỗi được `EmailService` xử lý, backend vẫn trả response thành công ở trên; mã mới không được lưu và challenge cũ được giữ nguyên trạng thái.

FE nên thông báo yêu cầu đã được xử lý, hướng dẫn kiểm tra hộp thư/thư rác và cho phép gửi lại sau thời gian chờ. Không diễn giải response này là xác nhận email đã được giao.

Mặc dù thông báo thành công có câu “If the email is registered”, mã nguồn hiện tại vẫn trả HTTP `400` khi email không tồn tại hoặc tài khoản không `ACTIVE`.

## 5. Đặt lại mật khẩu bằng OTP

**POST `{BASE_URL}/api/v1/auth/reset-password`**

Request minh họa:

```json
{
  "email": "user@example.com",
  "otp": "012345",
  "newPassword": "Example@123",
  "confirmPassword": "Example@123"
}
```

| Trường | Ràng buộc |
|---|---|
| `email` | Bắt buộc, đúng định dạng, tài khoản `ACTIVE` |
| `otp` | Bắt buộc, chuỗi đúng 6 chữ số; không chuyển sang kiểu số |
| `newPassword` | Bắt buộc, tối thiểu 8 ký tự, có chữ hoa `A-Z`, có ký tự đặc biệt hợp lệ, không chứa ký tự trắng, khác mật khẩu hiện tại |
| `confirmPassword` | Bắt buộc và giống `newPassword` |

Nhóm ký tự đặc biệt được chấp nhận bởi validation hiện tại:

```text
!@#$%^&*()_+-=[]{};':"\|,.<>/?
```

Mã nguồn hiện tại không yêu cầu riêng chữ thường hoặc chữ số trong mật khẩu mới.

Response thành công HTTP `200` theo cấu trúc response hiện tại:

```json
{
  "status": 0,
  "error": null,
  "data": null
}
```

Sau thành công:

- Mật khẩu mới được lưu dạng hash.
- OTP bị tiêu thụ, không thể dùng lại.
- Các phiên đăng nhập cũ bị thu hồi hiệu lực thông qua thay đổi token version.
- API không trả token đăng nhập mới. FE xóa token đang lưu nếu có và chuyển người dùng về màn hình đăng nhập.

## 6. Mã lỗi và xử lý phía FE

| HTTP | `error.code` | Nguyên nhân / cách xử lý |
|---|---|---|
| `400` | `VALIDATION_ERROR` | Request thiếu/sai trường, mật khẩu không đạt điều kiện, xác nhận không khớp hoặc mật khẩu mới giống mật khẩu hiện tại. Hiển thị `error.message`. |
| `400` | `PASSWORD_RECOVERY_INVALID_EMAIL` | Email không tồn tại hoặc tài khoản không `ACTIVE`; thông báo hiện tại là `email không đúng`. |
| `400` | `PASSWORD_RECOVERY_INVALID_OTP` | OTP không tồn tại, sai, hết hạn, đã dùng, đã nhập sai đủ 5 lần hoặc không còn khớp token version của tài khoản. |
| `429` | `PASSWORD_RECOVERY_RESEND_TOO_SOON` | Chưa đủ 60 giây từ lần gửi thành công trước. Yêu cầu người dùng chờ trước khi gửi lại. |

Email sai định dạng hoặc để trống được xử lý dưới mã `VALIDATION_ERROR`, trước bước kiểm tra tài khoản.

Ví dụ lỗi OTP:

```json
{
  "status": 1,
  "error": {
    "code": "PASSWORD_RECOVERY_INVALID_OTP",
    "message": "OTP is invalid or expired"
  },
  "data": null
}
```

Backend không trả số lần nhập sai còn lại, thời điểm hết hạn OTP hoặc số giây chờ gửi lại còn lại. Response validation hiện trả một thông báo lỗi, không phải danh sách lỗi theo từng trường. FE nên phân nhánh theo `error.code` thay vì so khớp nội dung thông báo.

## 7. Luồng màn hình FE đề xuất

1. Người dùng nhập email ở màn hình quên mật khẩu.
2. FE gọi `forgot-password`.
3. Khi thành công, hiển thị form OTP, mật khẩu mới và xác nhận mật khẩu; bắt đầu bộ đếm chờ gửi lại 60 giây ở FE.
4. Khi người dùng chọn gửi lại, gọi lại `forgot-password` với email đó; xử lý HTTP `429` nếu backend vẫn yêu cầu chờ.
5. Người dùng gửi form đặt lại mật khẩu; FE gọi `reset-password` với đủ 4 trường.
6. Nếu thất bại, hiển thị lỗi tương ứng. Nếu thành công, xóa token đang lưu và chuyển về đăng nhập.

Bộ đếm FE chỉ hỗ trợ giao diện; backend là nơi quyết định thời gian chờ và hiệu lực OTP. Các đề xuất giao diện ở mục này không phải hành vi đã được triển khai trong backend.

## 8. CORS và môi trường triển khai

Backend đọc origin FE từ `CORS_ALLOWED_ORIGINS`; giá trị mặc định trong `application.properties` là `http://localhost:5173`. Có thể cung cấp nhiều origin phân tách bằng dấu phẩy.

Origin phải khớp giao thức, hostname và port của FE. Cấu hình CORS hiện không cho phép cookie credentials; luồng khôi phục mật khẩu không cần cookie.

`WEBSOCKET_ALLOWED_ORIGINS` dành cho WebSocket, không điều khiển hai API HTTP gửi OTP và đặt lại mật khẩu. Luồng này không dùng WebSocket để báo trạng thái gửi email.

Giá trị trong `.env.example` là mẫu cấu hình; cần đối chiếu biến môi trường thực sự được nạp vào backend đang chạy khi kiểm tra lỗi CORS hoặc SMTP.

## 9. Mã nguồn tham chiếu

- [AuthController.java](src/main/java/org/involens_be/controller/AuthController.java)
- [PasswordRecoveryService.java](src/main/java/org/involens_be/service/PasswordRecoveryService.java)
- [EmailService.java](src/main/java/org/involens_be/service/EmailService.java)
- [AuthService.java](src/main/java/org/involens_be/service/AuthService.java)
- [ForgotPasswordRequest.java](src/main/java/org/involens_be/dto/request/ForgotPasswordRequest.java)
- [RecoverPasswordRequest.java](src/main/java/org/involens_be/dto/request/RecoverPasswordRequest.java)
- [ResetPasswordRequest.java](src/main/java/org/involens_be/dto/request/ResetPasswordRequest.java)
- [BaseResponse.java](src/main/java/org/involens_be/dto/response/BaseResponse.java)
- [GlobalExceptionHandler.java](src/main/java/org/involens_be/exception/GlobalExceptionHandler.java)
- [SecurityConfig.java](src/main/java/org/involens_be/config/SecurityConfig.java)
- [application.properties](src/main/resources/application.properties)
