================================================================================

&#x20;                                 SINTAS SMP

================================================================================



Sintas SMP adalah server Minecraft semikompetitif bertema Diamond/Netherite-Capped SMP

dengan mekanik quick drop kit. Fokus utamanya adalah menyeimbangkan pemain PvP dan

pemain santai, menjaga ekonomi berbasis Gold Ingot tetap stabil tanpa inflasi, serta

menghilangkan mekanik atau mob yang memicu lag dan eksploitasi.



\--------------------------------------------------------------------------------

1\. ATURAN DASAR \& DUNIA

\--------------------------------------------------------------------------------

\- Newbie Protection: Berlaku selama 12 jam pertama sejak pemain bergabung, dengan

&#x20; status keep inventory aktif selama masa perlindungan ini.

\- Respawn Protection: Aktif selama 30 detik setiap kali pemain respawn untuk mencegah

&#x20; spawnkill, namun cukup singkat agar tidak bisa dipakai mengambil barang mati sendiri.

\- Claim Land: Aktif untuk melindungi base dari griefing dan pencurian.

\- Mob Dinonaktifkan: Villager (semua varian) serta Zombie Piglin / Zombified Piglin

&#x20; dinonaktifkan total untuk mencegah lag dan farm berlebihan.

\- Panduan Awal: Di area spawn terdapat hologram singkat soal aturan /wallet, /pvp,

&#x20; /bounty, perbandingan Netherite Prot III vs Diamond Prot IV, serta lokasi NPC.

&#x20; Pemain juga otomatis menerima starter book saat pertama kali bergabung.

\- Desa Kecil (Safe Zone): Berfungsi sebagai safe zone yang masing-masing memiliki:

&#x20;   \* Waystone dan Auction House.

&#x20;   \* NPC Shop dengan stok berbeda di tiap desa.

&#x20;   \* NPC Penukar Ore ke Gold Ingot (Raw Gold, Raw Iron, Raw Copper, Coal, Redstone,

&#x20;     Lapis, Diamond, dan Emerald) dengan nilai tukar kecil dan bervariasi antar desa.

&#x20;   \* NPC Penukar Gold Ingot menjadi Gold Nugget (satu-satunya cara resmi mendapatkan

&#x20;     nugget).

\- Pembatasan Gold \& Item Utilitas:

&#x20;   \* Pembuatan Gold Ingot melalui smelting atau crafting dari Raw Gold / Gold Nugget

&#x20;     dinonaktifkan total.

&#x20;   \* Totem of Undying tidak bisa di-farm (drop raid/evoker dihapus) dan wajib dibeli

&#x20;     menggunakan Gold Ingot di desa.

&#x20;   \* Item utilitas PvP (shulker shell, bahan potion, XP bottle) serta claim block

&#x20;     tambahan dan blok bangunan langka untuk pemain santai dijual di desa.

\- Spawn / Hub Utama: Menyediakan NPC Shop dasar, Auction House, NPC Enchanter

&#x20; (pengganti villager, bayar pakai Gold Ingot + XP), NPC Penebus Bounty, dan NPC Klaim

&#x20; Reward Bounty.



\--------------------------------------------------------------------------------

2\. SISTEM BOUNTY \& KLAIM REWARD

\--------------------------------------------------------------------------------

\- Sifat Bounty: Terpisah dari Gold Ingot dan tidak memiliki batas maksimal angka.

\- Perintah /bounty: Menampilkan jumlah bounty milik sendiri serta persentase buff

&#x20; strength dan defense yang sedang aktif di chat.

\- Kunci PvP: Pemain dengan 0 bounty bebas toggle PvP ON/OFF. Begitu memiliki 1 bounty

&#x20; atau lebih, status PvP otomatis terkunci ON.

\- Buff Pasif Bounty: Memberikan +1% attack damage dan +1% defense setiap kelipatan

&#x20; 100 bounty, dengan batas maksimal di 1.000 bounty (mentok di +10% damage dan +10%

&#x20; defense). Angka di atas 1.000 tetap naik untuk papan peringkat, tetapi buff tidak

&#x20; bertambah lagi.

\- Syarat Perhitungan Kill:

&#x20;   \* Korban memiliki minimal 2 jam playtime.

&#x20;   \* Tidak sedang terkena cooldown 2 jam per target yang sama.

&#x20;   \* Lolos pengecekan IP (anti-alt / anti-kill-farm). Jika masih dalam cooldown,

&#x20;     kill tidak memberi bounty maupun reward gold.

&#x20;   \* Aturan Fair Play: Segala bentuk intentional kill-farming / boosting bounty

&#x20;     bersama teman (meskipun berbeda IP) tetap dilarang dan berisiko sanksi reset

&#x20;     bounty hingga ban sementara.

\- Perhitungan Transfer Bounty:

&#x20;   \* Kill pemain bounty 0 (yang sedang toggle PvP ON): pembunuh mendapat +50 bounty,

&#x20;     korban tetap 0 bounty.

&#x20;   \* Kill pemain bounty 1+: pembunuh mendapat 25% dari bounty korban (minimal +50),

