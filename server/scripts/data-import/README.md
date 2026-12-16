# 轻旅独立数据导入 SQL 脚本目录 (`server/scripts/data-import/`)

本目录存放**独立于 Flyway 架构升级迁移 (`db/migration/`)** 的基础数据导入 SQL，用于分批导入全国 355 个城市主数据及各批次联网深挖的景点、交通枢纽、预算和标签数据。

## 文件清单
- `00_master_all_china_cities.sql`：全国 34 省级行政区全部 **355 个城市** 的 `kb_city_profile` 主表数据（幂等可重复执行，自动补齐旧城市缺失的 `region`）。
- `01_batch_north_china.sql` ~ `08_batch_northwest.sql`：按 8 个地理批次逐批联网检索核验后生成的深度 POI / 枢纽 / 预算 / 标签 SQL（详见 [全国城市全量采集计划](../../../docs/data-import/china_all_cities_master_plan.md)）。

## 执行方式（MySQL 8）
```bash
mysql -u root -p qinglv_trip < server/scripts/data-import/00_master_all_china_cities.sql
```
导入完成后，在管理后台「天气看板」点击 **「立即同步全量天气」**，系统会以 50 城/批自动拉取全部 355 城的实时与 7 日天气。
