package com.example.brokerfi.nft;

import org.junit.After;
import org.junit.Test;
import org.web3j.protocol.Service;
import org.web3j.protocol.Web3j;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.Queue;

import static org.junit.Assert.*;

public class NftReadBatchTest {
    private final Queue<String> replies = new ArrayDeque<>();
    private final Web3j rpc = Web3j.build(new Service(false) {
        @Override protected InputStream performIO(String payload) {
            return new ByteArrayInputStream(replies.remove().getBytes(StandardCharsets.UTF_8));
        }

        @Override public void close() {}
    });
    private final NftReadBatch batch = new NftReadBatch(rpc);
    private final long chain = batch.add(rpc.ethChainId());
    private final long price = batch.add(rpc.ethGasPrice());

    @After public void close() {
        rpc.shutdown();
    }

    private String reply(long id, String result) {
        return "{\"jsonrpc\":\"2.0\",\"id\":" + id + ",\"result\":\"" + result + "\"}";
    }

    @Test public void matchesReorderedResultsInOneTrip() throws Exception {
        replies.add("[" + reply(price, "0x10") + "," + reply(chain, "0x41b") + "]");
        batch.send();
        assertEquals("0x41b", batch.get(chain));
        assertEquals("0x10", batch.get(price));
    }

    @Test public void unsupportedBatchFallsBackToIndividualReads() throws Exception {
        replies.add("{\"jsonrpc\":\"2.0\",\"id\":null,\"error\":{\"code\":-32600}}");
        replies.add(reply(chain, "0x41b"));
        replies.add(reply(price, "0x10"));
        batch.send();
        assertEquals("0x41b", batch.get(chain));
        assertEquals("0x10", batch.get(price));
    }

    @Test public void rejectsDuplicateOrMissingResponses() {
        replies.add("[" + reply(price, "0x10") + "," + reply(price, "0x20") + "]");
        assertThrows(IOException.class, batch::send);
    }

    @Test public void rejectsIncompleteResults() {
        replies.add("[" + reply(chain, "0x41b") + "]");
        assertThrows(IOException.class, batch::send);
    }

    @Test public void cannotSubmitTransactions() {
        assertThrows(IllegalArgumentException.class, () -> batch.add(rpc.ethSendRawTransaction("0x")));
    }
}
