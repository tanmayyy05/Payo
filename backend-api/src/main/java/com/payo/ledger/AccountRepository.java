package com.payo.ledger;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface AccountRepository extends JpaRepository<Account, UUID> {

    Optional<Account> findByOwnerTypeAndOwnerIdAndAccountKindAndCurrency(
            OwnerType ownerType,
            UUID ownerId,
            AccountKind accountKind,
            String currency
    );

    @Query("""
            SELECT a.id FROM Account a
            WHERE a.ownerType = :ownerType
              AND a.ownerId = :ownerId
              AND a.accountKind = :accountKind
              AND a.currency = :currency
            """)
    Optional<UUID> findAccountId(
            @Param("ownerType") OwnerType ownerType,
            @Param("ownerId") UUID ownerId,
            @Param("accountKind") AccountKind accountKind,
            @Param("currency") String currency
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT a FROM Account a WHERE a.id = :id")
    Optional<Account> findByIdForUpdate(@Param("id") UUID id);

    @Modifying(flushAutomatically = true)
    @Query("""
            UPDATE Account a
            SET a.balanceMinor = a.balanceMinor - :amountMinor,
                a.updatedAt = :now
            WHERE a.id = :id
              AND a.status = com.payo.ledger.AccountStatus.ACTIVE
              AND (a.allowNegative = TRUE OR a.balanceMinor >= :amountMinor)
            """)
    int atomicDebit(
            @Param("id") UUID id,
            @Param("amountMinor") long amountMinor,
            @Param("now") Instant now
    );

    @Modifying(flushAutomatically = true)
    @Query("""
            UPDATE Account a
            SET a.balanceMinor = a.balanceMinor + :amountMinor,
                a.updatedAt = :now
            WHERE a.id = :id
              AND a.status = com.payo.ledger.AccountStatus.ACTIVE
            """)
    int atomicCredit(
            @Param("id") UUID id,
            @Param("amountMinor") long amountMinor,
            @Param("now") Instant now
    );
}
