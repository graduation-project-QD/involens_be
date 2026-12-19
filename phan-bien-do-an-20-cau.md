# 20 câu hỏi phản biện đồ án Involens

Bộ câu hỏi được soạn sau khi đọc mã nguồn backend, nên phần lớn câu hỏi nhắm vào quyết định thiết kế thật của nhóm. Tám câu có nhãn **[Điểm yếu thật]**: mã nguồn hiện có lỗ hổng đúng ở chỗ đó, và đáp án kỳ vọng là thừa nhận kèm hướng khắc phục.

Hai lưu ý về phạm vi:

- Dịch vụ AI, frontend và số liệu thực nghiệm không nằm trong repo này. Với câu 1–4, đáp án kỳ vọng là tiêu chí một câu trả lời đạt, không phải nội dung cụ thể.
- Repo đã có hai bộ câu hỏi cũ (`phan-bien-do-an-muc-1.md`, `phan-bien-do-an-muc-1-2.md`). Bộ này không lặp lại các câu mô tả chung mà tập trung vào các câu phân loại được sinh viên.

## A. Bài toán và đánh giá

### Câu 1. Việt Nam đã bắt buộc hóa đơn điện tử, có sẵn dữ liệu XML. Vậy trích xuất từ ảnh/PDF bằng AI còn giải quyết bài toán của ai?

**Trả lời**

Nhóm em tập trung vào nhân viên tập hợp chứng từ chi tiêu và người quản lý cần kiểm tra, tổng hợp các khoản mua hàng. Ví dụ, sau một chuyến công tác, nhân viên có thể chỉ còn ảnh biên lai bán lẻ, bản quét hoặc PDF do cửa hàng gửi. Để lập báo cáo theo nhà cung cấp và mặt hàng, họ vẫn phải nhập tên cửa hàng, ngày mua, từng dòng hàng và tổng tiền. Involens điền trước những trường này và cho phép đối chiếu với bản gốc.

Nếu đã nhận được XML hợp lệ có đủ trường cần dùng, em sẽ ưu tiên đọc trực tiếp để tránh sai số nhận dạng. Đó là hướng tích hợp thêm. Phạm vi em trình bày ở đây là hỗ trợ nhập liệu từ chứng từ người dùng thực sự có trong tay. Kết quả trích xuất cũng không chứng minh tính hợp pháp của hóa đơn.

**Vì sao hỏi:** Kiểm tra nhóm có hiểu bối cảnh thực tế hay chỉ làm theo công nghệ.

**Đáp án kỳ vọng:**

- Nêu được nhóm chứng từ cụ thể mà XML không phủ: ảnh chụp, bản in/bản quét, hóa đơn nước ngoài, hoặc trường hợp người dùng không nhận được file XML.
- Thừa nhận rằng nếu có XML thì nên đọc trực tiếp, vì không có sai số nhận dạng.
- Giới hạn rõ đối tượng sử dụng theo đề cương, không nói chung chung "mọi doanh nghiệp".

### Câu 2. Độ chính xác trích xuất là bao nhiêu? Đo trên tập nào, theo trường hay theo hóa đơn, và đáp án chuẩn do ai tạo?

**Trả lời**

Trên **136 ảnh hóa đơn MC-OCR**, cấu hình E2 sau hậu xử lý đọc đúng **tổng tiền ở 134/136 ảnh (98,5%)**. Nếu yêu cầu mọi ô đều đúng thì chỉ **56/136 hóa đơn (41,2%)** đạt. Hai con số trả lời hai câu hỏi khác nhau. Một hóa đơn đúng tổng tiền vẫn có thể sai tên hàng hoặc số lượng.

| Nội dung đánh giá | Kết quả trên tập test |
|---|---:|
| Tên người bán khớp | 86,8% |
| Địa chỉ khớp | 71,3% |
| Ngày giờ khớp | 94,1% |
| Tổng tiền khớp | 98,5% |
| F1 dòng hàng khớp đủ tên, số lượng, đơn giá và thành tiền | 72,0% |

Tập thử có 363 dòng hàng theo nhãn chuẩn, từ 0 đến 16 dòng mỗi ảnh. Nhóm chốt tham số trên tập huấn luyện và tập xác thực trước khi chạy test. Bộ chấm ghép các vùng chữ đã gán nhãn theo thứ tự đọc, chuẩn hóa cả dự đoán lẫn đáp án, bỏ qua khác biệt hoa thường và khoảng trắng quanh dấu câu khi so chữ. Với tiền, hai cách viết cùng giá trị sau chuẩn hóa được tính là khớp. Sai một chữ số làm thay đổi giá trị thì tính sai cả trường. Tổng cộng có 184 ô sai, trung bình 1,35 ô mỗi hóa đơn.

Nhóm có gán nhãn lại dữ liệu MC-OCR. Hồ sơ em đối chiếu chưa xác nhận ai kiểm tra chéo từng ảnh test hay tỷ lệ ảnh mờ, nên em không khẳng định mọi nhãn đều đã được hai người duyệt độc lập. Để kiểm tra lại, hai người có thể đọc riêng từng ảnh rồi đối chiếu các ô bất đồng với bản gốc. Chỉ 6 ảnh thuộc cửa hàng chưa xuất hiện khi huấn luyện, với trung bình 4,33 ô sai mỗi ảnh. Vì vậy em giới hạn kết luận trong tập thử này.

*Nguồn trong dự án AI đi kèm* — [Báo cáo đánh giá ngày 29/10/2026](../involens-ai/experiments/reports/test_final_2026-10-29/README.md) và [kết quả từng ảnh](../involens-ai/experiments/reports/test_final_2026-10-29/e2/per_document_b11.csv).

**Vì sao hỏi:** Đây là câu quyết định giá trị khoa học của đồ án.

**Đáp án kỳ vọng:**

- Số mẫu, nguồn mẫu và cơ cấu (loại hóa đơn, chất lượng ảnh, số dòng hàng).
- Chỉ số theo từng trường, và báo cáo riêng trường tổng tiền.
- Quy tắc so khớp: chuẩn hóa dấu phân cách, và sai một chữ số là sai cả trường.
- Cách tạo và kiểm tra chéo đáp án chuẩn.
- Kết luận chỉ áp dụng trong phạm vi tập thử. Nếu chưa đo thì nói chưa đo.

