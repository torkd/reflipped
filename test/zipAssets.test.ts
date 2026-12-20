import { describe, it } from "node:test";
import assert from "node:assert/strict";
import { mkdtempSync, mkdirSync, rmSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import path from "node:path";
import { deflateRawSync } from "node:zlib";
import { compareArchiveNames, getZipAssetSize, hasZipAssets, initZipAssetIndex, readZipAsset } from "../src/zipAssets";

/** Minimal ZIP writer supporting stored (0) and raw-deflated (8) entries. */
function makeZip(entries: Array<{ name: string; data: Buffer; compress?: boolean }>): Buffer {
    const localParts: Buffer[] = [];
    const cdParts: Buffer[] = [];
    let offset = 0;

    for (const e of entries) {
        const nameBuf = Buffer.from(e.name, "utf8");
        const method = e.compress ? 8 : 0;
        const payload = e.compress ? deflateRawSync(e.data) : e.data;

        const lfh = Buffer.alloc(30);
        lfh.writeUInt32LE(0x04034b50, 0);
        lfh.writeUInt16LE(20, 4);
        lfh.writeUInt16LE(0, 6);
        lfh.writeUInt16LE(method, 8);
        lfh.writeUInt32LE(0, 14); // crc32 ignored by reader
        lfh.writeUInt32LE(payload.length, 18);
        lfh.writeUInt32LE(e.data.length, 22);
        lfh.writeUInt16LE(nameBuf.length, 26);
        lfh.writeUInt16LE(0, 28);
        localParts.push(lfh, nameBuf, payload);

        const cd = Buffer.alloc(46);
        cd.writeUInt32LE(0x02014b50, 0);
        cd.writeUInt16LE(20, 4);
        cd.writeUInt16LE(20, 6);
        cd.writeUInt16LE(0, 8);
        cd.writeUInt16LE(method, 10);
        cd.writeUInt32LE(0, 16);
        cd.writeUInt32LE(payload.length, 20);
        cd.writeUInt32LE(e.data.length, 24);
        cd.writeUInt16LE(nameBuf.length, 28);
        cd.writeUInt16LE(0, 30);
        cd.writeUInt16LE(0, 32);
        cd.writeUInt16LE(0, 34);
        cd.writeUInt16LE(0, 36);
        cd.writeUInt32LE(0, 38);
        cd.writeUInt32LE(offset, 42);
        cdParts.push(cd, nameBuf);

        offset += 30 + nameBuf.length + payload.length;
    }

    const cdBuf = Buffer.concat(cdParts);
    const eocd = Buffer.alloc(22);
    eocd.writeUInt32LE(0x06054b50, 0);
    eocd.writeUInt16LE(entries.length, 8);
    eocd.writeUInt16LE(entries.length, 10);
    eocd.writeUInt32LE(cdBuf.length, 12);
    eocd.writeUInt32LE(offset, 16);
    return Buffer.concat([...localParts, cdBuf, eocd]);
}

describe("zipAssets", () => {
    it("sorts archive filenames numerically by version and prefers full over short", () => {
        const names = [
            "asset-2.1.10-2.1.11-1-bbbbbbbb.zip",
            "s_asset-2.1.2-2.1.3-1-aaaaaaaa.zip",
            "asset-2.1.2-2.1.3-2-cccccccc.zip",
            "asset-2.1.2-2.1.3-1-dddddddd.zip",
            "asset-2.1.0-1-eeeeeeee.zip",
            "s_asset-2.1.0-1-ffffffff.zip",
        ];
        names.sort(compareArchiveNames);
        assert.deepEqual(names, [
            "s_asset-2.1.0-1-ffffffff.zip",
            "asset-2.1.0-1-eeeeeeee.zip",
            "s_asset-2.1.2-2.1.3-1-aaaaaaaa.zip",
            "asset-2.1.2-2.1.3-1-dddddddd.zip",
            "asset-2.1.2-2.1.3-2-cccccccc.zip",
            "asset-2.1.10-2.1.11-1-bbbbbbbb.zip",
        ]);
    });

    it("indexes diff zips numerically and serves both stored and deflated hash aliases", async () => {
        const root = mkdtempSync(path.join(tmpdir(), "reflipped-zip-test-"));
        try {
            const fullDir = path.join(root, "en", "archive-common-full");
            const diffDir = path.join(root, "en", "archive-common-diff");
            const entDir = path.join(root, "en", "entities");
            mkdirSync(fullDir, { recursive: true });
            mkdirSync(diffDir, { recursive: true });
            mkdirSync(entDir, { recursive: true });

            writeFileSync(
                path.join(fullDir, "asset-2.1.0-1-11111111.zip"),
                makeZip([
                    { name: "assets/base.bin", data: Buffer.from("stored-base"), compress: false },
                    { name: "assets/updated.bin", data: Buffer.from("v2.1.0"), compress: true },
                ]),
            );
            writeFileSync(
                path.join(diffDir, "asset-2.1.2-2.1.3-1-22222222.zip"),
                makeZip([{ name: "assets/updated.bin", data: Buffer.from("v2.1.3-old"), compress: true }]),
            );
            writeFileSync(
                path.join(diffDir, "asset-2.1.10-2.1.11-1-33333333.zip"),
                makeZip([{ name: "assets/updated.bin", data: Buffer.from("v2.1.11-new"), compress: true }]),
            );
            writeFileSync(
                path.join(entDir, "2.1.125-android_medium.csv"),
                [
                    "assets/base.bin,2.1.0,11,HASH_BASE_001,0",
                    "assets/updated.bin,2.1.11,11,HASH_UPD_002,0",
                ].join("\n"),
            );

            const count = initZipAssetIndex(root, "en");
            assert.equal(count, 4); // 2 relPaths + 2 hash aliases
            assert.equal(hasZipAssets("en"), true);

            assert.equal(getZipAssetSize("en", "HASH_BASE_001"), 11);
            assert.equal(getZipAssetSize("en", "MISSING"), null);

            assert.deepEqual(await readZipAsset("en", "HASH_BASE_001"), Buffer.from("stored-base"));
            // 2.1.11 must win over 2.1.3 despite lexicographical sort putting "2.1.10" before "2.1.2".
            assert.deepEqual(await readZipAsset("en", "HASH_UPD_002"), Buffer.from("v2.1.11-new"));
            assert.equal(await readZipAsset("en", "MISSING"), null);
        } finally {
            rmSync(root, { recursive: true, force: true });
        }
    });
});
