# Câu hỏi và trả lời phản biện đồ án Involens

## 1. Bài toán và phạm vi

### Câu 1. Vấn đề cụ thể mà Involens giải quyết là gì? Ai gặp vấn đề đó và họ đang xử lý như thế nào?

**Trả lời:** Thưa thầy/cô, Involens hướng đến việc hỗ trợ người dùng quản lý và khai thác thông tin từ hóa đơn. Khi xử lý thủ công, người dùng phải xem từng hóa đơn, nhập lại dữ liệu và tổng hợp để báo cáo; các bước này tốn thời gian và dễ xảy ra sai sót. Hệ thống hỗ trợ lưu tài liệu, trích xuất thông tin và cho phép người dùng kiểm tra trước khi sử dụng dữ liệu.

### Câu 2. Tại sao cần trích xuất hóa đơn bằng AI thay vì nhập liệu thủ công hoặc dùng OCR thông thường?

**Trả lời:** Thưa thầy/cô, nhập thủ công cần nhiều thao tác khi số lượng hóa đơn tăng. OCR thông thường chủ yếu nhận diện chữ, còn bài toán của đồ án cần đưa nội dung đó về các trường có ý nghĩa như ngày, nhà cung cấp và tổng tiền. Nhóm sử dụng AI để hỗ trợ bước trích xuất thông tin có cấu trúc; tuy nhiên, kết quả vẫn cần được kiểm tra vì AI có thể nhận sai.

### Câu 3. Điểm mới hoặc đóng góp chính của đồ án là gì? Phần nào do nhóm tự xây dựng, phần nào sử dụng công cụ hoặc mô hình có sẵn?

**Trả lời:** Thưa thầy/cô, đóng góp của đồ án là xây dựng quy trình kết nối việc tải hóa đơn, xử lý trích xuất, kiểm tra kết quả và khai thác dữ liệu qua thống kê, xuất báo cáo. Phần backend tích hợp các công cụ như PostgreSQL, RabbitMQ và MinIO. **[Nhóm cần bổ sung chính xác phần tự xây dựng, mô hình AI và dịch vụ bên ngoài đã sử dụng; không khẳng định tự huấn luyện nếu không thực hiện.]**

### Câu 4. Đối tượng sử dụng là cá nhân hay doanh nghiệp? Phạm vi dữ liệu mà mỗi người được xem là gì?

**Trả lời:** Thưa thầy/cô, hệ thống hiện có hai vai trò là nhân viên và quản lý; dữ liệu được truy cập theo tài khoản và quyền tương ứng. **[Nhóm cần xác nhận đối tượng chính theo đề cương và bổ sung chính xác phạm vi xem, sửa dữ liệu của từng vai trò sau khi đối chiếu triển khai.]**

### Câu 5. Nhóm đã đặt ra những yêu cầu chức năng và phi chức năng nào? Làm thế nào để biết một yêu cầu đã được đáp ứng?

**Trả lời:** Thưa thầy/cô, các chức năng chính gồm quản lý tài khoản, tải hóa đơn, trích xuất và kiểm tra thông tin, xem thống kê và xuất dữ liệu. Các yêu cầu phi chức năng cần được xác định theo đề cương, chẳng hạn bảo mật, hiệu năng và khả năng xử lý lỗi. Nhóm kiểm chứng từng yêu cầu bằng các trường hợp kiểm thử và kết quả đo tương ứng. **[Bổ sung chỉ tiêu và kết quả thực tế đã được nhóm xác nhận.]**

### Câu 6. Những chức năng nào nằm ngoài phạm vi đồ án? Tại sao nhóm không thực hiện?

**Trả lời:** Thưa thầy/cô, nhóm giới hạn phạm vi để tập trung hoàn thiện quy trình xử lý hóa đơn và đánh giá kết quả trong thời gian thực hiện đồ án. **[Liệt kê các chức năng thực sự nằm ngoài đề cương của nhóm và lý do; không mặc định một chức năng là ngoài phạm vi khi chưa đối chiếu yêu cầu.]**

