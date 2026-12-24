package com.example.brokerfi.nft;

import android.content.Context;

import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;

import java.math.BigInteger;

import static org.junit.Assert.assertEquals;

public class NftAmountsTest {
    private String amounts(String value) {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        return NftTransaction.formatAmounts(context, new NftMarketplaceClient.Quote("",
                NftMarketplaceClient.parseBkc(value), BigInteger.valueOf(1_000_000_000L),
                BigInteger.valueOf(715680)));
    }

    @Test public void mintOnlyShowsNetworkFeeCeiling() {
        assertEquals("Maximum network fee 0.00071568 BKC", amounts("0"));
    }

    @Test public void purchaseShowsPaymentAndNetworkFeeCeiling() {
        assertEquals("Payment 0.002 BKC\nMaximum network fee 0.00071568 BKC", amounts("0.002"));
    }
}
