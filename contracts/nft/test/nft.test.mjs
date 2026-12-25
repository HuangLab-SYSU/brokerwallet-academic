import assert from "node:assert/strict";
import { spawn } from "node:child_process";
import { once } from "node:events";
import { after, before, test } from "node:test";
import { Contract, ContractFactory, JsonRpcProvider, ZeroAddress, parseEther } from "ethers";
import { compileContracts } from "../compile.mjs";

const chainId = 31337n;
const metadataURI = "https://example.com/nft/metadata.json";
const price = parseEther("0.25");
const standardAbi = [
    "function supportsInterface(bytes4 interfaceId) view returns (bool)",
    "function uri(uint256 id) view returns (string)",
    "function balanceOf(address account, uint256 id) view returns (uint256)",
    "function balanceOfBatch(address[] accounts, uint256[] ids) view returns (uint256[])",
    "function safeTransferFrom(address from, address to, uint256 id, uint256 amount, bytes data)",
    "function safeBatchTransferFrom(address from, address to, uint256[] ids, uint256[] amounts, bytes data)",
    "event TransferSingle(address indexed operator, address indexed from, address indexed to, uint256 id, uint256 value)",
];
let localNode;
let rpc;
let seller;
let buyer;
let recipient;
let artifacts;

before(async () => {
    artifacts = compileContracts();
    localNode = spawn(process.env.ANVIL_BIN || "anvil", [
        "--host", "127.0.0.1", "--port", "0", "--chain-id", String(chainId),
        "--accounts", "3", "--hardfork", "shanghai",
    ], { stdio: ["ignore", "pipe", "ignore"] });
    const url = await new Promise((resolve, reject) => {
        let startupOutput = "";
        const timeout = setTimeout(() => reject(new Error("Anvil did not start in 10 seconds")), 10_000);
        const finish = (callback, result) => {
            clearTimeout(timeout);
            callback(result);
        };
        localNode.once("error", error => finish(reject, error));
        localNode.once("exit", code => finish(reject, new Error(`Anvil exited with code ${code}`)));
        localNode.stdout.on("data", chunk => {
            if (startupOutput === null) return;
            startupOutput += chunk.toString();
            const match = startupOutput.match(/Listening on 127\.0\.0\.1:(\d+)/);
            if (match) {
                startupOutput = null;
                finish(resolve, `http://127.0.0.1:${match[1]}`);
            }
        });
    });

    rpc = new JsonRpcProvider(url, undefined, { cacheTimeout: -1, pollingInterval: 100 });
    assert.equal((await rpc.getNetwork()).chainId, chainId);
    [seller, buyer, recipient] = await Promise.all([rpc.getSigner(0), rpc.getSigner(1), rpc.getSigner(2)]);
});

after(async () => {
    rpc?.destroy();
    if (localNode?.pid && localNode.exitCode === null && localNode.signalCode === null) {
        const exited = once(localNode, "exit");
        localNode.kill();
        await exited;
    }
});

async function deploy(name, ...args) {
    const { abi, bytecode } = artifacts[name];
    const contract = await new ContractFactory(abi, bytecode, seller).deploy(...args);
    return contract.waitForDeployment();
}

async function confirm(transaction) {
    const receipt = await (await transaction).wait();
    assert.equal(receipt.status, 1);
    return receipt;
}

async function fixture() {
    const nft = await deploy("BrokerchainNFT");
    const market = await deploy("BrokerchainNFTMarket", await nft.getAddress());
    const marketAddress = await market.getAddress();
    await confirm(nft.mint(metadataURI, 10n));
    await confirm(nft.setApprovalForAll(marketAddress, true));
    return { nft, market, marketAddress };
}

