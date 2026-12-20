import assert from "node:assert/strict";
import { spawn } from "node:child_process";
import { once } from "node:events";
import { mkdirSync, mkdtempSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { ContractFactory, JsonRpcProvider, Wallet, parseEther, toQuantity } from "ethers";
import { compileContracts } from "./compile.mjs";
import { metadataServer } from "./demo-metadata.mjs";

const host = "127.0.0.1";
const chainPort = 48547;
const metadataPort = 48548;
const chainId = 31337n;
const metadataOrigin = "http://10.0.2.2:" + metadataPort;
const directory = mkdtempSync(join(tmpdir(), "brokerchain-nft-demo-"));
const contentDirectory = join(directory, "metadata");
mkdirSync(contentDirectory);
const server = metadataServer(contentDirectory, metadataOrigin);
let anvil;
let rpc;

function close() {
    rpc?.destroy();
    anvil?.kill();
    server.close();
}

process.once("SIGINT", close);
process.once("SIGTERM", close);

try {
    await once(server.listen(metadataPort, host), "listening");
    const artifacts = compileContracts();
    anvil = spawn(process.env.ANVIL_BIN || "anvil", [
        "--host", host, "--port", String(chainPort), "--chain-id", String(chainId),
        "--accounts", "1", "--hardfork", "shanghai",
    ], { stdio: ["ignore", "pipe", "ignore"] });
    await waitForAnvil();

    rpc = new JsonRpcProvider(`http://${host}:${chainPort}`, undefined, { cacheTimeout: -1, pollingInterval: 100 });
    assert.equal((await rpc.getNetwork()).chainId, chainId);
    assert.equal(await rpc.getBlockNumber(), 0);
    const deployer = await rpc.getSigner(0);

    async function deploy(name, ...args) {
        const { abi, bytecode } = artifacts[name];
        const contract = await new ContractFactory(abi, bytecode, deployer).deploy(...args);
        await contract.waitForDeployment();
        return contract.getAddress();
    }

    const token = await deploy("BrokerchainNFT");
    const market = await deploy("BrokerchainNFTMarket", token);
    const wallets = [Wallet.createRandom(), Wallet.createRandom()];
    await Promise.all(wallets.map(wallet =>
        rpc.send("anvil_setBalance", [wallet.address, toQuantity(parseEther("1000"))])));
    writeFileSync(join(directory, "fixture.json"), JSON.stringify({
        chainId: Number(chainId), token, market, accounts: wallets.map(wallet => wallet.address),
    }, null, 2));
    writeFileSync(join(directory, "test-accounts.json"), JSON.stringify(wallets.map(wallet => ({
        address: wallet.address, privateKey: wallet.privateKey,
    })), null, 2), { mode: 0o600 });
    console.log("Demo files:", directory);
    console.log("Debug Gradle option: -PlocalNftContract=" + market);
    console.log("Demo ready. Leave this process running while using the emulator.");
    rpc.destroy();
    rpc = undefined;
    await once(anvil, "exit");
} finally {
    close();
}

function waitForAnvil() {
    return new Promise((resolve, reject) => {
        let output = "";
        const timeout = setTimeout(() => fail(new Error("Anvil did not start on the local demo port")), 10_000);
        const failedExit = code => fail(new Error("Anvil exited during startup with code " + code));
        function finish() {
            clearTimeout(timeout);
            anvil.off("error", fail);
            anvil.off("exit", failedExit);
        }
        function fail(error) {
            finish();
            reject(error);
        }
        anvil.once("error", fail);
        anvil.once("exit", failedExit);
        anvil.stdout.on("data", chunk => {
            if (output === null) return;
            output += chunk.toString();
            if (output.includes(`Listening on ${host}:${chainPort}`)) {
                output = null;
                finish();
                resolve();
            }
        });
    });
}
