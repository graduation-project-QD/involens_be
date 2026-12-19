package org.involens_be.service;

import com.google.gson.Gson;
import io.minio.GetPresignedObjectUrlArgs;
import io.minio.MinioClient;
import io.minio.http.Method;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.involens_be.common.DocumentState;
import org.involens_be.entity.DocumentEntity;
import org.involens_be.dto.request.SendDocumentExtract;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/** Sends extraction requests and receives extraction results from RabbitMQ. */
@Slf4j(topic = "EXTRACTION-MESSAGE-SERVICE")
@Service
@RequiredArgsConstructor
public class ExtractionMessageService {

    private final RabbitTemplate rabbitTemplate;
    private final Gson gson;
    private final DocumentStatusNotificationService statusNotifications;
    private final NotificationService notifications;
    private final AiExtractionResultService aiExtractionResultService;
    private static final int MAX_SEND_ATTEMPTS = 4;
    private static final int MAX_RESULT_ATTEMPTS = 4;
    /** Waits before the second, third and fourth result-processing attempts so transient database faults can clear. */
    private long[] resultRetryDelaysMillis = {1_000, 5_000, 15_000};
    public static final String DISPATCH_FAILED_CODE = "EXTRACTION_DISPATCH_FAILED";
    public static final String DISPATCH_FAILED_MESSAGE = "Không thể gửi tài liệu sang AI trích xuất";

    @Value("${app.rabbitmq.enabled:false}")
    private boolean enabled;

    @Value("${app.rabbitmq.extract.exchange:}")
    private String extractExchange;

    @Value("${app.rabbitmq.extract.routing-key:}")
    private String extractRoutingKey;

    @Value("${app.minio.bucket}")
    private String bucket;

    /** Longest wait for RabbitMQ to confirm one extraction request before the attempt counts as failed. */
    @Value("${app.rabbitmq.extract.confirm-timeout:PT5S}")
    private Duration confirmTimeout = Duration.ofSeconds(5);

    /** Time an extraction request may wait in the queue; kept shorter than the signed URL lifetime. */
    @Value("${app.rabbitmq.extract.message-ttl:PT30M}")
    private Duration messageTtl = Duration.ofMinutes(30);

    @org.springframework.beans.factory.annotation.Autowired
    @org.springframework.beans.factory.annotation.Qualifier("publicMinioClient")
    private MinioClient publicMinioClient;

    /**
     * Sends the uploaded document ID and signed download URL to AI, retrying failed sends up to three times.
     * Records PROCESSING on success or PENDING_FAILURE on dispatch failure without resending on a database failure.
     */
    public void sendExtract(DocumentEntity document) {
        log.info("Start dispatching an extraction request.");
        DocumentState dispatchState = publishExtract(document)
                ? DocumentState.PROCESSING : DocumentState.PENDING_FAILURE;
        markDocumentDispatchState(document, dispatchState);
    }

    /**
     * Publishes the document ID and an hour-long signed image or PDF URL to AI with up to four attempts.
     * Generates a fresh GET URL on each attempt, treating signing errors as dispatch failures.
     * Each message expires from the queue after the configured time to live, before its signed URL can expire.
     * Returns true only when RabbitMQ confirms it accepted and routed the message within the confirm timeout,
     * leaving database updates to the caller.
     */
    public boolean publishExtract(DocumentEntity document) {
        log.info("Start publishing an extraction request.");
        if (!enabled || !StringUtils.hasText(extractExchange) || !StringUtils.hasText(extractRoutingKey)) {
            return false;
        }
        for (int attempt = 1; attempt <= MAX_SEND_ATTEMPTS; attempt++) {
            try {
                String url = publicMinioClient.getPresignedObjectUrl(GetPresignedObjectUrlArgs.builder()
                        .method(Method.GET).bucket(bucket).object(document.getObjectKey())
                        .expiry(1, TimeUnit.HOURS).build());
                SendDocumentExtract payload = SendDocumentExtract.builder()
                        .id(document.getId())
                        .url(url)
                        .build();
                MessageProperties properties = new MessageProperties();
                properties.setContentType(MessageProperties.CONTENT_TYPE_JSON);
                properties.setContentEncoding(StandardCharsets.UTF_8.name());
                properties.setExpiration(String.valueOf(messageTtl.toMillis()));
                Message message = new Message(gson.toJson(payload).getBytes(StandardCharsets.UTF_8), properties);
                CorrelationData correlation = new CorrelationData();
                rabbitTemplate.send(extractExchange, extractRoutingKey, message, correlation);
                CorrelationData.Confirm confirm = correlation.getFuture()
                        .get(confirmTimeout.toMillis(), TimeUnit.MILLISECONDS);
                if (!confirm.ack()) {
                    log.warn("RabbitMQ rejected the extraction request. documentId={} attempt={} reason={}",
                            document.getId(), attempt, confirm.reason());
                    continue;
                }
                if (correlation.getReturned() != null) {
                    log.warn("RabbitMQ could not route the extraction request. documentId={} attempt={} reply={}",
                            document.getId(), attempt, correlation.getReturned().getReplyText());
                    continue;
                }
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                log.warn("Interrupted while waiting for the RabbitMQ confirm. documentId={}", document.getId());
                return false;
            } catch (TimeoutException exception) {
                log.warn("RabbitMQ did not confirm the extraction request in time. documentId={} attempt={}",
                        document.getId(), attempt);
                continue;
            } catch (Exception exception) {
                continue;
            }
            log.info("RabbitMQ confirmed the extraction request. documentId={} attempt={}", document.getId(), attempt);
            return true;
        }
        return false;
    }

