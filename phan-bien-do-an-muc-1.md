# Phản biện Involens – Mục 1. Bài toán và giá trị của đồ án

Các phần **Trả lời** và **Đáp** dùng để luyện nói trước hội đồng. Phần chuẩn bị cuối tài liệu liệt kê những thông tin cần đối chiếu với đề cương, mã nguồn AI và kết quả thực nghiệm của nhóm.

## Câu 1. Em hãy trình bày bài toán mà Involens giải quyết trong vòng một phút.

**Trả lời**

Thưa thầy cô, giả sử cuối tháng người quản lý muốn biết nhóm đã chi bao nhiêu cho từng nhà cung cấp. Nếu hóa đơn chỉ được lưu dưới dạng ảnh hoặc PDF, nhân viên phải mở từng tệp, đọc thông tin, nhập vào bảng tính rồi mới tổng hợp được. Chỉ cần nhập thừa một chữ số ở tổng tiền, báo cáo có thể sai đáng kể.

Nhóm em xây dựng Involens để hỗ trợ quy trình này. Người dùng tải hóa đơn lên, hệ thống dùng AI để trích xuất các trường như ngày, nhà cung cấp, tổng tiền và các dòng hàng. Người dùng có thể kiểm tra, chỉnh sửa dữ liệu rồi khai thác qua thống kê và báo cáo. Mục tiêu của nhóm em là giảm thao tác nhập lại và giúp người dùng đối chiếu số liệu với chứng từ gốc.

**Thầy cô hỏi thêm** — Kết quả cuối cùng người dùng cần là gì?

**Đáp** — Với ví dụ trên, người quản lý cần biết tổng chi theo nhà cung cấp trong tháng. Nếu thấy một khoản bất thường, người dùng cần tìm được hóa đơn liên quan để kiểm tra số tiền.

## Câu 2. Đối tượng sử dụng chính của hệ thống là ai? Cá nhân, hộ kinh doanh hay doanh nghiệp?

**Trả lời**

Thưa thầy cô, xét theo hai vai trò nhân viên và quản lý trong hệ thống, tình huống sử dụng mà em có thể minh họa rõ nhất là một đơn vị có người phụ trách nhập hóa đơn và người theo dõi chi tiêu. Nhân viên cần giảm thao tác nhập lại từng dòng hàng. Người quản lý cần xem số liệu tổng hợp để biết khoản chi tập trung ở đâu.

Hộ kinh doanh hoặc doanh nghiệp có cách phân công như vậy đều có thể gặp bài toán này. Để xác định phân khúc chính mà nhóm đã khảo sát, em cần căn cứ vào đối tượng được xác định trong đề cương và hồ sơ khảo sát.

**Thầy cô hỏi thêm** — Một cá nhân có vài hóa đơn mỗi tháng có cần Involens không?

**Đáp** — Với số lượng ít và nhu cầu chỉ là lưu ảnh, lợi ích có thể khá nhỏ. Giá trị của việc trích xuất thể hiện rõ hơn khi người dùng thường xuyên phải nhập nhiều dòng hàng hoặc tổng hợp chi tiêu theo kỳ.

## Câu 3. Quy trình xử lý hóa đơn trước khi có hệ thống của em diễn ra như thế nào?

**Trả lời**

Thưa thầy cô, em xin mô tả quy trình thủ công dùng làm mốc so sánh. Nhân viên nhận ảnh hoặc PDF, mở từng hóa đơn, xác định ngày, nhà cung cấp và số tiền rồi nhập vào bảng tính. Nếu cần báo cáo theo mặt hàng, nhân viên còn phải nhập từng dòng sản phẩm. Cuối kỳ, người phụ trách kiểm tra dữ liệu, nhóm các khoản chi và tính tổng. Khi tổng tiền có dấu hiệu bất thường, họ phải tìm lại tệp gốc để đối chiếu.

Hai công đoạn nhóm em muốn cải thiện là nhập lại thông tin đã có trên chứng từ và tổng hợp lại dữ liệu mỗi khi cần báo cáo.

**Thầy cô hỏi thêm** — Em đã quan sát quy trình này tại đơn vị nào?

**Đáp** — Quy trình em vừa mô tả là tình huống tham chiếu để so sánh hai cách làm. Để kết luận một đơn vị cụ thể đang làm như vậy, em cần trình bày được đối tượng khảo sát, cách thu thập thông tin và kết quả ghi nhận tại đơn vị đó.

