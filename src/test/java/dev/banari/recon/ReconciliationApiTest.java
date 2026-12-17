package dev.banari.recon;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
        "spring.datasource.url=${TEST_DB_URL:jdbc:h2:mem:tests;MODE=MySQL;DB_CLOSE_DELAY=-1}",
        "spring.datasource.username=${TEST_DB_USER:sa}",
        "spring.datasource.password=${TEST_DB_PASSWORD:}",
        "recon.threshold=10000.00"
})
@AutoConfigureMockMvc
class ReconciliationApiTest {
    private static final String HEADER = "transaction_id,account_id,date,amount,status\n";
    private static final String VALID = HEADER + "OTHER,A,2026-03-01,10,COMPLETED\n";

    @Autowired MockMvc mvc;

    private ResultActions upload(String ledger, String settlement) throws Exception {
        return mvc.perform(multipart("/api/imports")
                .file(new MockMultipartFile("ledger", ledger.getBytes(UTF_8)))
                .file(new MockMultipartFile("settlement", settlement.getBytes(UTF_8)))
                .header("X-Ledger-Check", "1"));
    }

    private String sample(String side) throws Exception {
        return new ClassPathResource("static/samples/" + side + ".csv").getContentAsString(UTF_8);
    }

    @Test
    void demoMatchesByIdAndReplayingDoesNotChangeTotals() throws Exception {
        String ledger = sample("ledger");
        String settlement = sample("settlement");
        upload(ledger, settlement).andExpect(status().isOk())
                .andExpect(jsonPath("$.inserted").value(10))
                .andExpect(jsonPath("$.duplicates").value(1));
        upload(ledger, settlement).andExpect(status().isOk())
                .andExpect(jsonPath("$.inserted").value(0))
                .andExpect(jsonPath("$.duplicates").value(11));
        mvc.perform(get("/api/report")).andExpect(status().isOk())
                .andExpect(jsonPath("$.rows", hasSize(6)))
                .andExpect(jsonPath("$.rows[0].outcome").value("MATCHED"))
                .andExpect(jsonPath("$.rows[0].review").value(false))
                .andExpect(jsonPath("$.rows[1].outcome").value("MATCHED"))
                .andExpect(jsonPath("$.rows[1].review").value(true))
                .andExpect(jsonPath("$.rows[2].differences[0]").value("amount"))
                .andExpect(jsonPath("$.rows[2].ledger.amount").value("125.50"))
                .andExpect(jsonPath("$.rows[3].differences[0]").value("date"))
                .andExpect(jsonPath("$.rows[3].differences[1]").value("status"))
                .andExpect(jsonPath("$.rows[4].outcome").value("LEDGER_ONLY"))
                .andExpect(jsonPath("$.rows[5].outcome").value("SETTLEMENT_ONLY"))
                .andExpect(jsonPath("$.daily", hasSize(4)))
                .andExpect(jsonPath("$.daily[1].difference").value("5.00"))
                .andExpect(jsonPath("$.monthly[0].ledger").value("10365.50"))
                .andExpect(jsonPath("$.monthly[1].difference").value("-55.00"));
    }

    @Test
    void conflictOnSecondSideRollsBackFirstSide() throws Exception {
        upload(VALID, VALID + "OTHER,A,2026-03-01,11,COMPLETED\n")
                .andExpect(status().isConflict());
        assertOtherAbsent();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "wrong,header", HEADER, HEADER + "BAD,A,2026-02-29,3,PENDING",
            HEADER + "BAD,A,2026-01-01,0,PENDING", HEADER + "BAD,A,2026-01-01,0.001,PENDING",
            HEADER + "BAD,,2026-01-01,10,FAILED", HEADER + "BAD,A,2026-01-01,5,OK",
            HEADER + "BAD,A", HEADER + "\"unterminated"})
    void rejectsMalformedInputWithoutPartialWrites(String invalid) throws Exception {
        upload(VALID, invalid).andExpect(status().isBadRequest());
        assertOtherAbsent();
    }

    private void assertOtherAbsent() throws Exception {
        mvc.perform(get("/api/report")).andExpect(status().isOk())
                .andExpect(jsonPath("$.rows[?(@.id == 'OTHER')]").isEmpty());
    }
}
