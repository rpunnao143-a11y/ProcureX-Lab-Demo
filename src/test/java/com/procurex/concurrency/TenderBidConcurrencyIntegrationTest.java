package com.procurex.concurrency;

import com.procurex.entity.Bid;
import com.procurex.entity.BidStatus;
import com.procurex.entity.Tender;
import com.procurex.entity.TenderStatus;
import com.procurex.entity.User;
import com.procurex.repository.BidRepository;
import com.procurex.repository.NotificationRepository;
import com.procurex.repository.TenderRepository;
import com.procurex.repository.UserRepository;
import com.procurex.service.BidService;
import com.procurex.service.EmailService;
import com.procurex.service.TenderService;
import com.procurex.testsupport.IsolatedMySqlIntegrationTest;
import com.procurex.testsupport.IntegrationTestUserFixtures;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Real MySQL concurrency coverage; guarded to the dedicated test database. */
@IsolatedMySqlIntegrationTest
class TenderBidConcurrencyIntegrationTest {

    private static final long CONCURRENCY_TIMEOUT_SECONDS = 30;

    @Autowired
    private TenderService tenderService;

    @Autowired
    private BidService bidService;

    @Autowired
    private TenderRepository tenderRepository;

    @Autowired
    private BidRepository bidRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private NotificationRepository notificationRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @MockitoBean
    private EmailService emailService;

    private Tender tender;
    private User bidder;
    private User officer;
    private final Set<Long> notificationIdsBeforeTest = new HashSet<>();

    @BeforeEach
    void createIsolatedFixtures() {
        bidder = IntegrationTestUserFixtures.ensureBidder(userRepository, passwordEncoder);
        officer = IntegrationTestUserFixtures.ensureOfficer(userRepository, passwordEncoder);

        notificationRepository
                .findByRecipient_EmailOrderByCreatedAtDesc(bidder.getEmail())
                .forEach(notification -> notificationIdsBeforeTest.add(notification.getId()));

        Tender fixture = new Tender();
        fixture.setTitle("Concurrency Integration Tender");
        fixture.setDescription("Dedicated MySQL concurrency test fixture.");
        fixture.setDeadline(LocalDate.now().plusDays(30));
        fixture.setDepartment("Concurrency Tests");
        fixture.setEstimatedBudget(new BigDecimal("100000.00"));
        fixture.setEligibilityRequirements("Test fixture only.");
        fixture.setStatus(TenderStatus.OPEN);
        tender = tenderRepository.saveAndFlush(fixture);
    }

    @Test
    void concurrentAwardsLeaveExactlyOneConsistentWinner() throws Exception {
        Bid first = createBid("41000.00");
        Bid second = createBid("42000.00");
        closeFixtureTender();

        List<Attempt<Object>> outcomes = runConcurrently(
                () -> tenderService.awardTender(
                        tender.getId(), first.getId(), officer.getEmail()),
                () -> tenderService.awardTender(
                        tender.getId(), second.getId(), officer.getEmail()));

        assertOneSucceeded(outcomes);
        Tender persistedTender = tenderRepository.findById(tender.getId()).orElseThrow();
        List<Bid> persistedBids = bidsForFixture();
        List<Bid> accepted = persistedBids.stream()
                .filter(bid -> bid.getStatus() == BidStatus.ACCEPTED)
                .toList();

        assertEquals(TenderStatus.AWARDED, persistedTender.getStatus());
        assertEquals(1, accepted.size());
        assertTrue(Set.of(first.getId(), second.getId()).contains(accepted.getFirst().getId()));
        assertTrue(persistedBids.stream()
                .allMatch(bid -> bid.getStatus() != BidStatus.PENDING));
    }

    @Test
    void competingAcceptancesCannotCreateTwoWinners() throws Exception {
        Bid first = createBid("51000.00");
        Bid second = createBid("52000.00");
        closeFixtureTender();

        List<Attempt<Object>> outcomes = runConcurrently(
                () -> bidService.decideBid(first.getId(), "ACCEPTED", officer.getEmail()),
                () -> bidService.decideBid(second.getId(), "ACCEPTED", officer.getEmail()));

        assertOneSucceeded(outcomes);
        List<Bid> persistedBids = bidsForFixture();
        assertEquals(1, persistedBids.stream()
                .filter(bid -> bid.getStatus() == BidStatus.ACCEPTED)
                .count());
        assertEquals(1, persistedBids.stream()
                .filter(bid -> bid.getStatus() == BidStatus.PENDING)
                .count());
        assertEquals(TenderStatus.CLOSED,
                tenderRepository.findById(tender.getId()).orElseThrow().getStatus());
    }

    @Test
    void awardRacingWithDecisionLeavesAConsistentClosedOrAwardedTender()
            throws Exception {
        Bid selectedWinner = createBid("61000.00");
        Bid competingBid = createBid("62000.00");
        closeFixtureTender();

        List<Attempt<Object>> outcomes = runConcurrently(
                () -> tenderService.awardTender(
                        tender.getId(), selectedWinner.getId(), officer.getEmail()),
                () -> bidService.decideBid(
                        competingBid.getId(), "ACCEPTED", officer.getEmail()));

        assertOneSucceeded(outcomes);
        Tender persistedTender = tenderRepository.findById(tender.getId()).orElseThrow();
        List<Bid> persistedBids = bidsForFixture();
        long acceptedCount = persistedBids.stream()
                .filter(bid -> bid.getStatus() == BidStatus.ACCEPTED)
                .count();

        assertEquals(1, acceptedCount);
        if (persistedTender.getStatus() == TenderStatus.AWARDED) {
            assertEquals(BidStatus.ACCEPTED, findBid(persistedBids, selectedWinner.getId()).getStatus());
            assertEquals(BidStatus.REJECTED, findBid(persistedBids, competingBid.getId()).getStatus());
            assertFalse(persistedBids.stream()
                    .anyMatch(bid -> bid.getStatus() == BidStatus.PENDING));
        } else {
            assertEquals(TenderStatus.CLOSED, persistedTender.getStatus());
            assertEquals(BidStatus.ACCEPTED, findBid(persistedBids, competingBid.getId()).getStatus());
            assertEquals(BidStatus.PENDING, findBid(persistedBids, selectedWinner.getId()).getStatus());
        }
    }

