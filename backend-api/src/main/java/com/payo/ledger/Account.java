package com.payo.ledger;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "accounts")
public class Account {

    @Id
    private UUID id;

    @Enumerated(EnumType.STRING)
    @Column(name = "owner_type", nullable = false, length = 30)
    private OwnerType ownerType;

    @Column(name = "owner_id", nullable = false)
    private UUID ownerId;

    @Enumerated(EnumType.STRING)
    @Column(name = "account_kind", nullable = false, length = 30)
    private AccountKind accountKind;

    @Column(nullable = false, length = 3)
    private String currency;

    @Column(name = "balance_minor", nullable = false)
    private long balanceMinor;

    @Column(name = "allow_negative", nullable = false)
    private boolean allowNegative;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private AccountStatus status;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Account() {
    }

    public Account(
            UUID id,
            OwnerType ownerType,
            UUID ownerId,
            AccountKind accountKind,
            String currency,
            long balanceMinor,
            boolean allowNegative,
            AccountStatus status,
            Instant createdAt,
            Instant updatedAt
    ) {
        this.id = id;
        this.ownerType = ownerType;
        this.ownerId = ownerId;
        this.accountKind = accountKind;
        this.currency = currency;
        this.balanceMinor = balanceMinor;
        this.allowNegative = allowNegative;
        this.status = status;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    public UUID getId() {
        return id;
    }

    public OwnerType getOwnerType() {
        return ownerType;
    }

    public UUID getOwnerId() {
        return ownerId;
    }

    public AccountKind getAccountKind() {
        return accountKind;
    }

    public String getCurrency() {
        return currency;
    }

    public long getBalanceMinor() {
        return balanceMinor;
    }

    public boolean isAllowNegative() {
        return allowNegative;
    }

    public AccountStatus getStatus() {
        return status;
    }

    public void applyDelta(long deltaMinor) {
        long next = Math.addExact(this.balanceMinor, deltaMinor);
        if (!allowNegative && next < 0) {
            throw new IllegalStateException("Account balance cannot become negative");
        }
        this.balanceMinor = next;
        this.updatedAt = Instant.now();
    }
}
