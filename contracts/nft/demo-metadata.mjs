import { createHash } from "node:crypto";
import { existsSync, readFileSync, writeFileSync } from "node:fs";
import { createServer } from "node:http";
import { join } from "node:path";

const maxImageBytes = 8 * 1024;
const maxRequestBytes = 16 * 1024;

export function metadataServer(directory, walletOrigin) {
    return createServer(async (request, response) => {
        try {
            if (request.method === "POST" && request.url === "/metadata") {
                if (request.headers.origin || request.headers["content-type"]?.split(";")[0] !== "application/json") {
                    respond(response, 415, "text/plain", "Use application/json from the demo wallet");
                    return;
                }
                const { name, image } = await readJson(request) ?? {};
                if (typeof name !== "string" || !name.trim() || name.length > 120
                        || typeof image !== "string" || !/^[0-9A-Za-z+/]+={0,2}$/.test(image)) {
                    respond(response, 400, "text/plain", "Provide a name and a base64 JPEG");
                    return;
                }
                const jpeg = Buffer.from(image, "base64");
                if (jpeg.length < 4 || jpeg.length > maxImageBytes || jpeg.readUInt16BE(0) !== 0xffd8
                        || jpeg.readUInt16BE(jpeg.length - 2) !== 0xffd9) {
                    respond(response, 400, "text/plain", "Invalid JPEG");
                    return;
                }
                const id = createHash("sha256").update(JSON.stringify(name)).update(jpeg).digest("hex");
                const imagePath = "/nft/" + id + ".jpg";
                const metadataPath = "/nft/" + id + ".json";
                writeFileSync(join(directory, id + ".jpg"), jpeg);
                writeFileSync(join(directory, id + ".json"), JSON.stringify({ name, image: walletOrigin + imagePath }));
                respond(response, 201, "application/json", JSON.stringify({ uri: walletOrigin + metadataPath }));
                return;
            }
            const match = /^\/nft\/([a-f0-9]{64})\.(json|jpg)$/.exec(request.url);
            if (request.method === "GET" && match) {
                const [, id, extension] = match;
                const path = join(directory, id + "." + extension);
                if (existsSync(path)) {
                    respond(response, 200, extension === "json" ? "application/json" : "image/jpeg", readFileSync(path));
                    return;
                }
            }
            respond(response, 404, "text/plain", "Not found");
        } catch (error) {
            respond(response, error instanceof SyntaxError ? 400 : 500, "text/plain", "Unable to read or store metadata");
        }
    });
}

async function readJson(request) {
    const chunks = [];
    let size = 0;
    for await (const chunk of request) {
        size += chunk.length;
        if (size > maxRequestBytes) {
            return null;
        }
        chunks.push(chunk);
    }
    return JSON.parse(Buffer.concat(chunks).toString("utf8"));
}

function respond(response, status, contentType, body) {
    response.writeHead(status, { "Content-Type": contentType, "Cache-Control": "no-store" });
    response.end(body);
}
