package org.involens_be.dto.response;

import lombok.extern.slf4j.Slf4j;


import com.google.gson.annotations.Expose;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.NoArgsConstructor;

import java.util.Map;

@NoArgsConstructor
@Builder
@AllArgsConstructor
@Slf4j
public class BaseResponse<T> {

    @Expose
    public int status;

    @Expose
    public Error error;

    @Expose
    public T data;

    /** Builds a result with the supplied code and message. */
    public static <T> BaseResponse<T> ok(T data, String message) {
        log.info("Start building a result with a message.");
        Error err = Error.builder()
                .code("00")
                .message(message == null ? "Success" : message)
                .build();
        return BaseResponse.<T>builder().status(0).error(err).data(data).build();
    }

    /** Builds a result with the supplied code and message. */
    public static <T> BaseResponse<T> ok(T data, String code, String message) {
        log.info("Start building a result with a message.");
        Error err = Error.builder().code(code).message(message).build();
        return BaseResponse.<T>builder().status(1).error(err).data(data).build();
    }

    /** Builds an error result. */
    public static <T> BaseResponse<T> error(T data, String code, String message) {
        log.info("Start building an error result.");
        Error err = Error.builder()
                .code(code)
                .message(message == null ? "Error" : message)
                .build();
        return BaseResponse.<T>builder().status(1).error(err).data(data).build();
    }

    /** Builds a successful result. */
    public static <T> BaseResponse<T> success(T data) {
        log.info("Start building a successful result.");
        return BaseResponse.<T>builder().status(0).data(data).build();
    }

    /** Builds a successful result. */
    public static <T> BaseResponse<T> success(T data, String filename) {
        log.info("Start building a successful result.");
        BaseResponse<T> response = BaseResponse.<T>builder()
                .status(0)
                .data(data)
                .build();
        return response;
    }

    @Builder
    public static class Error {

        @Expose
        public String code;

        @Expose
        public String message;
    }
}

