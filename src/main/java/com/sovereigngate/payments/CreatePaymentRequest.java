package com.sovereigngate.payments;

import com.sovereigngate.providers.ProviderType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import java.math.BigDecimal;

public record CreatePaymentRequest(
        @NotNull ProviderType provider,

        @NotNull @Positive @Digits(integer = 16, fraction = 2)
        BigDecimal amount,

        @NotNull @Pattern(regexp = "[A-Z]{3}", message = "must be a three-letter code such as UGX")
        String currency,

        @NotNull @Valid Customer customer,

        @NotNull @Pattern(regexp = "[A-Za-z0-9._/-]{1,100}", message = "must be 1 to 100 letters, digits or . _ / -")
        String reference) {

    public record Customer(
            @NotNull
            @Pattern(
                    regexp = "[1-9][0-9]{9,14}",
                    message = "must be in international format without +, such as 2567XXXXXXXX")
            String phone) {

        /** Leaves out the phone number, so logging a request cannot leak personal data. */
        @Override
        public String toString() {
            return "Customer[phone=hidden]";
        }
    }
}
