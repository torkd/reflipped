# Zip-Backed Entity Serving (On-Demand Asset Streaming)

World Flipper `0.0.81` supports a `shortened` mode that downloads only the starter archives (`s_asset-*`, ~1.77 GB) and lazily fetches missing files from `/patch/Live/2.0.0/<lang>/entities/files/<url_safe_sha256_hash>`.

## What this change does

- Adds `src/zipAssets.ts`, which indexes each archive zip's central directory (`archive-*-short`, `-full`, and `-diff`, sorted **numerically** by version and preferring `asset-*` over `s_asset-*` for the same version) and aliases every relative path by column 4 (`url_safe_sha256_hash`) from `<lang>/entities/*.csv`.
- Serves `GET`/`HEAD /patch/Live/2.0.0/<lang>/entities/files/*` for `en`, `ko`, and `th` directly out of the `.zip` archives whenever `<cdn>/<lang>/entities/files/` does not already exist on disk and `GAME_DATA_DOWNLOAD` is not disabled.
- Enables `short` mode selection in `src/routes/api/asset.ts` whenever either extracted `<lang>/entities/files` or the zip index is available.

**Server setup required:** none. If you already host the archive zips and `<lang>/entities/*.csv`, just rebuild and restart — no `npm run unzip` duplication needed.

## Verified behavior

### Existing players (Full Download / `fulfill`)
- **No redownload triggered.** Verified on the stock Reflipped `0.1.1` APK by completing a full `8.12 GB` download against a clean `torkd/reflipped` server, then switching directly to a server with `zipAssets.ts` enabled without clearing app data:
  - `POST /asset/get_path` was **not** called.
  - **0** archive/file downloads occurred.
  - The game went straight past the Summary dialog into the playable tutorial.

### New players on the stock `0.1.1` APK (Partial Download)
- With `entities/files` enabled, the download dialog offers **Full Download (`8.12 GB`)** and **Partial Download (`1.77 GB`)**.
- On the **unpatched** `0.1.1` APK (which does not generate `.hash` stubs for missing files), choosing **Partial Download** downloads all starter archives cleanly (`200 OK`), then shows *"Insufficient data. Returning to the title screen to download missing data."* and prompts for the remaining `6.44 GB`.
- Clients that generate `.hash` stubs and patch `AssetDownloader.isDownloaded` (e.g. desktop builds) stream the remaining files lazily on demand (~`2.3 GB` initial disk usage instead of `8.6 GB`) with zero `404`/`500` errors.

## Quick check

```bash
# 1. Manifest CSV
curl -sI "http://<your-server>:8000/patch/Live/2.0.0/en/entities/2.1.125-android_medium.csv"

# 2. Sample hashed entity file (column 4 from the CSV)
curl -sI "http://<your-server>:8000/patch/Live/2.0.0/en/entities/files/zB1ZZ07z8vwNIPkI5A5CSqZIQ12XML_bm0gdcXsJRPU"
```

Both should return `200 OK`.
