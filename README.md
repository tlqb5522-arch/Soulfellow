# Soulfellow

A Fabric mod for Minecraft Java Edition **26.3 / 26.4** that adds a soul companion who plays like a real player.
Mod Fabric cho Minecraft Java **26.3 / 26.4**: bạn đồng hành linh hồn chơi như người chơi thật.

## Requirements / Yêu cầu

- Minecraft Java Edition 26.3 (branch `master`) or 26.4 (branch `port-26.4`)
- Fabric Loader 0.20.1+
- Fabric API 0.167.0+26.3 / 0.169.2+26.4
- Java 25

- Singleplayer / LAN host: install on your client only. / Chơi đơn hoặc mở LAN: chỉ cần cài ở máy chơi.
- Dedicated server: install on the server and on every player's client. / Server riêng: cài ở server và máy của mọi người chơi.

## Features / Tính năng

- **Bond Bracelet / Vòng liên kết**: craft it to call your companion. Each companion has a name, a skin, personality traits and a bond tier.
- **Plays like a player / Chơi như người chơi**: follows you, fights with melee, bows, crossbows, tridents and shields, dodges creepers, avoids the Warden, eats when hungry, swims, dives, uses doors and trapdoors, climbs ladders, vines and scaffolding, and picks up only the items it needs.
- **Downed, not dead / Gục chứ chưa chết**: at 0 health the companion kneels and calls for help. Sneak and hold right-click to help them up, or use an Enchanted Golden Apple or a thrown healing potion.
- **Soul Altar / Bàn tế linh hồn**: if time runs out, the soul returns to the bracelet. Bring it back with a ritual at the Soul Altar and four Offering Pedestals; higher tiers need rarer offerings.
- **Chat commands / Lệnh chat**: type `<name> follow`, `<name> stay`, `<name> attack`, `<name> defend`, `<name> hungry?` (Vietnamese works too: `<tên> đi theo`, `đứng đó`, `tấn công`, `phòng thủ`, `đói không`). Use `com` to talk to all your companions.
- **Shares the loot / Trả đồ thừa**: hands mob drops it does not need back to you.
- **Professions / Nghề**: give a companion a workstation at home and they work there as a farmer, cook, armorer, fletcher, beekeeper, butcher or tanner. / Có khối làm việc ở nhà là bạn đồng hành nhận nghề: Nông dân, Đầu bếp, Thợ rèn giáp, Thợ làm tên, Thợ nuôi ong, Đồ tể, Thợ thuộc da.
- **Builds from blueprints / Xây theo bản vẽ**: hand over a Blueprint and they gather materials and build it; say "undo" to take it down. / Đưa Bản vẽ là tự kiếm vật liệu và xây; nói "hoàn tác" để dỡ.
- **Soulfellow Extras**: thirst, body temperature, seasons and weather, in a separate optional jar. / Khát nước, thân nhiệt, mùa vụ và thời tiết, nằm trong jar riêng, không bắt buộc.
- **Advancements / Thành tựu**: a Soulfellow advancement tab.
- **Languages / Ngôn ngữ**: English, Tiếng Việt.

## Recipes / Công thức

| Item | Recipe |
|---|---|
| Bond Bracelet | Planks in the corners, Cobblestone on the sides, String in the middle |
| Soul Altar | Bone Block, Amethyst Shard, Bone Block / Candle, Polished Deepslate, Candle / 3 Polished Deepslate |
| Offering Pedestal | 3 Polished Deepslate / Bone Block in the middle / 3 Polished Deepslate |

Every recipe unlocks in the recipe book once you pick up its key ingredient. / Mọi công thức tự mở trong sổ khi có nguyên liệu chính.

## Commands / Lệnh

- `/companion list`, `/companion info`: your companions and where they are.
- `/companion recover`: bring a loaded companion to you.
- `/companion stance <aggressive|defensive>`, `/companion debug`.
- `/companion admin list|setowner|purge` (operators only).

Changes / Thay đổi: [CHANGELOG.md](CHANGELOG.md).

## Building / Tự build

```
./gradlew build
```

The jar is written to `build/libs/`. Game tests: `./gradlew runGameTest`.

## License / Giấy phép

Code: [MIT](LICENSE) © 2026 AloneFriend.
The Cormorant Unicase font is licensed under the SIL Open Font License 1.1 (`src/main/resources/assets/soulfellow/font/OFL-Cormorant.txt`).
