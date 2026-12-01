package com.prizm.campaign;

import com.prizm.campaign.dto.RedeemResponse;
import com.prizm.campaign.model.Campaign;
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

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

// Not @Transactional: each redeem must really commit for the threads to contend.
// Own DB + fresh context per test, so committed data never leaks between tests.
@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:concurrencydb")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class VoucherServiceConcurrencyTest {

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

    private record Request(String code, String userId) {}

    @Test
    void sameVoucherIsRedeemedOnlyOnce() throws Exception {
        int stockBefore = campaignRepository.findById(1L).get().getRemainingStock();

        List<Request> requests = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            requests.add(new Request("RAYA-0002", "user-c" + i));
        }
        List<RedeemResponse> results = redeemConcurrently(requests);

        assertEquals(1, countOk(results));
        assertEquals("REDEEMED", voucherRepository.findByCode("RAYA-0002").getStatus());
        assertEquals(1, redemptionRepository.findByVoucherId(2L).size());
        assertEquals(stockBefore - 1, campaignRepository.findById(1L).get().getRemainingStock());
        verify(auditClient, times(1)).recordRedemption(any(), eq("RAYA-0002"), any());
    }

    @Test
    void userCannotExceedLimitWithParallelRequests() throws Exception {
        int stockBefore = campaignRepository.findById(1L).get().getRemainingStock();

        List<RedeemResponse> results = redeemConcurrently(List.of(
                new Request("RAYA-0001", "user-77"),
                new Request("RAYA-0002", "user-77"),
                new Request("RAYA-0003", "user-77"),
                new Request("RAYA-0006", "user-77")));

        assertEquals(2, countOk(results));
        assertEquals(2, redemptionRepository.countByCampaignIdAndUserId(1L, "user-77"));
        assertEquals(stockBefore - 2, campaignRepository.findById(1L).get().getRemainingStock());
    }

    @Test
    void stockIsNeverOversold() throws Exception {
        Campaign campaign = campaignRepository.findById(2L).get();
        campaign.setRemainingStock(1);
        campaignRepository.save(campaign);

        List<RedeemResponse> results = redeemConcurrently(List.of(
                new Request("MRDK-0001", "user-a"),
                new Request("MRDK-0002", "user-b")));

        assertEquals(1, countOk(results));
        assertEquals(1, results.stream().filter(r -> "Campaign out of stock".equals(r.getMessage())).count());
        assertEquals(0, campaignRepository.findById(2L).get().getRemainingStock());
        assertEquals(1, redemptionRepository.findByCampaignId(2L).size());
    }

    // releases all requests at the same instant; a thread that throws fails the test via Future.get
    private List<RedeemResponse> redeemConcurrently(List<Request> requests) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(requests.size());
        try {
            CountDownLatch start = new CountDownLatch(1);
            List<Future<RedeemResponse>> futures = new ArrayList<>();
            for (Request r : requests) {
                futures.add(pool.submit(() -> {
                    start.await();
                    return voucherService.redeem(r.code(), r.userId());
                }));
            }
            start.countDown();

            List<RedeemResponse> results = new ArrayList<>();
            for (Future<RedeemResponse> f : futures) {
                results.add(f.get(30, TimeUnit.SECONDS));
            }
            return results;
        } finally {
            pool.shutdownNow();
        }
    }

    private long countOk(List<RedeemResponse> results) {
        return results.stream().filter(r -> "OK".equals(r.getResult())).count();
    }
}
