package com.payo.ledger;

import com.payo.config.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Enforces immutable, balanced double-entry ledger postings using integer minor units and row-level locking.
 */
@Service
public class LedgerService {

    public static final UUID SANDBOX_FAUCET_OWNER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");

    private final AccountRepository accountRepository;
    private final LedgerTransactionRepository ledgerTransactionRepository;
    private final LedgerEntryRepository ledgerEntryRepository;

    public LedgerService(
            AccountRepository accountRepository,
            LedgerTransactionRepository ledgerTransactionRepository,
            LedgerEntryRepository ledgerEntryRepository
    ) {
        this.accountRepository = accountRepository;
        this.ledgerTransactionRepository = ledgerTransactionRepository;
        this.ledgerEntryRepository = ledgerEntryRepository;
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public Account ensureAccount(
            OwnerType ownerType,
            UUID ownerId,
            AccountKind kind,
            String currency,
            boolean allowNegative
    ) {
        return accountRepository.findByOwnerTypeAndOwnerIdAndAccountKindAndCurrency(ownerType, ownerId, kind, currency)
                .orElseGet(() -> {
                    Instant now = Instant.now();
                    return accountRepository.save(new Account(
                            UUID.randomUUID(),
                            ownerType,
                            ownerId,
                            kind,
                            currency,
                            0L,
                            allowNegative,
                            AccountStatus.ACTIVE,
                            now,
                            now
                    ));
                });
    }

    @Transactional(readOnly = true)
    public Account getAccount(OwnerType ownerType, UUID ownerId, AccountKind kind, String currency) {
        return accountRepository.findByOwnerTypeAndOwnerIdAndAccountKindAndCurrency(ownerType, ownerId, kind, currency)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "ACCOUNT_NOT_FOUND", "Ledger account not found"));
    }

    @Transactional(readOnly = true)
    public UUID getAccountId(OwnerType ownerType, UUID ownerId, AccountKind kind, String currency) {
        return accountRepository.findAccountId(ownerType, ownerId, kind, currency)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "ACCOUNT_NOT_FOUND", "Ledger account not found"));
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public Account[] lockAccountPair(UUID firstTargetId, UUID secondTargetId) {
        UUID firstId = firstTargetId.compareTo(secondTargetId) < 0 ? firstTargetId : secondTargetId;
        UUID secondId = firstId.equals(firstTargetId) ? secondTargetId : firstTargetId;

        Account first = accountRepository.findByIdForUpdate(firstId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "ACCOUNT_NOT_FOUND", "Ledger account missing"));
        Account second = accountRepository.findByIdForUpdate(secondId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "ACCOUNT_NOT_FOUND", "Ledger account missing"));

        return first.getId().equals(firstTargetId)
                ? new Account[]{first, second}
                : new Account[]{second, first};
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public LedgerTransaction postBalancedTransfer(
            UUID debitAccountId,
            UUID creditAccountId,
            long amountMinor,
            String currency,
            LedgerTransactionType txType,
            String referenceType,
            UUID referenceId,
            String description
    ) {
        if (amountMinor <= 0) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_AMOUNT", "Transfer amount must be positive");
        }
        if (debitAccountId.equals(creditAccountId)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "SAME_ACCOUNT_TRANSFER", "Debit and credit accounts must differ");
        }

        // Lock accounts in deterministic UUID order to prevent concurrent deadlocks
        Account[] locked = lockAccountPair(debitAccountId, creditAccountId);
        Account debitAccount = locked[0];
        Account creditAccount = locked[1];

        if (!currency.equals(debitAccount.getCurrency()) || !currency.equals(creditAccount.getCurrency())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "CURRENCY_MISMATCH", "Currency mismatch across accounts");
        }
        if (debitAccount.getStatus() != AccountStatus.ACTIVE || creditAccount.getStatus() != AccountStatus.ACTIVE) {
            throw new ApiException(HttpStatus.CONFLICT, "ACCOUNT_FROZEN", "One or more accounts are frozen");
        }

        Instant now = Instant.now();
        int debited = accountRepository.atomicDebit(debitAccount.getId(), amountMinor, now);
        if (debited == 0) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "INSUFFICIENT_FUNDS", "Insufficient available balance");
        }
        int credited = accountRepository.atomicCredit(creditAccount.getId(), amountMinor, now);
        if (credited == 0) {
            throw new ApiException(HttpStatus.CONFLICT, "ACCOUNT_FROZEN", "Credit account is frozen");
        }
        UUID ledgerTxId = UUID.randomUUID();
        String refCode = "LDG-" + ledgerTxId.toString().substring(0, 8).toUpperCase();
        LedgerTransaction ledgerTx = ledgerTransactionRepository.save(new LedgerTransaction(
                ledgerTxId,
                refCode,
                txType,
                referenceType,
                referenceId,
                currency,
                description,
                now
        ));

        ledgerEntryRepository.saveAll(List.of(
                new LedgerEntry(UUID.randomUUID(), ledgerTxId, debitAccount.getId(), EntryType.DEBIT, amountMinor, currency, now),
                new LedgerEntry(UUID.randomUUID(), ledgerTxId, creditAccount.getId(), EntryType.CREDIT, amountMinor, currency, now)
        ));

        return ledgerTx;
    }

    @Transactional(readOnly = true)
    public boolean isLedgerBalanced() {
        return ledgerEntryRepository.countUnbalancedTransactions() == 0;
    }
}