### Câu 3. AI vẫn cần người kiểm tra lại. Em chứng minh thế nào rằng hệ thống nhanh hơn nhập tay?

**Trả lời**

Em chưa có phép đo đối chứng đủ để kết luận nhanh hơn nhập tay. Trung bình 1,35 ô sai mỗi hóa đơn cho thấy khối lượng cần sửa theo bộ chấm. Người dùng còn phải tìm ra những ô sai đó. Trong 136 ảnh, 80 ảnh có lỗi nhưng chỉ 38 ảnh có cảnh báo, nên chỉ kiểm tra các ảnh được cảnh báo sẽ bỏ sót lỗi.

Em sẽ chia hóa đơn thành hai bộ tương đương về độ rõ, bố cục và số dòng. Mỗi người làm cả hai cách trên hai bộ khác nhau để tránh nhớ đáp án. Một nửa nhập tay trước, nửa còn lại dùng AI trước, đồng thời hoán đổi bộ ảnh giữa các nhóm. Cả hai cách đều kết thúc khi người dùng lưu bản đã kiểm tra.

Em sẽ so sánh theo từng người cả thời gian thao tác và thời gian từ lúc bắt đầu đến khi lưu, kể cả chờ AI. Sau đó đối chiếu bản cuối với nhãn chuẩn, đếm ô sai còn lại và báo cáo riêng lỗi tổng tiền. Chỉ khi thời gian giảm mà chất lượng vẫn đảm bảo thì mới có cơ sở kết luận. Với ảnh mờ hoặc nhiều dòng ghép sai, sửa có thể lâu hơn nhập mới.

**Vì sao hỏi:** Phân biệt "demo chạy được" với "có hiệu quả".

**Đáp án kỳ vọng:**

- Có thí nghiệm đối chứng: cùng người, hai bộ hóa đơn tương đương, đổi thứ tự thực hiện.
- Đo cả thời gian thao tác và tổng thời gian, kèm số trường còn sai sau khi kiểm tra.
- Thừa nhận trường hợp bất lợi: ảnh mờ, nhiều dòng sai thì sửa có thể lâu hơn nhập mới.
- Không đưa ra con số phần trăm nếu chưa có phép đo.

### Câu 4. Mô hình AI là gì? Nhóm tự huấn luyện, tinh chỉnh hay gọi dịch vụ có sẵn? Nếu thay mô hình khác thì backend phải sửa gì?

**Trả lời**

Nhóm em dùng nhiều mô hình nối tiếp nhau. Sau khi chỉnh hướng ảnh và phát hiện vùng chữ bằng các thành phần PaddleOCR, VietOCR đã tinh chỉnh đọc nội dung từng vùng. LayoutXLM được tinh chỉnh để gán nhãn cho từng từ dựa trên chữ và bố cục. Bước sau cùng ghép các từ thành trường và dòng hàng, chuẩn hóa giá trị và tạo cảnh báo. Nhóm dùng trọng số có sẵn làm điểm xuất phát, chuẩn bị nhãn, tinh chỉnh và đánh giá. Khi giữ nguyên LayoutXLM và thay VietOCR gốc bằng bản tinh chỉnh, số ô sai trung bình giảm từ 2,82 xuống 1,35 trên cùng tập test.

Backend giao tiếp qua RabbitMQ. Kết quả phải có `data.id`. Với `status = 0`, AI gửi `fields`, `line_items`, `currency`, `needs_review`, `warnings` và điểm `overall_confidence`. Từng trường có `status`, `value`, `evidence`. Với `status = 1`, phải có mã và thông báo lỗi. Nếu thay mô hình và giữ nguyên cấu trúc lẫn ý nghĩa dữ liệu, backend có thể giữ nguyên. Nếu đổi cách biểu diễn tiền hoặc nhãn, cần chuyển đổi ở phía AI hoặc cập nhật bộ đọc và kiểm thử hợp đồng ở backend.

*Đối chiếu* — [Luồng suy luận AI](../involens-ai/ai-service/src/invoice_ai/inference/pipeline.py) và [bộ xử lý kết quả](src/main/java/org/involens_be/service/AiExtractionResultService.java).

**Vì sao hỏi:** Xác định đóng góp thật của nhóm.

**Đáp án kỳ vọng:**

- Trả lời trung thực tên mô hình và mức độ can thiệp.
- Chỉ ra backend chỉ phụ thuộc vào hợp đồng thông điệp, không phụ thuộc mô hình. Hợp đồng gồm `status` 0/1, `fields`, `line_items`, `needs_review`, `warnings`, và mỗi trường có `status`/`value`/`evidence`.
- Kết luận: thay mô hình không phải sửa backend nếu giữ nguyên hợp đồng. Xem [AiExtractionResultService.java](src/main/java/org/involens_be/service/AiExtractionResultService.java) (hàm `validateOutcome`).

## B. Kiến trúc và độ tin cậy xử lý bất đồng bộ

### Câu 5. Vì sao dùng RabbitMQ thay vì gọi HTTP sang dịch vụ AI? Nhóm phải trả giá gì?

**Trả lời**

Nhận file thường nhanh hơn nhận dạng toàn bộ hóa đơn. Nếu gọi HTTP đồng bộ, người dùng phải giữ kết nối trong lúc AI xử lý và có thể gặp timeout dù AI vẫn đang chạy. Với RabbitMQ, backend lưu tài liệu, gửi mã tài liệu cùng URL tải file rồi trả trạng thái. Khi AI gửi kết quả về, backend cập nhật dữ liệu và báo cho giao diện qua WebSocket. Nếu mất kết nối, giao diện có thể đọc lại trạng thái qua API.

Hàng đợi bền vững giúp giữ công việc đã được broker tiếp nhận khi AI tạm dừng. Nhóm phải vận hành thêm broker, theo dõi lượng việc tồn, xử lý sự cố gửi, giao lại, kết quả muộn và URL hết hạn. Ví dụ AI đã gửi kết quả nhưng chết trước khi xác nhận yêu cầu thì công việc có thể chạy lại. Vì vậy bên nhận phải xử lý an toàn cả khi cùng một kết quả đến nhiều lần.

**Vì sao hỏi:** Kiểm tra hiểu đánh đổi, không chỉ thuộc ưu điểm.

**Đáp án kỳ vọng:**

