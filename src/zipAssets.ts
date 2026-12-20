import { closeSync, existsSync, openSync, readdirSync, readFileSync, readSync, statSync } from "fs";
import { open } from "fs/promises";
import path from "path";
import { promisify } from "util";
import { inflateRaw } from "zlib";

const inflateRawAsync = promisify(inflateRaw);

interface ZipEntry {
    zipId: number;
    method: number;
    compSize: number;
    uncompSize: number;
    localHeaderOffset: number;
}

interface LangIndex {
    zipPaths: string[];
    entries: Map<string, ZipEntry>;
}

const EOCD_SIG = 0x06054b50;
const CD_SIG = 0x02014b50;
const LFH_SIG = 0x04034b50;

const indexes = new Map<string, LangIndex>();

function indexZipFile(zipPath: string, zipId: number, entries: Map<string, ZipEntry>): void {
    const size = statSync(zipPath).size;
    if (size < 22) return;

    const fd = openSync(zipPath, "r");
    try {
        // Locate End of Central Directory (max comment size 65535 + 22 bytes)
        const tailLen = Math.min(size, 65557);
        const tailBuf = Buffer.allocUnsafe(tailLen);
        readSync(fd, tailBuf, 0, tailLen, size - tailLen);

        let eocdPos = -1;
        for (let i = tailLen - 22; i >= 0; i--) {
            if (tailBuf.readUInt32LE(i) === EOCD_SIG) {
                eocdPos = i;
                break;
            }
        }
        if (eocdPos < 0) return;

        const cdSize = tailBuf.readUInt32LE(eocdPos + 12);
        const cdOffset = tailBuf.readUInt32LE(eocdPos + 16);
        if (cdOffset + cdSize > size) return;

        const cdBuf = Buffer.allocUnsafe(cdSize);
        readSync(fd, cdBuf, 0, cdSize, cdOffset);

        let pos = 0;
        while (pos + 46 <= cdSize) {
            if (cdBuf.readUInt32LE(pos) !== CD_SIG) break;
            const method = cdBuf.readUInt16LE(pos + 10);
            const compSize = cdBuf.readUInt32LE(pos + 20);
            const uncompSize = cdBuf.readUInt32LE(pos + 24);
            const nameLen = cdBuf.readUInt16LE(pos + 28);
            const extraLen = cdBuf.readUInt16LE(pos + 30);
            const commentLen = cdBuf.readUInt16LE(pos + 32);
            const localHeaderOffset = cdBuf.readUInt32LE(pos + 42);
            const name = cdBuf.toString("utf8", pos + 46, pos + 46 + nameLen);
            pos += 46 + nameLen + extraLen + commentLen;

            if (!name.endsWith("/") && (method === 0 || method === 8)) {
                entries.set(name, { zipId, method, compSize, uncompSize, localHeaderOffset });
            }
        }
    } finally {
        closeSync(fd);
    }
}

function parseVersionTuple(ver: string): number[] {
    return ver.split(".").map(n => Number.parseInt(n, 10) || 0);
}

function compareVersionTuples(a: number[], b: number[]): number {
    const len = Math.max(a.length, b.length);
    for (let i = 0; i < len; i++) {
        const diff = (a[i] ?? 0) - (b[i] ?? 0);
        if (diff !== 0) return diff;
    }
    return 0;
}

/**
 * Sorts asset zip filenames chronologically so newer versions (e.g. 2.1.10 vs 2.1.2)
 * and full archives (`asset-`) override older or shortened (`s_asset-`) archives.
 */
export function compareArchiveNames(a: string, b: string): number {
    const aVers = (a.match(/\d+(?:\.\d+)+/g) ?? []).map(parseVersionTuple);
    const bVers = (b.match(/\d+(?:\.\d+)+/g) ?? []).map(parseVersionTuple);

    const aTarget = aVers.length > 0 ? aVers[aVers.length - 1] : [];
    const bTarget = bVers.length > 0 ? bVers[bVers.length - 1] : [];
    const targetDiff = compareVersionTuples(aTarget, bTarget);
    if (targetDiff !== 0) return targetDiff;

    const aFrom = aVers.length > 1 ? aVers[0] : [];
    const bFrom = bVers.length > 1 ? bVers[0] : [];
    const fromDiff = compareVersionTuples(aFrom, bFrom);
    if (fromDiff !== 0) return fromDiff;

    // Prefer full `asset-*` over shortened `s_asset-*` when both match the same version.
    const aShort = a.startsWith("s_asset-") ? 0 : 1;
    const bShort = b.startsWith("s_asset-") ? 0 : 1;
    if (aShort !== bShort) return aShort - bShort;

    const aPart = Number.parseInt(a.match(/-(\d+)-[0-9a-f]+\.zip$/i)?.[1] ?? "0", 10);
    const bPart = Number.parseInt(b.match(/-(\d+)-[0-9a-f]+\.zip$/i)?.[1] ?? "0", 10);
    if (aPart !== bPart) return aPart - bPart;

    return a.localeCompare(b);
}

