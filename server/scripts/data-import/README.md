# 轻旅独立数据导入 SQL 脚本目录 (`server/scripts/data-import/`)

本目录存放**完全独立于 Flyway 架构升级迁移 (`db/migration/`)** 的基础数据导入 SQL，已完整覆盖全国 34 省级行政区 **355 个城市**（含 1,775 个联网核验真实景点、662 个交通枢纽、355 条城市预算画像、1,336 条城市标签与 3,609 条景点标签）。所有脚本均采用幂等 `WHERE NOT EXISTS` 写入，可重复执行且零 ID 冲突。

## 文件清单
| 文件名 | 覆盖范围 | 数据量 |
| :--- | :--- | :--- |
| `00_master_all_china_cities.sql` | 全国 34 省级行政区全量主表 | 355 城 `kb_city_profile` |
| `01_batch_north_china.sql` | 华北（京津冀晋蒙） | 36 城 / 180 景点 / 76 枢纽 |
| `02_batch_northeast.sql` | 东北（辽吉黑） | 36 城 / 180 景点 / 71 枢纽 |
| `03_batch_east_china_1.sql` | 华东上（沪苏浙皖） | 41 城 / 205 景点 / 84 枢纽 |
| `04_batch_east_china_2.sql` | 华东下（闽赣鲁台） | 43 城 / 215 景点 / 89 枢纽 |
| `05_batch_central_china.sql` | 华中（豫鄂湘） | 49 城 / 245 景点 / 83 枢纽 |
| `06_batch_south_china.sql` | 华南（粤桂琼港澳） | 45 城 / 225 景点 / 76 枢纽 |
| `07_batch_southwest.sql` | 西南（渝川贵云藏） | 54 城 / 270 景点 / 98 枢纽 |
| `08_batch_northwest.sql` | 西北（陕甘青宁新） | 51 城 / 255 景点 / 85 枢纽 |
| `09_intercity_corridors.sql` | 全国真实跨城地铁与城际轨交白名单 | 25 条（广佛/沪苏/西咸/杭绍/深港等） |
| `import_all.sql` | MySQL `SOURCE` 一键导入入口 | 按序执行 `00`~`09` |
| `import_all.ps1` | Windows PowerShell 一键导入脚本 | 自动 UTF-8 管道导入 |

## 一键导入方式（MySQL 8）

### 方式一：Windows PowerShell
```powershell
cd server/scripts/data-import
.\import_all.ps1 -DbHost 127.0.0.1 -Port 3306 -User root -Database qinglv_trip
```

### 方式二：Linux / macOS / MySQL CLI
```bash
cd server/scripts/data-import
mysql -u root -p --default-character-set=utf8mb4 qinglv_trip < import_all.sql
```

导入完成后，在管理后台「天气看板」点击 **「立即同步全量天气」**，系统会以 50 城/批自动拉取全部 355 城的实时与 7 日天气。
