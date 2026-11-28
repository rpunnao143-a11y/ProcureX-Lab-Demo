
package com.procurex.repository;

import com.procurex.entity.Tender;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface TenderRepository extends JpaRepository<Tender, Long> {

    @Query(value = "SELECT * FROM tenders WHERE id = :id FOR UPDATE", nativeQuery = true)
    Optional<Tender> findByIdForUpdate(@Param("id") Long id);
}
