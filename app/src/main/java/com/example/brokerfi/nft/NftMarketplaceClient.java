package com.example.brokerfi.nft;

import com.example.brokerfi.BuildConfig;
import com.example.brokerfi.core.config.ChainConfig;
import com.example.brokerfi.nft.model.NFT;

import org.web3j.abi.FunctionEncoder;
import org.web3j.abi.FunctionReturnDecoder;
import org.web3j.abi.TypeReference;
import org.web3j.abi.datatypes.DynamicArray;
import org.web3j.abi.datatypes.Function;
import org.web3j.abi.datatypes.Type;
import org.web3j.abi.datatypes.generated.Uint256;
import org.web3j.crypto.Credentials;
import org.web3j.crypto.Hash;
import org.web3j.crypto.RawTransaction;
import org.web3j.protocol.Web3j;
import org.web3j.protocol.core.DefaultBlockParameter;
import org.web3j.protocol.core.DefaultBlockParameterName;
import org.web3j.protocol.core.Request;
import org.web3j.protocol.core.Response;
import org.web3j.protocol.core.methods.request.EthFilter;
import org.web3j.protocol.core.methods.request.Transaction;
import org.web3j.protocol.core.methods.response.EthCall;
import org.web3j.protocol.core.methods.response.EthLog;
import org.web3j.protocol.core.methods.response.Log;
import org.web3j.protocol.core.methods.response.TransactionReceipt;
import org.web3j.protocol.http.HttpService;
import org.web3j.tx.RawTransactionManager;
import org.web3j.utils.Numeric;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import okhttp3.OkHttpClient;

public final class NftMarketplaceClient implements AutoCloseable {
    enum Target { COLLECTION, MARKET }

    private static final OkHttpClient TESTNET_HTTP = new OkHttpClient.Builder()
            .readTimeout(45, TimeUnit.SECONDS)
            .retryOnConnectionFailure(false)
            .build();
    private static final String MINT_SELECTOR = Hash.sha3String("mint(string,uint256)").substring(0, 10);
    private static final String TRANSFER_SINGLE = Hash.sha3String("TransferSingle(address,address,address,uint256,uint256)");
    private static final String TRANSFER_BATCH = Hash.sha3String("TransferBatch(address,address,address,uint256[],uint256[])");
    private static final String LISTED = Hash.sha3String("Listed(uint256,address,uint256,uint256,uint256)");
    private static final String ZERO_ADDRESS = "0x0000000000000000000000000000000000000000";
    private static final BigInteger LOG_WINDOW = BigInteger.valueOf(2_000);
    private static final int BALANCE_BATCH = 100;
    private static final int ORDER_BATCH = 20;
    private static final int BKC_DECIMALS = 18;

    private final Web3j rpc;
    private final String market;
    private final long chainId;

    NftMarketplaceClient() {
        boolean local = !BuildConfig.LOCAL_NFT_CONTRACT.isEmpty();
        market = local ? BuildConfig.LOCAL_NFT_CONTRACT : ChainConfig.NFT_MARKETPLACE_ADDRESS;
        chainId = local ? 31337L : ChainConfig.LOCAL_CHAIN_ID;
        rpc = Web3j.build(local ? new HttpService("http://10.0.2.2:48547")
                : new HttpService(ChainConfig.CHAIN_JSON_RPC_URL, TESTNET_HTTP));
    }

    public static boolean isConfigured() {
        return !BuildConfig.LOCAL_NFT_CONTRACT.isEmpty() || !ChainConfig.NFT_MARKETPLACE_ADDRESS.isEmpty();
    }

    public static BigInteger parseBkc(String amount) {
        return new BigDecimal(amount).movePointRight(BKC_DECIMALS).toBigIntegerExact();
    }

    public static String formatBkc(BigInteger amount) {
        return new BigDecimal(amount, BKC_DECIMALS).stripTrailingZeros().toPlainString();
    }

    static String account(String privateKey) {
        return Credentials.create(privateKey).getAddress();
    }

    static boolean validRecipient(String address) {
        return address.matches("0x[0-9a-fA-F]{40}") && !ZERO_ADDRESS.equalsIgnoreCase(address);
    }

    boolean isApproved(String owner) throws Exception {
        NftReadBatch reads = new NftReadBatch(rpc);
        long collection = reads.add(call(market, NftAbi.collection()));
        requireMarket(reads);
        return valueOf(read(collectionAddress(reads.get(collection)), NftAbi.approved(owner, market)), 0);
    }

    String marketAddress() {
        return market;
    }

    static final class Inventory {
        final List<NFT> items;
        final BigInteger proceeds;

        Inventory(List<NFT> items, BigInteger proceeds) {
            this.items = items;
            this.proceeds = proceeds;
        }
    }