test("a standard client reads mint events, metadata, balances and transfers", async () => {
    const nft = await deploy("BrokerchainNFT");
    const token = new Contract(await nft.getAddress(), standardAbi, seller);
    assert.equal(await token.supportsInterface("0x01ffc9a7"), true);
    assert.equal(await token.supportsInterface("0xd9b67a26"), true);
    assert.equal(await token.supportsInterface("0x0e89341c"), true);
    assert.equal(await token.supportsInterface("0xffffffff"), false);
    await assert.rejects(nft.mint.staticCall("", 10n), /EmptyMetadataURI/);
    await assert.rejects(nft.mint.staticCall(metadataURI, 0n), /InvalidQuantity/);

    const mint = await confirm(nft.mint(metadataURI, 10n));
    const transfers = await token.queryFilter(token.filters.TransferSingle(), mint.blockNumber, mint.blockNumber);
    assert.deepEqual([...transfers[0].args], [seller.address, ZeroAddress, seller.address, 1n, 10n]);
    assert.equal(await token.uri(1n), metadataURI);
    assert.equal(await nft["totalSupply(uint256)"](1n), 10n);

    await confirm(nft.mint(metadataURI, 1n));
    await confirm(token.safeTransferFrom(seller.address, buyer.address, 1n, 2n, "0x"));
    await confirm(token.safeBatchTransferFrom(seller.address, buyer.address, [1n, 2n], [3n, 1n], "0x"));
    assert.deepEqual([...(await token.balanceOfBatch([seller.address, buyer.address, buyer.address],
        [1n, 1n, 2n]))], [5n, 5n, 1n]);
});

test("a partial purchase and cancellation preserve balances and seller proceeds", async () => {
    const { nft, market, marketAddress } = await fixture();
    const order = await confirm(market.listNFT(1n, 6n, price));
    const listed = await market.queryFilter(market.filters.Listed(), order.blockNumber, order.blockNumber);
    assert.deepEqual([...listed[0].args], [1n, seller.address, 1n, 6n, price]);
    assert.equal(await nft.balanceOf(seller.address, 1n), 4n);
    assert.equal(await nft.balanceOf(marketAddress, 1n), 6n);

    await confirm(market.connect(buyer).buyNFT(1n, 2n, { value: price * 2n }));
    assert.equal((await market.listings(1n)).remaining, 4n);
    assert.equal(await nft.balanceOf(buyer.address, 1n), 2n);
    await confirm(market.unlistNFT(1n));
    assert.equal((await market.listings(1n)).seller, ZeroAddress);
    assert.equal(await nft.balanceOf(seller.address, 1n), 8n);
    assert.equal(await nft.balanceOf(marketAddress, 1n), 0n);

    const recipientBalance = await rpc.getBalance(recipient.address);
    assert.equal(await market.proceeds(seller.address), price * 2n);
    await confirm(market.withdrawProceeds(recipient.address));
    assert.equal(await rpc.getBalance(recipient.address), recipientBalance + price * 2n);
    assert.equal(await market.proceeds(seller.address), 0n);
    assert.equal(await rpc.getBalance(marketAddress), 0n);
});

test("a full purchase closes only its order and transfers the remaining units", async () => {
    const { nft, market, marketAddress } = await fixture();
    await confirm(market.listNFT(1n, 5n, price));
    await confirm(market.listNFT(1n, 3n, price));
    await confirm(market.connect(buyer).buyNFT(1n, 5n, { value: price * 5n }));
    assert.equal((await market.listings(1n)).seller, ZeroAddress);
    assert.equal((await market.listings(2n)).remaining, 3n);
    assert.equal(await nft.balanceOf(buyer.address, 1n), 5n);
    assert.equal(await nft.balanceOf(marketAddress, 1n), 3n);
    await assert.rejects(market.connect(buyer).buyNFT.staticCall(1n, 1n, { value: price }), /ListingNotFound/);
});

test("the market requires approval, exact payment and seller cancellation", async () => {
    const { nft, market, marketAddress } = await fixture();
    await confirm(nft.setApprovalForAll(marketAddress, false));
    await assert.rejects(market.listNFT.staticCall(1n, 1n, price), { code: "CALL_EXCEPTION" });
    await confirm(nft.setApprovalForAll(marketAddress, true));
    await confirm(market.listNFT(1n, 2n, price));

    await assert.rejects(market.connect(buyer).unlistNFT.staticCall(1n), /SellerOnly/);
    await assert.rejects(market.buyNFT.staticCall(1n, 1n, { value: price }), /SelfPurchase/);
    await assert.rejects(market.connect(buyer).buyNFT.staticCall(1n, 3n, { value: price * 3n }), /InvalidQuantity/);
    for (const value of [price - 1n, price + 1n]) {
        await assert.rejects(market.connect(buyer).buyNFT.staticCall(1n, 1n, { value }), /IncorrectPayment/);
    }
    await assert.rejects(nft.safeTransferFrom.staticCall(seller.address, marketAddress, 1n, 1n, "0x"),
        { code: "CALL_EXCEPTION" });
    assert.equal((await market.listings(1n)).remaining, 2n);
    assert.equal(await market.proceeds(seller.address), 0n);
    assert.equal(await nft.balanceOf(marketAddress, 1n), 2n);
});