### Câu hỏi theo sau. Nếu AI trích xuất không chính xác hoàn toàn, hệ thống vẫn đem lại giá trị gì so với nhập thủ công?

**Trả lời:** Thưa thầy/cô, hệ thống tạo trước dữ liệu để người dùng kiểm tra và chỉnh sửa, đồng thời lưu trữ, tìm kiếm và tổng hợp hóa đơn tại một nơi. AI hỗ trợ giảm thao tác nhập lại, nhưng mức tiết kiệm thực tế cần được chứng minh bằng thử nghiệm; nhóm không xem kết quả AI là luôn chính xác.

## 2. Luồng nghiệp vụ

### Câu 7. Hãy mô tả toàn bộ hành trình của một hóa đơn từ lúc người dùng tải lên đến lúc có thể xuất báo cáo.

**Trả lời:** Thưa thầy/cô, người dùng đăng nhập và tải tài liệu lên. Backend kiểm tra, lưu file vào MinIO và gửi yêu cầu trích xuất qua RabbitMQ. Khi nhận kết quả AI, backend lưu dữ liệu và trạng thái; người dùng có thể xem, kiểm tra hoặc chỉnh sửa kết quả. Sau đó, dữ liệu hóa đơn được khai thác qua danh sách, thống kê và chức năng xuất CSV hoặc Excel theo điều kiện lọc.

### Câu 8. Trong mỗi bước, trạng thái của tài liệu thay đổi như thế nào? Ai hoặc thành phần nào quyết định chuyển trạng thái?

**Trả lời:** Thưa thầy/cô, sau khi tải thành công tài liệu ở trạng thái `UPLOADED`. Backend chuyển sang `PROCESSING` khi gửi yêu cầu trích xuất thành công, hoặc `PENDING_FAILURE` nếu gửi thất bại. Khi nhận kết quả, backend cập nhật thành `EXTRACT_SUCCESS`, `REVIEW_REQUIRED` hoặc `EXTRACT_FAILED` theo kết quả xử lý; trường hợp tải lên thất bại có `UPLOADED_FAILED`. Việc cập nhật trạng thái do backend thực hiện dựa trên kết quả của từng bước.

### Câu 9. Khi nào một hóa đơn cần được con người kiểm tra? Khi nào có thể xem là hoàn tất?

**Trả lời:** Thưa thầy/cô, khi kết quả trích xuất cần kiểm tra, backend đặt tài liệu ở trạng thái `REVIEW_REQUIRED` và tạo tác vụ review. Khi người dùng xác nhận kết quả, tác vụ review được cập nhật hoàn thành. Với kết quả không yêu cầu kiểm tra, tài liệu có thể ở trạng thái `EXTRACT_SUCCESS`. **[Nhóm cần đối chiếu quy tắc nghiệp vụ và điều kiện xác nhận cụ thể trước khi trình bày như tiêu chí hoàn tất của đồ án.]**

### Câu 10. Người dùng sửa dữ liệu AI trích xuất ở đâu? Hệ thống lưu kết quả gốc của AI và kết quả đã sửa như thế nào?

**Trả lời:** Thưa thầy/cô, người dùng xem và sửa kết quả thông qua chức năng kết quả trích xuất của tài liệu. Backend lưu nội dung JSON gốc từ AI, đồng thời cập nhật dữ liệu hóa đơn theo nội dung được chỉnh sửa. **[Nhóm cần đối chiếu giao diện và kiểm tra phạm vi lưu lịch sử chỉnh sửa trước khi trình diễn.]**

### Câu 11. Nếu người dùng tải cùng một hóa đơn hai lần, hệ thống xử lý ra sao? Đây có phải là yêu cầu bắt buộc của đề tài không?

**Trả lời:** Thưa thầy/cô, backend kiểm tra nội dung file bằng checksum. Nếu cùng người tải lên gửi lại file có nội dung trùng với tài liệu đang hoạt động đã tải thành công, hoặc trùng trong cùng một lần tải, file đó bị đánh dấu lỗi trùng. Cách này phát hiện file có nội dung trùng; chưa đủ để khẳng định phát hiện mọi hóa đơn trùng khi nội dung file khác nhau. **[Nhóm cần xác nhận yêu cầu chống trùng trong đề cương.]**

