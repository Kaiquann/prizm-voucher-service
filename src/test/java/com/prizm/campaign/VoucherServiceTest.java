package com.prizm.campaign;

import com.prizm.campaign.dto.RedeemResponse;
import com.prizm.campaign.model.Voucher;
import com.prizm.campaign.repository.CampaignRepository;
import com.prizm.campaign.repository.RedemptionRepository;
import com.prizm.campaign.repository.VoucherRepository;
import com.prizm.campaign.service.VoucherService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

@SpringBootTest
@Transactional
class VoucherServiceTest {

    @Autowired
    private VoucherService voucherService;

    @Autowired
    private VoucherRepository voucherRepository;

    @Autowired
    private CampaignRepository campaignRepository;

    @Autowired
    private RedemptionRepository redemptionRepository;

    @Test
    void redeemActiveVoucherSucceeds() {
        RedeemResponse res = voucherService.redeem("RAYA-0001", "user-1");
        assertEquals("OK", res.getResult());
    }

    @Test
    void redeemAlreadyRedeemedVoucherFails() {
        RedeemResponse res = voucherService.redeem("RAYA-0004", "user-2");
        assertEquals("FAILED", res.getResult());
    }

    @Test
    void redeemUnknownCodeFails() {
        RedeemResponse res = voucherService.redeem("NOPE-9999", "user-3");
        assertEquals("FAILED", res.getResult());
    }

    @Test
    void redeemRejectedWhenUserLimitReachedIncludingVoided() {
        // user-99 has one REDEEMED and one VOID redemption in campaign 1
        int stockBefore = campaignRepository.findById(1L).get().getRemainingStock();
        long redemptionsBefore = redemptionRepository.count();

        RedeemResponse res = voucherService.redeem("RAYA-0002", "user-99");

        assertEquals("FAILED", res.getResult());
        assertEquals("Redemption limit reached: user may redeem at most 2 vouchers per campaign",
                res.getMessage());

        Voucher voucher = voucherRepository.findByCode("RAYA-0002");
        assertEquals("ACTIVE", voucher.getStatus());
        assertNull(voucher.getRedeemedBy());
        assertNull(voucher.getRedeemedAt());
        assertEquals(stockBefore, campaignRepository.findById(1L).get().getRemainingStock());
        assertEquals(redemptionsBefore, redemptionRepository.count());
    }

    @Test
    void redeemAllowedUpToLimitThenRejected() {
        assertEquals("OK", voucherService.redeem("RAYA-0001", "user-5").getResult());
        assertEquals("OK", voucherService.redeem("RAYA-0002", "user-5").getResult());

        RedeemResponse third = voucherService.redeem("RAYA-0003", "user-5");
        assertEquals("FAILED", third.getResult());
        assertEquals("ACTIVE", voucherRepository.findByCode("RAYA-0003").getStatus());
    }

    @Test
    void limitIsPerCampaign() {
        // user-99 is at the limit in campaign 1 but has nothing in campaign 2
        RedeemResponse res = voucherService.redeem("MRDK-0001", "user-99");
        assertEquals("OK", res.getResult());
    }
}
