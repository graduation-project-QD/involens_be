package org.involens_be.dto.request;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;

/** Selects an invoice calendar year and optionally one month within it. */
@Getter
@Setter
public class SpendingDashboardRequest {
    @NotNull
    @Min(1)
    @Max(9999)
    private Integer year;
    @Min(1)
    @Max(12)
    private Integer month;
}