### Câu 12. Nếu dữ liệu trên hóa đơn thiếu hoặc không đọc được, hệ thống có cho phép lưu và duyệt không?

**Trả lời:** Thưa thầy/cô, kết quả thiếu hoặc gặp vấn đề khi ánh xạ có thể cần người dùng kiểm tra; hệ thống có lưu kết quả gốc để phục vụ đối chiếu. Điều kiện cụ thể để cho phép lưu và xác nhận phụ thuộc vào từng trường và quy tắc kiểm tra hiện hành. **[Nhóm cần đối chiếu và thử các trường hợp thiếu dữ liệu trước khi khẳng định chính xác trường nào được phép bỏ trống.]**

## 3. Kiến trúc và công nghệ

### Câu 13. Hãy vẽ kiến trúc tổng thể và giải thích vai trò của frontend, backend, dịch vụ AI, PostgreSQL, RabbitMQ và MinIO.

**Trả lời:** Thưa thầy/cô, frontend cung cấp giao diện; backend xử lý API, nghiệp vụ và phân quyền. PostgreSQL lưu dữ liệu có cấu trúc, MinIO lưu file hóa đơn, RabbitMQ trung chuyển yêu cầu và kết quả trích xuất, còn dịch vụ AI xử lý nội dung hóa đơn. Backend cũng dùng WebSocket để thông báo thay đổi trạng thái cho frontend.

### Câu 14. Tại sao nhóm sử dụng RabbitMQ cho tác vụ AI? Nếu gọi AI trực tiếp bằng HTTP thì có ưu điểm và hạn chế gì?

**Trả lời:** Thưa thầy/cô, xử lý AI có thể mất thời gian nên nhóm dùng RabbitMQ để tách việc nhận yêu cầu khỏi việc xử lý, giúp backend không phải giữ kết nối chờ AI hoàn tất. Gọi HTTP trực tiếp đơn giản hơn cho luồng đồng bộ, nhưng phải tính đến thời gian chờ và ảnh hưởng khi AI chậm hoặc không khả dụng. Hàng đợi cũng làm phát sinh yêu cầu quản lý lỗi, gửi lại và thông điệp trùng.

### Câu 15. Tại sao lưu file trong MinIO và dữ liệu nghiệp vụ trong PostgreSQL?

**Trả lời:** Thưa thầy/cô, MinIO phù hợp để lưu và truy xuất file, còn PostgreSQL phục vụ lưu dữ liệu có cấu trúc, quan hệ và truy vấn nghiệp vụ. Backend lưu thông tin tham chiếu đến file để liên kết hóa đơn với dữ liệu trích xuất.

### Câu 16. Vì sao hệ thống cần WebSocket? Nếu WebSocket mất kết nối thì giao diện lấy lại trạng thái bằng cách nào?

**Trả lời:** Thưa thầy/cô, WebSocket giúp backend đẩy thay đổi trạng thái tài liệu xuống giao diện mà không phải liên tục hỏi API. Khi kết nối lại, frontend cần subscribe lại và gọi API lấy dữ liệu mới nhất, vì backend không phát lại các sự kiện đã bỏ lỡ. **[Nhóm cần xác nhận frontend đã thực hiện đầy đủ bước này.]**

### Câu 17. Những thành phần nào có thể triển khai độc lập? Khi một thành phần bị lỗi, các phần khác bị ảnh hưởng thế nào?

**Trả lời:** Thưa thầy/cô, backend, database, lưu trữ file và hàng đợi được tổ chức thành các dịch vụ riêng; dịch vụ AI giao tiếp qua hàng đợi. Lỗi tại một dịch vụ sẽ ảnh hưởng đến chức năng phụ thuộc vào nó: chẳng hạn AI không hoạt động thì không có kết quả trích xuất mới. Mức độ ảnh hưởng và cách khôi phục cần được kiểm tra trên môi trường triển khai thực tế.

