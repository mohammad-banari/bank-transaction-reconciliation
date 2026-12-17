package dev.banari.recon;

import com.fasterxml.jackson.annotation.JsonFormat;
import java.math.BigDecimal;
import java.time.LocalDate;

public record Payment(String id, String account, LocalDate date,
                      @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal amount, Status status) {
    public enum Status { COMPLETED, PENDING, FAILED }
    public enum Source { LEDGER, SETTLEMENT }
}
