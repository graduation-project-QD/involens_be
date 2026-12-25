package org.involens_be.service;

import org.involens_be.common.AiStatus;
import org.involens_be.common.CommonStatus;
import org.involens_be.common.UserRole;
import org.involens_be.entity.DocumentEntity;
import org.involens_be.entity.ExtractionResultEntity;
import org.involens_be.entity.InvoiceEntity;
import org.involens_be.entity.ReviewTaskEntity;
import org.involens_be.exception.DocumentNotFoundException;
import org.involens_be.exception.ExtractionResultNotFoundException;
import org.involens_be.exception.InvalidInvoiceUpdateException;
import org.involens_be.mapper.DocumentMapper;
import org.involens_be.repository.DocumentRepository;
import org.involens_be.repository.ExtractionResultRepository;
import org.involens_be.repository.UserRepository;
import org.involens_be.repository.InvoiceRepository;
import org.involens_be.repository.ReviewTaskRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mapstruct.factory.Mappers;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.List;
import java.math.BigDecimal;
import java.time.LocalDate;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.involens_be.dto.request.UpdateInvoiceExtractionRequest;
import org.involens_be.common.DocumentState;
import org.involens_be.common.ReviewStatus;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ExtractionResultServiceTest {
    @Mock private DocumentRepository documents;
    @Mock private DocumentStatusNotificationService statusNotifications;
    @Mock private NotificationService notifications;
    @Mock private ExtractionResultRepository extractionResults;
    @Mock private InvoiceRepository invoices;
    @Mock private ReviewTaskRepository reviewTasks;
    @Mock private org.involens_be.repository.InvoiceItemRepository invoiceItems;
    @Mock private VendorService vendors;
    private DocumentService service;

    /** A match that appeared after extraction blocks version-only approval until the reviewer confirms. */
    @Test
    void comparesAgainstCurrentSuccessBeforeApproval() {
        var log = org.slf4j.LoggerFactory.getLogger(getClass());
        log.info("Testing duplicate review with manager acting for the uploader");
        var id = UUID.randomUUID();
        var doc = DocumentEntity.builder().id(id).uploadedById(12L)
                .currentState(DocumentState.REVIEW_REQUIRED).build();
        var result = ExtractionResultEntity.builder().id(UUID.randomUUID()).documentId(id)
                .aiStatus(AiStatus.REVIEW_REQUIRED).humanReviewRequired(true).build();
        var invoice = InvoiceEntity.builder().id(UUID.randomUUID()).documentId(id).version(3L)
                .invoiceFingerprint("hash").build();
        var other = InvoiceEntity.builder().id(UUID.randomUUID()).documentId(UUID.randomUUID()).build();
        var task = ReviewTaskEntity.builder().status(ReviewStatus.PENDING).build();
        when(documents.findByIdAndStatus(id, CommonStatus.ACTIVE)).thenReturn(Optional.of(doc));
        when(extractionResults.findByDocumentId(id)).thenReturn(Optional.of(result));
        when(invoices.findByExtractionResultId(result.getId())).thenReturn(Optional.of(invoice));
        when(invoices.findSuccessfulMatch(12L, id, "hash")).thenReturn(Optional.of(other));
        var request = new UpdateInvoiceExtractionRequest();
        request.setVersion(3L);
        var conflict = assertThrows(org.involens_be.exception.InvoiceConflictException.class,
                () -> service.updateExtractionResult(id, request, 99L, UserRole.MANAGER));
        var response = new org.involens_be.exception.GlobalExceptionHandler().handleInvoiceConflict(conflict);
        assertEquals(409, response.getStatusCode().value());
        assertEquals("POSSIBLE_DUPLICATE_INVOICE", response.getBody().error.code);
        assertEquals(other.getId(), conflict.getDuplicateInvoice().getId());
        assertEquals(DocumentState.REVIEW_REQUIRED, doc.getCurrentState());
        verify(invoices, never()).saveAndFlush(any());
        assertEquals(other.getId(), service.getExtractionResult(id, 99L, UserRole.MANAGER).getDuplicateInvoice().getId());
        when(reviewTasks.findAllByExtractionResultId(result.getId())).thenReturn(List.of(task));
        when(invoices.saveAndFlush(invoice)).thenReturn(invoice);
        invoice.setDuplicateOfInvoiceId(other.getId());
        result.setErrorCode(InvoiceFingerprintService.DUPLICATE_CODE);
        doc.setErrorCode(InvoiceFingerprintService.DUPLICATE_CODE);
        request.setConfirmNotDuplicate(true);
        service.updateExtractionResult(id, request, 99L, UserRole.MANAGER);
        verify(invoices, times(2)).lockFingerprint(12L, "hash");
        assertEquals(DocumentState.EXTRACT_SUCCESS, doc.getCurrentState());
        assertEquals(ReviewStatus.COMPLETED, task.getStatus());
        assertNotNull(task.getReviewNote());
        assertNull(invoice.getDuplicateOfInvoiceId());
        assertNull(result.getErrorCode());
        assertNull(doc.getErrorCode());
        log.info("Verified conflict and explicit approval");
    }

    /** Rechecks a corrected amount using the original AI time and leaves duplicate detection out of address edits. */
    @Test
    void recomputesCorrectedInvoiceAndPreservesConfirmedFingerprint() {
        var log = org.slf4j.LoggerFactory.getLogger(getClass());
        log.info("Testing amount correction and subsequent address edit");
        var id = UUID.randomUUID();
        var invoice = prepareVersionedInvoice(id);
        var result = extractionResults.findByDocumentId(id).orElseThrow();
        result.setRawJson(Map.of("data", Map.of("fields", Map.of("timestamp",
                Map.of("value", "2026-01-01T12:30:15", "status", "found")))));
        invoice.setInvoiceDate(LocalDate.of(2026, 1, 1));
        invoice.setInvoiceFingerprint("old");
        invoice.setDuplicateOfInvoiceId(UUID.randomUUID());
        when(invoices.saveAndFlush(invoice)).thenReturn(invoice);
        var edit = new UpdateInvoiceExtractionRequest();
        edit.setVersion(2L);
        edit.setTotalAmount(BigDecimal.TEN);
        service.updateExtractionResult(id, edit, 12L, UserRole.EMPLOYEE);
        String updated = invoice.getInvoiceFingerprint();
        assertEquals(64, updated.length());
        assertNull(invoice.getDuplicateOfInvoiceId());
        var address = new UpdateInvoiceExtractionRequest();
        address.setVersion(2L);
        address.setSellerAddress("Changed");
        service.updateExtractionResult(id, address, 12L, UserRole.EMPLOYEE);
        assertEquals(updated, invoice.getInvoiceFingerprint());
        verify(invoices, times(1)).findSuccessfulMatch(any(), eq(id), anyString());
        log.info("Verified only the amount edit required a fresh comparison");
    }

    /** Removing a suspected duplicate closes its pending review and retains the stored document. */
    @Test
    void cancelsPendingReviewOnSoftDelete() {
        var log = org.slf4j.LoggerFactory.getLogger(getClass());
        log.info("Checking soft deletion during duplicate review");
        UUID id = UUID.randomUUID();
        var document = DocumentEntity.builder().id(id).uploadedById(12L).status(CommonStatus.ACTIVE)
                .currentState(DocumentState.REVIEW_REQUIRED).errorCode(InvoiceFingerprintService.DUPLICATE_CODE).build();
        when(documents.findByIdAndUploadedByIdAndStatus(id, 12L, CommonStatus.ACTIVE)).thenReturn(Optional.of(document));
        service.deactivateDocuments(List.of(id), 12L, UserRole.EMPLOYEE);
        verify(reviewTasks).cancelPendingForDocument(id);
        verify(documents).save(document);
        assertEquals(CommonStatus.INACTIVE, document.getStatus());
        verifyNoInteractions(invoices, extractionResults);
        log.info("Verified pending review cancellation and retained extraction");
    }

    /** Relinks a corrected seller to its resolved supplier before saving the reviewed invoice. */
    @Test
    void linksCorrectedSellerToSupplier() {
        org.slf4j.LoggerFactory.getLogger(getClass()).info("Testing supplier linkage after seller correction");
        UUID documentId = UUID.randomUUID();
        InvoiceEntity invoice = prepareVersionedInvoice(documentId);
        invoice.setVendorId(3L);
        var request = new UpdateInvoiceExtractionRequest();
        request.setVersion(2L);
        request.setSellerName("Corrected seller");
        when(vendors.resolveVendorId("Corrected seller", null)).thenReturn(7L);
        when(invoices.saveAndFlush(invoice)).thenReturn(invoice);

        service.updateExtractionResult(documentId, request, 12L, UserRole.EMPLOYEE);

        assertEquals(7L, invoice.getVendorId());
        var order = inOrder(vendors, invoices);
        order.verify(vendors).resolveVendorId("Corrected seller", null);
        order.verify(invoices).saveAndFlush(invoice);
    }

    /** Rejects stale and invalid client versions before invoice fields or review state are changed. */
    @Test
    void rejectsStaleMissingAndNegativeVersionsWithoutWrites() {
        org.slf4j.LoggerFactory.getLogger(getClass()).info("Testing stale and invalid invoice versions");
        UUID documentId = UUID.randomUUID();
        InvoiceEntity invoice = prepareVersionedInvoice(documentId);
        for (Long version : new Long[] {null, -1L, 1L}) {
            var request = new UpdateInvoiceExtractionRequest();
            request.setVersion(version);
            request.setSellerName("Overwritten seller");
            if (version != null && version >= 0) {
                var exception = assertThrows(org.involens_be.exception.InvoiceConflictException.class,
                        () -> service.updateExtractionResult(documentId, request, 12L, UserRole.EMPLOYEE));
                assertEquals("Hóa đơn đã được người khác chỉnh sửa", exception.getMessage());
            } else {
                assertThrows(InvalidInvoiceUpdateException.class,
                        () -> service.updateExtractionResult(documentId, request, 12L, UserRole.EMPLOYEE));
            }
        }
        assertEquals("Original seller", invoice.getSellerName());
        verify(invoices, never()).saveAndFlush(any());
        verifyNoInteractions(invoiceItems, reviewTasks, statusNotifications);
    }

    /** Converts both persistence exception forms into a business conflict before completing review. */
    @Test
    void concurrentFlushFailureBecomesInvoiceConflict() {
        org.slf4j.LoggerFactory.getLogger(getClass()).info("Testing concurrent invoice flush failures");
        UUID documentId = UUID.randomUUID();
        InvoiceEntity invoice = prepareVersionedInvoice(documentId);
        var request = new UpdateInvoiceExtractionRequest();
        request.setVersion(2L);
        when(invoices.saveAndFlush(invoice)).thenThrow(
                new org.springframework.orm.ObjectOptimisticLockingFailureException(InvoiceEntity.class, invoice.getId()),
                new jakarta.persistence.OptimisticLockException("Concurrent edit"));
        for (int attempt = 0; attempt < 2; attempt++) {
            var exception = assertThrows(org.involens_be.exception.InvoiceConflictException.class,
                    () -> service.updateExtractionResult(documentId, request, 12L, UserRole.EMPLOYEE));
            assertEquals("Hóa đơn đã được người khác chỉnh sửa", exception.getMessage());
        }
        verifyNoInteractions(invoiceItems, reviewTasks, statusNotifications);
        verify(documents, never()).save(any());
        verify(extractionResults, never()).save(any());
    }

    /** Makes an existing invoice visible with the version a reviewer must submit when saving. */
    private InvoiceEntity prepareVersionedInvoice(UUID documentId) {
        org.slf4j.LoggerFactory.getLogger(getClass()).info("Preparing versioned invoice fixture");
        UUID extractionId = UUID.randomUUID();
        when(documents.findByIdAndUploadedByIdAndStatus(documentId, 12L, CommonStatus.ACTIVE))
                .thenReturn(Optional.of(DocumentEntity.builder().id(documentId)
                        .currentState(DocumentState.REVIEW_REQUIRED).build()));
        when(extractionResults.findByDocumentId(documentId)).thenReturn(Optional.of(
                ExtractionResultEntity.builder().id(extractionId).documentId(documentId)
                        .aiStatus(AiStatus.REVIEW_REQUIRED).build()));
        InvoiceEntity invoice = InvoiceEntity.builder().id(UUID.randomUUID()).version(2L)
                .sellerName("Original seller").build();
        when(invoices.findByExtractionResultId(extractionId)).thenReturn(Optional.of(invoice));
        return invoice;
    }

    /** Creates an isolated extraction-result service with mocked persistence dependencies. */
    @BeforeEach
    void setUp() {
        org.slf4j.LoggerFactory.getLogger(getClass()).info("Preparing extraction-result service tests");
        service = new DocumentService(org.mockito.Mockito.mock(org.involens_be.service.DocumentThumbnailService.class), documents,
                statusNotifications, notifications,
                mock(UserRepository.class), Mappers.getMapper(DocumentMapper.class), extractionResults,
                invoices, reviewTasks, invoiceItems, vendors, new InvoiceFingerprintService(invoices));
        org.slf4j.LoggerFactory.getLogger(getClass()).info("Extraction-result service test setup completed");
    }

    /** Returns AI failure details as normal result data and exposes database timestamps as UTC. */
    @Test
    void returnsAiFailureAsResultData() {
        UUID documentId = UUID.randomUUID();
        UUID resultId = UUID.randomUUID();
        when(documents.findByIdAndUploadedByIdAndStatus(documentId, 12L, CommonStatus.ACTIVE))
                .thenReturn(Optional.of(DocumentEntity.builder().id(documentId).build()));
        when(extractionResults.findByDocumentId(documentId)).thenReturn(Optional.of(
                ExtractionResultEntity.builder().id(resultId).documentId(documentId).aiStatus(AiStatus.FAILED)
                        .retryCount(2).humanReviewRequired(true).rawJson(Map.of("engine", "invoice-ocr-v2"))
                        .errorCode("AI_EXTRACTION_FAILED").errorMessage("AI failed")
                        .processingStartedAt(LocalDateTime.parse("2026-09-10T08:15:10"))
                        .processingFinishedAt(LocalDateTime.parse("2026-09-10T08:16:02")).build()));

        var response = service.getExtractionResult(documentId, 12L, UserRole.EMPLOYEE);

        assertEquals(resultId, response.getId());
        assertEquals(AiStatus.FAILED, response.getAiStatus());
        assertNull(response.getSellerName());
        assertNull(response.getItems());
        assertEquals("AI_EXTRACTION_FAILED", response.getErrorCode());
        assertEquals(OffsetDateTime.parse("2026-09-10T08:15:10Z"), response.getProcessingStartedAt());
    }

    /** Hides extraction data when the associated document is not visible to the authenticated user. */
    @Test
    void inaccessibleDocumentIsNotFoundBeforeExtractionLookup() {
        UUID documentId = UUID.randomUUID();
        when(documents.findByIdAndUploadedByIdAndStatus(documentId, 12L, CommonStatus.ACTIVE))
                .thenReturn(Optional.empty());

        assertThrows(DocumentNotFoundException.class,
                () -> service.getExtractionResult(documentId, 12L, UserRole.EMPLOYEE));
        verifyNoInteractions(extractionResults);
    }

    /** Returns the dedicated business error when an accessible document has no extraction result. */
    @Test
    void missingExtractionResultUsesDedicatedError() {
        UUID documentId = UUID.randomUUID();
        when(documents.findByIdAndUploadedByIdAndStatus(documentId, 12L, CommonStatus.ACTIVE))
                .thenReturn(Optional.of(DocumentEntity.builder().id(documentId).build()));
        when(extractionResults.findByDocumentId(documentId)).thenReturn(Optional.empty());

        assertThrows(ExtractionResultNotFoundException.class,
                () -> service.getExtractionResult(documentId, 12L, UserRole.EMPLOYEE));
    }

    /** Allows a manager to load extraction data for an active document uploaded by another user. */
    @Test
    void managerCanLoadAnyActiveDocumentExtractionResult() {
        UUID documentId = UUID.randomUUID();
        when(documents.findByIdAndStatus(documentId, CommonStatus.ACTIVE))
                .thenReturn(Optional.of(DocumentEntity.builder().id(documentId).uploadedById(44L).build()));
        when(extractionResults.findByDocumentId(documentId)).thenReturn(Optional.of(
                ExtractionResultEntity.builder().id(UUID.randomUUID()).documentId(documentId)
                        .aiStatus(AiStatus.SUCCESS).build()));

        var response = service.getExtractionResult(documentId, 12L, UserRole.MANAGER);

        assertEquals(documentId, response.getDocumentId());
        verify(documents, never()).findByIdAndUploadedByIdAndStatus(any(), anyLong(), any());
    }

    /** Confirms an existing invoice using its displayed version and returns the saved version. */
    @Test
    void versionOnlyConfirmsExistingInvoice() throws Exception {
        org.slf4j.LoggerFactory.getLogger(getClass()).info("Testing version-only invoice confirmation");
        UUID documentId = UUID.randomUUID();
        UUID extractionId = UUID.randomUUID();
        DocumentEntity document = DocumentEntity.builder().id(documentId)
                .currentState(DocumentState.REVIEW_REQUIRED).build();
        ExtractionResultEntity extraction = ExtractionResultEntity.builder().id(extractionId)
                .documentId(documentId).aiStatus(AiStatus.REVIEW_REQUIRED).humanReviewRequired(true).build();
        InvoiceEntity invoice = InvoiceEntity.builder().id(UUID.randomUUID()).version(0L).documentId(documentId)
                .extractionResultId(extractionId).sellerName("AI Seller").invoiceNumber("AI-1")
                .invoiceDate(LocalDate.now().minusDays(1)).totalAmount(BigDecimal.TEN).currency("VND").build();
        ReviewTaskEntity task = ReviewTaskEntity.builder().id(UUID.randomUUID()).extractionResultId(extractionId)
                .status(ReviewStatus.PENDING).build();
        when(documents.findByIdAndUploadedByIdAndStatus(documentId, 12L, CommonStatus.ACTIVE))
                .thenReturn(Optional.of(document));
        when(extractionResults.findByDocumentId(documentId)).thenReturn(Optional.of(extraction));
        when(invoices.findByExtractionResultId(extractionId)).thenReturn(Optional.of(invoice));
        when(reviewTasks.findAllByExtractionResultId(extractionId)).thenReturn(List.of(task));
        when(invoices.saveAndFlush(invoice)).thenAnswer(invocation -> {
            invoice.setVersion(1L);
            return invoice;
        });
        UpdateInvoiceExtractionRequest request = new ObjectMapper().readValue(
                "{\"version\":0}", UpdateInvoiceExtractionRequest.class);
        when(vendors.resolveVendorId("AI Seller", null)).thenReturn(7L);

        var response = service.updateExtractionResult(documentId, request, 12L, UserRole.EMPLOYEE);
        assertEquals(7L, invoice.getVendorId());
        verify(statusNotifications).afterCommit(document, DocumentState.REVIEW_REQUIRED);
        verify(notifications).recordApproval(document, DocumentState.REVIEW_REQUIRED, 12L);

        assertAll(
                () -> assertEquals("AI Seller", response.getInvoice().getSellerName()),
                () -> assertEquals(AiStatus.SUCCESS, extraction.getAiStatus()),
                () -> assertFalse(extraction.getHumanReviewRequired()),
                () -> assertEquals(DocumentState.EXTRACT_SUCCESS, document.getCurrentState()),
                () -> assertEquals(ReviewStatus.COMPLETED, task.getStatus()),
                () -> assertEquals(12L, invoice.getApprovedById()));
        assertEquals(1L, response.getInvoice().getVersion());
        assertEquals(1L, response.getExtractionResult().getVersion());
        assertNotNull(task.getCompletedAt());
        assertNotNull(invoice.getApprovedAt());
        assertEquals(List.of(), response.getInvoice().getItems());
        verify(invoiceItems, never()).deleteAllByInvoiceId(any());
    }

    /** Creates and confirms a missing invoice with an optional invoice number preserved as supplied. */
    @ParameterizedTest
    @ValueSource(strings = {"", "\"invoiceNumber\":null,", "\"invoiceNumber\":\"\",",
            "\"invoiceNumber\":\"   \",", "\"invoiceNumber\":\"INV-2\","})
    void completeRequestCreatesMissingInvoice(String invoiceNumberField) throws Exception {
        org.slf4j.LoggerFactory.getLogger(getClass()).info("Testing invoice creation with an optional invoice number");
        UUID documentId = UUID.randomUUID();
        UUID extractionId = UUID.randomUUID();
        DocumentEntity document = DocumentEntity.builder().id(documentId)
                .currentState(DocumentState.REVIEW_REQUIRED).build();
        ExtractionResultEntity extraction = ExtractionResultEntity.builder().id(extractionId)
                .documentId(documentId).aiStatus(AiStatus.REVIEW_REQUIRED).humanReviewRequired(true).build();
        when(documents.findByIdAndStatus(documentId, CommonStatus.ACTIVE)).thenReturn(Optional.of(document));
        when(extractionResults.findByDocumentId(documentId)).thenReturn(Optional.of(extraction));
        when(invoices.findByExtractionResultId(extractionId)).thenReturn(Optional.empty());
        when(reviewTasks.findAllByExtractionResultId(extractionId)).thenReturn(List.of());
        when(invoices.saveAndFlush(any())).thenAnswer(invocation -> {
            InvoiceEntity saved = invocation.getArgument(0);
            saved.setId(UUID.randomUUID());
            saved.setVersion(0L);
            return saved;
        });
        when(invoiceItems.saveAll(any())).thenAnswer(invocation -> {
            List<org.involens_be.entity.InvoiceItemEntity> lines = invocation.getArgument(0);
            when(invoiceItems.findAllByInvoiceId(lines.getFirst().getInvoiceId())).thenReturn(lines);
            return lines;
        });
        String date = LocalDate.now(java.time.ZoneId.of("Asia/Ho_Chi_Minh")).minusDays(1).toString();
        UpdateInvoiceExtractionRequest request = new ObjectMapper().findAndRegisterModules().readValue("""
                {"sellerName":"Reviewed Seller",%s"invoiceDate":"%s",
                 "totalAmount":125.50,"currency":"ANY","sellerAddress":null,"taxCode":"free-form",
                 "items":[{"item_name":"Rice","quantity":1.5,"unit_price":10,"line_total":15}]}
                """.formatted(invoiceNumberField, date), UpdateInvoiceExtractionRequest.class);

        var response = service.updateExtractionResult(documentId, request, 99L, UserRole.MANAGER);

        assertAll(
                () -> assertEquals("Reviewed Seller", response.getInvoice().getSellerName()),
                () -> assertEquals(0, new BigDecimal("125.50")
                        .compareTo(response.getInvoice().getTotalAmount())),
                () -> assertEquals("ANY", response.getInvoice().getCurrency()),
                () -> assertNull(response.getInvoice().getSellerAddress()),
                () -> assertEquals("free-form", response.getInvoice().getTaxCode()));
        verify(invoices).saveAndFlush(argThat(saved -> saved.getDocumentId().equals(documentId)
                && saved.getExtractionResultId().equals(extractionId)));
        assertEquals(0L, response.getInvoice().getVersion());
        assertEquals(request.getInvoiceNumber(), response.getInvoice().getInvoiceNumber());
        assertEquals(request.getInvoiceNumber(), response.getExtractionResult().getInvoiceNumber());
        assertEquals(1.5f, response.getInvoice().getItems().getFirst().getQuantity());
        assertEquals("Rice", response.getExtractionResult().getItems().getFirst().getItemName());
        verify(invoiceItems).deleteAllByInvoiceId(response.getInvoice().getId());
    }

    /** Returns corrected invoice fields and lines instead of the original AI JSON. */
    @Test
    void getReturnsPersistedInvoiceAndSnakeCaseItems() throws Exception {
        org.slf4j.LoggerFactory.getLogger(getClass()).info("Testing extraction invoice response");
        UUID documentId = UUID.randomUUID();
        UUID extractionId = UUID.randomUUID();
        UUID invoiceId = UUID.randomUUID();
        when(documents.findByIdAndStatus(documentId, CommonStatus.ACTIVE))
                .thenReturn(Optional.of(DocumentEntity.builder().id(documentId).build()));
        when(extractionResults.findByDocumentId(documentId)).thenReturn(Optional.of(
                ExtractionResultEntity.builder().id(extractionId).documentId(documentId).build()));
        when(invoices.findByExtractionResultId(extractionId)).thenReturn(Optional.of(
                InvoiceEntity.builder().id(invoiceId).version(3L).sellerName("Reviewed seller").build()));
        when(invoiceItems.findAllByInvoiceId(invoiceId)).thenReturn(List.of(
                org.involens_be.entity.InvoiceItemEntity.builder().invoiceId(invoiceId).itemName("Rice")
                        .quantity(1.5f).unitPrice(BigDecimal.TEN).lineTotal(new BigDecimal("15")).build()));
        var response = service.getExtractionResult(documentId, 99L, UserRole.MANAGER);
        var json = new ObjectMapper().findAndRegisterModules().valueToTree(response);
        assertEquals(3L, json.get("version").asLong());
        assertEquals("Reviewed seller", json.get("seller_name").asText());
        assertEquals("Rice", json.get("items").get(0).get("item_name").asText());
        assertEquals(1.5, json.get("items").get(0).get("quantity").asDouble());
        assertTrue(json.get("items").get(0).has("unit_price"));
        assertTrue(json.get("raw_json").isNull());
        assertTrue(json.get("currency").isNull());
        assertEquals(0, json.get("warnings").size());
        assertEquals(0, json.get("polygons").size());
        var gson = new com.google.gson.GsonBuilder().excludeFieldsWithoutExposeAnnotation().create();
        assertTrue(gson.toJson(response).contains("\"item_name\""));
        assertTrue(gson.toJson(response).contains("\"polygons\":{}"));
    }

    /** Exposes original recognition evidence alongside reviewed currency without changing the saved AI response. */
    @Test
    void returnsCurrencyWarningsPolygonsAndRawJson() throws Exception {
        org.slf4j.LoggerFactory.getLogger(getClass()).info("Testing AI evidence in extraction response");
        Map<String, Object> raw = new ObjectMapper().readValue("""
                {"status":0,"error":null,"data":{
                  "currency":"VND","warnings":[{"code":"LOW_CONFIDENCE","target":"line_items[0].item_name"}],
                  "fields":{
                    "seller":{"value":"Original seller","status":"found","evidence":[
                      {"polygon":[[1,2],[3,4],[5,6]]},{"polygon":[[7,8],[9,10],[11,12]]}]},
                    "address":{"value":null,"status":"absent","evidence":[]}},
                  "line_items":[{"index":42,"item_name":{"evidence":[{"polygon":[[13,14],[15,16]]}]},
                    "unit_price":{"status":"absent","value":null,"evidence":[]}}],
                  "image":{"width":576,"height":1024,"rotation_applied":0},
                  "meta":{"schema_version":"1.0"}}}
                """, new com.fasterxml.jackson.core.type.TypeReference<>() { });
        var mapper = Mappers.getMapper(DocumentMapper.class);
        var response = mapper.toExtractionResultResponse(
                ExtractionResultEntity.builder().rawJson(raw).build(),
                InvoiceEntity.builder().currency("USD").sellerName("Reviewed seller").build(), List.of());
        assertEquals("USD", response.getCurrency());
        assertEquals("Reviewed seller", response.getSellerName());
        assertEquals(raw, response.getRawJson());
        assertEquals(1, response.getWarnings().size());
        assertEquals(2, response.getPolygons().get("fields.seller").size());
        assertEquals(List.of(List.of(13, 14), List.of(15, 16)),
                response.getPolygons().get("line_items[0].item_name").getFirst());
        assertFalse(response.getPolygons().containsKey("fields.address"));
        assertFalse(response.getPolygons().containsKey("line_items[42].item_name"));
        var jsonMapper = new ObjectMapper().findAndRegisterModules();
        var json = jsonMapper.valueToTree(response);
        assertEquals("USD", json.get("currency").asText());
        assertEquals("LOW_CONFIDENCE", json.get("warnings").get(0).get("code").asText());
        assertEquals(jsonMapper.valueToTree(raw), json.get("raw_json"));
        assertEquals(2, json.get("polygons").get("fields.seller").size());
        var gson = new com.google.gson.GsonBuilder().excludeFieldsWithoutExposeAnnotation().serializeNulls().create();
        var gsonJson = com.google.gson.JsonParser.parseString(gson.toJson(response)).getAsJsonObject();
        assertTrue(gsonJson.has("raw_json"));
        assertEquals(1, gsonJson.getAsJsonArray("warnings").size());
    }

    /** Missing, legacy and failed AI payloads return empty highlights and warnings while preserving raw data. */
    @Test
    void missingEvidenceReturnsEmptyCollections() {
        org.slf4j.LoggerFactory.getLogger(getClass()).info("Testing extraction responses without AI evidence");
        var mapper = Mappers.getMapper(DocumentMapper.class);
        var missing = mapper.toExtractionResultResponse(ExtractionResultEntity.builder().build(), null, null);
        assertNull(missing.getRawJson());
        assertNull(missing.getVersion());
        assertNull(missing.getCurrency());
        assertTrue(missing.getWarnings().isEmpty());
        assertTrue(missing.getPolygons().isEmpty());
        for (Map<String, Object> raw : List.<Map<String, Object>>of(
                Map.of("engine", "legacy"), Map.of("status", 1, "data", Map.of("id", "document-id")))) {
            var response = mapper.toExtractionResultResponse(
                    ExtractionResultEntity.builder().rawJson(raw).build(), null, null);
            assertEquals(raw, response.getRawJson());
            assertTrue(response.getWarnings().isEmpty());
            assertTrue(response.getPolygons().isEmpty());
        }
    }

    /** Persists optional quantities and signed prices and returns the reviewed replacement values. */
    @ParameterizedTest
    @ValueSource(strings = {"", "\"quantity\":null,\"unit_price\":null,",
            "\"quantity\":\"\",\"unit_price\":\"\",", "\"quantity\":null,\"unit_price\":10,",
            "\"quantity\":1.5,\"unit_price\":null,", "\"quantity\":1.5,\"unit_price\":0,",
            "\"quantity\":1.5,\"unit_price\":-1,", "\"quantity\":null,\"unit_price\":-1,"})
    void replacesItemsWithOptionalQuantityAndUnitPrice(String optionalFields) throws Exception {
        org.slf4j.LoggerFactory.getLogger(getClass()).info("Testing optional reviewed line quantities and unit prices");
        UUID documentId = UUID.randomUUID();
        InvoiceEntity invoice = prepareVersionedInvoice(documentId);
        when(invoices.saveAndFlush(invoice)).thenReturn(invoice);
        when(invoiceItems.saveAll(any())).thenAnswer(invocation -> {
            List<org.involens_be.entity.InvoiceItemEntity> lines = invocation.getArgument(0);
            when(invoiceItems.findAllByInvoiceId(invoice.getId())).thenReturn(lines);
            return lines;
        });
        UpdateInvoiceExtractionRequest request = new ObjectMapper().readValue("""
                {"version":2,"items":[{"item_name":"Rice",%s"line_total":15}]}
                """.formatted(optionalFields), UpdateInvoiceExtractionRequest.class);
        Float expectedQuantity = optionalFields.contains("1.5") ? 1.5f : null;
        BigDecimal expectedPrice = optionalFields.contains("\"unit_price\":10") ? BigDecimal.TEN
                : optionalFields.contains("\"unit_price\":0") ? BigDecimal.ZERO
                : optionalFields.contains("\"unit_price\":-1") ? BigDecimal.valueOf(-1) : null;

        var response = service.updateExtractionResult(documentId, request, 12L, UserRole.EMPLOYEE);

        verify(invoiceItems).deleteAllByInvoiceId(invoice.getId());
        verify(invoiceItems).saveAll(argThat(lines -> {
            var line = lines.iterator().next();
            return invoice.getId().equals(line.getInvoiceId())
                    && java.util.Objects.equals(expectedQuantity, line.getQuantity())
                    && java.util.Objects.equals(expectedPrice, line.getUnitPrice());
        }));
        assertEquals(expectedQuantity, response.getInvoice().getItems().getFirst().getQuantity());
        assertEquals(expectedPrice, response.getInvoice().getItems().getFirst().getUnitPrice());
        assertEquals(expectedQuantity, response.getExtractionResult().getItems().getFirst().getQuantity());
        assertEquals(expectedPrice, response.getExtractionResult().getItems().getFirst().getUnitPrice());
        assertEquals("Rice", response.getInvoice().getItems().getFirst().getItemName());
        assertEquals(new BigDecimal("15"), response.getInvoice().getItems().getFirst().getLineTotal());
    }

    /** Saves return quantities and signed totals without changing their values in either review response. */
    @ParameterizedTest
    @CsvSource({"-1.5,-15", "-1,0", "-1,15", "1,-15", "null,-15"})
    void replacesItemsWithReturnQuantitiesAndSignedTotals(String quantity, BigDecimal lineTotal) throws Exception {
        org.slf4j.LoggerFactory.getLogger(getClass()).info("Testing returned invoice lines and signed totals");
        UUID documentId = UUID.randomUUID();
        InvoiceEntity invoice = prepareVersionedInvoice(documentId);
        when(invoices.saveAndFlush(invoice)).thenReturn(invoice);
        when(invoiceItems.saveAll(any())).thenAnswer(invocation -> {
            List<org.involens_be.entity.InvoiceItemEntity> lines = invocation.getArgument(0);
            when(invoiceItems.findAllByInvoiceId(invoice.getId())).thenReturn(lines);
            return lines;
        });
        var request = new ObjectMapper().readValue("""
                {"version":2,"items":[{"item_name":"Returned Rice","quantity":%s,
                 "unit_price":10,"line_total":%s}]}
                """.formatted(quantity, lineTotal), UpdateInvoiceExtractionRequest.class);
        Float expectedQuantity = "null".equals(quantity) ? null : Float.valueOf(quantity);

        var response = service.updateExtractionResult(documentId, request, 12L, UserRole.EMPLOYEE);

        verify(invoiceItems).deleteAllByInvoiceId(invoice.getId());
        verify(invoiceItems).saveAll(argThat(lines -> {
            var line = lines.iterator().next();
            return invoice.getId().equals(line.getInvoiceId())
                    && java.util.Objects.equals(expectedQuantity, line.getQuantity())
                    && lineTotal.equals(line.getLineTotal());
        }));
        assertEquals(expectedQuantity, response.getInvoice().getItems().getFirst().getQuantity());
        assertEquals(lineTotal, response.getInvoice().getItems().getFirst().getLineTotal());
        assertEquals(expectedQuantity, response.getExtractionResult().getItems().getFirst().getQuantity());
        assertEquals(lineTotal, response.getExtractionResult().getItems().getFirst().getLineTotal());
    }

    /** Accepts an empty replacement and rejects missing required fields or invalid supplied numbers. */
    @Test
    void validatesItemReplacement() throws Exception {
        org.slf4j.LoggerFactory.getLogger(getClass()).info("Testing item replacement validation");
        var mapper = new ObjectMapper();
        var empty = mapper.readValue("{\"items\":[]}", UpdateInvoiceExtractionRequest.class);
        List<?> result = org.springframework.test.util.ReflectionTestUtils.invokeMethod(service, "validateInvoiceItems", empty);
        assertEquals(List.of(), result);
        for (String body : List.of("{\"items\":null}", "{\"items\":[null]}",
                "{\"items\":[{}]}",
                "{\"items\":[{\"item_name\":\"Rice\"}]}",
                "{\"items\":[{\"item_name\":\" \",\"line_total\":0}]}",
                "{\"items\":[{\"item_name\":\"Rice\",\"line_total\":null}]}",
                "{\"items\":[{\"item_name\":\"Rice\",\"quantity\":-0.0,\"line_total\":-15}]}",
                "{\"items\":[{\"item_name\":\"Rice\",\"quantity\":\"NaN\",\"line_total\":0}]}",
                "{\"items\":[{\"item_name\":\"Rice\",\"quantity\":\"Infinity\",\"line_total\":0}]}",
                "{\"items\":[{\"item_name\":\"Rice\",\"quantity\":0,\"unit_price\":10,\"line_total\":0}]}")) {
            var request = mapper.readValue(body, UpdateInvoiceExtractionRequest.class);
            assertThrows(InvalidInvoiceUpdateException.class, () ->
                    org.springframework.test.util.ReflectionTestUtils.invokeMethod(service, "validateInvoiceItems", request));
        }
    }

    /** Rejects an empty object when no invoice exists because required creation data is unavailable. */
    @Test
    void emptyObjectCannotCreateMissingInvoice() throws Exception {
        UUID documentId = UUID.randomUUID();
        UUID extractionId = UUID.randomUUID();
        when(documents.findByIdAndUploadedByIdAndStatus(documentId, 12L, CommonStatus.ACTIVE))
                .thenReturn(Optional.of(DocumentEntity.builder().id(documentId).build()));
        when(extractionResults.findByDocumentId(documentId)).thenReturn(Optional.of(
                ExtractionResultEntity.builder().id(extractionId).documentId(documentId).build()));
        when(invoices.findByExtractionResultId(extractionId)).thenReturn(Optional.empty());
        UpdateInvoiceExtractionRequest request = new ObjectMapper().readValue(
                "{}", UpdateInvoiceExtractionRequest.class);

        assertThrows(InvalidInvoiceUpdateException.class,
                () -> service.updateExtractionResult(documentId, request, 12L, UserRole.EMPLOYEE));

        verify(invoices, never()).saveAndFlush(any());
        verifyNoInteractions(reviewTasks);
    }
    /** Verifies omitted fields remain intact while explicit null clears nullable invoice fields. */
    @Test
    void partialRequestClearsOnlySuppliedNullableFields() throws Exception {
        org.slf4j.LoggerFactory.getLogger(getClass()).info("Testing nullable invoice PATCH fields");
        InvoiceEntity invoice = InvoiceEntity.builder().sellerName("Original seller")
                .sellerAddress("Original address").taxCode("Original tax code").build();
        UpdateInvoiceExtractionRequest request = new ObjectMapper().readValue(
                "{\"sellerAddress\":null,\"taxCode\":null}", UpdateInvoiceExtractionRequest.class);

        org.springframework.test.util.ReflectionTestUtils.invokeMethod(
                service, "applyInvoiceUpdates", invoice, request);

        assertEquals("Original seller", invoice.getSellerName());
        assertNull(invoice.getSellerAddress());
        assertNull(invoice.getTaxCode());
    }

    /** Updates or clears a supplied invoice number and preserves it when omitted during review. */
    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"invoiceNumber\":null}", "{\"invoiceNumber\":\"\"}",
            "{\"invoiceNumber\":\"   \"}", "{\"invoiceNumber\":\"INV-2\"}"})
    void partialRequestAcceptsOptionalInvoiceNumber(String body) throws Exception {
        org.slf4j.LoggerFactory.getLogger(getClass()).info("Testing optional invoice number updates");
        UUID documentId = UUID.randomUUID();
        InvoiceEntity invoice = prepareVersionedInvoice(documentId);
        invoice.setInvoiceNumber("Original number");
        when(invoices.saveAndFlush(invoice)).thenReturn(invoice);
        UpdateInvoiceExtractionRequest request = new ObjectMapper().readValue(
                body, UpdateInvoiceExtractionRequest.class);
        request.setVersion(2L);
        String expectedNumber = request.hasField("invoiceNumber") ? request.getInvoiceNumber() : "Original number";

        var response = service.updateExtractionResult(documentId, request, 12L, UserRole.EMPLOYEE);

        verify(invoices).saveAndFlush(invoice);
        assertEquals(expectedNumber, invoice.getInvoiceNumber());
        assertEquals(expectedNumber, response.getInvoice().getInvoiceNumber());
        assertEquals(expectedNumber, response.getExtractionResult().getInvoiceNumber());
        assertNotNull(invoice.getApprovedAt());
        assertEquals("Original seller", invoice.getSellerName());
    }

    /** Verifies creation and partial edits preserve optional currency values without a default. */
    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"currency\":null}", "{\"currency\":\"\"}", "{\"currency\":\"   \"}"})
    void acceptsOptionalCurrency(String json) throws Exception {
        var log = org.slf4j.LoggerFactory.getLogger(getClass());
        log.info("Testing optional currency during invoice review");
        var request = new ObjectMapper().readValue(json, UpdateInvoiceExtractionRequest.class);
        var existing = InvoiceEntity.builder().currency("VND").build();
        org.springframework.test.util.ReflectionTestUtils.invokeMethod(
                service, "applyInvoiceUpdates", existing, request);
        assertEquals(json.equals("{}") ? "VND" : request.getCurrency(), existing.getCurrency());

        request.setSellerName("Seller");
        request.setInvoiceDate(LocalDate.now().minusDays(1));
        request.setTotalAmount(BigDecimal.TEN);
        InvoiceEntity created = org.springframework.test.util.ReflectionTestUtils.invokeMethod(
                service, "createInvoice", UUID.randomUUID(), UUID.randomUUID(), request);
        assertNotNull(created);
        assertEquals(request.getCurrency(), created.getCurrency());
        log.info("Verified optional currency during invoice review");
    }

    /** Verifies explicit null is rejected for fields required by invoice review validation. */
    @Test
    void partialRequestRejectsNullRequiredFields() throws Exception {
        org.slf4j.LoggerFactory.getLogger(getClass()).info("Testing required invoice PATCH fields");
        for (String field : List.of("sellerName", "invoiceDate", "totalAmount")) {
            UpdateInvoiceExtractionRequest request = new ObjectMapper().findAndRegisterModules().readValue(
                    "{\"" + field + "\":null}", UpdateInvoiceExtractionRequest.class);
            assertThrows(InvalidInvoiceUpdateException.class,
                    () -> org.springframework.test.util.ReflectionTestUtils.invokeMethod(
                            service, "applyInvoiceUpdates", new InvoiceEntity(), request));
        }
        org.slf4j.LoggerFactory.getLogger(getClass()).info("Verified required invoice PATCH fields");
    }
}
