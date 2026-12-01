package com.prizm.campaign;

import com.prizm.campaign.dto.RedeemResponse;
import com.prizm.campaign.model.Campaign;
import com.prizm.campaign.model.Voucher;
import com.prizm.campaign.repository.CampaignRepository;
import com.prizm.campaign.repository.RedemptionRepository;
import com.prizm.campaign.repository.VoucherRepository;
import com.prizm.campaign.service.AuditClient;
import com.prizm.campaign.service.VoucherService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.annotation.DirtiesContext;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

// Not @Transactional: redeem really commits, and every check below reads fresh from the DB.
// Own DB + fresh context per test, so committed data never leaks between tests.
@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:redemptionlimitdb")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class RedemptionLimitTest {

    @Autowired
    private VoucherService voucherService;

    @Autowired
    private VoucherRepository voucherRepository;

    @Autowired
    private CampaignRepository campaignRepository;

    @Autowired
    private RedemptionRepository redemptionRepository;

    @MockBean
    private AuditClient auditClient;

    @Test
    void rejectedUserChangesNothing() {
        // user-99 has one REDEEMED and one VOID redemption in campaign 1, so is at the limit of 2
        List<String> vouchersBefore = voucherSnapshot();
        List<String> campaignsBefore = campaignSnapshot();
        long redemptionsBefore = redemptionRepository.count();

        RedeemResponse res = voucherService.redeem("RAYA-0002", "user-99");

        assertEquals("FAILED", res.getResult());
        assertEquals("Redemption limit reached: user may redeem at most 2 vouchers per campaign",
                res.getMessage());

        assertEquals(vouchersBefore, voucherSnapshot());
        assertEquals(campaignsBefore, campaignSnapshot());
        assertEquals(redemptionsBefore, redemptionRepository.count());
        assertEquals(2, redemptionRepository.countByCampaignIdAndUserId(1L, "user-99"));
        verifyNoInteractions(auditClient);
    }

    @Test
    void userBelowLimitCanStillRedeem() {
        assertEquals("OK", voucherService.redeem("RAYA-0001", "user-88").getResult());
        int stockBefore = campaignRepository.findById(1L).get().getRemainingStock();

        // user-88 now has 1 of 2 redemptions, so the second must still go through
        RedeemResponse res = voucherService.redeem("RAYA-0002", "user-88");

        assertEquals("OK", res.getResult());
        assertEquals("RAYA-0002", res.getVoucherCode());
        assertEquals(stockBefore - 1, res.getRemainingStock());

        Voucher voucher = voucherRepository.findByCode("RAYA-0002");
        assertEquals("REDEEMED", voucher.getStatus());
        assertEquals("user-88", voucher.getRedeemedBy());
        assertNotNull(voucher.getRedeemedAt());
        assertEquals(stockBefore - 1, campaignRepository.findById(1L).get().getRemainingStock());
        assertEquals(2, redemptionRepository.countByCampaignIdAndUserId(1L, "user-88"));
        verify(auditClient).recordRedemption("ACME", "RAYA-0002", "user-88");
    }

    private List<String> voucherSnapshot() {
        return voucherRepository.findAll().stream()
                .map(v -> v.getCode() + "|" + v.getStatus() + "|" + v.getRedeemedBy() + "|" + v.getRedeemedAt())
                .sorted()
                .toList();
    }

    private List<String> campaignSnapshot() {
        return campaignRepository.findAll().stream()
                .map(c -> c.getId() + "|" + c.getRemainingStock() + "|" + c.isActive())
                .sorted()
                .toList();
    }
}
