
package com.procurex.repository;

import com.procurex.entity.Bid;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface BidRepository extends JpaRepository<Bid, Long> {

    // Get all bids for a particular tender
    @EntityGraph(attributePaths = "tender")
    List<Bid> findByTenderId(Long tenderId);

    boolean existsByTenderId(Long tenderId);

    // Resolve the parent ID before acquiring a bid lock so callers can obey
    // the Tender-first lock order.
    @Query("select bid.tender.id from Bid bid where bid.id = :bidId")
    java.util.Optional<Long> findTenderIdById(@Param("bidId") Long bidId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select bid from Bid bid where bid.id = :bidId")
    java.util.Optional<Bid> findByIdForUpdate(@Param("bidId") Long bidId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select bid from Bid bid where bid.tender.id = :tenderId order by bid.id asc")
    List<Bid> findByTenderIdForUpdate(@Param("tenderId") Long tenderId);

    // Join through Bid.bidder -> User.id. The bidder-supplied company name is not
    // part of the ownership predicate.
    @Query("select bid from Bid bid join fetch bid.bidder owner "
            + "join fetch bid.tender where owner.id = :bidderId")
    List<Bid> findOwnedBidsByBidderId(@Param("bidderId") Long bidderId);

    @Query("select bid.status as status, count(bid) as totalCount "
            + "from Bid bid group by bid.status")
    List<BidStatusCount> countAllBidsByStatus();

    interface BidStatusCount {
        com.procurex.entity.BidStatus getStatus();
        Long getTotalCount();
    }
}