## Câu 4. Hiện nay đã có nhiều phần mềm quản lý hóa đơn và kế toán. Tại sao người dùng phải sử dụng Involens?

**Trả lời**

Thưa thầy cô, em sẽ xem người dùng đang gặp khó khăn ở bước nào. Nếu họ nhận nhiều ảnh hóa đơn và phải nhập từng dòng vào bảng tính để theo dõi chi tiêu, Involens cho phép họ tải tệp lên, kiểm tra dữ liệu được điền sẵn và dùng lại dữ liệu đó cho báo cáo theo nhà cung cấp hoặc mặt hàng.

Nếu phần mềm họ đang dùng đã đáp ứng tốt quy trình này, nhóm em chưa có cơ sở khuyên họ chuyển đổi. Để thuyết phục người dùng, nhóm cần so sánh thời gian xử lý, số lỗi còn lại và chi phí trên cùng một tập hóa đơn.

**Thầy cô hỏi thêm** — Nếu doanh nghiệp đã có dữ liệu hóa đơn điện tử dạng XML thì sao?

**Đáp** — Nếu XML đã chứa đủ các trường cần dùng và có thể đọc trực tiếp, em sẽ ưu tiên khai thác dữ liệu đó để tránh phát sinh lỗi nhận dạng. Tình huống thể hiện rõ giá trị của luồng AI trong đồ án là khi người dùng chỉ có ảnh hoặc bản quét.

## Câu 5. Điểm mới và đóng góp của nhóm em là gì?

**Trả lời**

Thưa thầy cô, đóng góp kỹ thuật mà nhóm em có thể trình bày qua backend là cách tổ chức quy trình từ khi nhận tài liệu đến khi có dữ liệu phục vụ báo cáo. Nhóm xây dựng logic kiểm tra tệp, theo dõi trạng thái xử lý, tiếp nhận kết quả AI, kiểm tra cấu trúc dữ liệu và hỗ trợ người dùng rà soát hóa đơn.

Ví dụ, khi nhận kết quả AI, backend kiểm tra trạng thái tài liệu và tính hợp lệ của các trường trước khi xử lý tiếp. Việc kiểm tra này giúp phát hiện một số kết quả sai định dạng. Một số tiền đúng định dạng vẫn có thể sai so với bản gốc, nên bước đối chiếu của người dùng vẫn quan trọng.

**Thầy cô hỏi thêm** — Điểm nào em có thể khẳng định là mới so với sản phẩm khác?

**Đáp** — Em có thể chứng minh phần kỹ thuật nhóm đã xây dựng bằng mã nguồn và demo. Để khẳng định tính mới so với sản phẩm khác, em cần chỉ ra sản phẩm đối chứng, tiêu chí so sánh và kết quả cụ thể. Việc tích hợp nhiều công nghệ tự nó chưa chứng minh được tính mới.

## Câu 6. Tại sao cần sử dụng AI để trích xuất hóa đơn? OCR truyền thống có giải quyết được không?

**Trả lời**

Thưa thầy cô, OCR có thể nhận dạng chữ và vị trí của chữ trên ảnh. Để lập báo cáo, hệ thống còn phải xác định ý nghĩa của từng giá trị. Ví dụ, cùng một hóa đơn có thể ghi tiền hàng 1.000.000 đồng, thuế 100.000 đồng và tổng thanh toán 1.100.000 đồng. Đọc đúng cả ba con số mới là bước đầu. Hệ thống còn phải đưa đúng số vào trường tổng thanh toán.

Với một mẫu hóa đơn cố định, OCR kết hợp quy tắc theo vị trí hoặc từ khóa có thể giải quyết tốt bài toán. Khi bố cục và cách ghi nhãn thay đổi, việc duy trì các quy tắc sẽ phức tạp hơn. Đó là lý do nhóm em lựa chọn hướng trích xuất bằng AI và cần đánh giá trên nhiều mẫu hóa đơn.

**Thầy cô hỏi thêm** — Bản thân OCR cũng có thể dùng AI, vậy em đang so sánh điều gì?

**Đáp** — Em so sánh hai cách tạo dữ liệu có cấu trúc. Một cách dùng kết quả OCR rồi áp dụng quy tắc do người lập trình viết. Cách còn lại dùng mô hình để xác định các trường cần lấy. Cả hai cần được đánh giá trên cùng đầu vào và cùng bộ đáp án chuẩn.

