package com.inventory.pos.debt.service;

import com.inventory.pos.core.BusinessException;
import com.inventory.pos.core.domain.PaymentMethod;
import com.inventory.pos.support.PosDataTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import com.inventory.pos.core.domain.Invoice;

class DebtPaymentServiceTest extends PosDataTest {

    @Autowired
    private DebtPaymentService paymentService;
    @Autowired
    private DebtService debtService;

    @Test
    void aDebtPaymentClearsTheOldestInvoiceFirst() {
        invoices.save(overdue("INV-OLD", ada, 10, "100.00"));
        invoices.save(overdue("INV-NEW", ada, 3, "200.00"));

        List<PaymentAllocation> preview = paymentService.preview(ada.getId(), new BigDecimal("150.00"));
        assertThat(preview).extracting(PaymentAllocation::invoiceNumber).containsExactly("INV-OLD", "INV-NEW");
        assertThat(debtService.overview().outstanding()).isEqualByComparingTo("300");

        DebtPaymentResult result = paymentService.recordPayment(ada.getId(), new BigDecimal("150.00"),
                PaymentMethod.TRANSFER, "Part settlement");

        assertThat(result.allocations()).hasSize(2);
        assertThat(result.allocations().get(0).applied()).isEqualByComparingTo("100");
        assertThat(result.allocations().get(0).remainingBalance()).isEqualByComparingTo("0");
        assertThat(result.allocations().get(1).applied()).isEqualByComparingTo("50");
        assertThat(result.remainingDebt()).isEqualByComparingTo("150");
        assertThat(debtService.overview().outstanding()).isEqualByComparingTo("150");
        assertThat(debtService.overview().recovered()).isEqualByComparingTo("150");
    }

