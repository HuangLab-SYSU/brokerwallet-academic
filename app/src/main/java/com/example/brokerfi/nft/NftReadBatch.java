package com.example.brokerfi.nft;

import org.web3j.protocol.Web3j;
import org.web3j.protocol.core.BatchRequest;
import org.web3j.protocol.core.BatchResponse;
import org.web3j.protocol.core.Request;
import org.web3j.protocol.core.Response;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

/** One round trip for independent, hex-valued reads. Never retry a transaction here. */
final class NftReadBatch {
    private final BatchRequest batch;
    private final Map<Long, String> results = new HashMap<>();

    NftReadBatch(Web3j rpc) {
        batch = rpc.newBatch();
    }

    long add(Request<?, ? extends Response<String>> request) {
        switch (request.getMethod()) {
            case "eth_chainId":
            case "eth_getCode":
            case "eth_blockNumber":
            case "eth_gasPrice":
            case "eth_call":
                batch.add(request);
                return request.getId();
            default:
                throw new IllegalArgumentException("Unsupported NFT read");
        }
    }

    void send() throws IOException {
        BatchResponse response;
        try {
            response = batch.send();
        } catch (ClassCastException unsupported) {
            // Web3j 4.9 expects an array. Some gateways return a single error object.
            for (Request<?, ?> request : batch.getRequests()) {
                accept(request.send());
            }
            return;
        }
        if (response == null || response.getResponses().size() != batch.getRequests().size()) {
            throw new IOException("Incomplete NFT batch response");
        }
        // JSON-RPC permits responses in any order, even within a single batch.
        for (Response<?> item : response.getResponses()) accept(item);
        for (Request<?, ?> request : batch.getRequests()) get(request.getId());
    }

    private void accept(Response<?> response) throws IOException {
        if (response == null || response.hasError() || !(response.getResult() instanceof String)) {
            throw new IOException("Invalid NFT read response");
        }
        if (results.put(response.getId(), (String) response.getResult()) != null) {
            throw new IOException("Duplicate NFT response ID");
        }
    }

    String get(long id) throws IOException {
        String result = results.get(id);
        if (result == null) throw new IOException("Missing NFT response ID");
        return result;
    }
}