    Inventory inventory(String owner) throws Exception {
        NftReadBatch reads = new NftReadBatch(rpc);
        long collection = reads.add(call(market, NftAbi.collection()));
        long block = reads.add(rpc.ethBlockNumber());
        long proceeds = reads.add(call(market, NftAbi.proceeds(owner)));
        requireMarket(reads);
        String token = collectionAddress(reads.get(collection));
        BigInteger end = Numeric.decodeQuantity(reads.get(block));
        Set<BigInteger> ids = new LinkedHashSet<>();
        String ownerTopic = Numeric.toHexStringWithPrefixZeroPadded(Numeric.toBigInt(owner), 64);
        for (BigInteger start = firstBlock(); start.compareTo(end) <= 0; start = start.add(LOG_WINDOW)) {
            EthFilter filter = filter(token, start, end)
                    .addOptionalTopics(TRANSFER_SINGLE, TRANSFER_BATCH)
                    .addNullTopic().addNullTopic().addSingleTopic(ownerTopic);
            for (Log log : logs(filter)) {
                if (log.getTopics() == null || log.getTopics().size() != 4
                        || !(TRANSFER_SINGLE.equals(log.getTopics().get(0))
                        || TRANSFER_BATCH.equals(log.getTopics().get(0)))) {
                    throw new IllegalStateException("Unexpected ERC-1155 transfer event");
                }
                Function event = TRANSFER_SINGLE.equals(log.getTopics().get(0))
                        ? new Function("", java.util.Collections.emptyList(), Arrays.asList(
                                new TypeReference<Uint256>() {}, new TypeReference<Uint256>() {}))
                        : new Function("", java.util.Collections.emptyList(), Arrays.asList(
                                new TypeReference<DynamicArray<Uint256>>() {},
                                new TypeReference<DynamicArray<Uint256>>() {}));
                List<Type> values = FunctionReturnDecoder.decode(log.getData(), event.getOutputParameters());
                if (values.size() != 2) {
                    throw new IllegalStateException("Incomplete ERC-1155 transfer data");
                }
                if (values.get(0) instanceof Uint256) {
                    ids.add(valueOf(values, 0));
                } else {
                    List<Uint256> tokenIds = valueOf(values, 0);
                    for (Uint256 id : tokenIds) {
                        ids.add(id.getValue());
                    }
                }
            }
        }
        Map<BigInteger, NftMetadata> metadata = new HashMap<>();
        List<NFT> items = new ArrayList<>();
        List<BigInteger> tokens = new ArrayList<>(ids);
        for (int start = 0; start < tokens.size(); start += BALANCE_BATCH) {
            List<BigInteger> batch = tokens.subList(start, Math.min(tokens.size(), start + BALANCE_BATCH));
            List<Uint256> balances = valueOf(read(token, NftAbi.balances(owner, batch)), 0);
            if (balances.size() != batch.size()) {
                throw new IllegalStateException("Unexpected ERC-1155 balance count");
            }
            for (int i = 0; i < batch.size(); i++) {
                BigInteger balance = balances.get(i).getValue();
                if (balance.signum() > 0) {
                    items.add(item(token, metadata, batch.get(i), owner, balance,
                            BigInteger.ZERO, false, BigInteger.ZERO));
                }
            }
        }
        items.addAll(listings(owner, token, end, metadata, true));
        return new Inventory(items, valueOf(decode(NftAbi.proceeds(owner), reads.get(proceeds)), 0));
    }

    List<NFT> marketListings(String buyer) throws Exception {
        NftReadBatch reads = new NftReadBatch(rpc);
        long collection = reads.add(call(market, NftAbi.collection()));
        long block = reads.add(rpc.ethBlockNumber());
        requireMarket(reads);
        return listings(buyer, collectionAddress(reads.get(collection)),
                Numeric.decodeQuantity(reads.get(block)), new HashMap<>(), false);
    }

