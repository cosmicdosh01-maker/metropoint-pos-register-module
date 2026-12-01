package com.inventory.pos.debt.service;

import com.inventory.pos.core.BusinessException;
import com.inventory.pos.core.domain.Customer;
import com.inventory.pos.core.domain.Invoice;
import com.inventory.pos.core.domain.PaymentMethod;
import com.inventory.pos.core.repository.CustomerRepository;
import com.inventory.pos.core.repository.InvoiceRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Taking money from a debtor and sharing it across their unpaid invoices. */
@Service
@Transactional(readOnly = true)
public class DebtPaymentService {

    private final InvoiceRepository invoices;
    private final CustomerRepository customers;
    private final Clock clock;

    public DebtPaymentService(InvoiceRepository invoices, CustomerRepository customers, Clock clock) {
        this.invoices = invoices;
        this.customers = customers;
        this.clock = clock;
    }

    /**
     * Shows how a payment would be shared across the customer's invoices, oldest due date first, without saving
     * anything.
     */
    public List<PaymentAllocation> preview(Long customerId, BigDecimal amount) {
        return preview(customerId, amount, AllocationMode.OLDEST_FIRST, null);
    }

    /**
     * Shows how a payment would be shared using the chosen mode, without saving anything.
     *
     * @param mode          {@link AllocationMode#OLDEST_FIRST} or {@link AllocationMode#SPECIFIC_INVOICE}
     *                      (null means oldest first)
     * @param invoiceNumber the invoice to pay; only used, and then required, for {@code SPECIFIC_INVOICE}
     */
    public List<PaymentAllocation> preview(Long customerId, BigDecimal amount, AllocationMode mode,
                                           String invoiceNumber) {
        AllocationMode chosen = modeOrDefault(mode);
        List<Invoice> targets = targets(invoices.findByCustomer(customerId), chosen, invoiceNumber);
        return allocate(targets, validAmount(targets, amount, chosen), null, null, null);
    }

    /**
     * Takes a payment from a customer and spreads it over their unpaid invoices, oldest due date first, so the most
     * overdue debt is cleared before anything newer.
     */
    @Transactional
    public DebtPaymentResult recordPayment(Long customerId, BigDecimal amount, PaymentMethod method, String note) {
        return recordPayment(customerId, amount, method, note, AllocationMode.OLDEST_FIRST, null);
    }

    /**
     * Takes a payment from a customer using the chosen mode. With {@code OLDEST_FIRST} the money is spread over all
     * unpaid invoices. With {@code SPECIFIC_INVOICE} the whole amount goes on the named invoice and cannot be more
     * than that invoice's balance.
     *
     * @param invoiceNumber the invoice to pay; only used, and then required, for {@code SPECIFIC_INVOICE}
     * @throws BusinessException if the customer or invoice is not found, the invoice is already paid, or the amount
     *                           is zero, negative or more than is owed
     */
    @Transactional
    public DebtPaymentResult recordPayment(Long customerId, BigDecimal amount, PaymentMethod method, String note,
                                           AllocationMode mode, String invoiceNumber) {
        Customer customer = customers.findById(customerId).orElseThrow(() -> new BusinessException("Customer not found."));
        AllocationMode chosen = modeOrDefault(mode);
        List<Invoice> all = invoices.findByCustomer(customerId);
        List<Invoice> targets = targets(all, chosen, invoiceNumber);
        BigDecimal paid = validAmount(targets, amount, chosen);
        List<PaymentAllocation> allocations = allocate(targets, paid, method == null ? PaymentMethod.CASH : method,
                note == null || note.isBlank() ? "Debt payment" : note.trim(), LocalDate.now(clock));
        BigDecimal remaining = total(openOf(all));
        return new DebtPaymentResult(customer.getId(), customer.getName(), paid, allocations, remaining);
    }

    private static AllocationMode modeOrDefault(AllocationMode mode) {
        return mode == null ? AllocationMode.OLDEST_FIRST : mode;
    }

    private static List<Invoice> openOf(List<Invoice> all) {
        return all.stream().filter(i -> i.balance().signum() > 0).toList();
    }

    private static BigDecimal total(List<Invoice> list) {
        return list.stream().map(Invoice::balance).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /** The invoices a payment may be applied to: all unpaid ones, or just the one the caller named. */
    private static List<Invoice> targets(List<Invoice> all, AllocationMode mode, String invoiceNumber) {
        if (mode == AllocationMode.OLDEST_FIRST) {
            return openOf(all);
        }
        if (invoiceNumber == null || invoiceNumber.isBlank()) {
            throw new BusinessException("Choose which invoice to pay.");
        }
        String wanted = invoiceNumber.trim();
        Invoice invoice = all.stream().filter(i -> wanted.equals(i.getNumber())).findFirst()
                .orElseThrow(() -> new BusinessException("Invoice " + wanted + " was not found for this customer."));
        if (invoice.balance().signum() <= 0) {
            throw new BusinessException("Invoice " + wanted + " is already fully paid.");
        }
        return List.of(invoice);
    }

    private BigDecimal validAmount(List<Invoice> targets, BigDecimal amount, AllocationMode mode) {
        if (amount == null || amount.signum() <= 0) {
            throw new BusinessException("Enter an amount greater than zero.");
        }
        BigDecimal owed = total(targets);
        if (owed.signum() == 0) {
            throw new BusinessException("This customer has nothing outstanding.");
        }
        BigDecimal rounded = amount.setScale(2, RoundingMode.HALF_UP);
        if (rounded.compareTo(owed) > 0) {
            String where = mode == AllocationMode.SPECIFIC_INVOICE
                    ? " left on invoice " + targets.get(0).getNumber()
                    : " this customer owes";
            throw new BusinessException("That is more than the ₦" + money(owed) + where + ".");
        }
        return rounded;
    }

    /** Spreads {@code amount} over {@code open}. When {@code method} is given the payments are actually recorded. */
    private static List<PaymentAllocation> allocate(List<Invoice> open, BigDecimal amount, PaymentMethod method,
                                                    String note, LocalDate today) {
        List<PaymentAllocation> result = new ArrayList<>();
        BigDecimal left = amount;
        for (Invoice invoice : open) {
            if (left.signum() == 0) {
                break;
            }
            BigDecimal applied = left.min(invoice.balance());
            BigDecimal remaining = invoice.balance().subtract(applied);
            if (method != null) {
                invoice.addPayment(applied, today, method, note);
            }
            result.add(new PaymentAllocation(invoice.getNumber(), applied, remaining));
            left = left.subtract(applied);
        }
        return result;
    }

    private static String money(BigDecimal value) {
        return new DecimalFormat("#,##0.00", DecimalFormatSymbols.getInstance(Locale.US)).format(value);
    }
}
