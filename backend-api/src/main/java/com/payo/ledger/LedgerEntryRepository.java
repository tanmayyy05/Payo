package com.payo.ledger;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.UUID;

public interface LedgerEntryRepository extends JpaRepository<LedgerEntry, UUID> {

    List<LedgerEntry> findByLedgerTransactionId(UUID ledgerTransactionId);

    @Query("""
            SELECT COUNT(lt)
            FROM LedgerTransaction lt
            WHERE (
                SELECT COALESCE(SUM(CASE WHEN le.entryType = com.payo.ledger.EntryType.CREDIT THEN le.amountMinor ELSE -le.amountMinor END), 0)
                FROM LedgerEntry le
                WHERE le.ledgerTransactionId = lt.id
            ) <> 0
            """)
    long countUnbalancedTransactions();
}
