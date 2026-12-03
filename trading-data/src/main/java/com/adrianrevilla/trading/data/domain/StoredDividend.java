package com.adrianrevilla.trading.data.domain;

import com.adrianrevilla.trading.core.domain.Isin;
import java.math.BigDecimal;
import java.time.LocalDate;

/** A dividend as stored, with the instrument it belongs to and the currency it is paid in (that of the instrument). */
public record StoredDividend(Isin isin, String currency, LocalDate exDate, BigDecimal amountPerShare) {
}