- Lợi ích: AI xử lý lâu nên tách việc nhận yêu cầu khỏi việc xử lý. AI ngừng thì yêu cầu vẫn nằm trong hàng đợi bền vững.
- Chi phí: thêm một thành phần phải vận hành, phải tự xử lý thông điệp trùng, thông điệp mất, kết quả đến muộn và trạng thái trung gian.
- Cần WebSocket để báo kết quả về giao diện.
- Sinh viên giỏi sẽ nói thêm: RabbitMQ không bảo đảm xử lý đúng một lần.

### Câu 6. [Điểm yếu thật] Backend lưu tài liệu, commit, rồi mới gửi thông điệp. Nếu `send` không ném lỗi nhưng broker không nhận được thì sao?

**Trả lời**

**Tài liệu có thể ở `PROCESSING` dù AI chưa nhận được việc.** Gửi sau khi giao dịch lưu tài liệu hoàn tất tránh trường hợp AI đọc một mã tài liệu vừa bị rollback. Nếu thao tác gửi báo lỗi sau các lần thử, backend có thể ghi `PENDING_FAILURE` để người dùng gửi lại. Nhưng `publishExtract` coi việc `send` trả về bình thường là thành công. Cấu hình hiện tại chưa yêu cầu broker xác nhận từng lần gửi.

Em sẽ bật publisher confirms để theo dõi broker xác nhận hoặc từ chối, kết hợp `mandatory` và returns để phát hiện thông điệp không vào được hàng đợi nào. Vẫn còn khoảng trống nếu backend dừng ngay sau khi commit và trước khi gửi. Để xử lý cả trường hợp đó, em sẽ ghi một bản ghi outbox cùng giao dịch với tài liệu. Tiến trình gửi đọc các bản ghi chưa hoàn tất và chỉ đánh dấu đã gửi sau khi kiểm tra xác nhận và kết quả định tuyến. Nếu phải gửi lại, bên nhận vẫn cần chống trùng.

**Vì sao hỏi:** Đây là bài toán ghi kép kinh điển.

**Đáp án kỳ vọng:**

- Thừa nhận: hàm `publishExtract` trong [ExtractionMessageService.java](src/main/java/org/involens_be/service/ExtractionMessageService.java) coi "không có exception" là thành công, và `application.properties` không bật publisher confirms.
- Hậu quả: thông điệp có thể mất trong khi tài liệu đã chuyển sang `PROCESSING`.
- Phần đã làm đúng: gửi sau khi commit nên không có thông điệp trỏ tới tài liệu chưa tồn tại. Gửi thất bại được ghi thành `PENDING_FAILURE` và cho gửi lại.
- Hướng khắc phục: bật publisher confirms kèm mandatory/returns, hoặc dùng mẫu transactional outbox.

### Câu 7. [Điểm yếu thật] Dịch vụ AI chết sau khi nhận thông điệp. Tài liệu ở trạng thái gì, người dùng làm được gì?

**Trả lời**

**Nếu không có kết quả quay về, tài liệu có thể kẹt ở `PROCESSING` vô thời hạn.** Có một trường hợp tự phục hồi được. Với yêu cầu hợp lệ, [dịch vụ AI](../involens-ai/ai-service/src/invoice_ai/rabbitMQ/rabitMQService.py) dùng xác nhận thủ công và chỉ ACK sau khi gửi kết quả. Nếu AI chết trước ACK và kết nối đóng, RabbitMQ có thể giao lại yêu cầu. Nếu AI trả kết quả lỗi hợp lệ, backend chuyển sang `EXTRACT_FAILED` và người dùng có thể thử lại.

Khi tài liệu vẫn ở `PROCESSING`, người dùng chưa thể tự gửi lại. Backend chỉ cho phép từ `UPLOADED`, `EXTRACT_FAILED` hoặc `PENDING_FAILURE` và chưa có tác vụ quét quá hạn. URL MinIO cũng chỉ có hiệu lực một giờ nên giao lại thông điệp cũ có thể dẫn tới lỗi tải file.

Em sẽ lưu mã lần thử và thời điểm gửi, chọn thời hạn dựa trên thời gian chờ và xử lý đo được. Khi quá hạn, hệ thống chỉ chuyển lần thử còn đang chạy sang trạng thái lỗi, cho gửi lại với URL mới và từ chối kết quả của lần cũ.

**Vì sao hỏi:** Tìm trạng thái "chết" trong máy trạng thái.

**Đáp án kỳ vọng:**

- Thừa nhận: tài liệu kẹt vĩnh viễn ở `PROCESSING`.
- Lý do thứ nhất: hàm `validateRetryDocument` trong [DocumentUploadService.java](src/main/java/org/involens_be/service/DocumentUploadService.java) chỉ cho gửi lại từ `UPLOADED`, `EXTRACT_FAILED`, `PENDING_FAILURE`.
- Lý do thứ hai: hệ thống không có tác vụ định kỳ nào quét tài liệu quá hạn.
- Vấn đề liên quan: URL tải file chỉ có hạn một giờ, nên thông điệp nằm trong hàng đợi lâu hơn thế sẽ thất bại.
- Hướng khắc phục: lưu thời điểm gửi, đặt timeout chuyển sang `EXTRACT_FAILED`, hoặc cho phép gửi lại từ `PROCESSING` sau một ngưỡng thời gian.

### Câu 8. [Điểm yếu thật] Khi lưu kết quả AI lỗi, listener ngủ 1s, 5s, 15s rồi thử lại. Trong lúc đó các kết quả khác ra sao? Ai đọc dead letter queue?

**Trả lời**

Với một consumer như cấu hình mặc định hiện tại, `Thread.sleep` chặn chính luồng đang nhận kết quả. Một thông điệp lỗi có thể khiến các thông điệp sau chờ thêm **21 giây** riêng cho ba lần nghỉ, chưa kể thời gian của bốn lần xử lý. Lỗi dữ liệu bị từ chối bằng `IllegalArgumentException` đi thẳng vào hàng đợi lỗi (DLQ). Các `RuntimeException` khác mới được thử lại.

Backend tự gửi thông điệp sang DLQ khi dữ liệu không hợp lệ hoặc đã hết lượt thử. Chưa thấy consumer xử lý DLQ trong backend. Nếu kết quả chưa được lưu, tài liệu có thể vẫn ở `PROCESSING` dù thông điệp đã rời hàng đợi chính.

