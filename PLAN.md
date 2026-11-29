# My Menu — calorie & nutrient tracker (Android)

## Decisions
| Area | Choice |
|---|---|
| Stack | Kotlin, Jetpack Compose (Material 3), single-activity, MVVM + Hilt, Coroutines/Flow |
| Local DB | Room (profiles, products cache, log entries, body measurements) + DataStore (settings) |
| Camera | CameraX: live preview + capture; also pick from gallery |
| Barcode | ML Kit Barcode Scanning (on-device), works on a live frame or a saved photo |
| Barcode lookup | Local cache → VkusVill MCP → Open Food Facts → manual entry |
| Plate recognition | OpenAI vision model via API, structured JSON output; model name set in Settings |
| Secrets | OpenAI key entered in Settings, stored encrypted (Android Keystore + EncryptedDataStore/Tink) |
| Language | English only (Russian dropped 2026-11-29); the LLM answers in English. VkusVill product names stay Russian |
| v1 features | Daily goals & dashboard, review/edit before saving, history & charts, weight, micronutrients |

## Data model (Room)
- **Product**: id, barcode?, name, brand, source (`VKUSVILL`/`OFF`/`LLM`/`MANUAL`), servingSizeG?, nutrients per 100 g, imageUrl, fetchedAt, raw JSON
- **Nutrients** (embedded / map): kcal, protein, fat, carbs, sugar, fiber, saturated fat, salt/sodium, plus an optional micronutrients map (vitamins A/C/D/B12, iron, calcium, potassium, magnesium…), each nullable because sources are patchy
- **LogEntry**: id, timestamp, meal (breakfast/lunch/dinner/snack), productId?, nameSnapshot, grams, computed nutrients snapshot, photoUri?, source
- **Goals**: kcal + macro targets in DataStore (single user); micro targets default to FDA Daily Values
- **WeightEntry**: date, kg

Nutrients are snapshotted into each LogEntry, so history stays stable when a cached product is refreshed.

## Flows
### 1. Barcode
1. Take a photo or scan live → ML Kit → EAN-13/EAN-8/UPC.
2. `ProductRepository.byBarcode(code)`:
   - **Room**: hit → return (refresh in the background if older than 30 days).
   - **VkusVill**: MCP over streamable HTTP at `https://mcp.vkusvill.ru` → JSON-RPC `initialize` then `tools/call vkusvill_product_barcode {barcode}` (EAN-13 only; pad UPC-A with a leading 0). Parse КБЖУ.
   - **Open Food Facts**: `GET https://world.openfoodfacts.org/api/v2/product/{code}.json` with a custom User-Agent `MyMenu/1.0 (Android)`. Parse `nutriments.*_100g` (macros + micros).
   - **Not found**: manual entry form, or photograph the nutrition label → OpenAI extracts the values → save as `MANUAL`.
3. Cache to Room → review screen (amount in g / servings, meal) → log.

### 2. Plate photo (no barcode found in the image)
1. Downscale to ~1024 px JPEG, base64 → OpenAI with a JSON schema:
   `{ items: [{ name, name_en, estimated_grams, confidence, nutrients_per_100g{...}, notes }], dish_name }`
2. Review screen: edit names/grams per item, delete or add items, live recalculated totals.
3. Save: each item becomes a LogEntry (source `LLM`); the photo is kept locally.
4. Optional enhancement: match recognized items against cached products / OFF search before falling back to the LLM's numbers.

### 3. Dashboard / history
- Today: kcal ring, macro bars, micronutrient % of target, entries by meal.
- History: daily kcal/macro bar charts by week/month, weight line chart (Vico charts lib).
- Edit or delete any past entry; "quick add" from recent/frequent products.

## Module layout
```
app/
  data/  db (Room: entities, DAOs), remote (OffApi, VkusVillMcpClient, OpenAiClient), repo
  domain/  models, nutrient math, use-cases
  ui/  scan, review, dashboard, history, product, settings, theme
```
Retrofit/OkHttp + kotlinx.serialization; Coil for images.

## Milestones
1. ✅ **Skeleton**: Gradle project, Compose nav, Hilt, Room, settings screen (OpenAI key + model, goals), RU/EN strings.
2. ✅ **Barcode path**: CameraX + ML Kit, Room cache, OFF client, VkusVill MCP client, review → log.
3. ✅ **Dashboard**: today view, goals, meal grouping, edit/delete.
4. ✅ **Plate recognition**: OpenAI vision client with structured output, multi-item review screen.
5. ✅ **Fallbacks**: manual entry (also edit any product), nutrition-label reading and by-name estimates via the LLM.
6. ✅ **History & body**: calorie bars, averages, micronutrient averages; My Body (InBody H20 scale app) merged in as the Body tab, body trends in History, goal suggestions from BMR.
7. ✅ **Backups**: `server/` (.NET 10 minimal API + Postgres jsonb snapshots, bearer token, dedupe by hash, keeps 60 per device); app uploads daily (WorkManager) and on demand, restore from Settings. Deploy: any container host; see `server/README.md`.
8. Polish: error/offline states, release build/minify check.

## Open items / risks
- **VkusVill (verified 2026-11-28)**: catalog tools work anonymously at `https://mcp.vkusvill.ru/mcp`; the server is stateless (no session id, `initialize` not required) but requires the `MCP-Protocol-Version: 2025-03-26` header. Nutrition is free Russian text, one segment per supplier (averaged); micros are separate properties. Not-found = `ok:false, code:invalid_input`. OAuth would only matter for personalized tools.
- **Portion estimates** from photos are rough (±30%); the review step is the mitigation.
- **Build environment**: AGP needs JDK 17–21 (newer JDKs fail); point JAVA_HOME at a JDK 21.
- **Min SDK**: Android 17 (API 37; confirm the exact level once the SDK is installed). minSdk = targetSdk = compileSdk, since every target device runs 17. This means no compat shims: system photo picker and modern Keystore APIs used directly.
