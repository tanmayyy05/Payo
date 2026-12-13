package com.payo;

import com.payo.auth.AuthDtos;
import com.payo.auth.AuthService;
import com.payo.auth.AuthenticatedUser;
import com.payo.config.ApiException;
import com.payo.ledger.Account;
import com.payo.ledger.AccountKind;
import com.payo.ledger.LedgerService;
import com.payo.ledger.LedgerTransactionType;
import com.payo.ledger.OwnerType;
import com.payo.payments.ApprovalMethod;
import com.payo.payments.PaymentDtos;
import com.payo.payments.PaymentService;
import com.payo.payments.VerificationMode;
import com.payo.users.UserRole;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
class ConcurrencyAndLedgerTest {

    @Autowired
    private AuthService authService;

    @Autowired
    private LedgerService ledgerService;

    @Autowired
    private PaymentService paymentService;

    @Test
    void concurrentPaymentsAgainstLimitedBalanceNeverOverspend() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 6);
        AuthDtos.AuthResponse cust = authService.register(new AuthDtos.RegisterRequest(
                "Race Customer",
                "race-cust-" + suffix + "@payo.test",
                null,
                "Password@123",
                UserRole.CUSTOMER,
                null,
                "1234"
        ));
        AuthDtos.AuthResponse merch = authService.register(new AuthDtos.RegisterRequest(
                "Race Merchant",
                "race-merch-" + suffix + "@payo.test",
                null,
                "Password@123",
                UserRole.MERCHANT,
                "Race Store " + suffix,
                null
        ));

        Account faucet = ledgerService.ensureAccount(OwnerType.SYSTEM, LedgerService.SANDBOX_FAUCET_OWNER_ID, AccountKind.SANDBOX_FAUCET, "INR", true);
        Account custAcc = ledgerService.getAccount(OwnerType.CUSTOMER, cust.user().id(), AccountKind.AVAILABLE, "INR");
        ledgerService.postBalancedTransfer(
                faucet.getId(),
                custAcc.getId(),
                10_000L, // INR 100.00
                "INR",
                LedgerTransactionType.SANDBOX_TOPUP,
                "TEST_SEED",
                cust.user().id(),
                "Concurrency test funds"
        );

        AuthenticatedUser merchantPrincipal = new AuthenticatedUser(merch.user().id(), merch.user().publicId(), merch.user().email(), UserRole.MERCHANT);
        AuthenticatedUser customerPrincipal = new AuthenticatedUser(cust.user().id(), cust.user().publicId(), cust.user().email(), UserRole.CUSTOMER);

        PaymentDtos.PaymentRequestView req1 = paymentService.createPaymentRequest(
                merchantPrincipal,
                new PaymentDtos.CreatePaymentRequest(8_000L, "INR", "Order 1", null, VerificationMode.NON_FACE_FALLBACK, null)
        );
        PaymentDtos.PaymentRequestView req2 = paymentService.createPaymentRequest(
                merchantPrincipal,
                new PaymentDtos.CreatePaymentRequest(8_000L, "INR", "Order 2", null, VerificationMode.NON_FACE_FALLBACK, null)
        );

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);

        Callable<Boolean> task1 = () -> {
            ready.countDown();
            start.await();
            try {
                paymentService.approveAndExecute(
                        customerPrincipal,
                        req1.id(),
                        "race-1-" + suffix,
                        new PaymentDtos.ApprovePaymentRequest(ApprovalMethod.APP_SESSION, null)
                );
                return true;
            } catch (ApiException ex) {
                return false;
            }
        };

        Callable<Boolean> task2 = () -> {
            ready.countDown();
            start.await();
            try {
                paymentService.approveAndExecute(
                        customerPrincipal,
                        req2.id(),
                        "race-2-" + suffix,
                        new PaymentDtos.ApprovePaymentRequest(ApprovalMethod.APP_SESSION, null)
                );
                return true;
            } catch (ApiException ex) {
                return false;
            }
        };

        Future<Boolean> f1 = pool.submit(task1);
        Future<Boolean> f2 = pool.submit(task2);
        ready.await();
        start.countDown();

        List<Boolean> results = List.of(f1.get(), f2.get());
        pool.shutdown();

        long successes = results.stream().filter(Boolean::booleanValue).count();
        assertThat(successes).isEqualTo(1L);

        Account finalCust = ledgerService.getAccount(OwnerType.CUSTOMER, cust.user().id(), AccountKind.AVAILABLE, "INR");
        Account finalMerch = ledgerService.getAccount(OwnerType.MERCHANT, merch.user().merchantId(), AccountKind.SETTLEMENT, "INR");

        assertThat(finalCust.getBalanceMinor()).isEqualTo(2_000L);
        assertThat(finalMerch.getBalanceMinor()).isEqualTo(8_000L);
        assertThat(ledgerService.isLedgerBalanced()).isTrue();
    }
}