Em sẽ chuyển các lần thử sang hàng đợi có độ trễ để luồng chính tiếp tục xử lý. Khi DLQ có thông điệp, cần cảnh báo người vận hành, đối chiếu mã tài liệu và lần thử, phân loại nguyên nhân rồi mới phát lại hoặc đánh dấu lỗi cho người dùng. Phát lại nguyên văn dữ liệu sai cấu trúc sẽ chỉ lặp lại cùng lỗi.

**Vì sao hỏi:** Kiểm tra hiểu mô hình consumer.

**Đáp án kỳ vọng:**

- `Thread.sleep` chạy ngay trong luồng consumer, và container dùng mặc định một consumer. Một thông điệp lỗi chặn mọi kết quả phía sau tối đa khoảng 21 giây.
- DLQ được gửi thủ công, không dùng cơ chế dead-letter của RabbitMQ, và không có thành phần nào tiêu thụ nó.
- Tài liệu tương ứng với thông điệp vào DLQ vẫn ở `PROCESSING`, tức quay về vấn đề của câu 7.
- Phần làm tốt: lỗi dữ liệu (`IllegalArgumentException`) không retry vô ích. Lỗi hạ tầng mới retry.
- Hướng khắc phục: retry qua hàng đợi trễ, và có quy trình xử lý DLQ. Xem hàm `handleResultDelivery` trong [ExtractionMessageService.java](src/main/java/org/involens_be/service/ExtractionMessageService.java).

## C. Tính đúng đắn của dữ liệu

### Câu 9. Cùng một kết quả AI về hai lần thì có tạo trùng hóa đơn không? Còn kết quả cũ đến muộn sau khi người dùng bấm gửi lại?

**Trả lời**

Nếu cùng một kết quả thành công đến hai lần, backend khóa bi quan bản ghi tài liệu trong giao dịch. Lần thứ hai phải chờ lần đầu hoàn tất rồi đọc lại trạng thái. Khi tài liệu đã rời `PROCESSING`, backend bỏ qua kết quả thứ hai. Ràng buộc duy nhất trên `invoices.document_id` cũng ngăn tạo hai hóa đơn cho một tài liệu.

Điểm còn thiếu là phân biệt các lần xử lý. Giả sử lần A đã báo lỗi, người dùng gửi lại lần B và tài liệu trở về `PROCESSING`. Nếu bản sao thông báo lỗi A đến trước kết quả B, nó vẫn có thể chuyển tài liệu sang `EXTRACT_FAILED`. Khi đó kết quả đúng của B lại bị bỏ qua. Em sẽ tạo `attemptId` mới cho mỗi lần gửi lại, lưu trên tài liệu và yêu cầu AI trả đúng mã đó. Trong cùng giao dịch khóa tài liệu, chỉ nhận kết quả khi cả trạng thái lẫn mã lần thử đều khớp.

**Vì sao hỏi:** Câu đầu nhóm trả lời được. Câu sau phân loại sinh viên.

**Đáp án kỳ vọng:**

- Trùng lặp thông thường được chặn bằng khóa bi quan trên tài liệu và điều kiện chỉ xử lý khi đang `PROCESSING`. Bảng `invoices` còn có ràng buộc unique theo `document_id`.
- **[Điểm yếu thật]** Thông điệp không mang mã lần thử. Nếu tài liệu đã được gửi lại và quay về `PROCESSING`, kết quả của lần thử cũ đến muộn vẫn được chấp nhận.
- Hướng khắc phục: thêm mã lần thử vào thông điệp gửi đi và so khớp khi nhận.

### Câu 10. File nằm ở MinIO, dữ liệu ở PostgreSQL, không có giao dịch chung. Nhóm giữ nhất quán thế nào?

**Trả lời**

Nhóm em tải file lên MinIO trước và ghi thông tin cả lô vào PostgreSQL trong một giao dịch. Backend theo dõi các khóa object vừa tạo. Nếu xác định giao dịch đã rollback thì xóa bù những object của lần tải này. Nếu phát hiện file trùng khi ghi dữ liệu, backend chỉ dọn bản vừa tải dư, giữ nguyên file đã có.

Nếu mất kết nối đúng lúc commit, backend có thể chưa biết PostgreSQL đã ghi thành công hay chưa. Xóa ngay có thể khiến một bản ghi hợp lệ trỏ đến file đã mất. Vì vậy nhánh chưa rõ kết quả giữ lại file. Cách này cũng có thể để lại file mồ côi nếu xóa bù thất bại hoặc tiến trình dừng giữa hai bước. Em đề xuất đối soát định kỳ theo khóa object, chờ qua khoảng thời gian dành cho giao dịch đang chạy và kiểm tra lại trước khi xóa. Chiều ngược lại cũng cần cảnh báo khi bản ghi đã có mà file bị thiếu.

**Vì sao hỏi:** Đây là phần nhóm làm khá kỹ, cho sinh viên cơ hội thể hiện.

**Đáp án kỳ vọng:**

- Tải file lên MinIO trước, rồi lưu DB trong một giao dịch.
- Nếu giao dịch rollback thì xóa bù các object đã tải.
- Nếu không xác định được kết quả commit thì cố ý không xóa, để tránh mất file của bản ghi đã commit. Xem hàm `uploadDocuments` trong [DocumentUploadService.java](src/main/java/org/involens_be/service/DocumentUploadService.java).
- Thừa nhận giới hạn: bước xóa bù có thể thất bại và để lại file mồ côi, cần một tác vụ đối soát định kỳ.

### Câu 11. Hệ thống chống trùng bằng SHA-256. Chụp cùng một hóa đơn hai lần, hoặc hai nhân viên cùng tải một hóa đơn, có bị phát hiện không?

**Trả lời**

Cả hai tình huống đều có thể lọt qua. Hai ảnh chụp cùng hóa đơn thường khác từng byte do góc chụp, ánh sáng hoặc nén ảnh, nên SHA-256 khác nhau. Hai nhân viên gửi đúng cùng một file vẫn có hai mã người tải khác nhau. Hệ thống kiểm tra trùng theo cặp người tải và checksum, kể cả khi dùng khóa giao dịch `pg_advisory_xact_lock` để tuần tự hóa hai yêu cầu đồng thời của cùng người. Trong một lô, backend cũng theo dõi các checksum đã gặp.

