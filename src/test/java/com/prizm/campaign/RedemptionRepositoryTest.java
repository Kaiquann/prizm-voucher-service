package com.prizm.campaign;

import com.prizm.campaign.model.Redemption;
import com.prizm.campaign.repository.RedemptionRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;

import java.util.Date;

import static org.junit.jupiter.api.Assertions.assertEquals;

@DataJpaTest
class RedemptionRepositoryTest {

    @Autowired
    private RedemptionRepository redemptionRepository;

    @Test
    void countIncludesVoidedRedemptions() {
        // user-99 has RAYA-0004 (REDEEMED) and RAYA-0005 (VOID) in campaign 1
        assertEquals(2, redemptionRepository.countByCampaignIdAndUserId(1L, "user-99"));
    }

    @Test
    void countIsScopedToCampaign() {
        assertEquals(0, redemptionRepository.countByCampaignIdAndUserId(2L, "user-99"));
    }

    @Test
    void countIsZeroForUserWithNoHistory() {
        assertEquals(0, redemptionRepository.countByCampaignIdAndUserId(1L, "user-new"));
    }

    @Test
    void countIncreasesAfterNewRedemption() {
        redemptionRepository.save(new Redemption(1L, 1L, "user-99", new Date()));
        assertEquals(3, redemptionRepository.countByCampaignIdAndUserId(1L, "user-99"));
    }
}
