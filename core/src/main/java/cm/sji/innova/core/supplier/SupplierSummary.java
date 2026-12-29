package cm.sji.innova.core.supplier;

import java.time.Instant;

/** A supplier with what the shop bought from them. {@code lastPurchase} is null before the first purchase. */
public record SupplierSummary(Supplier supplier, long totalBought, Instant lastPurchase) { }