Nếu cả hai bản đều được ghi nhận, báo cáo gộp nhiều nhân viên có thể tính hai lần cùng một khoản chi. Em sẽ giữ kiểm tra file ở bước tải và thêm cảnh báo sau trích xuất dựa trên các trường có được như mã số thuế người bán, ký hiệu, số hóa đơn, ngày, tổng tiền và tiền tệ. Với biên lai thiếu định danh, hai giao dịch thật có thể trùng ngày và số tiền, nên cần người duyệt đối chiếu trước khi loại một bản.

**Vì sao hỏi:** Phân biệt trùng file với trùng nghiệp vụ.

**Đáp án kỳ vọng:**

- Không phát hiện được cả hai trường hợp.
- Checksum chỉ bắt file giống từng byte, và chỉ trong phạm vi một người tải.
- Hệ quả: báo cáo chi tiêu của quản lý có thể tính trùng.
- Phần làm tốt: dùng advisory lock theo (người tải, checksum) để hai request đồng thời không cùng lọt qua.
- Hướng khắc phục: so trùng theo khóa nghiệp vụ (số hóa đơn, mã số thuế người bán, ngày, tổng tiền) và đưa vào review thay vì chặn cứng.

### Câu 12. Nhà cung cấp "gần giống" được xác định bằng khoảng cách chỉnh sửa với ngưỡng 0,80. Ngưỡng này từ đâu ra? Vì sao không dùng mã số thuế?

**Trả lời**

Khi tên chuẩn hóa không khớp chính xác, hệ thống so tên sau khi chuẩn hóa Unicode, chữ hoa thường và khoảng trắng. Khoảng cách Levenshtein là số lần thêm, xóa hoặc thay một ký tự ít nhất để biến tên này thành tên kia. Điểm tương đồng bằng `1 − khoảng cách / độ dài tên dài hơn`. Ví dụ, khác một ký tự trên 5 ký tự được 0,80, còn trên 3 ký tự chỉ được khoảng 0,67. Vì thế tên ngắn dễ bị bỏ sót, trong khi hai công ty tên dài chỉ khác một từ có thể bị đánh dấu nhầm.

**0,80 là ngưỡng cấu hình** trong `app.vendor.similar-name-threshold`. Em chưa có kết quả chứng minh đây là ngưỡng tối ưu. Khi tìm thấy ứng viên gần nhất đạt ngưỡng, hệ thống chuyển sang duyệt và để trống liên kết nhà cung cấp. Có thể hiệu chỉnh ngưỡng trên các cặp đã được xác nhận cùng hoặc khác đơn vị, đo tỷ lệ gợi ý đúng và tỷ lệ bỏ sót.

Hợp đồng AI hiện chưa cung cấp mã số thuế người bán, nên bước này chủ yếu dựa vào tên. Khi có mã đáng tin cậy, em sẽ ưu tiên tra theo mã và dùng tên để gợi ý khi thiếu mã. Hiện danh mục dùng chung toàn hệ thống và mỗi lần cần tìm gần đúng phải đọc toàn bộ danh mục. Khi dữ liệu lớn, cần lọc trước tập ứng viên rồi mới tính khoảng cách.

**Vì sao hỏi:** Một hằng số quyết định chất lượng báo cáo theo nhà cung cấp.

**Đáp án kỳ vọng:**

- Giải thích được thuật toán Levenshtein chuẩn hóa. Xem hàm `findSimilarVendor` và `similarity` trong [VendorService.java](src/main/java/org/involens_be/service/VendorService.java).
- Nói rõ 0,80 là giá trị cấu hình. Nếu chưa có thực nghiệm chọn ngưỡng thì thừa nhận.
- Nêu được trường hợp sai: tên ngắn, hoặc hai công ty khác nhau chỉ lệch một từ.
- Thừa nhận ba giới hạn sau:
  - **[Điểm yếu thật]** Mã số thuế là định danh duy nhất của doanh nghiệp, nhưng hợp đồng AI hiện không trả về trường này nên luôn rỗng lúc so khớp.
  - Mỗi hóa đơn phải quét toàn bộ bảng nhà cung cấp.
  - Bảng nhà cung cấp dùng chung toàn hệ thống.
- Quyết định đúng cần nêu: khi nghi ngờ thì không tự gộp mà đưa sang người duyệt.

### Câu 13. Backend kiểm tra gì trước khi tin kết quả AI? Một số tiền đúng định dạng nhưng sai giá trị có bị phát hiện không?

**Trả lời**

**Một số tiền hợp lệ về định dạng vẫn có thể sai giá trị.** Backend kiểm tra mã tài liệu, trạng thái, các phần bắt buộc và yêu cầu `needs_review` đúng khi và chỉ khi `warnings` có phần tử. Nếu cấu trúc thông điệp sai, backend từ chối ngay. Với kết quả hợp lệ được tiếp nhận, backend lưu JSON gốc. Trường `found` phải có giá trị và bằng chứng, còn `absent` phải có giá trị null và danh sách bằng chứng rỗng. Lỗi khi chuyển đổi trường được ghi nhận để chuyển sang `REVIEW_REQUIRED`.

Tiền dùng `BigDecimal` với cột `decimal(18,2)` và không tự làm tròn để ép vừa cột. Điểm `overall_confidence` được kiểm tra trong khoảng 0–1 và lưu lại, nhưng chưa có ngưỡng điểm thấp tự động buộc duyệt. Số lượng lưu bằng `Float` có thể sai lệch khi biểu diễn số lẻ. Nếu dùng số lượng để đối soát tiền, em sẽ chuyển sang kiểu thập phân với độ chính xác phù hợp.

Ví dụ 2 sản phẩm giá 50.000 đồng nhưng AI đọc thành tiền 10.000 đồng. Cả ba số đều hợp lệ nên lỗi có thể lọt qua. Em đề xuất kiểm tra số lượng nhân đơn giá và tổng các dòng so với tổng phải trả, có xét giảm giá, thuế và làm tròn. Khi thiếu dữ liệu để giải thích chênh lệch, hệ thống nên yêu cầu đối chiếu bản gốc.

**Vì sao hỏi:** Kiểm tra nhóm hiểu ranh giới giữa kiểm tra cú pháp và kiểm tra ngữ nghĩa.

**Đáp án kỳ vọng:**

