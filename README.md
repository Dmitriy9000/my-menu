# My Menu

A personal Android app for tracking food, calories, nutrients and body composition.

- **Barcode scanning**: photograph a package; the barcode is looked up in a local cache, then
  [VkusVill](https://vkusvill.ru)'s public catalog, then [Open Food Facts](https://world.openfoodfacts.org).
  Found products are cached on the phone.
- **Meal photos**: no barcode? The photo goes to an OpenAI vision model, which lists the foods,
  estimated amounts and nutrients. Ambiguous foods come with alternatives to pick from
  (three eggs: raw, boiled, fried…). Everything is reviewed and editable before it's saved.
- **Manual entry** with suggestions from what you've eaten before, nutrition-label reading
  from a photo, and estimates by name.
- **Diary**: meals by day, daily goals, micronutrients as % of daily value, copy entries to today.
- **Body**: InBody H20 scale over Bluetooth (from [My Body](https://github.com/Dmitriy9000/my-body)),
  weight and composition trends, per-segment lean/fat mass.
- **History**: calorie bars against the goal, macro split, body trends, micronutrient averages.
- **Goal suggestion** from your latest weigh-in (BMR from lean mass × activity).
- **Backups** to your own server, once a day and on demand, with restore.

The OpenAI API key is entered in the app and stored encrypted with Android Keystore; it is never
backed up. Everything else stays on the phone unless you set up the backup server.

## Layout

```
app/      Android app: Kotlin, Jetpack Compose (Material 3), Hilt, Room, DataStore, CameraX, ML Kit
server/   Backup server: .NET 10 minimal API storing snapshots in PostgreSQL
PLAN.md   Design notes and milestones
```

## Building the app

Requires the Android SDK with platform 37 and a JDK 17–21. Every target device runs Android 17,
so `minSdk` is 37.

```sh
./gradlew testDebugUnitTest   # unit tests
./gradlew installDebug        # build and install on a connected phone
```

Two tests call the real OpenAI API and are skipped unless `OPENAI_API_KEY` is set
(see `LiveMealAnalysisTest` and `LiveProductFactsTest`).

## Backup server

See [server/README.md](server/README.md).

## Data model

Diary entries and body measurements belong to a profile (`profileId`); there is one profile
today, and the schema and backup format are ready for more. Products are shared by all profiles.

## License

MIT, see [LICENSE](LICENSE). See [LEGAL.md](LEGAL.md) for notes on the scale protocol and
third-party data.