### Câu 18. Nếu có 1.000 hóa đơn được tải lên cùng lúc, thành phần nào có thể trở thành nút thắt? Bạn sẽ đo và cải thiện bằng cách nào?

**Trả lời:** Thưa thầy/cô, hiện nhóm chưa thể khẳng định nút thắt nếu chưa thử tải. Nhóm sẽ đo thời gian upload, thời gian hoàn tất trích xuất, tỷ lệ lỗi, độ dài hàng đợi và tài nguyên của từng dịch vụ. Dựa trên kết quả, nhóm mới chọn cách cải thiện, ví dụ tăng năng lực xử lý AI nếu worker là điểm nghẽn. **[Bổ sung kết quả đo thực tế nếu đã có.]**

### Câu hỏi theo sau. RabbitMQ có bảo đảm mọi hóa đơn được xử lý đúng một lần không? Hệ thống xử lý thông điệp trùng như thế nào?

**Trả lời:** Thưa thầy/cô, dùng RabbitMQ không tự bảo đảm xử lý đúng một lần; thông điệp có thể được gửi lại. Backend khóa bản ghi khi xử lý kết quả và chỉ xử lý khi tài liệu đang ở trạng thái `PROCESSING`, giúp bỏ qua kết quả nhận lại sau khi trạng thái đã thay đổi. Tuy nhiên, không nên coi đây là bảo đảm tuyệt đối cho mọi trường hợp gửi trùng hoặc xử lý lại; cần kiểm thử các tình huống cạnh tranh và retry.

## 4. Xử lý lỗi và tính nhất quán

### Câu 19. Nếu upload file lên MinIO thành công nhưng lưu database thất bại thì điều gì xảy ra?

**Trả lời:** Thưa thầy/cô, backend rollback giao dịch và thực hiện dọn các object đã tải lên để hạn chế file không còn dữ liệu tham chiếu. Việc dọn dẹp cũng có thể gặp lỗi, vì vậy cần kiểm tra log và kiểm thử tình huống này; không thể coi hai hệ thống là một giao dịch chung tuyệt đối.

### Câu 20. Nếu backend đã lưu tài liệu nhưng gửi yêu cầu sang RabbitMQ thất bại, người dùng nhìn thấy trạng thái gì và có thể làm gì tiếp?

**Trả lời:** Thưa thầy/cô, backend ghi trạng thái `PENDING_FAILURE` khi gửi yêu cầu thất bại và cung cấp API gửi lại đối với tài liệu đủ điều kiện. **[Nhóm cần xác nhận giao diện đã hiển thị trạng thái và nút xử lý lại như thế nào.]**

### Câu 21. Nếu AI xử lý xong nhưng backend không lưu được kết quả, thông điệp có bị mất không?

**Trả lời:** Thưa thầy/cô, backend lưu kết quả trong transaction và chuyển lỗi về listener để xử lý retry; cấu hình có hàng đợi cho thông điệp thất bại. Điều này giúp xử lý lỗi có kiểm soát, nhưng không thể cam kết không mất dữ liệu trong mọi sự cố nếu chưa kiểm chứng cấu hình, độ bền của hàng đợi và quy trình vận hành.

### Câu 22. Nếu cùng một kết quả AI được gửi về hai lần, có thể tạo trùng hóa đơn hoặc tác vụ kiểm tra không?

**Trả lời:** Thưa thầy/cô, backend khóa tài liệu khi nhận kết quả và bỏ qua kết quả nếu trạng thái không còn là `PROCESSING`, nhằm hạn chế xử lý lặp. Với các tình huống phức tạp như gửi lại tác vụ hoặc kết quả cũ đến muộn, nhóm cần kiểm thử thêm; không khẳng định cơ chế hiện tại giải quyết mọi trường hợp.

### Câu 23. Nếu AI trả về kết quả cho một tài liệu không tồn tại hoặc đã ở trạng thái khác, backend xử lý như thế nào?