- Đã có kiểm tra cấu trúc, và tính nhất quán `status`/`value`/`evidence` của từng trường.
- Đã có ràng buộc `needs_review` phải khớp với `warnings`.
- Tiền được lưu `decimal(18,2)` và không làm tròn ngầm.
- Lỗi ánh xạ không làm mất dữ liệu mà chuyển tài liệu sang `REVIEW_REQUIRED`, và luôn lưu JSON gốc.
- Chưa có đối chiếu số học: tổng các dòng với tổng tiền, số lượng nhân đơn giá với thành tiền.
- `overall_confidence` được lưu nhưng không dùng để quyết định review.
- Câu hỏi phụ nên đặt: vì sao số lượng lưu kiểu `Float` trong khi tiền dùng `BigDecimal`?

## D. Nghiệp vụ, báo cáo và phân quyền

### Câu 14. Hai người cùng sửa một hóa đơn thì sao? Sau khi duyệt, có biết ai đã sửa trường nào từ giá trị nào không?

**Trả lời**

Khi hai người cùng mở phiên bản 5, người lưu trước làm phiên bản tăng lên. Người còn lại gửi phiên bản 5 sẽ gặp lỗi xung đột và cần tải lại dữ liệu để đối chiếu. Backend kiểm tra phiên bản trong yêu cầu và dùng `@Version` của JPA để phát hiện cả trường hợp dữ liệu thay đổi giữa lúc kiểm tra và lúc ghi.

Sau khi duyệt, `raw_json` giúp so kết quả AI với giá trị hiện tại. Nếu AI đọc 100.000, người thứ nhất sửa thành 110.000 rồi người thứ hai sửa thành 120.000, hai đầu dữ liệu đó không cho biết ai đã nhập 110.000. Đã có `AuditLogEntity` nhưng chưa thấy luồng ghi lịch sử từng thay đổi. Em sẽ lưu mã hóa đơn, phiên bản, người thao tác, thời điểm, trường thay đổi, giá trị trước và sau trong cùng giao dịch cập nhật. Như vậy lần lưu thất bại cũng không tạo lịch sử sửa thành công.

**Vì sao hỏi:** Dữ liệu tài chính cần truy vết.

**Đáp án kỳ vọng:**

- Sửa đồng thời được chặn bằng khóa lạc quan (`@Version` trên hóa đơn, trả lỗi xung đột).
- Kết quả gốc của AI vẫn còn trong `raw_json` để đối chiếu.
- **[Điểm yếu thật]** Không có lịch sử chỉnh sửa. `AuditLogEntity` được khai báo nhưng không nơi nào ghi vào.
- Hệ quả: không biết ai sửa gì, và sửa lần hai sẽ đè mất lần một.

### Câu 15. Bảng thống kê chi tiêu cộng tổng tiền thế nào khi có hóa đơn USD lẫn VND? Vì sao quản lý chỉ thấy số liệu của chính mình ở đây?

**Trả lời**

Nếu có một hóa đơn 100 USD và một hóa đơn 200.000 VND, dashboard hiện có thể trả về **200.100**. Con số này không có đơn vị tiền tệ hợp lệ. Truy vấn chưa lấy loại tiền và service cộng các giá trị trong bộ nhớ Java. Chỉ hóa đơn ở trạng thái `EXTRACT_SUCCESS` được cộng vào chi tiêu. Hóa đơn chờ duyệt được đếm riêng.

Dashboard lọc theo `uploadedById` của người đang đăng nhập, kể cả quản lý. Kiểm thử repository còn yêu cầu truy vấn giữ điều kiện này. Vì vậy có thể xác nhận đây là thống kê cá nhân trong phiên bản hiện tại. Danh sách và chức năng xuất hóa đơn cho quản lý có phạm vi rộng hơn. Em chưa có căn cứ để nói thống kê cá nhân đáp ứng nhu cầu xem chi tiêu toàn đơn vị.

Em sẽ tách tổng theo loại tiền bằng `GROUP BY` tại cơ sở dữ liệu và ghi rõ phạm vi trên giao diện. Ví dụ trên phải hiển thị riêng 100 USD và 200.000 VND. Muốn có một tổng quy đổi cần thống nhất đồng tiền báo cáo, nguồn tỷ giá, ngày áp dụng và quy tắc làm tròn. Nếu cần báo cáo toàn đơn vị, nên bổ sung lựa chọn phạm vi có kiểm tra quyền quản lý.

**Vì sao hỏi:** Một con số tổng sai làm hỏng toàn bộ giá trị báo cáo.

**Đáp án kỳ vọng:**

- **[Điểm yếu thật]** Truy vấn dashboard không lấy trường tiền tệ. Hóa đơn khác loại tiền bị cộng thẳng vào nhau. Xem [SpendingDashboardRepository.java](src/main/java/org/involens_be/repository/SpendingDashboardRepository.java).
- Dashboard chỉ tính tài liệu của người gọi, kể cả với quản lý. Danh sách hóa đơn và xuất file thì quản lý thấy toàn bộ. Nhóm cần giải thích đây là yêu cầu hay thiếu sót.
- Phép tổng hợp chạy trong bộ nhớ Java, không dùng `GROUP BY` ở cơ sở dữ liệu.
- Điểm đúng: chỉ hóa đơn `EXTRACT_SUCCESS` được tính vào chi tiêu. Hóa đơn chờ duyệt chỉ được đếm.

### Câu 16. Mô hình phân quyền gồm những gì? Hai công ty dùng chung hệ thống thì dữ liệu có tách biệt không?

**Trả lời**

Hệ thống có hai vai trò. `EMPLOYEE` làm việc với tài liệu do mình tải lên. `MANAGER` có thể xem tài liệu của các nhân viên và quản lý tài khoản. Hệ thống chặn việc hạ quyền hoặc vô hiệu hóa quản lý đang hoạt động cuối cùng để tránh mất quyền quản trị. Một số chức năng như dashboard vẫn lọc theo cá nhân.

Hiện chưa có mã tổ chức để giới hạn phạm vi quản lý giữa hai công ty. Nếu dùng chung một hệ thống, quản lý công ty A có thể thấy chứng từ công ty B. Với phiên bản này, em sẽ triển khai riêng từng công ty và tách dữ liệu lưu trữ. Nếu muốn dùng chung, cần gắn tổ chức vào tài khoản và dữ liệu, giới hạn cả truy vấn, xuất file và thông báo theo tổ chức. Các kiểm tra vai trò hiện nằm ở nhiều service nên dễ bỏ sót khi thêm chức năng. Em sẽ bổ sung kiểm thử truy cập chéo cho từng thao tác đọc và ghi.