    private List<NFT> listings(String account, String token, BigInteger end,
            Map<BigInteger, NftMetadata> metadata, boolean own) throws Exception {
        List<NFT> items = new ArrayList<>();
        Set<BigInteger> orders = new LinkedHashSet<>();
        String accountTopic = Numeric.toHexStringWithPrefixZeroPadded(Numeric.toBigInt(account), 64);
        for (BigInteger start = firstBlock(); start.compareTo(end) <= 0; start = start.add(LOG_WINDOW)) {
            EthFilter filter = filter(market, start, end).addSingleTopic(LISTED);
            if (own) {
                filter.addNullTopic().addSingleTopic(accountTopic);
            }
            for (Log log : logs(filter)) {
                if (log.getTopics() == null || log.getTopics().size() != 4
                        || !LISTED.equals(log.getTopics().get(0))) {
                    throw new IllegalStateException("Unexpected listing event");
                }
                orders.add(Numeric.toBigInt(log.getTopics().get(1)));
            }
        }
        List<BigInteger> ids = new ArrayList<>(orders);
        for (int start = 0; start < ids.size(); start += ORDER_BATCH) {
            List<BigInteger> page = ids.subList(start, Math.min(ids.size(), start + ORDER_BATCH));
            NftReadBatch reads = new NftReadBatch(rpc);
            long[] requests = new long[page.size()];
            for (int i = 0; i < page.size(); i++) {
                requests[i] = reads.add(call(market, NftAbi.listing(page.get(i))));
            }
            reads.send();
            for (int i = 0; i < page.size(); i++) {
                BigInteger order = page.get(i);
                List<Type> listing = decode(NftAbi.listing(order), reads.get(requests[i]));
                String seller = valueOf(listing, 0);
                BigInteger quantity = valueOf(listing, 2);
                if (quantity.signum() > 0 && own == account.equalsIgnoreCase(seller)) {
                    items.add(item(token, metadata, valueOf(listing, 1), seller,
                            quantity, valueOf(listing, 3), true, order));
                }
            }
        }
        return items;
    }

    private NFT item(String token, Map<BigInteger, NftMetadata> cache, BigInteger id, String owner,
            BigInteger quantity, BigInteger price, boolean listed, BigInteger order) throws Exception {
        NftMetadata metadata = cache.get(id);
        if (metadata == null) {
            metadata = NftMetadata.fromUri(valueOf(read(token, NftAbi.metadataUri(id)), 0), "#" + id);
            cache.put(id, metadata);
        }
        return new NFT(id, owner, metadata.imageUri, metadata.name, quantity, price, listed, order);
    }

    private BigInteger firstBlock() {
        return BigInteger.valueOf(chainId == 31337L ? 0L : ChainConfig.NFT_MARKET_DEPLOYMENT_BLOCK);
    }

    private EthFilter filter(String address, BigInteger start, BigInteger end) {
        return new EthFilter(DefaultBlockParameter.valueOf(start),
                DefaultBlockParameter.valueOf(start.add(LOG_WINDOW).subtract(BigInteger.ONE).min(end)), address);
    }

    private List<Log> logs(EthFilter filter) throws Exception {
        EthLog response = rpc.ethGetLogs(filter).send();
        List<Log> logs = new ArrayList<>();
        for (EthLog.LogResult<?> result : requireResult(response)) {
            Log log = (Log) result.get();
            if (!log.isRemoved()) {
                logs.add(log);
            }
        }
        return logs;
    }

    @SuppressWarnings("unchecked")
    private static <T> T valueOf(List<Type> values, int index) {
        return (T) values.get(index).getValue();
    }

    private String collectionAddress(String result) {
        String token = valueOf(decode(NftAbi.collection(), result), 0);
        if (!validRecipient(token)) {
            throw new IllegalStateException("NFT collection address is invalid");
        }
        return token;
    }

    private Request<?, EthCall> call(String address, Function function) {
        Transaction call = Transaction.createEthCallTransaction(null, address, FunctionEncoder.encode(function));
        return rpc.ethCall(call, DefaultBlockParameterName.LATEST);
    }

    private List<Type> read(String address, Function function) throws Exception {
        return decode(function, requireResult(call(address, function).send()));
    }

    private static List<Type> decode(Function function, String encoded) {
        List<Type> values = FunctionReturnDecoder.decode(encoded, function.getOutputParameters());
        if (values.size() != function.getOutputParameters().size()) {
            throw new IllegalStateException("Unexpected " + function.getName() + " result");
        }
        return values;
    }

    static final class Quote {
        final String address;
        final BigInteger value;
        final BigInteger gasPrice;
        final BigInteger gasLimit;

        Quote(String address, BigInteger value, BigInteger gasPrice, BigInteger gasLimit) {
            this.address = address;
            this.value = value;
            this.gasPrice = gasPrice;
            this.gasLimit = gasLimit;
        }
    }

    Quote quote(String owner, Target target, String data, BigInteger value, BigInteger gasLimit) throws Exception {
        NftReadBatch reads = new NftReadBatch(rpc);
        long price = reads.add(rpc.ethGasPrice());
        boolean useCollection = target == Target.COLLECTION;
        long collection = useCollection ? reads.add(call(market, NftAbi.collection())) : -1;
        requireMarket(reads);
        String address = useCollection ? collectionAddress(reads.get(collection)) : market;
        BigInteger gasPrice = Numeric.decodeQuantity(reads.get(price));
        Transaction call = Transaction.createFunctionCallTransaction(owner,
                null, gasPrice, null, address, value, data);
        BigInteger estimate = Numeric.decodeQuantity(requireResult(rpc.ethEstimateGas(call).send()));
        // Chain 1051 estimated 210700 for a 424810-gas mint. Allow for inline JPEG storage.
        if (chainId == ChainConfig.LOCAL_CHAIN_ID && data.startsWith(MINT_SELECTOR)) {
            estimate = estimate.max(BigInteger.valueOf(250_000L + 200L * ((data.length() - 2) / 2)));
        }
        if (gasLimit != null && gasLimit.compareTo(estimate) < 0) {
            throw new IllegalArgumentException("Gas limit is below the estimate");
        }
        BigInteger limit = gasLimit != null ? gasLimit
                : estimate.multiply(BigInteger.valueOf(12)).divide(BigInteger.TEN);
        return new Quote(address, value, gasPrice, limit);
    }