## Câu 7. Nếu AI vẫn cần con người kiểm tra lại dữ liệu thì hệ thống của em tiết kiệm được bao nhiêu thời gian?

**Trả lời**

Thưa thầy cô, phần có thể tiết kiệm là thời gian gõ lại những trường AI đã đọc đúng. Phần phát sinh là thời gian tải tệp, chờ xử lý, kiểm tra và sửa lỗi. Với hóa đơn mờ hoặc có nhiều dòng bị nhận sai, sửa kết quả có thể mất nhiều thời gian hơn nhập mới.

Để trả lời bằng con số, em cần đo từ lúc nhận hóa đơn đến lúc dữ liệu đã được kiểm tra xong ở cả hai cách. Em sẽ báo cáo riêng thời gian người dùng trực tiếp thao tác và tổng thời gian từ đầu đến cuối, vì trong lúc hệ thống xử lý người dùng có thể làm việc khác.

**Thầy cô hỏi thêm** — Em tính phần trăm tiết kiệm như thế nào?

**Đáp** — Em lấy thời gian nhập thủ công trừ thời gian dùng Involens, chia cho thời gian nhập thủ công rồi nhân 100%. Hai số đo phải cùng loại và cùng khối lượng công việc. Nếu kết quả âm, em sẽ báo cáo rằng Involens mất nhiều thời gian hơn trong tình huống đó.

## Câu 8. Em có số liệu nào chứng minh hệ thống của mình hiệu quả hơn phương pháp nhập liệu thủ công?

**Trả lời khi chưa có số liệu đối chứng đã xác minh**

Thưa thầy cô, hiện em chưa có đủ số liệu đối chứng để kết luận Involens nhanh hơn hoặc ít sai hơn bao nhiêu phần trăm. Bản demo cho thấy hệ thống thực hiện được quy trình. Để đo hiệu quả, em đề xuất cho người tham gia xử lý các hóa đơn có độ khó tương đương bằng cả hai cách. Sau đó em sẽ so sánh thời gian hoàn thành và số trường còn sai sau khi người dùng đã kiểm tra.

Em cũng sẽ thống kê riêng lỗi ở trường tổng thanh toán. Một lỗi ở trường này có thể làm sai đáng kể báo cáo dù phần lớn các trường khác đều chính xác.

**Thầy cô hỏi thêm** — Nếu người tham gia đã nhớ nội dung hóa đơn ở lần nhập thứ hai thì kết quả có đáng tin không?

**Đáp** — Em sẽ chia hóa đơn thành hai bộ A và B tương đương về số dòng, bố cục và chất lượng ảnh. Một nhóm nhập tay bộ A và dùng Involens cho bộ B. Nhóm còn lại làm ngược lại. Em cũng sẽ đổi thứ tự thực hiện giữa những người tham gia để giảm ảnh hưởng của việc quen thao tác.

## Câu 9. Nếu loại bỏ thành phần AI thì đồ án của em còn giá trị gì?

**Trả lời**

Thưa thầy cô, với dữ liệu hóa đơn đã được lưu, người dùng vẫn có nhu cầu tra cứu, xem thống kê chi tiêu và xuất báo cáo. Đây là giá trị của phần quản lý và khai thác dữ liệu. Với tài liệu mới, khi thiếu AI, hệ thống mất khả năng tự điền thông tin từ ảnh hoặc PDF.

Em cần phân biệt giá trị của các chức năng còn lại với khả năng vận hành trọn vẹn khi AI ngừng hoạt động. Muốn khẳng định người dùng vẫn có thể tạo hóa đơn mới từ đầu bằng tay, em phải chứng minh luồng đó trên hệ thống.

**Thầy cô hỏi thêm** — Nếu tắt AI ngay trong buổi bảo vệ, em sẽ demo gì?

**Đáp** — Em sẽ dùng các hóa đơn đã có dữ liệu để tra cứu, xem thống kê và xuất báo cáo. Sau đó em sẽ tải một tài liệu mới để chỉ ra bước nào phụ thuộc vào AI và trạng thái thực tế mà người dùng nhìn thấy.

## Câu 10. Trong toàn bộ đồ án, đâu là phần nhóm tự nghiên cứu, đâu là phần tích hợp công nghệ có sẵn?

**Trả lời**

Thưa thầy cô, ở phần backend, nhóm em xây dựng logic xử lý hóa đơn, kiểm tra tệp trùng theo nội dung, quản lý trạng thái tài liệu, tiếp nhận và kiểm tra kết quả trích xuất, tổ chức dữ liệu để thống kê và xuất báo cáo.

