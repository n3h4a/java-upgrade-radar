package com.example.shop.common;

import java.math.BigDecimal;

import javax.validation.constraints.NotNull;
import javax.validation.constraints.PositiveOrZero;
import javax.xml.bind.annotation.XmlRootElement;

@XmlRootElement
public class Money {

    @NotNull
    @PositiveOrZero
    private BigDecimal amount;

    @NotNull
    private String currency;

    public Money() {
    }

    public Money(BigDecimal amount, String currency) {
        this.amount = amount;
        this.currency = currency;
    }

    public static Money of(String amount, String currency) {
        return new Money(new BigDecimal(amount), currency);
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public String getCurrency() {
        return currency;
    }

    /** Old habit: boxed-type constructors are deprecated for removal. */
    public Integer cents() {
        return new Integer(amount.movePointRight(2).intValue());
    }
}
