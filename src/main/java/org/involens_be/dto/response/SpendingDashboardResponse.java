package org.involens_be.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.google.gson.annotations.Expose;
import com.google.gson.annotations.SerializedName;
import java.math.BigDecimal;
import java.util.List;

/** Supplies personal spending totals and chart values without currency conversion. */
public record SpendingDashboardResponse(
        @Expose int year,
        @Expose Integer month,
        @Expose Summary annual,
        @Expose @SerializedName("selected_period") @JsonProperty("selected_period") Summary selectedPeriod,
        @Expose @SerializedName("previous_period_amount") @JsonProperty("previous_period_amount") BigDecimal previousPeriodAmount,
        @Expose @SerializedName("change_percentage") @JsonProperty("change_percentage") BigDecimal changePercentage,
        @Expose @SerializedName("monthly_spending") @JsonProperty("monthly_spending") List<MonthlySpending> monthlySpending,
        @Expose @SerializedName("top_vendors") @JsonProperty("top_vendors") List<VendorSpending> topVendors,
        @Expose @SerializedName("pending_invoice_count") @JsonProperty("pending_invoice_count") long pendingInvoiceCount) {
    public record Summary(
        @Expose @SerializedName("total_amount") @JsonProperty("total_amount") BigDecimal totalAmount,
        @Expose @SerializedName("invoice_count") @JsonProperty("invoice_count") long invoiceCount,
        @Expose @SerializedName("average_invoice_amount") @JsonProperty("average_invoice_amount") BigDecimal averageInvoiceAmount) { }
    public record MonthlySpending(
        @Expose int month,
        @Expose @SerializedName("total_amount") @JsonProperty("total_amount") BigDecimal totalAmount,
        @Expose @SerializedName("invoice_count") @JsonProperty("invoice_count") long invoiceCount) { }
    public record VendorSpending(
        @Expose @SerializedName("vendor_id") @JsonProperty("vendor_id") Long vendorId,
        @Expose @SerializedName("vendor_name") @JsonProperty("vendor_name") String vendorName,
        @Expose @SerializedName("total_amount") @JsonProperty("total_amount") BigDecimal totalAmount,
        @Expose boolean other) { }
}
