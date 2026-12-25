import { mkdirSync, readFileSync, writeFileSync } from "node:fs";
import { createRequire } from "node:module";
import { pathToFileURL } from "node:url";
import solc from "solc";

const require = createRequire(import.meta.url);
const contractNames = ["BrokerchainNFT", "BrokerchainNFTMarket"];

export function compileContracts() {
    const sources = Object.fromEntries(contractNames.map(name => {
        const file = `src/${name}.sol`;
        return [file, { content: readFileSync(new URL(file, import.meta.url), "utf8") }];
    }));
    const settings = {
        evmVersion: "paris",
        optimizer: { enabled: true, runs: 200 },
        outputSelection: {
            "*": { "*": ["abi", "evm.bytecode.object", "evm.deployedBytecode.object"] },
        },
    };
    const output = JSON.parse(solc.compile(JSON.stringify({ language: "Solidity", sources, settings }), {
        import(source) {
            if (!source.startsWith("@openzeppelin/contracts/")) {
                return { error: `Unknown import: ${source}` };
            }
            return { contents: readFileSync(require.resolve(source), "utf8") };
        },
    }));
    const errors = (output.errors ?? []).filter(({ severity }) => severity === "error");
    if (errors.length > 0) {
        throw new Error(errors.map(error => error.formattedMessage).join("\n"));
    }

    return Object.fromEntries(contractNames.map(name => {
        const compiled = output.contracts[`src/${name}.sol`][name];
        return [name, {
            abi: compiled.abi,
            bytecode: `0x${compiled.evm.bytecode.object}`,
            deployedBytecode: `0x${compiled.evm.deployedBytecode.object}`,
        }];
    }));
}

if (process.argv[1] && pathToFileURL(process.argv[1]).href === import.meta.url) {
    const contracts = compileContracts();
    const build = new URL("build/", import.meta.url);
    mkdirSync(build, { recursive: true });
    for (const [name, artifact] of Object.entries(contracts)) {
        writeFileSync(new URL(`${name}.json`, build), JSON.stringify(artifact, null, 2) + "\n");
        console.log(`${name}: ${(artifact.deployedBytecode.length - 2) / 2} bytes of runtime code`);
    }
}