export function initZipAssetIndex(cdnRoot: string, lang: string): number {
    const langDir = path.join(cdnRoot, lang);
    if (!existsSync(langDir)) return 0;

    // Index short/full archives first, then diff archives sorted numerically by version so newer entries win.
    const dirs = readdirSync(langDir).filter(d => d.startsWith("archive-"));
    const orderedDirs = [
        ...dirs.filter(d => d.endsWith("-short")).sort(),
        ...dirs.filter(d => d.endsWith("-full")).sort(),
        ...dirs.filter(d => d.endsWith("-diff")).sort(),
    ];

    const zipPaths: string[] = [];
    const entries = new Map<string, ZipEntry>();
    const t0 = Date.now();

    for (const d of orderedDirs) {
        const dp = path.join(langDir, d);
        let files: string[];
        try {
            files = readdirSync(dp)
                .filter(f => (f.startsWith("asset-") || f.startsWith("s_asset-")) && f.endsWith(".zip"))
                .sort(compareArchiveNames);
        } catch {
            continue;
        }
        for (const fn of files) {
            const zp = path.join(dp, fn);
            const zipId = zipPaths.length;
            zipPaths.push(zp);
            try {
                indexZipFile(zp, zipId, entries);
            } catch (err) {
                console.log(`[zipAssets] Failed to index ${zp}: ${err}`);
            }
        }
    }

    if (entries.size > 0) {
        const relCount = entries.size;
        let hashAliases = 0;
        const entitiesDir = path.join(cdnRoot, lang, "entities");
        if (existsSync(entitiesDir)) {
            let csvFiles: string[] = [];
            try {
                csvFiles = readdirSync(entitiesDir).filter(f => f.endsWith(".csv")).sort();
            } catch {
                csvFiles = [];
            }
            for (const csvName of csvFiles) {
                try {
                    const csvText = readFileSync(path.join(entitiesDir, csvName), "utf8");
                    const lines = csvText.split(/\r?\n/);
                    for (const line of lines) {
                        if (!line) continue;
                        const c1 = line.indexOf(",");
                        if (c1 <= 0) continue;
                        const c2 = line.indexOf(",", c1 + 1);
                        if (c2 < 0) continue;
                        const c3 = line.indexOf(",", c2 + 1);
                        if (c3 < 0) continue;
                        const c4 = line.indexOf(",", c3 + 1);
                        const relPath = line.slice(0, c1);
                        const hash = (c4 < 0 ? line.slice(c3 + 1) : line.slice(c3 + 1, c4)).trim();
                        if (!hash) continue;
                        const entry = entries.get(relPath);
                        if (entry && !entries.has(hash)) {
                            entries.set(hash, entry);
                            hashAliases++;
                        }
                    }
                } catch (err) {
                    console.log(`[zipAssets] Failed reading CSV ${csvName}: ${err}`);
                }
            }
        }
        indexes.set(lang, { zipPaths, entries });
        console.log(`[zipAssets] Indexed ${relCount} files (+${hashAliases} hash aliases) across ${zipPaths.length} zip(s) for '${lang}' in ${Date.now() - t0}ms`);
    }
    return entries.size;
}

export function hasZipAssets(lang: string): boolean {
    const idx = indexes.get(lang);
    return idx !== undefined && idx.entries.size > 0;
}

export function getZipAssetSize(lang: string, relPath: string): number | null {
    const idx = indexes.get(lang);
    if (!idx) return null;
    const entry = idx.entries.get(relPath);
    return entry ? entry.uncompSize : null;
}

export async function readZipAsset(lang: string, relPath: string): Promise<Buffer | null> {
    const idx = indexes.get(lang);
    if (!idx) return null;
    const entry = idx.entries.get(relPath);
    if (!entry) return null;

    const zipPath = idx.zipPaths[entry.zipId];
    const fh = await open(zipPath, "r");
    try {
        const lfh = Buffer.allocUnsafe(30);
        const hdrRead = await fh.read(lfh, 0, 30, entry.localHeaderOffset);
        if (hdrRead.bytesRead < 30 || lfh.readUInt32LE(0) !== LFH_SIG) {
            throw new Error(`Invalid local file header in ${zipPath}`);
        }
        const nameLen = lfh.readUInt16LE(26);
        const extraLen = lfh.readUInt16LE(28);
        const dataOffset = entry.localHeaderOffset + 30 + nameLen + extraLen;

        const compBuf = Buffer.allocUnsafe(entry.compSize);
        let offset = 0;
        while (offset < entry.compSize) {
            const { bytesRead } = await fh.read(compBuf, offset, entry.compSize - offset, dataOffset + offset);
            if (bytesRead === 0) break;
            offset += bytesRead;
        }
        if (offset !== entry.compSize) {
            throw new Error(`Short read in ${zipPath} for ${relPath}`);
        }

        if (entry.method === 0) {
            return compBuf;
        }
        return (await inflateRawAsync(compBuf)) as Buffer;
    } finally {
        await fh.close();
    }
}
