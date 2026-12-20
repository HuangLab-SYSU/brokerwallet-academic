package com.example.brokerfi.nft;

import org.web3j.abi.FunctionEncoder;
import org.web3j.abi.TypeReference;
import org.web3j.abi.datatypes.Address;
import org.web3j.abi.datatypes.Bool;
import org.web3j.abi.datatypes.DynamicArray;
import org.web3j.abi.datatypes.DynamicBytes;
import org.web3j.abi.datatypes.Function;
import org.web3j.abi.datatypes.Type;
import org.web3j.abi.datatypes.Utf8String;
import org.web3j.abi.datatypes.generated.Uint256;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

final class NftAbi {
    private NftAbi() {}

    static String mint(String metadataUri, BigInteger quantity) {
        return write("mint", new Utf8String(metadataUri), new Uint256(quantity));
    }

    static Function collection() {
        return read("collection", new TypeReference<Address>() {});
    }

    static Function metadataUri(BigInteger id) {
        return read("uri", new TypeReference<Utf8String>() {}, new Uint256(id));
    }

    static Function approved(String owner, String market) {
        return read("isApprovedForAll", new TypeReference<Bool>() {}, new Address(owner), new Address(market));
    }

    static Function balances(String owner, List<BigInteger> ids) {
        List<Address> owners = new ArrayList<>(ids.size());
        List<Uint256> tokens = new ArrayList<>(ids.size());
        for (BigInteger id : ids) {
            owners.add(new Address(owner));
            tokens.add(new Uint256(id));
        }
        return read("balanceOfBatch", new TypeReference<DynamicArray<Uint256>>() {},
                new DynamicArray<>(Address.class, owners), new DynamicArray<>(Uint256.class, tokens));
    }

    static Function listing(BigInteger id) {
        return new Function("listings", Collections.singletonList(new Uint256(id)), Arrays.asList(
                new TypeReference<Address>() {}, new TypeReference<Uint256>() {},
                new TypeReference<Uint256>() {}, new TypeReference<Uint256>() {}));
    }

    static Function proceeds(String owner) {
        return read("proceeds", new TypeReference<Uint256>() {}, new Address(owner));
    }

    static String approve(String market) {
        return write("setApprovalForAll", new Address(market), new Bool(true));
    }

    static String transfer(String owner, String recipient, BigInteger id, BigInteger quantity) {
        return write("safeTransferFrom", new Address(owner), new Address(recipient), new Uint256(id),
                new Uint256(quantity), new DynamicBytes(new byte[0]));
    }

    static String list(BigInteger id, BigInteger quantity, BigInteger price) {
        return write("listNFT", new Uint256(id), new Uint256(quantity), new Uint256(price));
    }

    static String buy(BigInteger order, BigInteger quantity) {
        return write("buyNFT", new Uint256(order), new Uint256(quantity));
    }

    static String unlist(BigInteger order) {
        return write("unlistNFT", new Uint256(order));
    }

    static String withdraw(String recipient) {
        return write("withdrawProceeds", new Address(recipient));
    }

    private static Function read(String name, TypeReference<?> output, Type... inputs) {
        return new Function(name, Arrays.asList(inputs), Collections.singletonList(output));
    }

    private static String write(String name, Type... inputs) {
        return FunctionEncoder.encode(new Function(name, Arrays.asList(inputs), Collections.emptyList()));
    }
}