    @Test
    void aDebtPaymentCannotExceedWhatIsOwed() {
        invoices.save(overdue("INV-1", ada, 10, "100.00"));

        assertThatThrownBy(() -> paymentService.recordPayment(ada.getId(), new BigDecimal("100.01"),
                PaymentMethod.CASH, null))
                .isInstanceOf(BusinessException.class).hasMessageContaining("more than");
        assertThatThrownBy(() -> paymentService.preview(ada.getId(), BigDecimal.ZERO))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void previewChangesNothing() {
        invoices.save(overdue("INV-1", ada, 10, "100.00"));

        paymentService.preview(ada.getId(), new BigDecimal("40.00"));

        assertThat(debtService.overview().outstanding()).isEqualByComparingTo("100");
        assertThat(debtService.overview().recovered()).isEqualByComparingTo("0");
    }

    // ---- DEBT-2: choose "oldest first" or "pay this invoice" ----

    @Test
    void oldestFirstModeBehavesLikeTheDefault() {
        invoices.save(overdue("INV-OLD", ada, 10, "100.00"));
        invoices.save(overdue("INV-NEW", ada, 3, "200.00"));

        DebtPaymentResult result = paymentService.recordPayment(ada.getId(), new BigDecimal("150.00"),
                PaymentMethod.CASH, null, AllocationMode.OLDEST_FIRST, null);

        assertThat(result.allocations()).extracting(PaymentAllocation::invoiceNumber)
                .containsExactly("INV-OLD", "INV-NEW");
        assertThat(result.remainingDebt()).isEqualByComparingTo("150");
    }

    @Test
    void payThisInvoiceOnlyTouchesThatInvoice() {
        invoices.save(overdue("INV-OLD", ada, 10, "100.00"));
        invoices.save(overdue("INV-NEW", ada, 3, "200.00"));

        DebtPaymentResult result = paymentService.recordPayment(ada.getId(), new BigDecimal("150.00"),
                PaymentMethod.CASH, "Paying the newer one", AllocationMode.SPECIFIC_INVOICE, "INV-NEW");

        assertThat(result.allocations()).hasSize(1);
        assertThat(result.allocations().get(0).invoiceNumber()).isEqualTo("INV-NEW");
        assertThat(result.allocations().get(0).applied()).isEqualByComparingTo("150");
        assertThat(result.allocations().get(0).remainingBalance()).isEqualByComparingTo("50");
        // INV-OLD (100) is untouched, INV-NEW has 50 left.
        assertThat(result.remainingDebt()).isEqualByComparingTo("150");
        assertThat(debtService.overview().outstanding()).isEqualByComparingTo("150");
    }

    @Test
    void payThisInvoicePreviewChangesNothing() {
        invoices.save(overdue("INV-1", ada, 10, "100.00"));

        List<PaymentAllocation> preview = paymentService.preview(ada.getId(), new BigDecimal("40.00"),
                AllocationMode.SPECIFIC_INVOICE, "INV-1");

        assertThat(preview).hasSize(1);
        assertThat(preview.get(0).remainingBalance()).isEqualByComparingTo("60");
        assertThat(debtService.overview().outstanding()).isEqualByComparingTo("100");
    }

    @Test
    void payThisInvoiceCanClearItExactly() {
        invoices.save(overdue("INV-OLD", ada, 10, "100.00"));
        invoices.save(overdue("INV-NEW", ada, 3, "200.00"));

        DebtPaymentResult result = paymentService.recordPayment(ada.getId(), new BigDecimal("200.00"),
                PaymentMethod.CASH, null, AllocationMode.SPECIFIC_INVOICE, "INV-NEW");

        assertThat(result.allocations().get(0).remainingBalance()).isEqualByComparingTo("0");
        assertThat(result.remainingDebt()).isEqualByComparingTo("100");
    }

    @Test
    void payThisInvoiceCannotExceedThatInvoicesBalance() {
        invoices.save(overdue("INV-OLD", ada, 10, "100.00"));
        invoices.save(overdue("INV-NEW", ada, 3, "200.00"));

        // The customer owes 300 in total, but INV-OLD only has 100 left.
        assertThatThrownBy(() -> paymentService.recordPayment(ada.getId(), new BigDecimal("150.00"),
                PaymentMethod.CASH, null, AllocationMode.SPECIFIC_INVOICE, "INV-OLD"))
                .isInstanceOf(BusinessException.class).hasMessageContaining("more than");
    }

    @Test
    void payThisInvoiceNeedsARealInvoice() {
        invoices.save(overdue("INV-1", ada, 10, "100.00"));

        assertThatThrownBy(() -> paymentService.recordPayment(ada.getId(), new BigDecimal("10.00"),
                PaymentMethod.CASH, null, AllocationMode.SPECIFIC_INVOICE, null))
                .isInstanceOf(BusinessException.class).hasMessageContaining("Choose");
        assertThatThrownBy(() -> paymentService.recordPayment(ada.getId(), new BigDecimal("10.00"),
                PaymentMethod.CASH, null, AllocationMode.SPECIFIC_INVOICE, "INV-NOPE"))
                .isInstanceOf(BusinessException.class).hasMessageContaining("not found");
    }

    @Test
    void anAlreadyPaidInvoiceCannotBePaidAgain() {
        invoices.save(overdue("INV-1", ada, 10, "100.00"));
        paymentService.recordPayment(ada.getId(), new BigDecimal("100.00"), PaymentMethod.CASH, null,
                AllocationMode.SPECIFIC_INVOICE, "INV-1");

        assertThatThrownBy(() -> paymentService.recordPayment(ada.getId(), new BigDecimal("10.00"),
                PaymentMethod.CASH, null, AllocationMode.SPECIFIC_INVOICE, "INV-1"))
                .isInstanceOf(BusinessException.class).hasMessageContaining("already fully paid");
    }
    @Test
    void savedInvoiceCanBeFetchedUpdatedAndQueried() {
        // SAVE
        invoices.save(overdue("INV-DB", ada, 5, "100.00"));

        // FETCH
        List<Invoice> found = invoices.findByCustomer(ada.getId());
        assertThat(found).extracting(Invoice::getNumber).contains("INV-DB");

        // UPDATE (a payment changes the invoice balance)
        paymentService.recordPayment(ada.getId(), new BigDecimal("40.00"), PaymentMethod.CASH,
                "Practical 6", AllocationMode.SPECIFIC_INVOICE, "INV-DB");

        // QUERY (read it again from the database)
        Invoice reloaded = invoices.findByCustomer(ada.getId()).stream()
                .filter(i -> "INV-DB".equals(i.getNumber())).findFirst().orElseThrow();
        assertThat(reloaded.balance()).isEqualByComparingTo("60");
        assertThat(debtService.overview().recovered()).isEqualByComparingTo("40");
    }
    @Test
    void rejectsNegativeAmountAndUnknownCustomer() {
        invoices.save(overdue("INV-Z", ada, 5, "100.00"));

        assertThatThrownBy(() -> paymentService.recordPayment(ada.getId(), new BigDecimal("-5.00"),
                PaymentMethod.CASH, null))
                .isInstanceOf(BusinessException.class).hasMessageContaining("greater than zero");
        assertThatThrownBy(() -> paymentService.recordPayment(999999L, new BigDecimal("10.00"),
                PaymentMethod.CASH, null))
                .isInstanceOf(BusinessException.class).hasMessageContaining("Customer not found");
    }

    @Test
    void aValidPaymentStillWorksAfterAnInvalidOne() {
        invoices.save(overdue("INV-OK", ada, 5, "100.00"));

        assertThatThrownBy(() -> paymentService.recordPayment(ada.getId(), new BigDecimal("500.00"),
                PaymentMethod.CASH, null))
                .isInstanceOf(BusinessException.class);

        DebtPaymentResult result = paymentService.recordPayment(ada.getId(), new BigDecimal("100.00"),
                PaymentMethod.CASH, null);
        assertThat(result.remainingDebt()).isEqualByComparingTo("0");
    }
}
