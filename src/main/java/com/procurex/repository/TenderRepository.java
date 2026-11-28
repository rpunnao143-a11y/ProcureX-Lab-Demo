
package com.procurex.repository;

import com.procurex.entity.Tender;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface TenderRepository extends JpaRepository<Tender, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select tender from Tender tender where tender.id = :id")
    Optional<Tender> findByIdForUpdate(@Param("id") Long id);
}
