package org.involens_be.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import org.involens_be.config.OpenApiConfig;
import org.involens_be.dto.request.SpendingDashboardRequest;
import org.involens_be.dto.response.BaseResponse;
import org.involens_be.dto.response.SpendingDashboardResponse;
import org.involens_be.service.SpendingDashboardService;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@Slf4j
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/dashboard/spending")
public class SpendingDashboardController {
    private final SpendingDashboardService service;

    /** Returns spending for the authenticated uploader only, regardless of their role. */
    @GetMapping
    @Operation(summary = "Personal spending dashboard", description = "Requires year (1-9999); month (1-12) is optional. "
            + "Only the caller's ACTIVE documents are visible, including for MANAGER. Spending uses EXTRACT_SUCCESS "
            + "invoices with dates and amounts; pending counts use REVIEW_REQUIRED within the selected invoice dates. "
            + "Currency is ignored. Returns twelve months, top five suppliers plus Other, and previous-period comparison.",
            security = @SecurityRequirement(name = OpenApiConfig.BEARER_AUTH_SCHEME))
    public BaseResponse<SpendingDashboardResponse> report(
            @Valid @ModelAttribute @ParameterObject SpendingDashboardRequest request,
            @Parameter(hidden = true) @AuthenticationPrincipal Jwt jwt) {
        log.info("Received personal spending dashboard request. year={}, month={}", request.getYear(), request.getMonth());
        Object userId = jwt.getClaim("userId");
        if (!(userId instanceof Number number)) {
            log.error("Dashboard token has no numeric userId");
            throw new IllegalStateException("Authenticated token does not contain a valid userId");
        }
        var result = service.report(request, number.longValue());
        log.info("Returning personal spending dashboard. userId={}", number.longValue());
        return BaseResponse.success(result);
    }
}
