package org.involens_be.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.involens_be.common.UserRole;
import org.involens_be.config.OpenApiConfig;
import org.involens_be.dto.request.ReviewTaskListRequest;
import org.involens_be.dto.response.BaseResponse;
import org.involens_be.dto.response.ReviewTaskListResponse;
import org.involens_be.service.ReviewTaskService;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.InitBinder;
import org.springframework.web.bind.WebDataBinder;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Slf4j
@RestController
@RequestMapping("/api/v1/review-tasks")
@RequiredArgsConstructor
@Tag(name = "Review Tasks", description = "Human invoice review operations")
public class ReviewTaskController {

    private final ReviewTaskService reviewTaskService;

    /** Lists review tasks visible to the authenticated employee or manager. */
    @Operation(summary = "List visible invoice review tasks",
            description = "Employees see tasks for their uploads; managers see all tasks. "
                    + "Optional q matches filename or uploader, ignoring case. "
                    + "Optional vendor_ids filters by invoice supplier IDs, combined with other filters using AND. "
                    + "Send q and vendor_ids in a JSON body; vendor_ids is an array. Send {} for no text or supplier filter. "
                    + "Other filters and pagination remain query parameters. "
                    + "date_from/date_to filter upload dates inclusively in Asia/Ho_Chi_Minh. "
                    + "Defaults: page=1 and page_size=20 (maximum 100).",
            security = @SecurityRequirement(name = OpenApiConfig.BEARER_AUTH_SCHEME))
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Review-task page returned, possibly empty"),
            @ApiResponse(responseCode = "400", description = "Invalid status, upload-date range or pagination"),
            @ApiResponse(responseCode = "401", description = "JWT is missing or invalid")
    })
    @PostMapping
    public BaseResponse<ReviewTaskListResponse> list(
            @Valid @ModelAttribute("filters") @ParameterObject ReviewTaskListRequest request,
            @RequestBody ReviewTaskListRequest.Filters body,
            @Parameter(hidden = true) @AuthenticationPrincipal Jwt jwt) {
        log.info("Start listing review tasks. userId={}, hasQuery={}, vendor_ids={}, date_from={}, date_to={}, status={}, page={}, page_size={}",
            jwt == null ? null : jwt.getClaims().get("userId"),
            body.q() != null && !body.q().isBlank(), body.vendor_ids(), request.getDate_from(),
            request.getDate_to(), request.getStatus(), request.getPage(), request.getPage_size());
        Long userId = readUserId(jwt);
        UserRole role = readRole(jwt);
        request.setQ(body.q());
        request.setVendor_ids(body.vendor_ids());
        var response = reviewTaskService.listReviewTasks(request, userId, role);
        return BaseResponse.success(response);
    }

    /** Binds date, status and pagination from the URL while text and supplier selections come from JSON. */
    @InitBinder("filters")
    public void bindQueryFilters(WebDataBinder binder) {
        log.info("Start binding review filters.");
        binder.setAllowedFields("date_from", "date_to", "status", "page", "page_size");
    }

    /** Reads the authenticated database user ID embedded in an application-issued JWT. */
    private Long readUserId(Jwt jwt) {
        log.info("Start reading the caller ID.");
        Object userIdClaim = jwt.getClaim("userId");
        if (userIdClaim instanceof Number number) {
            return number.longValue();
        }
        throw new IllegalStateException("Authenticated token does not contain a valid userId");
    }

    /** Reads the application role embedded in an application-issued JWT. */
    private UserRole readRole(Jwt jwt) {
        log.info("Start reading the caller role.");
        String roleClaim = jwt.getClaimAsString("role");
        try {
            return UserRole.valueOf(roleClaim);
        } catch (IllegalArgumentException | NullPointerException exception) {
            throw new IllegalStateException("Authenticated token does not contain a valid role");
        }
    }
}
