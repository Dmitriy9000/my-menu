# Legal notes

A good-faith summary, **not legal advice**.

## InBody H20 scale
The Bluetooth code in `app/src/main/java/app/mymenu/data/scale/` comes from
[My Body](https://github.com/Dmitriy9000/my-body), which keeps a scale I own working after the
official app stopped supporting it. How its protocol was worked out, and why that is lawful
interoperability work, is explained in
[My Body's LEGAL.md](https://github.com/Dmitriy9000/my-body/blob/main/LEGAL.md). In short: only
original code, no code or assets from the official app, and no protection was bypassed.

"InBody" is a trademark of InBody Co., Ltd., used only to name the device this app works with.
This project is not affiliated with, endorsed by, or sponsored by InBody Co., Ltd.

## Product data
- **Open Food Facts** data is available under the
  [Open Database License](https://opendatacommons.org/licenses/odbl/1-0/). The app fetches it at
  run time. The few product records under `app/src/test/resources/off/` are test fixtures taken
  from Open Food Facts.
- **VkusVill** product data comes from VkusVill's public catalog service at run time. The
  nutrition strings in `app/src/test/resources/vkusvill/` are short factual samples used to test
  the parser. This project is not affiliated with VkusVill.
- Meal recognition uses the **OpenAI** API with the user's own key.

## Not a medical device
Nutrition estimates, especially from photos, are approximate. Readings are for personal tracking
only. The software is provided "as is" under the MIT License, without warranty.