**Vì sao hỏi:** Xác định phạm vi triển khai thật.

**Đáp án kỳ vọng:**

- Có hai vai trò: `EMPLOYEE` chỉ thấy tài liệu của mình, `MANAGER` thấy tất cả và quản lý tài khoản.
- Có ràng buộc không được vô hiệu hóa quản lý cuối cùng.
- Không có khái niệm tổ chức, nên hệ thống là đơn tổ chức. Mỗi công ty cần một bản triển khai riêng.
- Việc kiểm tra vai trò nằm rải trong tầng service (`role == MANAGER`). Sinh viên nên nêu được rủi ro quên kiểm tra khi thêm chức năng mới.

## E. Bảo mật

### Câu 17. Em nói dùng JWT stateless, nhưng mỗi request lại truy vấn cơ sở dữ liệu để kiểm tra token. Vậy còn stateless không? Refresh token bị đánh cắp thì sao?

**Trả lời**

API không lưu phiên đăng nhập HTTP phía máy chủ. Mỗi yêu cầu gửi lại JWT, nhưng quyết định chấp nhận JWT còn phụ thuộc vào dữ liệu hiện tại. `AccountTokenValidator` đọc tài khoản và kiểm tra trạng thái hoạt động, email, vai trò và `tokenVersion`. Nhờ vậy, khi khóa tài khoản, đổi quyền hoặc tăng phiên bản token sau đổi mật khẩu, token cũ bị từ chối ngay ở yêu cầu tiếp theo. Đổi lại, mỗi lần xác thực cần thêm truy vấn và có thể bị từ chối khi không đọc được cơ sở dữ liệu.

Refresh token được sinh từ 32 byte ngẫu nhiên, tương đương 256 bit. Backend lưu bản băm và khóa bản ghi khi đổi token. Sau lần đổi thành công, token cũ bị thu hồi và người dùng nhận token mới. Nếu kẻ lấy cắp dùng trước, họ có thể nhận cặp token mới. Khi chủ tài khoản dùng lại token cũ, hệ thống chỉ từ chối, chưa vô hiệu hóa toàn bộ chuỗi token kế tiếp. Em đề xuất theo dõi các lần xoay vòng theo phiên, thu hồi chuỗi liên quan khi phát hiện dùng lại và yêu cầu đăng nhập lại.

**Vì sao hỏi:** Kiểm tra hiểu bản chất thay vì thuộc thuật ngữ.

**Đáp án kỳ vọng:**

- Thừa nhận đây là đánh đổi có chủ đích: [AccountTokenValidator.java](src/main/java/org/involens_be/config/AccountTokenValidator.java) kiểm tra trạng thái tài khoản, vai trò và `tokenVersion` ở mỗi request.
- Lợi ích: khóa tài khoản, đổi vai trò, đổi mật khẩu có hiệu lực ngay.
- Chi phí: thêm một truy vấn mỗi request.
- Refresh token là chuỗi ngẫu nhiên 256 bit, chỉ lưu bản băm, và xoay vòng một lần dùng.
- Giới hạn: khi token đã thu hồi bị dùng lại, hệ thống chỉ từ chối. Nó không thu hồi cả chuỗi phiên để phát hiện đánh cắp.

### Câu 18. Hệ thống xác định một file là PDF hay ảnh bằng cách nào? Kẻ tấn công đổi đuôi file thì sao? Ngoài upload, bề mặt tấn công còn gì?

**Trả lời**

Backend đối chiếu phần mở rộng với MIME do client khai báo. Nếu chỉ đổi đuôi mà MIME không tương ứng thì file bị từ chối. Nếu cả hai cùng khai báo sai nhưng khớp nhau, file vẫn có thể qua bước này. Backend chưa đọc chữ ký nội dung. Giới hạn nghiệp vụ là 5 MB mỗi file, giới hạn multipart là 50 MB mỗi yêu cầu. Khóa object dùng UUID giúp tránh dùng đường dẫn do người dùng cung cấp. URL ký sẵn giới hạn thời gian tải nhưng ai có URL còn hạn vẫn có thể dùng nó.

Em sẽ kiểm tra chữ ký, thử giải mã an toàn, giới hạn số trang PDF, số điểm ảnh và tài nguyên xử lý để tránh file nhỏ nhưng tốn nhiều bộ nhớ. Ngoài upload, cần kiểm tra quyền tải file, đăng ký WebSocket và quyền truy cập dịch vụ nội bộ. Docker Compose ánh xạ cổng PostgreSQL, RabbitMQ và MinIO ra máy chủ. Swagger được phép truy cập công khai và origin mặc định là HTTP trên localhost. Mức độ truy cập từ Internet còn tùy cấu hình mạng thực tế.

Khi triển khai, em sẽ giới hạn cổng hạ tầng trong mạng riêng, bảo vệ trang quản trị và Swagger, dùng HTTPS/WSS và chỉ cho phép origin cần thiết. Em chưa có bằng chứng để khẳng định môi trường triển khai thực tế đã áp dụng đủ các biện pháp này.

**Vì sao hỏi:** File do người dùng tải lên là đầu vào không tin cậy đi thẳng vào thư viện xử lý và dịch vụ AI.

**Đáp án kỳ vọng:**

- **[Điểm yếu thật]** Chỉ kiểm tra đuôi file và MIME do client khai báo, không đọc chữ ký nội dung. Xem hàm `isSupported` trong [DocumentUploadService.java](src/main/java/org/involens_be/service/DocumentUploadService.java).
- Giảm nhẹ: giới hạn 5MB mỗi file, tên object là UUID nên không có path traversal, URL tải file có chữ ký và thời hạn.
- Cấu hình triển khai: `docker-compose.yml` mở cổng PostgreSQL, RabbitMQ, MinIO ra ngoài, Swagger công khai, và origin mặc định là HTTP không TLS.
- Sinh viên cần nói rõ đó là cấu hình phát triển, hay nhóm đã siết lại khi triển khai thật.

## F. Kiểm thử và vận hành

### Câu 19. Nhóm có khoảng 320 ca kiểm thử. Chúng kiểm tra tầng nào? Các cơ chế khóa đồng thời được kiểm chứng bằng cách nào?

**Trả lời**

