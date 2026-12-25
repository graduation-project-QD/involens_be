package org.involens_be.mapper;

import org.involens_be.dto.response.ReviewTaskListItemResponse;
import org.involens_be.repository.ReviewTaskRepository;
import org.involens_be.service.InvoiceFingerprintService;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.Named;
import com.google.gson.JsonParser;
import com.google.gson.JsonParseException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.stream.Collectors;

@Mapper(componentModel = "spring")
public interface ReviewTaskMapper {
    Logger LOG = LoggerFactory.getLogger(ReviewTaskMapper.class);

    /** Maps the current duplicate status and stored diagnostics to a list item with UTC creation time. */
    @Mapping(target = "createdAt", expression = "java(toUtc(row.createdAt()))")
    @Mapping(target = "reason", source = "row", qualifiedByName = "currentReason")
    ReviewTaskListItemResponse toListItemResponse(ReviewTaskRepository.ReviewTaskRow row, String thumbnailUrl);

    /** Includes the duplicate warning once only while a successful match exists for this uploader. */
    @Named("currentReason")
    default String currentReason(ReviewTaskRepository.ReviewTaskRow row) {
        LOG.debug("Building review reason. taskId={} duplicate={}", row.id(), row.duplicate());
        String reason = vietnameseReason(row.reason());
        if (row.duplicate()) {
            reason = InvoiceFingerprintService.DUPLICATE_MESSAGE
                    + (reason == null || reason.isBlank() ? "" : "; " + reason);
        }
        LOG.debug("Built review reason. taskId={}", row.id());
        return reason;
    }

    /** Translates stored diagnostics, leaving duplicate detection to the current list query. */
    @Named("vietnameseReason")
    default String vietnameseReason(String reason) {
        LOG.debug("Translating stored review reasons");
        if (reason == null || reason.isBlank()) {
            LOG.debug("No stored review reasons to translate");
            return reason;
        }
        String translated = Arrays.stream(reason.split("; ", -1))
                .filter(concern -> !concern.startsWith(InvoiceFingerprintService.DUPLICATE_CODE + ": "))
                .map(this::translateConcern).collect(Collectors.joining("; "));
        LOG.debug("Translated stored review reasons");
        return translated;
    }

    /** Translates known backend diagnostics and AI warnings, preserving unrecognized concerns verbatim. */
    private String translateConcern(String concern) {
        LOG.debug("Translating a review concern");
        if ("FIELD_ABSENT".equals(concern)) {
            return "Trích xuất thiếu trường dữ liệu";
        }
        if ("LOW_CONFIDENCE".equals(concern)) {
            return "Dữ liệu có độ tin cậy thấp.";
        }
        if (concern.startsWith("{")) {
            try {
                var warning = JsonParser.parseString(concern);
                if (warning.isJsonObject()) {
                    var object = warning.getAsJsonObject();
                    var code = object.get("code");
                    var target = object.get("target");
                    if (code != null && code.isJsonPrimitive() && "QUANTITY_INFERRED".equals(code.getAsString())) {
                        LOG.debug("Resolved inferred quantity warning");
                        return target != null && target.isJsonPrimitive()
                                ? fieldLabel(target.getAsString()) + " được AI suy luận."
                                : "Số lượng được AI suy luận.";
                    }
                    if (code != null && code.isJsonPrimitive() && "FIELD_ABSENT".equals(code.getAsString())) {
                        return "Trích xuất thiếu trường dữ liệu";
                    }
                    if (code != null && code.isJsonPrimitive() && "LOW_CONFIDENCE".equals(code.getAsString())) {
                        return target != null && target.isJsonPrimitive()
                                ? fieldLabel(target.getAsString()) + " có độ tin cậy thấp."
                                : "Dữ liệu có độ tin cậy thấp.";
                    }
                }
            } catch (JsonParseException exception) {
                LOG.debug("Preserving malformed review warning");
            }
            return concern;
        }
        int separator = concern.indexOf(": ");
        if (separator < 0) {
            return concern;
        }
        String field = fieldLabel(concern.substring(0, separator));
        return switch (concern.substring(separator + 2)) {
            case "expected a number between 0 and 1" -> field + " phải là số trong khoảng từ 0 đến 1.";
            case "missing line" -> field + ": thiếu dữ liệu dòng hàng.";
            case "missing field" -> field + ": thiếu trường dữ liệu.";
            case "inconsistent value, status or evidence" -> field + ": giá trị, trạng thái hoặc bằng chứng không nhất quán.";
            case "amount cannot be stored as decimal(18,2)" -> field + ": số tiền không hợp lệ hoặc vượt giới hạn lưu trữ decimal(18,2).";
            case "quantity cannot be stored as a finite Float" -> field + ": số lượng không hợp lệ hoặc vượt giới hạn lưu trữ.";
            case "invalid local date-time" -> field + ": ngày giờ không hợp lệ.";
            default -> concern;
        };
    }

    /** Labels known invoice fields and line items while retaining unknown AI field paths for diagnosis. */
    private String fieldLabel(String path) {
        LOG.info("Start resolving a field label.");
        if (path.matches("line_items\\[\\d+](\\.(item_name|quantity|unit_price|line_total))?")) {
            int bracket = path.indexOf(']');
            String line = "Dòng hàng " + new java.math.BigInteger(path.substring(11, bracket)).add(java.math.BigInteger.ONE);
            if (bracket == path.length() - 1) {
                return line;
            }
            String label = switch (path.substring(bracket + 2)) {
                case "item_name" -> "Tên hàng";
                case "quantity" -> "Số lượng";
                case "unit_price" -> "Đơn giá";
                case "line_total" -> "Thành tiền";
                default -> path;
            };
            return line + " - " + label;
        }
        return switch (path) {
            case "fields.seller" -> "Tên nhà cung cấp";
            case "fields.address" -> "Địa chỉ nhà cung cấp";
            case "fields.timestamp" -> "Ngày hóa đơn";
            case "fields.total_cost" -> "Tổng tiền";
            case "overall_confidence" -> "Độ tin cậy tổng thể";
            default -> path;
        };
    }

    /** Treats persisted review-task timestamps as UTC and adds an explicit UTC offset. */
    default OffsetDateTime toUtc(LocalDateTime timestamp) {
        LOG.info("Start converting a timestamp to UTC.");
        return timestamp == null ? null : timestamp.atOffset(ZoneOffset.UTC);
    }
}