&#x20;     sementara korban kehilangan 30% bounty-nya (selisih 5% hangus agar angka bounty

&#x20;     tidak membengkak tanpa batas).

\- Klaim Reward Gold Ingot:

&#x20;   \* Reward tidak langsung masuk ke inventory agar tidak terbuang saat penuh.

&#x20;     Pembunuh mengambilnya lewat NPC Klaim Reward Bounty berupa GUI berisi player

&#x20;     head dari target yang dibunuh.

&#x20;   \* Klik kepala untuk mengambil Gold Ingot fisik (wajib ada ruang kosong), lalu

&#x20;     kepala otomatis hilang dari GUI.

&#x20;   \* Antrean kepala dibatasi maksimal 27 kepala (1 halaman GUI) agar tidak dijadikan

&#x20;     tempat penyimpanan item permanen.

\- Besaran Reward Gold dari Server:

&#x20;   \* Kill pemain bounty 0: 20 Gold Ingot.

&#x20;   \* Kill pemain bounty 1+: 40 Gold Ingot ditambah 3 Gold Ingot per 10 bounty milik

&#x20;     korban (contoh: kill bounty 500 memberi 40 + 150 = 190 Gold Ingot).

\- Penebusan Bounty: Di NPC Penebus hanya bisa dilakukan untuk bounty kecil maksimal

&#x20; 250 bounty, dengan biaya 2 Gold Ingot per 1 bounty (maksimal 500 Gold Ingot).

&#x20; Di atas 250 bounty, penebusan dikunci dan bounty hanya bisa turun lewat pertarungan

&#x20; PvP.



\--------------------------------------------------------------------------------

3\. SKILL PEMAIN SANTAI (BOUNTY 0)

\--------------------------------------------------------------------------------

\- Pickaxe Haste: Klik kanan menggunakan pickaxe memunculkan pesan "Kamu mengangkat

&#x20; pickaxe", dan saat menghancurkan blok akan memberi efek Haste II selama 15 detik

&#x20; dengan cooldown 2 menit.

\- Batasan Skill: Tidak dapat dipakai saat toggle PvP aktif atau saat sedang combat

&#x20; tag, dan otomatis hilang begitu pemain memiliki bounty 1+.

\- Catatan: Skill Speed ditiadakan agar tidak disalahgunakan untuk kabur dari kejaran.



\--------------------------------------------------------------------------------

4\. COMBAT TAG \& KEMATIAN

\--------------------------------------------------------------------------------

\- Durasi Combat Tag: Berlangsung selama 15 detik setelah memukul atau dipukul pemain

&#x20; lain.

\- Pembatasan Saat Combat Tag: Semua perintah diblokir, pemain tidak bisa masuk ke area

&#x20; safe zone (didorong balik jika memaksa masuk), dan combat log (keluar game saat

&#x20; combat tag) langsung membuat karakter mati di tempat.

\- Sistem Drop Kematian: Sistem grave ditiadakan. Saat mati di luar masa newbie

&#x20; protection, seluruh isi inventory langsung drop biasa di lokasi kematian, termasuk

&#x20; Gold Ingot fisik yang dibawa di inventory.



\--------------------------------------------------------------------------------

5\. GEAR, META PVP \& PEMBATASAN

\--------------------------------------------------------------------------------

\- Diperbolehkan:

&#x20;   \* Netherite Armor: Maksimal Protection III (unggul toughness dan knockback

&#x20;     resistance).

&#x20;   \* Diamond Armor: Maksimal Protection IV (unggul reduksi damage murni).

&#x20;   \* Netherite Sword \& Tools: Maksimal Sharpness V.

&#x20;   \* Mace: Hanya versi polos (unenchanted) dengan cooldown 3 menit per pemain.

\- Dilarang / Dihapus:

&#x20;   \* Enchant Knockback pada sword dan semua enchant pada mace.

&#x20;   \* Enchanted Golden Apple, semua tipped arrow.

&#x20;   \* Crystal PvP, bed bombing, respawn anchor, dan TNT minecart / cart traps.

\- Batas Penyimpanan di Inventory:

&#x20;   \* Totem of Undying: Maksimal 1.

&#x20;   \* Ender Pearl: Maksimal 8 per stack (cooldown 15 detik).

&#x20;   \* Cobweb: Maksimal 2 stack (128).

&#x20;   \* Golden Apple: Maksimal 2 stack (128).

&#x20;   \* XP Bottle: Maksimal 2 stack (128).

\- Mekanik Shield: Shield stun aktif standar saat terkena hit axe.



\--------------------------------------------------------------------------------

6\. QoL \& CUSTOM CRAFTING

\--------------------------------------------------------------------------------