Trong `src/test` có **320 phương thức gắn `@Test`**, ngoài ra còn có kiểm thử tham số chạy nhiều bộ đầu vào. Kiểm thử service chủ yếu dùng mock để kiểm tra nhánh nghiệp vụ, chuyển trạng thái và xử lý lỗi. Kiểm thử controller kiểm tra yêu cầu, phản hồi và ánh xạ lỗi. Hai bài kiểm thử repository về chi tiêu và báo cáo nhà cung cấp dựng metadata Hibernate rồi tạo truy vấn HQL với dialect PostgreSQL. Chúng không thực thi truy vấn trên PostgreSQL thật. Bài `contextLoads` kiểm tra khả năng khởi tạo ứng dụng.

Em chưa thấy bài kiểm thử mở hai giao dịch PostgreSQL thật để chứng minh cơ chế khóa, bài chạy trọn luồng từ upload qua RabbitMQ và AI về backend, hay báo cáo thử tải 1.000 hóa đơn. Đánh giá 136 ảnh ở câu 2 chỉ đo phần trích xuất. Mock có thể xác nhận chương trình gọi hàm khóa nhưng không chứng minh giao dịch thứ hai thực sự phải chờ.

Để kiểm chứng, em sẽ đồng bộ thời điểm bắt đầu của hai giao dịch độc lập trên PostgreSQL, lần lượt thử cùng người tải cùng file, hai kết quả cùng tài liệu và hai yêu cầu sửa cùng phiên bản. Sau commit, cần kiểm tra chỉ một file được chấp nhận, chỉ một hóa đơn được tạo và lần sửa cũ bị từ chối. Sau đó chạy cả luồng với 1.000 tài liệu, thử dừng rồi khởi động lại AI. Em sẽ đo thời gian đến trạng thái cuối ở trung vị và phân vị 95, độ dài hàng đợi, tỷ lệ lỗi, số thông điệp vào DLQ và số tài liệu còn kẹt.

**Vì sao hỏi:** Số lượng test không nói lên chất lượng.

**Đáp án kỳ vọng:**

- Phân loại rõ: test đơn vị dùng mock, test controller, test repository.
- Nói thật test nào chạy trên PostgreSQL thật. Advisory lock và truy vấn native không kiểm chứng được bằng mock.
- Trả lời được đã có test hai request đồng thời hay chưa.
- Trả lời được đã có test đầu-cuối qua RabbitMQ và dịch vụ AI, và thử tải (ví dụ 1.000 hóa đơn) hay chưa.
- Chưa có thì nói chưa có, kèm kế hoạch đo: thời gian xử lý, độ dài hàng đợi, tỷ lệ lỗi.

### Câu 20. Lược đồ cơ sở dữ liệu được quản lý ra sao khi nâng cấp? Chạy hai bản backend song song thì cái gì hỏng?

**Trả lời**

Cần phân biệt hai cách khởi động. Trong `application.properties`, `spring.jpa.hibernate.ddl-auto` lấy biến môi trường và mặc định là `none`. Trong `docker-compose.yml`, biến đó được đặt thành `update`. Khi chạy theo Compose, Hibernate có thể cập nhật lược đồ lúc khởi động. Cách này tiện khi phát triển nhưng thiếu lịch sử thay đổi có phiên bản, không thể tự hiểu ý định đổi tên cột và không cung cấp quy trình hoàn tác đáng tin cậy.

Em sẽ đưa thay đổi lược đồ vào các migration có phiên bản bằng Flyway hoặc Liquibase. Ví dụ khi đổi tên cột, có thể thêm cột mới, chuyển dữ liệu, cho hai phiên bản ứng dụng cùng hoạt động trong giai đoạn chuyển tiếp và chỉ xóa cột cũ khi không còn phiên bản nào cần nó. Cần sao lưu PostgreSQL và MinIO, thử phục hồi rồi đối chiếu bản ghi với file trước khi nâng cấp thật.

Khi chạy hai bản backend, API dùng JWT, khóa chung ở PostgreSQL và hàng đợi hỗ trợ nhiều consumer. Điểm vướng là WebSocket. Nếu người dùng kết nối vào A nhưng B nhận kết quả AI, B có thể ghi dữ liệu thành công mà giao diện ở A không nhận thông báo vì simple broker và phiên kết nối nằm trong bộ nhớ từng tiến trình. Chỉ giữ kết nối người dùng ở A vẫn không bảo đảm B chuyển sự kiện sang A.

Em sẽ phân phối sự kiện đến các bản backend qua kênh dùng chung và để giao diện đọc lại trạng thái khi kết nối lại. Actuator hiện chỉ công khai endpoint `health`. Khi vận hành cần theo dõi thêm thời gian xử lý, hàng đợi, DLQ, số tài liệu quá hạn và lỗi gửi thông báo.

**Vì sao hỏi:** Câu chốt về khả năng vận hành và mở rộng.

**Đáp án kỳ vọng:**

- Lược đồ dùng `ddl-auto=update`: tiện khi phát triển nhưng không có lịch sử thay đổi. Nó không xử lý được đổi tên hay xóa cột, và không rollback được.
- Hướng đúng: dùng công cụ migration như Flyway hoặc Liquibase.
- Mở rộng ngang: WebSocket dùng simple broker trong bộ nhớ và phiên lưu trong bộ nhớ. Người dùng nối vào bản A sẽ không nhận thông báo phát từ bản B.
- Phần đã sẵn sàng nhân bản: API không trạng thái, khóa đặt ở PostgreSQL, hàng đợi cho phép nhiều consumer.
- Nên nói thêm về sao lưu dữ liệu PostgreSQL/MinIO và giám sát. Actuator hiện chỉ mở endpoint health.

## Gợi ý sử dụng

Nếu chỉ có 10–15 phút, nên hỏi 7 câu theo thứ tự: 2, 3, 7, 9, 12, 15, 17. Chúng phủ đủ ba trục: giá trị thực nghiệm, độ tin cậy hệ thống, và tính đúng của số liệu. Mỗi câu đều có lớp hỏi sâu để phân biệt sinh viên tự làm với sinh viên chỉ nắm bề mặt.

---

**Lưu ý:** Các nhận định về mã nguồn dựa trên khảo sát backend tại thời điểm soạn (17/12/2026). Cần đối chiếu lại nếu mã nguồn thay đổi, và đối chiếu với đề cương, frontend, dịch vụ AI trước khi dùng trong buổi bảo vệ.