    /**
     * Persists dispatch state and its failure reason, or clears old errors, after the upload commits.
     * Preserves later document states and logs database failures without publishing the request again.
     */
    private void markDocumentDispatchState(DocumentEntity document, DocumentState dispatchState) {
        log.info("Start updating the dispatch state.");
        UUID documentId = document.getId();
        try {
            int updatedDocuments = notifications.recordDispatch(document, dispatchState);
            if (updatedDocuments == 0) {
                return;
            }
            statusNotifications.notifyCommitted(new DocumentStatusChangedEvent(document.getUploadedById(),
                    new org.involens_be.dto.response.DocumentStatusResponse(documentId, dispatchState,
                            dispatchState == DocumentState.PENDING_FAILURE ? DISPATCH_FAILED_CODE : null,
                            dispatchState == DocumentState.PENDING_FAILURE ? DISPATCH_FAILED_MESSAGE : null)));
        } catch (RuntimeException exception) {
            // Keep the dispatch outcome even if its state cannot be saved.
        }
    }

    /**
     * Processes one AI result delivery with up to four attempts, waiting 1s, 5s and 15s between attempts.
     * Invalid results (IllegalArgumentException) skip retries; exhausted or invalid results are moved to the
     * dead letter queue. If that move fails, the exception propagates so RabbitMQ requeues the delivery.
     *
     * @param message raw delivery from the AI result queue
     * @param deadLetterQueue queue receiving results that cannot be persisted
     */
    public void handleResultDelivery(Message message, String deadLetterQueue) {
        log.info("Start handling extraction result delivery.");
        String body = new String(message.getBody(), StandardCharsets.UTF_8);
        for (int attempt = 1; attempt <= MAX_RESULT_ATTEMPTS; attempt++) {
            try {
                receiveResult(body);
                return;
            } catch (IllegalArgumentException exception) {
                moveToDeadLetterQueue(message, deadLetterQueue);
                return;
            } catch (RuntimeException exception) {
                if (attempt == MAX_RESULT_ATTEMPTS) {
                    moveToDeadLetterQueue(message, deadLetterQueue);
                    return;
                }
                waitBeforeResultRetry(attempt);
            }
        }
    }

    /** Pauses before the next result attempt; an interruption propagates so the delivery is requeued, not lost. */
    private void waitBeforeResultRetry(int attempt) {
        log.info("Start waiting before a delivery retry.");
        long delay = resultRetryDelaysMillis[attempt - 1];
        try {
            Thread.sleep(delay);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Extraction result retry interrupted", exception);
        }
    }

    /** Publishes the original delivery to the dead letter queue; a publish failure propagates to requeue it. */
    private void moveToDeadLetterQueue(Message message, String deadLetterQueue) {
        log.info("Start moving a result to the dead letter queue.");
        try {
            rabbitTemplate.send("", deadLetterQueue, message);
        } catch (RuntimeException exception) {
            throw exception;
        }
    }

    /** Persists the received AI outcome before allowing the queue listener to acknowledge delivery. */
    public void receiveResult(String message) {
        log.info("Start receiving an extraction result.");
        try {
            aiExtractionResultService.saveResult(message);
        } catch (RuntimeException exception) {
            throw exception;
        }
    }
}