    String submit(String privateKey, String data, Quote quote) throws Exception {
        requireMarket(new NftReadBatch(rpc));
        RawTransactionManager manager = new RawTransactionManager(rpc, Credentials.create(privateKey), chainId);
        if (chainId != ChainConfig.LOCAL_CHAIN_ID) {
            return requireResult(manager.sendTransaction(
                    quote.gasPrice, quote.gasLimit, quote.address, data, quote.value));
        }
        // BrokerChain assigns a different hash to a signed transaction. Verify its contents
        // against the submitted call once included, instead of comparing Ethereum hashes.
        BigInteger nonce = Numeric.decodeQuantity(requireResult(rpc.ethGetTransactionCount(
                manager.getFromAddress(), DefaultBlockParameterName.PENDING).send()));
        RawTransaction tx = RawTransaction.createTransaction(nonce, quote.gasPrice, quote.gasLimit,
                quote.address, quote.value, data);
        String hash = requireResult(rpc.ethSendRawTransaction(manager.sign(tx)).send());
        if (!hash.matches("0x[0-9a-fA-F]{64}")) {
            throw new IllegalStateException("Invalid transaction hash");
        }
        return hash;
    }

    TransactionReceipt waitForReceipt(String hash, String owner, String data, Quote quote) throws Exception {
        for (int attempt = 0; attempt < 80; attempt++) {
            if (attempt > 0) Thread.sleep(1500);
            TransactionReceipt receipt = rpc.ethGetTransactionReceipt(hash).send()
                    .getTransactionReceipt().orElse(null);
            // The testnet returns a placeholder with status 1 and block 0 before inclusion.
            if (receipt == null || receipt.getBlockNumberRaw() == null
                    || receipt.getBlockNumber().signum() <= 0 || receipt.getBlockHash() == null
                    || receipt.getBlockHash().matches("0x0+")) {
                continue;
            }
            if (!hash.equalsIgnoreCase(receipt.getTransactionHash()) || receipt.getStatus() == null
                    || !owner.equalsIgnoreCase(receipt.getFrom()) || !quote.address.equalsIgnoreCase(receipt.getTo())) {
                throw new IllegalStateException("Unexpected transaction receipt");
            }
            if (chainId == ChainConfig.LOCAL_CHAIN_ID) {
                org.web3j.protocol.core.methods.response.Transaction tx =
                        requireResult(rpc.ethGetTransactionByHash(hash).send());
                if (!hash.equalsIgnoreCase(tx.getHash()) || !receipt.getBlockHash().equalsIgnoreCase(tx.getBlockHash())
                        || !owner.equalsIgnoreCase(tx.getFrom()) || !quote.address.equalsIgnoreCase(tx.getTo())
                        || !data.equalsIgnoreCase(tx.getInput()) || !quote.value.equals(tx.getValue())) {
                    throw new IllegalStateException("Transaction does not match the signed NFT call");
                }
            }
            return receipt;
        }
        return null;
    }

    private void requireMarket(NftReadBatch reads) throws Exception {
        if (market.isEmpty()) {
            throw new IllegalStateException("The NFT market contract is not configured");
        }
        long chain = reads.add(rpc.ethChainId());
        long bytecode = reads.add(rpc.ethGetCode(market, DefaultBlockParameterName.LATEST));
        reads.send();
        BigInteger network = Numeric.decodeQuantity(reads.get(chain));
        if (!BigInteger.valueOf(chainId).equals(network)) {
            throw new IllegalStateException("The NFT market is on a different network");
        }
        String code = reads.get(bytecode);
        if ("0x".equalsIgnoreCase(code)) {
            throw new IllegalStateException("The NFT market contract is unavailable");
        }
    }

    private static <T> T requireResult(Response<T> response) {
        if (response.hasError()) {
            throw new IllegalStateException(response.getError().getMessage());
        }
        if (response.getResult() == null) {
            throw new IllegalStateException("The node returned no result");
        }
        return response.getResult();
    }

    @Override
    public void close() {
        rpc.shutdown();
    }
}
