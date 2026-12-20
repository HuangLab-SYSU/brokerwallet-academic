package com.example.brokerfi.nft;

import com.example.brokerfi.BuildConfig;
import com.example.brokerfi.core.config.ChainConfig;

import org.junit.Test;

import static org.junit.Assert.*;

public class NftReleaseConfigTest {
    @Test
    public void releaseUsesDeployedBrokerChainMarket() {
        assertFalse(BuildConfig.DEBUG);
        assertTrue(BuildConfig.LOCAL_NFT_CONTRACT.isEmpty());
        assertFalse(NftMetadata.useDemoStorage());
        assertTrue(NftMarketplaceClient.isConfigured());
        assertEquals(1051L, ChainConfig.LOCAL_CHAIN_ID);
        assertEquals("0x902add2169A33821459CA6eF668cB8D034a14eFd", ChainConfig.NFT_MARKETPLACE_ADDRESS);
        assertEquals(286987L, ChainConfig.NFT_MARKET_DEPLOYMENT_BLOCK);
    }
}