**Trả lời:** Thưa thầy/cô, nếu không tìm thấy tài liệu, backend báo lỗi để cơ chế xử lý thông điệp thất bại tiếp nhận. Nếu tài liệu tồn tại nhưng không còn ở trạng thái `PROCESSING`, backend bỏ qua kết quả đó và ghi log.

### Câu 24. URL để AI tải file có thời hạn bao lâu? Điều gì xảy ra nếu AI nhận tác vụ sau khi URL hết hạn?

**Trả lời:** Thưa thầy/cô, backend tạo URL có chữ ký với thời hạn một giờ khi gửi yêu cầu. Nếu worker dùng URL sau thời hạn này thì URL không còn hợp lệ; cách AI phản hồi lỗi và quy trình gửi lại cần được kiểm chứng cùng dịch vụ AI. Khi backend gửi lại yêu cầu, nó tạo URL mới.

### Câu 25. Khi RabbitMQ hoặc dịch vụ AI ngừng hoạt động, làm thế nào phát hiện và khôi phục các tài liệu bị kẹt?

**Trả lời:** Thưa thầy/cô, có thể kiểm tra trạng thái tài liệu, log backend và hàng đợi để phát hiện bất thường. Hệ thống có API gửi lại cho một số trạng thái như `PENDING_FAILURE` hoặc `EXTRACT_FAILED` khi đủ điều kiện. Với tài liệu còn kẹt ở `PROCESSING`, nhóm cần xác nhận quy trình giám sát và phục hồi thực tế; không mặc định hệ thống tự xử lý được mọi trường hợp.

## 5. AI và đánh giá kết quả

### Câu 26. Hệ thống dùng mô hình hoặc dịch vụ AI nào? Nhóm tự huấn luyện, tinh chỉnh hay chỉ tích hợp?

**Trả lời:** Thưa thầy/cô, hệ thống backend gửi tài liệu tới dịch vụ AI và nhận kết quả qua RabbitMQ. **[Điền tên mô hình hoặc dịch vụ thực tế; nêu chính xác nhóm tự huấn luyện, tinh chỉnh hay tích hợp, cùng phần việc do nhóm thực hiện.]**

### Câu 27. Quy trình xử lý ảnh/PDF trước khi đưa vào AI gồm những bước nào? Những bước đó ảnh hưởng đến kết quả ra sao?

**Trả lời:** Thưa thầy/cô, backend lưu file và cung cấp URL có thời hạn cho dịch vụ AI truy cập. **[Mô tả các bước tiền xử lý thực tế trong dịch vụ AI, nếu có, và ảnh hưởng đã được kiểm chứng; mã backend không đủ để kết luận các bước đó.]**

### Câu 28. AI trả về những trường nào? Có xử lý hóa đơn nhiều trang, ảnh mờ hoặc hóa đơn có bố cục lạ không?

**Trả lời:** Thưa thầy/cô, kết quả trao đổi với backend gồm thông tin hóa đơn, các dòng hàng và thông tin phục vụ kiểm tra kết quả. **[Bổ sung danh sách trường theo hợp đồng AI thực tế và kết quả thử nghiệm với PDF nhiều trang, ảnh mờ, bố cục khác nhau; không khẳng định hỗ trợ khi chưa thử.]**

### Câu 29. Nhóm lấy dữ liệu thử nghiệm từ đâu? Có bao nhiêu mẫu và chúng đại diện cho những loại hóa đơn nào?

**Trả lời:** Thưa thầy/cô, nhóm sử dụng **[nguồn dữ liệu]** với **[số lượng]** hóa đơn, gồm **[các loại hoặc đặc điểm]**. Nhóm lựa chọn tập này để đánh giá **[phạm vi đánh giá]**; kết quả chỉ nên được hiểu trong phạm vi của tập mẫu đó.

### Câu 30. Kết quả chuẩn để so sánh được tạo và kiểm tra như thế nào?

**Trả lời:** Thưa thầy/cô, nhóm tạo kết quả chuẩn bằng cách **[mô tả người và phương pháp đối chiếu với hóa đơn gốc]**, sau đó **[mô tả cách kiểm tra lại]**. Nhóm dùng bộ kết quả này làm căn cứ so sánh với dữ liệu AI trích xuất.