Nhóm dùng Spring Boot để xây dựng ứng dụng, PostgreSQL để lưu dữ liệu có cấu trúc, MinIO để lưu tệp và RabbitMQ để trao đổi yêu cầu và kết quả xử lý. Nhóm dùng WebSocket để cập nhật thông báo cho người dùng.

Riêng phần AI, mã backend cho thấy cách hệ thống tích hợp kết quả trích xuất. Để xác định đóng góp ở cấp độ mô hình, em cần trình bày riêng mô hình gốc, phần nhóm đã thực hiện và bằng chứng thực nghiệm tương ứng.

**Thầy cô hỏi thêm** — Em có thể mở mã nguồn để chứng minh phần nhóm tự xây dựng không?

**Đáp** — Em sẽ mở `DocumentUploadService.java` để trình bày cách kiểm tra tệp và phát hiện nội dung trùng, `ExtractionMessageService.java` để giải thích việc trao đổi thông điệp và thử lại, rồi mở `AiExtractionResultService.java` để minh họa cách kiểm tra kết quả AI. Em sẽ dùng một hóa đơn xuyên suốt để thầy cô thấy các phần này phối hợp với nhau.

---

## Chuẩn bị trước buổi bảo vệ

### Câu hỏi xoáy chung về hiệu quả

> Em nói hệ thống giúp tiết kiệm thời gian và giảm sai sót. Cụ thể là bao nhiêu phần trăm? Em thực hiện thí nghiệm như thế nào để đưa ra kết luận đó?

**Mẫu trả lời sau khi có kết quả đo**

Thưa thầy cô, nhóm em thực hiện thử nghiệm với **[số người]** người và **[số hóa đơn]** hóa đơn. Hai phương pháp yêu cầu nhập cùng các trường và đều kết thúc khi người dùng hoàn tất kiểm tra. Trung bình mỗi hóa đơn mất **[A] giây** khi nhập tay và **[B] giây** khi dùng Involens, tương ứng mức thay đổi **[kết quả]**. Sau khi đối chiếu với đáp án chuẩn, tỷ lệ trường còn sai lần lượt là **[C]%** và **[D]%**. Kết luận này giới hạn trong các loại hóa đơn và điều kiện nhóm đã thử nghiệm.

### Bảng ghi kết quả thực nghiệm cho câu 7 và 8

| Chỉ số | Nhập thủ công | Involens |
|---|---:|---:|
| Số lượt xử lý hóa đơn | [điền] | [điền] |
| Thời gian thao tác trung bình mỗi hóa đơn, tính bằng giây | [điền] | [điền] |
| Tổng thời gian trung bình mỗi hóa đơn, kể cả chờ, tính bằng giây | [điền] | [điền] |
| Số trường còn sai / tổng số trường cần nhập | [điền] | [điền] |
| Số hóa đơn sai tổng thanh toán / số hóa đơn đã kiểm tra | [điền] | [điền] |
| Số lượt không hoàn thành / tổng số lượt thử | [điền] | [điền] |

Chuẩn bị đáp án chuẩn bằng cách đối chiếu từng trường với hóa đơn gốc trước khi chấm. Ghi nhận cả lượt xử lý thất bại và nêu rõ cách tính thời gian cho các lượt đó. Nếu chưa có số liệu, dùng lời đáp ở câu 8 và bỏ qua mẫu có chỗ trống.

### Những thông tin cần xác nhận

- **Câu 2–3** — Đối tượng chính trong đề cương, đơn vị đã khảo sát nếu có và quy trình thực tế ghi nhận được.
- **Câu 4–5** — Tên sản phẩm đã so sánh, chức năng được đối chiếu và bằng chứng cho từng nhận định về điểm mới.
- **Câu 6 và 10** — Tên, phiên bản và nguồn mô hình AI, phần nhóm tự xây dựng, việc huấn luyện hoặc tinh chỉnh nếu có, cùng tài liệu chứng minh.
- **Câu 7–8** — Số người tham gia, số hóa đơn, cách chia bộ dữ liệu, kết quả đo và giới hạn của thử nghiệm.
- **Câu 9** — Kiểm tra trước khả năng tra cứu dữ liệu cũ và hành vi khi tải tài liệu mới trong môi trường thử nghiệm không có dịch vụ AI.