    @Test
    void bidSubmissionRacingWithClosureNeverSubmitsAfterClosure()
            throws Exception {
        List<Attempt<Object>> outcomes = runConcurrently(
                () -> bidService.submitBid(tender.getId(), "Concurrency Test Co.",
                        new BigDecimal("71000.00"), bidder.getEmail()),
                () -> tenderService.closeTender(tender.getId(), officer.getEmail()));

        Attempt<?> submission = outcomes.get(0);
        Attempt<?> closure = outcomes.get(1);
        assertTrue(closure.succeeded(), "Tender closure must complete successfully.");
        if (!submission.succeeded()) {
            assertTrue(submission.failure() instanceof IllegalArgumentException,
                    "A submission that loses the race must be rejected as closed.");
        }
        assertEquals(TenderStatus.CLOSED,
                tenderRepository.findById(tender.getId()).orElseThrow().getStatus());

        List<Bid> persistedBids = bidsForFixture();
        assertEquals(submission.succeeded() ? 1 : 0, persistedBids.size());
        assertTrue(persistedBids.stream()
                .allMatch(bid -> bid.getStatus() == BidStatus.PENDING));
        assertThrows(IllegalArgumentException.class,
                () -> bidService.submitBid(tender.getId(), "Late Test Co.",
                        new BigDecimal("72000.00"), bidder.getEmail()));
    }

    private void closeFixtureTender() {
        tender = tenderService.closeTender(tender.getId(), officer.getEmail());
    }

    private Bid createBid(String amount) {
        return bidService.submitBid(tender.getId(), "Concurrency Test Co.",
                new BigDecimal(amount), bidder.getEmail());
    }

    private List<Bid> bidsForFixture() {
        return bidRepository.findByTenderId(tender.getId());
    }

    private static Bid findBid(List<Bid> bids, Long id) {
        return bids.stream().filter(bid -> id.equals(bid.getId()))
                .findFirst().orElseThrow();
    }

    private List<Attempt<Object>> runConcurrently(
            Callable<?> firstCall,
            Callable<?> secondCall) throws Exception {

        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);

        try {
            Future<Attempt<Object>> first = executor.submit(
                    concurrentCall(ready, start, firstCall));
            Future<Attempt<Object>> second = executor.submit(
                    concurrentCall(ready, start, secondCall));

            assertTrue(ready.await(CONCURRENCY_TIMEOUT_SECONDS, TimeUnit.SECONDS),
                    "Both worker threads must be ready before releasing them.");
            start.countDown();

            return List.of(
                    first.get(CONCURRENCY_TIMEOUT_SECONDS, TimeUnit.SECONDS),
                    second.get(CONCURRENCY_TIMEOUT_SECONDS, TimeUnit.SECONDS));
        } finally {
            start.countDown();
            executor.shutdownNow();
            assertTrue(executor.awaitTermination(
                            CONCURRENCY_TIMEOUT_SECONDS, TimeUnit.SECONDS),
                    "Concurrency workers did not terminate cleanly.");
        }
    }

    private Callable<Attempt<Object>> concurrentCall(
            CountDownLatch ready,
            CountDownLatch start,
            Callable<?> operation) {

        return () -> {
            ready.countDown();
            try {
                if (!start.await(CONCURRENCY_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("Timed out waiting to start concurrent operation.");
                }
                return Attempt.success(operation.call());
            } catch (RuntimeException exception) {
                return Attempt.failure(exception);
            } catch (Exception exception) {
                throw new IllegalStateException("Concurrent operation failed unexpectedly.", exception);
            }
        };
    }

    private static void assertOneSucceeded(List<Attempt<Object>> attempts) {
        assertEquals(1, attempts.stream().filter(attempt -> attempt.succeeded()).count(),
                "Exactly one competing operation should commit successfully.");
        attempts.stream().filter(attempt -> !attempt.succeeded()).forEach(attempt -> {
            assertNotNull(attempt.failure());
            assertTrue(attempt.failure() instanceof IllegalArgumentException,
                    "The losing operation should be rejected by business validation.");
        });
    }

    @AfterEach
    void removeOnlyFixturesCreatedForThisTest() {
        if (bidder != null) {
            notificationRepository
                    .findByRecipient_EmailOrderByCreatedAtDesc(bidder.getEmail())
                    .stream()
                    .filter(notification -> !notificationIdsBeforeTest.contains(notification.getId()))
                    .forEach(notification -> notificationRepository.deleteById(notification.getId()));
        }
        if (tender != null && tender.getId() != null) {
            List<Bid> fixtureBids = bidRepository.findByTenderId(tender.getId());
            if (!fixtureBids.isEmpty()) {
                bidRepository.deleteAll(fixtureBids);
            }
            tenderRepository.deleteById(tender.getId());
        }
    }

    static record Attempt<T>(T value, RuntimeException failure) {
        private static <T> Attempt<T> success(T value) {
            return new Attempt<>(value, null);
        }

        private static <T> Attempt<T> failure(RuntimeException failure) {
            return new Attempt<>(null, failure);
        }

        boolean succeeded() {
            return failure == null;
        }
    }
}
