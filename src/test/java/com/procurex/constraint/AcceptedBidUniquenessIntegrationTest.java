package com.procurex.constraint;

import com.procurex.entity.Bid;
import com.procurex.entity.BidStatus;
import com.procurex.entity.Tender;
import com.procurex.entity.TenderStatus;
import com.procurex.repository.BidRepository;
import com.procurex.repository.TenderRepository;
import com.procurex.testsupport.IsolatedConstraintMySqlTest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Verifies the test-only accepted-bid uniqueness migration against real MySQL. */
@IsolatedConstraintMySqlTest
class AcceptedBidUniquenessIntegrationTest {

    private static final String COLUMN_METADATA_QUERY = """
            SELECT DATA_TYPE, COLUMN_TYPE, IS_NULLABLE, EXTRA, GENERATION_EXPRESSION
            FROM information_schema.COLUMNS
            WHERE TABLE_SCHEMA = DATABASE()
              AND TABLE_NAME = 'bids'
              AND COLUMN_NAME = 'accepted_tender_id'
            """;
    private static final String INDEX_METADATA_QUERY = """
            SELECT NON_UNIQUE
            FROM information_schema.STATISTICS
            WHERE TABLE_SCHEMA = DATABASE()
              AND TABLE_NAME = 'bids'
              AND INDEX_NAME = 'uq_bids_one_accepted_per_tender'
              AND COLUMN_NAME = 'accepted_tender_id'
            """;

    @Autowired
    private BidRepository bidRepository;

    @Autowired
    private TenderRepository tenderRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private Environment environment;

    private final List<Long> fixtureTenderIds = new ArrayList<>();
    private final List<Long> fixtureBidIds = new ArrayList<>();

    @Test
    void allowsMultiplePendingBidsForOneTender() {
        Tender tender = createTender();

        createBid(tender, BidStatus.PENDING);
        createBid(tender, BidStatus.PENDING);

        assertEquals(2, countBids(tender, BidStatus.PENDING));
    }

    @Test
    void allowsMultipleRejectedBidsForOneTender() {
        Tender tender = createTender();

        createBid(tender, BidStatus.REJECTED);
        createBid(tender, BidStatus.REJECTED);

        assertEquals(2, countBids(tender, BidStatus.REJECTED));
    }

    @Test
    void allowsOneAcceptedBidForATender() {
        Tender tender = createTender();

        Bid accepted = createBid(tender, BidStatus.ACCEPTED);

        assertEquals(BidStatus.ACCEPTED, bidRepository.findById(accepted.getId())
                .orElseThrow().getStatus());
        assertEquals(1, countBids(tender, BidStatus.ACCEPTED));
    }

    @Test
    void rejectsASecondAcceptedBidForTheSameTenderWithMySqlDuplicateKeyViolation() {
        Tender tender = createTender();
        createBid(tender, BidStatus.ACCEPTED);

        DataIntegrityViolationException exception = assertThrows(
                DataIntegrityViolationException.class,
                () -> createBid(tender, BidStatus.ACCEPTED));

        assertTrue(hasMySqlDuplicateKeyViolation(exception),
                "MySQL must report a duplicate-key violation for the accepted-bid unique index.");
        assertEquals(1, countBids(tender, BidStatus.ACCEPTED));
    }

    @Test
    void allowsAcceptedBidsForDifferentTenders() {
        Tender firstTender = createTender();
        Tender secondTender = createTender();

        createBid(firstTender, BidStatus.ACCEPTED);
        createBid(secondTender, BidStatus.ACCEPTED);

        assertEquals(1, countBids(firstTender, BidStatus.ACCEPTED));
        assertEquals(1, countBids(secondTender, BidStatus.ACCEPTED));
    }

    @Test
    void validationProfileStartsWithTheExpectedVirtualUniqueColumn() {
        // The isolated test context has already started with ddl-auto=validate.
        assertEquals("validate", environment.getProperty("spring.jpa.hibernate.ddl-auto"));

        List<GeneratedColumnMetadata> columns = jdbcTemplate.query(
                COLUMN_METADATA_QUERY,
                (resultSet, rowNumber) -> new GeneratedColumnMetadata(
                        resultSet.getString("DATA_TYPE"),
                        resultSet.getString("COLUMN_TYPE"),
                        resultSet.getString("IS_NULLABLE"),
                        resultSet.getString("EXTRA"),
                        resultSet.getString("GENERATION_EXPRESSION")));

        assertEquals(1, columns.size(), "The migration must create exactly one generated column.");
        GeneratedColumnMetadata column = columns.getFirst();
        assertEquals("bigint", column.dataType().toLowerCase(Locale.ROOT));
        assertTrue(column.columnType().toLowerCase(Locale.ROOT).startsWith("bigint"));
        assertFalse(column.columnType().toLowerCase(Locale.ROOT).contains("unsigned"),
                "accepted_tender_id must remain signed like bids.tender_id.");
        assertEquals("YES", column.isNullable());
        assertTrue(column.extra().toUpperCase(Locale.ROOT).contains("VIRTUAL GENERATED"));
        assertFalse(column.generationExpression().isBlank());

        List<Integer> uniqueFlags = jdbcTemplate.query(
                INDEX_METADATA_QUERY,
                (resultSet, rowNumber) -> resultSet.getInt("NON_UNIQUE"));
        assertEquals(List.of(0), uniqueFlags,
                "The named accepted-bid index must be unique and cover the generated column.");
    }

    @AfterEach
    void removeOnlyFixturesCreatedByThisTest() {
        for (Long bidId : fixtureBidIds) {
            if (bidRepository.existsById(bidId)) {
                bidRepository.deleteById(bidId);
            }
        }
        for (Long tenderId : fixtureTenderIds) {
            tenderRepository.deleteById(tenderId);
        }
        fixtureBidIds.clear();
        fixtureTenderIds.clear();
    }

    private Tender createTender() {
        Tender tender = new Tender();
        tender.setTitle("Accepted bid constraint fixture " + System.nanoTime());
        tender.setDescription("Tender created only for the accepted-bid constraint test.");
        tender.setDeadline(LocalDate.now().plusDays(30));
        tender.setDepartment("Constraint tests");
        tender.setEstimatedBudget(new BigDecimal("100000.00"));
        tender.setEligibilityRequirements("Isolated test fixture.");
        tender.setStatus(TenderStatus.OPEN);

        Tender savedTender = tenderRepository.saveAndFlush(tender);
        fixtureTenderIds.add(savedTender.getId());
        return savedTender;
    }

    private Bid createBid(Tender tender, BidStatus status) {
        Bid bid = new Bid();
        bid.setTender(tender);
        bid.setBidderName("Constraint test company");
        bid.setAmount(new BigDecimal("50000.00"));
        bid.setStatus(status);
        Bid savedBid = bidRepository.saveAndFlush(bid);
        fixtureBidIds.add(savedBid.getId());
        return savedBid;
    }

    private long countBids(Tender tender, BidStatus status) {
        return bidRepository.findByTenderId(tender.getId()).stream()
                .filter(bid -> bid.getStatus() == status)
                .count();
    }

    private static boolean hasMySqlDuplicateKeyViolation(Throwable failure) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof SQLException sqlException
                    && sqlException.getErrorCode() == 1062) {
                return true;
            }
        }
        return false;
    }

    private record GeneratedColumnMetadata(
            String dataType,
            String columnType,
            String isNullable,
            String extra,
            String generationExpression) {
    }
}