### Câu 31. Nhóm đo độ chính xác theo từng trường hay theo toàn bộ hóa đơn? Công thức tính là gì?

**Trả lời:** Thưa thầy/cô, nhóm đánh giá **[theo từng trường / toàn bộ hóa đơn / cả hai]**. Với tỷ lệ đúng theo trường, nhóm tính số giá trị trích xuất đúng chia cho tổng số giá trị được đánh giá, theo quy tắc so khớp đã xác định. **[Bổ sung quy tắc so sánh và kết quả thực tế; chỉ trình bày chỉ số đã đo.]**

### Câu 32. Với các trường quan trọng như tổng tiền, sai một chữ số thì được tính thế nào?

**Trả lời:** Thưa thầy/cô, đối với chỉ số so khớp chính xác, chỉ cần sai một chữ số thì trường tổng tiền được tính là sai sau bước chuẩn hóa theo quy tắc đánh giá. **[Xác nhận đây là quy tắc nhóm thực sự sử dụng và bổ sung cách xử lý dấu phân cách, tiền tệ hoặc sai lệch làm tròn nếu có.]**

### Câu 33. Những loại lỗi phổ biến nhất là gì? Tỷ lệ hóa đơn cần con người sửa là bao nhiêu?

**Trả lời:** Thưa thầy/cô, trong tập thử nghiệm của nhóm, các lỗi thường gặp là **[loại lỗi và ví dụ]**; tỷ lệ cần chỉnh sửa là **[số hóa đơn cần sửa / tổng số hóa đơn đánh giá]**. Nếu chưa có phép đo này, nhóm sẽ nêu rõ là chưa xác định thay vì ước lượng.

### Câu 34. Nhóm đã so sánh kết quả với giải pháp hoặc cách làm nào khác chưa? Nếu chưa, kết luận về hiệu quả cần được giới hạn như thế nào?

**Trả lời:** Thưa thầy/cô, **[nêu phương án đối chứng và kết quả nếu đã so sánh]**. Nếu chưa có đối chứng, nhóm chỉ có thể báo cáo kết quả trên tập thử nghiệm của mình; chưa đủ căn cứ kết luận hệ thống tốt hơn nhập thủ công hoặc giải pháp khác.

### Câu 35. Thời gian xử lý trung bình và trường hợp chậm nhất là bao nhiêu? Đo trên môi trường nào?

**Trả lời:** Thưa thầy/cô, nhóm đo từ **[thời điểm bắt đầu]** đến **[thời điểm kết thúc]**, trên môi trường **[cấu hình, số mẫu và tải]**. Thời gian trung bình là **[kết quả]**, lâu nhất là **[kết quả]**. Nếu chưa đo, nhóm sẽ thừa nhận chưa có số liệu và trình bày kế hoạch đo.

### Câu hỏi theo sau. Nếu nhóm nói “độ chính xác đạt 95%”, con số đó đo trên bao nhiêu hóa đơn và có áp dụng được cho hóa đơn ngoài tập thử nghiệm không?

**Trả lời:** Thưa thầy/cô, con số đó chỉ có ý nghĩa khi nhóm nêu rõ số mẫu, cách chọn mẫu, đơn vị đánh giá, quy tắc tính đúng và môi trường thử nghiệm. Kết quả trên tập thử không tự bảo đảm mức chính xác tương tự với hóa đơn mới; cần đánh giá thêm trên dữ liệu đa dạng và độc lập. **[Chỉ sử dụng con số 95% nếu có kết quả thực nghiệm tương ứng.]**

---

**Lưu ý chuẩn bị:** Các nội dung trong ngoặc vuông là thông tin cần nhóm xác nhận hoặc bổ sung, không đọc nguyên văn khi bảo vệ. Các câu trả lời dựa trên khảo sát mã nguồn backend; cần đối chiếu đề cương, frontend, dịch vụ AI và kết quả chạy thực tế trước khi sử dụng.