\- Fast Smelt: Berjalan 0,3 detik per item dengan konsumsi bahan bakar normal (berlaku

&#x20; untuk semua item yang bisa di-smelt; smelting Raw Gold tetap dinonaktifkan total).

\- Fast Brew: Berjalan 0,5 detik per item.

\- Resep Custom:

&#x20;   \* Golden Apple: 8 Gold Nugget mengelilingi 1 Apple.

&#x20;   \* Cobweb: 5 String pola silang (4 pojok dan 1 tengah).

&#x20;   \* Wind Charge / Breeze Rod: 1 Stick di tengah dengan 1 Iron Nugget di atas dan 1

&#x20;     di bawah.

&#x20;   \* Enderchest: 8 Obsidian mengelilingi 1 Chest.

&#x20;   \* Anvil: 3 Iron Ingot dan 3 Iron Nugget.

&#x20;   \* Shulker Box: Dapat diperoleh dengan membeli Shulker Shell di desa ATAU crafting

&#x20;     khusus (pastikan harga Shulker Shell di desa tetap lebih terjangkau daripada

&#x20;     nilai tukar 18 Diamond). Jika ingin memakai resep custom: 2 Diamond Block dan

&#x20;     1 Chest.



\--------------------------------------------------------------------------------

7\. EKONOMI GOLD \& /wallet

\--------------------------------------------------------------------------------

\- Mata Uang Utama: Gold Ingot fisik.

\- Larangan Penyimpanan: Gold Ingot tidak boleh disimpan di chest, barrel, shulker box,

&#x20; enderchest, hopper, dropper, minecart chest, item frame, maupun media

&#x20; penyimpanan/entitas sejenis (seperti bundle, allay, atau fox). Penyimpanan hanya

&#x20; diizinkan di inventory (berisiko drop saat mati) atau di /wallet (aman).

\- Mekanik /wallet: Membuka GUI untuk setor/tarik Gold Ingot fisik dengan cooldown

&#x20; 10 detik setelah GUI ditutup untuk mencegah dupe.

\- Kapasitas /wallet:

&#x20;   \* Player Biasa (Free): 9 slot (576 Gold Ingot).

&#x20;   \* Regular: 18 slot (1.152 Gold Ingot).

&#x20;   \* Premium: 27 slot (1.728 Gold Ingot).

&#x20;   \* Aturan Masa Membership Habis: Jika kapasitas /wallet turun kembali ke 9 slot

&#x20;     sementara isi di dalamnya masih lebih dari 576 Gold Ingot, slot ke-10 sampai

&#x20;     ke-27 berubah menjadi read-only (pemain tetap bisa mengambil isinya, tetapi

&#x20;     tidak bisa menyetor tambahan sampai total saldo di bawah 576).

\- Sumber Gold Ingot:

&#x20;   \* Penambangan Gold Ore di overworld (menjatuhkan Raw Gold untuk ditukar di desa,

&#x20;     bukan langsung berupa Ingot).

&#x20;   \* Lava \& water generator dengan peluang langka memunculkan ore2.

&#x20;   \* Penukaran ore lainnya di NPC desa.

&#x20;   \* Klaim reward bounty di NPC.

\- Pencegahan Inflasi (Gold Sink):

&#x20;   \* Auction House mengenakan pajak 5% (hangus ke sistem).

&#x20;   \* Harga jual item ke NPC selalu lebih rendah daripada harga beli termurah

&#x20;     (termasuk setelah diskon membership) agar tidak terjadi infinite money glitch.

&#x20;   \* Gold Ingot terserap rutin lewat pembelian Totem, Shulker Shell, bahan potion,

&#x20;     XP bottle, claim block, dan blok bangunan.



\--------------------------------------------------------------------------------

8\. MEMBERSHIP BULANAN

\--------------------------------------------------------------------------------

\- Berupa item voucher yang diklik kanan untuk aktif, berlaku hingga akhir bulan, dan

&#x20; bisa diperjualbelikan di Auction House.

\- Fokus pada kenyamanan dan efisiensi tanpa melampaui batas gear tempur server.



Perbandingan Fitur:

+-----------------------+------------------------+------------------------+----------------------------------------------+

| Fitur                 | Player Biasa (Free)    | Regular                | Premium                                      |

+-----------------------+------------------------+------------------------+----------------------------------------------+

| Kapasitas /wallet     | 9 slot (576 Gold)      | 18 slot (1.152 Gold)   | 27 slot (1.728 Gold)                         |

| Kapasitas Enderchest  | 27 slot                | 36 slot                | 54 slot                                      |

| Diskon NPC            | 0%                     | 5%                     | 10%                                          |

| Kosmetik / Prefix     | -                      | \[REG]                  | \[PREM] + partikel ringan di safe zone        |

| Kit (Cooldown 2 hari) | Iron gear polos,       | Diamond gear polos,    | Diamond gear Protection I-II / Sharpness I-II|

|                       | 16 steak,              | 32 steak,              | 32 steak,                                    |

|                       | 4 golden apple,        | 8 golden apple,        | 12 golden apple,                             |

|                       | 16 XP bottle,          | 32 XP bottle,          | 48 XP bottle,                                |

|                       | 32 torch               | 16 cobweb,             | 24 cobweb,                                   |

|                       |                        | 8 ender pearl          | 8 ender pearl,                               |

|                       |                        |                        | 1 Speed I potion                             |

+-----------------------+------------------------+------------------------+----------------------------------------------+

