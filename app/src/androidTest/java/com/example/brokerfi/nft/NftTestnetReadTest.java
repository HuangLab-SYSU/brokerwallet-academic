package com.example.brokerfi.nft;

import android.graphics.BitmapFactory;
import android.os.Bundle;
import android.util.Base64;

import androidx.test.platform.app.InstrumentationRegistry;

import com.example.brokerfi.BuildConfig;
import com.example.brokerfi.nft.model.NFT;

import org.junit.Test;

import java.math.BigInteger;

import static org.junit.Assert.*;
import static org.junit.Assume.assumeTrue;

/** Opt-in read-only check of the two test accounts after the BrokerChain deployment. */
public class NftTestnetReadTest {
    @Test
    public void verifyTestnetPurchaseAndInventory() throws Exception {
        Bundle args = InstrumentationRegistry.getArguments();
        String seller = args.getString("nftSeller");
        String buyer = args.getString("nftBuyer");
        String hash = args.getString("nftPurchase");
        assumeTrue(seller != null && buyer != null && hash != null && BuildConfig.LOCAL_NFT_CONTRACT.isEmpty());
        try (NftMarketplaceClient client = new NftMarketplaceClient()) {
            String data = NftAbi.buy(BigInteger.ONE, BigInteger.valueOf(2));
            NftMarketplaceClient.Quote purchase = new NftMarketplaceClient.Quote(client.marketAddress(),
                    NftMarketplaceClient.parseBkc("0.002"), BigInteger.ZERO, BigInteger.ZERO);
            assertTrue(client.waitForReceipt(hash, buyer, data, purchase).isStatusOK());
            checkInventory(client, seller, 6);
            checkInventory(client, buyer, 4);
            for (NFT item : client.marketListings(buyer)) {
                assertNotEquals(BigInteger.ONE, item.getListingId());
            }
        }
    }

    private static void checkInventory(NftMarketplaceClient client, String owner, int expected) throws Exception {
        NftMarketplaceClient.Inventory inventory = client.inventory(owner);
        assertEquals(BigInteger.ZERO, inventory.proceeds);
        for (NFT item : inventory.items) {
            if (!BigInteger.ONE.equals(item.getId())) continue;
            assertEquals(BigInteger.valueOf(expected), item.getShares());
            assertEquals("BrokerChain NFT Test 01", item.getName());
            assertFalse(item.isListed());
            String uri = item.getImageUri();
            assertTrue(uri.startsWith("data:image/jpeg;base64,"));
            byte[] jpeg = Base64.decode(uri.substring(uri.indexOf(',') + 1), Base64.DEFAULT);
            assertNotNull(BitmapFactory.decodeByteArray(jpeg, 0, jpeg.length));
            if (expected == 6) {
                String metadata = NftMetadata.prepareUri(item.getName(), jpeg);
                NftMarketplaceClient.Quote quote = client.quote(owner, NftMarketplaceClient.Target.COLLECTION,
                        NftAbi.mint(metadata, BigInteger.TEN), BigInteger.ZERO, null);
                assertTrue(quote.gasLimit.compareTo(BigInteger.valueOf(424810)) >= 0);
                assertTrue(quote.gasPrice.signum() > 0);
            }
            return;
        }
        fail("Expected to find token 1 in the wallet");
    }
}
