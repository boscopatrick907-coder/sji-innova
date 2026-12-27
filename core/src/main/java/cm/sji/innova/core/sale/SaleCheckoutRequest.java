package cm.sji.innova.core.sale;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** Normalized checkout input, including the payment details used to identify an idempotent retry. */
public record SaleCheckoutRequest(UUID saleId, UUID shopId, UUID deviceId, String receiptNumber,
                                  List<SaleItemRequest> items, Payment payment) {
    public SaleCheckoutRequest {
        Objects.requireNonNull(saleId, "saleId");
        Objects.requireNonNull(shopId, "shopId");
        Objects.requireNonNull(deviceId, "deviceId");
        receiptNumber = Objects.requireNonNull(receiptNumber, "receiptNumber").strip();
        if (receiptNumber.isEmpty()) throw new IllegalArgumentException("Receipt number must not be blank");
        items = List.copyOf(Objects.requireNonNull(items, "items"));
        if (items.isEmpty()) throw new IllegalArgumentException("Sale must contain at least one item");
        Objects.requireNonNull(payment, "payment");
    }

    public void requireMatches(Sale stored, Payment storedPayment) {
        boolean headerMatches = saleId.equals(stored.id()) && shopId.equals(stored.shopId())
                && deviceId.equals(stored.deviceId()) && receiptNumber.equals(stored.receiptNumber())
                && stored.paymentMethod() == payment.method() && items.size() == stored.items().size()
                && payment.equals(storedPayment);
        if (!headerMatches) throw changedRequest();
        CashSaleRequest.requireLineItemsMatch(items, stored.items());
    }

    CashSaleRequest cashRequest() {
        if (!(payment instanceof Payment.Cash)) {
            throw new IllegalArgumentException("This checkout is not a cash sale");
        }
        return new CashSaleRequest(saleId, shopId, deviceId, receiptNumber, items);
    }

    public static SaleCheckoutRequest fromSale(Sale sale) {
        if (sale.paymentMethod() != PaymentMethod.CASH) {
            throw new IllegalArgumentException("Payment details are required for a non-cash sale");
        }
        return new SaleCheckoutRequest(sale.id(), sale.shopId(), sale.deviceId(), sale.receiptNumber(),
                sale.items().stream().map(item -> new SaleItemRequest(item.productId(),
                        item.quantityMilli(), item.unitPrice())).toList(), new Payment.Cash());
    }

    private static IllegalArgumentException changedRequest() {
        return new IllegalArgumentException("Sale ID was already used with different checkout details");
    }
}
